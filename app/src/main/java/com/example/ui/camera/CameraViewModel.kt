package com.example.ui.camera

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.camera2.CameraMetadata
import android.os.Build
import android.util.Size
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.camera.CameraAspectRatio
import com.example.camera.CameraCaptureMode
import com.example.camera.CameraExtensionMode
import com.example.camera.CameraFlashMode
import com.example.camera.CameraGalleryItem
import com.example.camera.CameraGalleryRepository
import com.example.camera.CameraLensDetector
import com.example.camera.CameraLutFilterTab
import com.example.camera.CameraMediaSaver
import com.example.camera.CameraPhotoFormat
import com.example.camera.CameraQuickControl
import com.example.camera.CameraResolutionTier
import com.example.camera.CameraSaveMode
import com.example.camera.CameraUiState
import com.example.camera.LivePhotoQuality
import com.example.camera.LivePhotoStatus
import com.example.camera.PhysicalLensInfo
import com.example.camera.ZoomPresetOption
import com.example.domain.lut.CubeLut
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _uiState = MutableStateFlow(
        CameraUiState(
            topBarControls = loadSavedTopBarControls(),
            livePhotoDurationSec = prefs.getInt(KEY_LIVE_DURATION, 3).coerceIn(2, 4),
            livePhotoAudioEnabled = prefs.getBoolean(KEY_LIVE_AUDIO, true),
            livePhotoQuality = runCatching {
                LivePhotoQuality.valueOf(prefs.getString(KEY_LIVE_QUALITY, LivePhotoQuality.HIGH.name) ?: LivePhotoQuality.HIGH.name)
            }.getOrDefault(LivePhotoQuality.HIGH),
            livePhotoSaveAsLive = prefs.getBoolean(KEY_LIVE_SAVE_AS_LIVE, true),
            livePhotoBatterySaver = prefs.getBoolean(KEY_LIVE_BATTERY_SAVER, false)
        )
    )
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private val _rollDegrees = MutableStateFlow(0f)
    val rollDegrees: StateFlow<Float> = _rollDegrees.asStateFlow()

    private val _galleryItems = MutableStateFlow<List<CameraGalleryItem>>(emptyList())
    val galleryItems: StateFlow<List<CameraGalleryItem>> = _galleryItems.asStateFlow()

    private var timerJob: Job? = null
    private var recordingTickerJob: Job? = null
    private var focusHideJob: Job? = null
    private var toastJob: Job? = null
    private var crossfadeJob: Job? = null
    private var flyAnimJob: Job? = null
    private var pendingLiveExpectedPath: String? = null
    private var pendingLiveStillUris: List<android.net.Uri>? = null
    private var pendingLiveRecordedFile: File? = null
    private var pendingLiveClipSuccess: Boolean = false
    private var pendingLiveKeyOffsetMs: Long = 1500L
    private var liveSavedResetJob: Job? = null

    init {
        refreshGalleryItems()
    }

    fun detectHardwareIfNeeded() {
        if (_uiState.value.hardwareReport != null) return
        viewModelScope.launch {
            val report = CameraLensDetector.detectAsync(getApplication())
            val initialLens = report.primaryBackLens ?: report.primaryFrontLens
            val isFront = initialLens != null &&
                initialLens == report.primaryFrontLens &&
                report.primaryBackLens == null
            val (presets, minZ, maxZ) = CameraLensDetector.buildZoomPresets(report, isFront)
            _uiState.update { state ->
                val targetFps = if (initialLens?.availableFpsRates?.contains(state.frameRateFps) == true) {
                    state.frameRateFps
                } else {
                    30
                }
                val validFormat = if (state.photoFormat == CameraPhotoFormat.HEIF && !report.supportsHeifEncoding) {
                    CameraPhotoFormat.JPEG
                } else {
                    state.photoFormat
                }
                val validMode = if (state.captureMode == CameraCaptureMode.PORTRAIT && !report.supportsPortraitMode) {
                    CameraCaptureMode.PHOTO
                } else {
                    state.captureMode
                }
                state.copy(
                    hardwareReport = report,
                    selectedLens = state.selectedLens ?: initialLens,
                    isUsingFront = isFront,
                    zoomPresets = presets,
                    minEffectiveZoom = minZ,
                    maxEffectiveZoom = maxZ,
                    currentZoomRatio = 1.0f,
                    activeLensZoomRatio = 1.0f,
                    frameRateFps = targetFps,
                    photoFormat = validFormat,
                    captureMode = validMode
                )
            }
        }
    }

    fun refreshGalleryItems() {
        viewModelScope.launch {
            val loaded = CameraGalleryRepository.loadItems(getApplication())
            _galleryItems.value = loaded
            val latest = loaded.firstOrNull()
            if (latest != null) {
                val needThumb = _uiState.value.lastCaptureUri != latest.uri ||
                    _uiState.value.lastCaptureThumbnail == null
                val thumb = if (needThumb) loadCompactUriThumb(latest.uri, latest.isVideo) else _uiState.value.lastCaptureThumbnail
                _uiState.update { state ->
                    state.copy(
                        lastCaptureUri = latest.uri,
                        lastCaptureThumbnail = thumb ?: state.lastCaptureThumbnail,
                        lastCaptureIsVideo = latest.isVideo
                    )
                }
            }
        }
    }

    private suspend fun loadCompactUriThumb(uri: android.net.Uri, isVideo: Boolean): Bitmap? =
        withContext(Dispatchers.IO) {
            runCatching {
                val ctx = getApplication<Application>()
                if (isVideo) {
                    val retriever = android.media.MediaMetadataRetriever()
                    retriever.setDataSource(ctx, uri)
                    val frame = retriever.getFrameAtTime(0L)
                    retriever.release()
                    frame
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ctx.contentResolver.loadThumbnail(uri, Size(180, 180), null)
                } else {
                    ctx.contentResolver.openInputStream(uri)?.use { stream ->
                        val opts = BitmapFactory.Options().apply { inSampleSize = 8 }
                        BitmapFactory.decodeStream(stream, null, opts)
                    }
                }
            }.getOrNull()
        }

    fun selectLens(
        lens: PhysicalLensInfo,
        snapshotBeforeSwitch: Bitmap? = null,
        displayZoom: Float = lens.relativeZoom,
        lensZoomRatio: Float = 1.0f
    ) {
        if (snapshotBeforeSwitch != null && !snapshotBeforeSwitch.isRecycled) {
            triggerLensCrossfade(snapshotBeforeSwitch)
        }
        _uiState.update { state ->
            val nextFront = lens.facing == CameraMetadata.LENS_FACING_FRONT
            val (presets, minZ, maxZ) = if (nextFront != state.isUsingFront) {
                CameraLensDetector.buildZoomPresets(state.hardwareReport, nextFront)
            } else {
                Triple(state.zoomPresets, state.minEffectiveZoom, state.maxEffectiveZoom)
            }
            val nextFlash = if (!lens.hasFlash) CameraFlashMode.OFF else state.flashMode
            val clampedEv = state.exposureSteps.coerceIn(
                lens.aeCompensationRange.lower,
                lens.aeCompensationRange.upper
            )
            val nextFps = if (lens.availableFpsRates.contains(state.frameRateFps)) state.frameRateFps else 30
            state.copy(
                selectedLens = lens,
                isUsingFront = nextFront,
                zoomPresets = presets,
                minEffectiveZoom = minZ,
                maxEffectiveZoom = maxZ,
                currentZoomRatio = displayZoom,
                activeLensZoomRatio = lensZoomRatio.coerceIn(lens.minZoomRatio, lens.maxZoomRatio),
                flashMode = nextFlash,
                aeAfLocked = false,
                exposureSteps = clampedEv,
                frameRateFps = nextFps,
                focusIndicatorVisible = false,
                cameraError = null,
                cameraInUseBusy = false
            )
        }
    }

    /**
     * Applies a continuous hardware zoom update without reopening the camera session when staying
     * on the same lens, keeping zoom buttons, slider, and pinch-to-zoom synchronized in real time.
     */
    fun applyZoomOnActiveLens(displayZoom: Float, lensZoomRatio: Float) {
        _uiState.update { state ->
            val clampedDisplay = displayZoom.coerceIn(state.minEffectiveZoom, state.maxEffectiveZoom)
            val lens = state.selectedLens
            val clampedLensZoom = if (lens != null) {
                lensZoomRatio.coerceIn(lens.minZoomRatio, lens.maxZoomRatio)
            } else {
                1.0f
            }
            state.copy(
                currentZoomRatio = clampedDisplay,
                activeLensZoomRatio = clampedLensZoom
            )
        }
    }

    fun toggleZoomSlider() {
        _uiState.update { it.copy(showZoomSlider = !it.showZoomSlider) }
    }

    fun setShowZoomSlider(show: Boolean) {
        _uiState.update { it.copy(showZoomSlider = show) }
    }

    private fun triggerLensCrossfade(snapshot: Bitmap) {
        crossfadeJob?.cancel()
        _uiState.update { it.copy(lensCrossfadeBitmap = snapshot, lensCrossfadeAlpha = 1f) }
        crossfadeJob = viewModelScope.launch {
            delay(80L)
            _uiState.update { it.copy(lensCrossfadeAlpha = 0f) }
            delay(320L)
            _uiState.update { state ->
                val bmp = state.lensCrossfadeBitmap
                if (bmp != null && !bmp.isRecycled) bmp.recycle()
                state.copy(lensCrossfadeBitmap = null, lensCrossfadeAlpha = 0f)
            }
        }
    }

    fun flipFrontBack(snapshotBeforeSwitch: Bitmap? = null) {
        val report = _uiState.value.hardwareReport ?: return
        val currentlyFront = _uiState.value.isUsingFront
        val nextLens = if (currentlyFront) report.primaryBackLens else report.primaryFrontLens
        if (nextLens != null) {
            selectLens(nextLens, snapshotBeforeSwitch, displayZoom = 1.0f, lensZoomRatio = 1.0f)
        }
    }

    fun setCaptureMode(mode: CameraCaptureMode) {
        val report = _uiState.value.hardwareReport
        if (mode == CameraCaptureMode.PORTRAIT && report?.supportsPortraitMode != true) {
            return
        }
        _uiState.update { state ->
            val adjustedFlash = when {
                mode != CameraCaptureMode.VIDEO && state.flashMode == CameraFlashMode.TORCH -> CameraFlashMode.OFF
                mode == CameraCaptureMode.VIDEO && state.flashMode == CameraFlashMode.ON -> CameraFlashMode.TORCH
                mode == CameraCaptureMode.VIDEO && state.flashMode == CameraFlashMode.AUTO -> CameraFlashMode.OFF
                else -> state.flashMode
            }
            val nextExt = if (mode != CameraCaptureMode.PHOTO) CameraExtensionMode.OFF else state.extensionMode
            state.copy(
                captureMode = mode,
                flashMode = adjustedFlash,
                extensionMode = nextExt,
                micPermissionDeniedNotice = if (mode != CameraCaptureMode.VIDEO) false else state.micPermissionDeniedNotice
            )
        }
    }

    fun cycleFlashMode(isIndonesian: Boolean = true) {
        val state = _uiState.value
        val hasFlash = state.selectedLens?.hasFlash == true
        if (!hasFlash) {
            postStatus(if (isIndonesian) "Flash tidak tersedia pada lensa ini" else "Flash unavailable on this lens")
            return
        }
        val next = if (state.captureMode == CameraCaptureMode.VIDEO) {
            if (state.flashMode == CameraFlashMode.TORCH) CameraFlashMode.OFF else CameraFlashMode.TORCH
        } else {
            when (state.flashMode) {
                CameraFlashMode.OFF -> CameraFlashMode.AUTO
                CameraFlashMode.AUTO -> CameraFlashMode.ON
                CameraFlashMode.ON -> CameraFlashMode.TORCH
                CameraFlashMode.TORCH -> CameraFlashMode.OFF
            }
        }
        _uiState.update { it.copy(flashMode = next) }
    }

    fun cycleTimer() {
        _uiState.update { state ->
            val next = when (state.timerSeconds) {
                0 -> 3
                3 -> 10
                else -> 0
            }
            state.copy(timerSeconds = next)
        }
    }

    fun cycleAspectRatio() {
        _uiState.update { state -> state.copy(aspectRatio = state.aspectRatio.next()) }
    }

    fun setAspectRatio(ratio: CameraAspectRatio) {
        _uiState.update { it.copy(aspectRatio = ratio) }
    }

    fun cycleResolutionTier() {
        _uiState.update { state ->
            val next = if (state.resolutionTier == CameraResolutionTier.MAX) {
                CameraResolutionTier.BALANCED
            } else {
                CameraResolutionTier.MAX
            }
            state.copy(resolutionTier = next)
        }
    }

    fun togglePhotoFormat(isIndonesian: Boolean = true) {
        val report = _uiState.value.hardwareReport
        val current = _uiState.value.photoFormat
        if (current == CameraPhotoFormat.JPEG) {
            if (report?.supportsHeifEncoding == true) {
                _uiState.update { it.copy(photoFormat = CameraPhotoFormat.HEIF) }
            } else {
                postStatus(if (isIndonesian) "HEIF tidak didukung perangkat ini" else "HEIF unavailable on this device")
            }
        } else {
            _uiState.update { it.copy(photoFormat = CameraPhotoFormat.JPEG) }
        }
    }

    fun toggleFrameRateFps(isIndonesian: Boolean = true) {
        val available = _uiState.value.selectedLens?.availableFpsRates ?: listOf(30)
        val current = _uiState.value.frameRateFps
        if (current == 30) {
            if (available.contains(60)) {
                _uiState.update { it.copy(frameRateFps = 60) }
            } else {
                postStatus(if (isIndonesian) "60 FPS tidak didukung lensa ini" else "60 FPS unavailable on this lens")
            }
        } else {
            _uiState.update { it.copy(frameRateFps = 30) }
        }
    }

    fun setExtensionMode(mode: CameraExtensionMode) {
        _uiState.update { it.copy(extensionMode = mode) }
    }

    fun toggleNightMode() {
        _uiState.update { state ->
            val next = if (state.extensionMode == CameraExtensionMode.NIGHT) {
                CameraExtensionMode.OFF
            } else {
                CameraExtensionMode.NIGHT
            }
            state.copy(extensionMode = next)
        }
    }

    fun toggleHdrMode() {
        _uiState.update { state ->
            val next = if (state.extensionMode == CameraExtensionMode.HDR) {
                CameraExtensionMode.OFF
            } else {
                CameraExtensionMode.HDR
            }
            state.copy(extensionMode = next)
        }
    }

    fun toggleLivePhoto() {
        _uiState.update { state ->
            val nextEnabled = !state.isLivePhotoEnabled
            state.copy(
                isLivePhotoEnabled = nextEnabled,
                livePhotoStatus = if (nextEnabled) LivePhotoStatus.ON else LivePhotoStatus.OFF
            )
        }
    }

    fun setLivePhotoStatus(status: LivePhotoStatus) {
        _uiState.update { state ->
            if (!state.isLivePhotoEnabled && status != LivePhotoStatus.OFF) state
            else state.copy(livePhotoStatus = status)
        }
        if (status == LivePhotoStatus.SAVED) {
            liveSavedResetJob?.cancel()
            liveSavedResetJob = viewModelScope.launch {
                delay(1800L)
                _uiState.update { st ->
                    if (st.isLivePhotoEnabled && st.livePhotoStatus == LivePhotoStatus.SAVED) {
                        st.copy(livePhotoStatus = LivePhotoStatus.READY)
                    } else st
                }
            }
        }
    }

    fun setLivePhotoDurationSec(sec: Int) {
        val clamped = sec.coerceIn(2, 4)
        prefs.edit().putInt(KEY_LIVE_DURATION, clamped).apply()
        _uiState.update { it.copy(livePhotoDurationSec = clamped) }
    }

    fun toggleLivePhotoAudio() {
        _uiState.update { state ->
            val next = !state.livePhotoAudioEnabled
            prefs.edit().putBoolean(KEY_LIVE_AUDIO, next).apply()
            state.copy(livePhotoAudioEnabled = next)
        }
    }

    fun setLivePhotoQuality(quality: LivePhotoQuality) {
        prefs.edit().putString(KEY_LIVE_QUALITY, quality.name).apply()
        _uiState.update { it.copy(livePhotoQuality = quality) }
    }

    fun toggleLivePhotoSaveAsLive() {
        _uiState.update { state ->
            val next = !state.livePhotoSaveAsLive
            prefs.edit().putBoolean(KEY_LIVE_SAVE_AS_LIVE, next).apply()
            state.copy(livePhotoSaveAsLive = next)
        }
    }

    fun toggleLivePhotoBatterySaver() {
        _uiState.update { state ->
            val next = !state.livePhotoBatterySaver
            prefs.edit().putBoolean(KEY_LIVE_BATTERY_SAVER, next).apply()
            state.copy(livePhotoBatterySaver = next)
        }
    }

    fun toggleStabilizer() {
        _uiState.update { it.copy(isStabilizationEnabled = !it.isStabilizationEnabled) }
    }

    fun toggleLogProfile() {
        _uiState.update { it.copy(isLogProfileEnabled = !it.isLogProfileEnabled) }
    }

    fun setSaveMode(mode: CameraSaveMode) {
        _uiState.update { it.copy(saveMode = mode) }
    }

    fun toggleSaveOriginalWithLut() {
        _uiState.update { state ->
            val next = if (state.saveMode == CameraSaveMode.LUT_AND_ORIGINAL) {
                CameraSaveMode.LUT_ONLY
            } else {
                CameraSaveMode.LUT_AND_ORIGINAL
            }
            state.copy(saveMode = next)
        }
    }

    fun toggleGrid() {
        _uiState.update { it.copy(showGrid = !it.showGrid) }
    }

    fun toggleLevel() {
        _uiState.update { it.copy(showLevel = !it.showLevel) }
    }

    fun toggleVolumeShutter() {
        _uiState.update { it.copy(volumeShutterEnabled = !it.volumeShutterEnabled) }
    }

    fun toggleSkinToneProtection() {
        _uiState.update { it.copy(skinToneProtection = !it.skinToneProtection) }
    }

    fun setShowControlsTray(show: Boolean) {
        _uiState.update {
            it.copy(
                showControlsTray = show,
                showLutPanel = if (show) false else it.showLutPanel
            )
        }
    }

    fun setShowGalleryOverlay(show: Boolean) {
        _uiState.update {
            it.copy(
                showGalleryOverlay = show,
                showControlsTray = if (show) false else it.showControlsTray,
                showLutPanel = if (show) false else it.showLutPanel
            )
        }
        if (show) refreshGalleryItems()
    }

    fun toggleLutPanel() {
        _uiState.update {
            it.copy(
                showLutPanel = !it.showLutPanel,
                showControlsTray = false
            )
        }
    }

    fun setShowLutPanel(show: Boolean) {
        _uiState.update { it.copy(showLutPanel = show) }
    }

    fun setLutPanelFilter(tab: CameraLutFilterTab) {
        _uiState.update { it.copy(lutPanelFilter = tab) }
    }

    fun selectLut(lutId: String?) {
        _uiState.update { it.copy(selectedLutId = lutId) }
    }

    fun setLutIntensity(value: Float) {
        _uiState.update { it.copy(lutIntensity = value.coerceIn(0f, 1f)) }
    }

    fun setShowExposureControlPill(show: Boolean) {
        _uiState.update { it.copy(showExposureControlPill = show) }
    }

    fun updateRollDegrees(deg: Float) {
        _rollDegrees.value = deg
    }

    fun reorderTopBarControl(fromIndex: Int, toIndex: Int) {
        _uiState.update { state ->
            val list = state.topBarControls.toMutableList()
            if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) {
                return@update state
            }
            val item = list.removeAt(fromIndex)
            list.add(toIndex, item)
            saveTopBarControls(list)
            state.copy(topBarControls = list)
        }
    }

    fun removeTopBarControl(control: CameraQuickControl) {
        _uiState.update { state ->
            val next = state.topBarControls.filterNot { it == control }
            saveTopBarControls(next)
            state.copy(topBarControls = next)
        }
    }

    fun addOrToggleTopBarControl(control: CameraQuickControl, isIndonesian: Boolean = true) {
        _uiState.update { state ->
            val exists = control in state.topBarControls
            val next = if (exists) {
                state.topBarControls.filterNot { it == control }
            } else {
                (state.topBarControls + control).take(7)
            }
            saveTopBarControls(next)
            state.copy(topBarControls = next)
        }
        val label = if (isIndonesian) control.labelId else control.labelEn
        val added = control in _uiState.value.topBarControls
        postStatus(
            if (added) {
                if (isIndonesian) "$label ditambahkan ke bar atas" else "$label pinned to top bar"
            } else {
                if (isIndonesian) "$label dihapus dari bar atas" else "$label removed from top bar"
            },
            durationMs = 1500L
        )
    }

    fun pinToTopBar(control: CameraQuickControl, isIndonesian: Boolean = true) {
        _uiState.update { state ->
            if (control in state.topBarControls) return@update state
            val next = (state.topBarControls + control).take(7)
            saveTopBarControls(next)
            state.copy(topBarControls = next)
        }
        val label = if (isIndonesian) control.labelId else control.labelEn
        postStatus(
            if (isIndonesian) "$label dipasang di bar atas" else "$label pinned to top bar",
            durationMs = 1400L
        )
    }

    fun onTapFocus(point: Offset, lock: Boolean) {
        _uiState.update {
            it.copy(
                focusPoint = point,
                focusIndicatorVisible = true,
                aeAfLocked = lock
            )
        }
        focusHideJob?.cancel()
        if (!lock) {
            focusHideJob = viewModelScope.launch {
                delay(3600L)
                _uiState.update { it.copy(focusIndicatorVisible = false) }
            }
        }
    }

    fun extendFocusIndicatorTimeout() {
        if (_uiState.value.aeAfLocked) return
        focusHideJob?.cancel()
        focusHideJob = viewModelScope.launch {
            delay(3600L)
            _uiState.update { it.copy(focusIndicatorVisible = false) }
        }
    }

    fun unlockAeAf() {
        _uiState.update { it.copy(aeAfLocked = false, focusIndicatorVisible = false) }
    }

    fun setExposureSteps(steps: Int) {
        val range = _uiState.value.selectedLens?.aeCompensationRange
        val clamped = if (range != null) steps.coerceIn(range.lower, range.upper) else 0
        _uiState.update { it.copy(exposureSteps = clamped) }
        extendFocusIndicatorTimeout()
    }

    fun setCameraError(message: String?, cameraInUse: Boolean = false) {
        _uiState.update { it.copy(cameraError = message, cameraInUseBusy = cameraInUse) }
    }

    fun setMicPermissionDeniedNotice(show: Boolean) {
        _uiState.update { it.copy(micPermissionDeniedNotice = show) }
    }

    fun setThermalThrottled(throttled: Boolean) {
        _uiState.update { it.copy(isThermalThrottled = throttled) }
    }

    fun setLensSmudgeWarning(show: Boolean) {
        _uiState.update { it.copy(lensSmudgeWarning = show) }
    }

    fun startCountdown(onFinish: () -> Unit) {
        val seconds = _uiState.value.timerSeconds
        if (seconds <= 0) {
            onFinish()
            return
        }
        if (_uiState.value.countdownRemaining > 0) {
            timerJob?.cancel()
            _uiState.update { it.copy(countdownRemaining = 0) }
            return
        }
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            for (sec in seconds downTo 1) {
                _uiState.update { it.copy(countdownRemaining = sec) }
                delay(1000L)
            }
            _uiState.update { it.copy(countdownRemaining = 0) }
            onFinish()
        }
    }

    fun triggerShutterFlash() {
        viewModelScope.launch {
            _uiState.update { it.copy(showShutterFlash = true) }
            delay(90L)
            _uiState.update { it.copy(showShutterFlash = false) }
        }
    }

    fun triggerCaptureFlyAnimation(previewBitmap: Bitmap) {
        if (previewBitmap.isRecycled) return
        flyAnimJob?.cancel()
        _uiState.update { it.copy(flyCaptureBitmap = previewBitmap) }
        flyAnimJob = viewModelScope.launch {
            delay(460L)
            _uiState.update { state ->
                state.copy(flyCaptureBitmap = null)
            }
        }
    }

    fun beginLivePhotoBurst(tempFilePath: String) {
        pendingLiveExpectedPath = tempFilePath
        pendingLiveStillUris = null
        pendingLiveRecordedFile = null
        pendingLiveClipSuccess = false
        pendingLiveKeyOffsetMs = (_uiState.value.livePhotoDurationSec * 500L)
        setLivePhotoStatus(LivePhotoStatus.PROCESSING)
    }

    fun onLivePhotoRingMuxed(file: File, success: Boolean, keyOffsetMs: Long, isIndonesian: Boolean) {
        if (!isPendingLiveBurstFile(file)) {
            if (!success) runCatching { file.delete() }
            return
        }
        pendingLiveRecordedFile = file
        pendingLiveClipSuccess = success
        pendingLiveKeyOffsetMs = keyOffsetMs
        if (!success) {
            setLivePhotoStatus(if (_uiState.value.isLivePhotoEnabled) LivePhotoStatus.READY else LivePhotoStatus.OFF)
            postStatus(
                if (isIndonesian) "Foto utama tersimpan (klip Foto Live gagal digabung)"
                else "Main photo saved (Live Photo clip failed)"
            )
        }
        tryFinalizePairedLivePhoto(isIndonesian)
    }

    fun isPendingLiveBurstFile(file: File): Boolean =
        pendingLiveExpectedPath != null && file.absolutePath == pendingLiveExpectedPath

    private fun tryFinalizePairedLivePhoto(isIndonesian: Boolean = true) {
        val uris = pendingLiveStillUris ?: return
        val file = pendingLiveRecordedFile ?: return
        val ok = pendingLiveClipSuccess
        val keyOffset = pendingLiveKeyOffsetMs
        pendingLiveExpectedPath = null
        pendingLiveStillUris = null
        pendingLiveRecordedFile = null
        pendingLiveClipSuccess = false
        if (!ok || uris.isEmpty()) {
            runCatching { file.delete() }
            if (_uiState.value.isLivePhotoEnabled) {
                setLivePhotoStatus(LivePhotoStatus.READY)
            }
            return
        }
        viewModelScope.launch {
            val savedPath = CameraMediaSaver.saveLivePhotoClip(getApplication(), uris, file, keyOffset)
            if (savedPath != null) {
                setLivePhotoStatus(LivePhotoStatus.SAVED)
                postStatus(if (isIndonesian) "Foto Live tersimpan" else "Live Photo saved")
            } else if (_uiState.value.isLivePhotoEnabled) {
                setLivePhotoStatus(LivePhotoStatus.READY)
            }
            refreshGalleryItems()
        }
    }

    fun saveCapturedPhotoBytes(
        jpegBytes: ByteArray,
        lut: CubeLut?,
        fullViewportAspect: Float,
        isIndonesian: Boolean,
        nightToneBoost: Float = 0f,
        hdrToneBoost: Float = 0f,
        hasLiveBurst: Boolean = false
    ) {
        val snapshot = _uiState.value
        _uiState.update { it.copy(isCapturing = true) }
        viewModelScope.launch {
            val result = CameraMediaSaver.saveCapturedPhoto(
                context = getApplication(),
                jpegBytes = jpegBytes,
                lut = lut,
                lutIntensity = snapshot.lutIntensity,
                skinToneProtection = snapshot.skinToneProtection,
                saveMode = snapshot.saveMode,
                aspectRatio = snapshot.aspectRatio,
                fullViewportAspect = fullViewportAspect,
                photoFormat = snapshot.photoFormat,
                isFrontMirrored = snapshot.isUsingFront,
                nightToneBoost = nightToneBoost,
                hdrToneBoost = hdrToneBoost,
                ultraDetailClarity = snapshot.resolutionTier == CameraResolutionTier.MAX
            )
            if (hasLiveBurst) {
                val savedUris = listOfNotNull(result.primaryUri, result.secondaryUri)
                pendingLiveStillUris = savedUris
                tryFinalizePairedLivePhoto(isIndonesian)
            }
            val msg = when {
                result.lowStorage ->
                    if (isIndonesian) "Penyimpanan penuh! Kosongkan ruang terlebih dahulu." else "Storage full! Free up space first."
                hasLiveBurst && (result.savedLut || result.savedOriginal) ->
                    if (isIndonesian) "Tersimpan: FotoLive" else "Saved: Live Photo"
                result.savedLut && result.savedOriginal ->
                    if (isIndonesian) "Tersimpan: Foto Asli + Versi LUT" else "Saved: Original + LUT photo"
                result.savedLut ->
                    if (isIndonesian) "Tersimpan: Foto dengan LUT" else "Saved: LUT-graded photo"
                result.savedOriginal ->
                    if (isIndonesian) "Tersimpan: Foto Asli" else "Saved: Original photo"
                else ->
                    if (isIndonesian) "Gagal menyimpan foto" else "Failed to save photo"
            }
            _uiState.update { state ->
                state.copy(
                    isCapturing = false,
                    lowStorageWarning = result.lowStorage,
                    lastCaptureUri = result.primaryUri ?: state.lastCaptureUri,
                    lastCaptureThumbnail = result.thumbnail ?: state.lastCaptureThumbnail,
                    lastCaptureIsVideo = false
                )
            }
            postStatus(msg)
            if (!result.lowStorage) {
                refreshGalleryItems()
            }
        }
    }

    fun onVideoRecordingStarted(hasAudio: Boolean) {
        _uiState.update {
            it.copy(
                isRecording = true,
                recordingDurationSec = 0,
                recordingHasAudio = hasAudio,
                showControlsTray = false
            )
        }
        recordingTickerJob?.cancel()
        recordingTickerJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                _uiState.update { it.copy(recordingDurationSec = it.recordingDurationSec + 1) }
            }
        }
    }

    fun onVideoRecordingFinalized(tempFile: File, success: Boolean, isIndonesian: Boolean) {
        if (isPendingLiveBurstFile(tempFile)) {
            pendingLiveRecordedFile = tempFile
            pendingLiveClipSuccess = success
            tryFinalizePairedLivePhoto(isIndonesian)
            return
        }
        recordingTickerJob?.cancel()
        _uiState.update { it.copy(isRecording = false, recordingDurationSec = 0) }
        if (!success) {
            runCatching { tempFile.delete() }
            postStatus(if (isIndonesian) "Gagal merekam video" else "Video recording failed")
            return
        }
        viewModelScope.launch {
            val (uri, thumb) = CameraMediaSaver.saveRecordedVideo(getApplication(), tempFile)
            _uiState.update { state ->
                state.copy(
                    lastCaptureUri = uri ?: state.lastCaptureUri,
                    lastCaptureThumbnail = thumb ?: state.lastCaptureThumbnail,
                    lastCaptureIsVideo = uri != null
                )
            }
            postStatus(
                if (uri != null) {
                    if (isIndonesian) "Video LUT tersimpan ke galeri" else "LUT video saved to gallery"
                } else {
                    if (isIndonesian) "Gagal menyimpan video" else "Failed to save video"
                }
            )
            if (uri != null) {
                refreshGalleryItems()
            }
        }
    }

    fun postStatus(message: String, durationMs: Long = 2200L) {
        toastJob?.cancel()
        _uiState.update { it.copy(statusMessage = message) }
        toastJob = viewModelScope.launch {
            delay(durationMs)
            _uiState.update { it.copy(statusMessage = null) }
        }
    }

    private fun loadSavedTopBarControls(): List<CameraQuickControl> {
        val raw = prefs.getString(KEY_TOP_BAR_CONTROLS, null) ?: return CameraQuickControl.DEFAULT_TOP_BAR
        if (raw.isBlank()) return emptyList()
        return raw.split(",")
            .mapNotNull { name -> runCatching { CameraQuickControl.valueOf(name.trim()) }.getOrNull() }
            .distinct()
    }

    private fun saveTopBarControls(list: List<CameraQuickControl>) {
        prefs.edit().putString(KEY_TOP_BAR_CONTROLS, list.joinToString(",") { it.name }).apply()
    }

    override fun onCleared() {
        timerJob?.cancel()
        recordingTickerJob?.cancel()
        focusHideJob?.cancel()
        toastJob?.cancel()
        crossfadeJob?.cancel()
        flyAnimJob?.cancel()
        liveSavedResetJob?.cancel()
        super.onCleared()
    }

    companion object {
        private const val PREFS_NAME = "lutstudio_camera_ui_prefs"
        private const val KEY_TOP_BAR_CONTROLS = "top_bar_controls_v1"
        private const val KEY_LIVE_DURATION = "live_photo_duration_sec"
        private const val KEY_LIVE_AUDIO = "live_photo_audio_enabled"
        private const val KEY_LIVE_QUALITY = "live_photo_quality"
        private const val KEY_LIVE_SAVE_AS_LIVE = "live_photo_save_as_live"
        private const val KEY_LIVE_BATTERY_SAVER = "live_photo_battery_saver"
    }
}
