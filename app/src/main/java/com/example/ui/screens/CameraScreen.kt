package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.camera.CameraAspectRatio
import com.example.camera.CameraCaptureMode
import com.example.camera.CameraController
import com.example.camera.CameraExtensionMode
import com.example.camera.CameraGlRenderer
import com.example.camera.CameraGlSurfaceView
import com.example.camera.CameraLevelSensor
import com.example.camera.CameraQuickControl
import com.example.camera.CameraSmudgeAnalyzer
import com.example.camera.CameraSoundPlayer
import com.example.camera.CameraStabilizerSensor
import com.example.camera.CameraXExtensionSession
import com.example.camera.LivePhotoQuality
import com.example.camera.LivePhotoRingBufferEngine
import com.example.camera.LivePhotoStatus
import com.example.camera.ZoomPresetOption
import com.example.domain.lut.CubeLut
import com.example.domain.model.LutItem
import com.example.ui.camera.CameraControlsTraySheet
import com.example.ui.camera.CameraGalleryScreen
import com.example.ui.camera.CameraGlassCircleButton
import com.example.ui.camera.CameraGridOverlay
import com.example.ui.camera.CameraHorizonLevelOverlay
import com.example.ui.camera.CameraLutFilmStripPanel
import com.example.ui.camera.CameraPermissionScreen
import com.example.ui.camera.CameraShutterButton
import com.example.ui.camera.CameraTopBar
import com.example.ui.camera.CameraViewModel
import com.example.ui.camera.CaptureModeSwitcher
import com.example.ui.camera.CleanLensBanner
import com.example.ui.camera.FocusReticleOverlay
import com.example.ui.camera.LastCaptureThumbnailButton
import com.example.ui.camera.SmartZoomControlBar
import com.example.ui.theme.GlassEffectMode
import com.example.ui.theme.LocalGlassMode
import com.example.ui.theme.isConstrainedDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Full-screen iOS 27 optical camera & in-app gallery experience for LutStudio.
 */
@Composable
fun CameraScreen(
    allLuts: List<LutItem>,
    isIndonesian: Boolean,
    lutProvider: suspend (LutItem) -> CubeLut,
    onToggleFavorite: (LutItem) -> Unit,
    onRegisterVolumeShutter: ((() -> Boolean)?) -> Unit,
    onOpenInEditor: (Uri, Boolean) -> Unit = { _, _ -> },
    onBack: () -> Unit,
    cameraVm: CameraViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current
    val glassMode = LocalGlassMode.current

    val state by cameraVm.uiState.collectAsStateWithLifecycle()
    val rollDegrees by cameraVm.rollDegrees.collectAsStateWithLifecycle()
    val galleryItems by cameraVm.galleryItems.collectAsStateWithLifecycle()

    val reduceBlur = glassMode != GlassEffectMode.FULL ||
        state.isThermalThrottled ||
        remember(context) { isConstrainedDevice(context) }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraPermissionRequestedOnce by remember { mutableStateOf(false) }
    var pendingRecordAfterMicPrompt by remember { mutableStateOf(false) }

    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    var previewContainerSize by remember { mutableStateOf(IntSize.Zero) }
    var activeCubeLut by remember { mutableStateOf<CubeLut?>(null) }
    var activeSurfaceTexture by remember { mutableStateOf<SurfaceTexture?>(null) }

    val smudgeAnalyzer = remember { CameraSmudgeAnalyzer() }
    val rendererHolder = remember { arrayOfNulls<CameraGlRenderer>(1) }
    val glViewHolder = remember { arrayOfNulls<CameraGlSurfaceView>(1) }

    val controller = remember(context) {
        CameraController(
            context = context,
            onError = { err, inUse -> cameraVm.setCameraError(err, inUse) },
            onPreviewAspectChanged = { aspect -> rendererHolder[0]?.updateBufferAspect(aspect) }
        )
    }

    val extensionSession = remember(context) {
        CameraXExtensionSession(
            context = context,
            onPreviewAspectChanged = { aspect -> rendererHolder[0]?.updateBufferAspect(aspect) },
            onError = { err -> cameraVm.setCameraError(err, false) }
        )
    }

    val scope = rememberCoroutineScope()
    var liveBufferEngine by remember { mutableStateOf<LivePhotoRingBufferEngine?>(null) }
    var resumeNonce by remember { mutableIntStateOf(0) }
    var zoomAnimJob by remember { mutableStateOf<Job?>(null) }

    val useCameraXExtension = remember(state.captureMode, state.extensionMode, state.hardwareReport) {
        val report = state.hardwareReport
        val extOn = state.captureMode == CameraCaptureMode.PHOTO && when (state.extensionMode) {
            CameraExtensionMode.HDR -> report?.supportsHdrExtension == true
            CameraExtensionMode.NIGHT -> report?.supportsNightExtension == true
            CameraExtensionMode.AUTO -> report?.supportsAutoExtension == true
            CameraExtensionMode.OFF -> false
        }
        val portraitExt = state.captureMode == CameraCaptureMode.PORTRAIT &&
            report?.supportsPortraitExtension == true
        extOn || portraitExt
    }

    val nightToneBoost = remember(state.captureMode, state.extensionMode, useCameraXExtension) {
        if (state.captureMode == CameraCaptureMode.PHOTO &&
            state.extensionMode == CameraExtensionMode.NIGHT &&
            !useCameraXExtension
        ) 0.85f else 0f
    }
    val hdrToneBoost = remember(state.captureMode, state.extensionMode, useCameraXExtension) {
        if (state.captureMode == CameraCaptureMode.PHOTO &&
            state.extensionMode == CameraExtensionMode.HDR &&
            !useCameraXExtension
        ) 0.85f else 0f
    }

    val renderer = remember {
        CameraGlRenderer(
            onSurfaceTextureReady = { st ->
                activeSurfaceTexture = st
                controller.attachSurfaceTexture(st)
            },
            onRecordingStoppedFile = { file, ok ->
                cameraVm.onVideoRecordingFinalized(file, ok, isIndonesian)
            }
        ).also { rendererHolder[0] = it }
    }

    val fullViewportAspect = remember(rootSize) {
        if (rootSize.width > 0 && rootSize.height > 0) {
            rootSize.width.toFloat() / rootSize.height.toFloat()
        } else 9f / 20f
    }

    val openActivePipeline: () -> Unit = {
        val st = activeSurfaceTexture
        val uiSnapshot = cameraVm.uiState.value
        val lens = uiSnapshot.selectedLens
        if (hasCameraPermission && st != null && lens != null) {
            cameraVm.setCameraError(null, false)
            if (useCameraXExtension) {
                controller.closeCamera()
                extensionSession.setZoomRatio(uiSnapshot.currentZoomRatio)
                extensionSession.bind(
                    lifecycleOwner = lifecycleOwner,
                    surfaceTexture = st,
                    isFront = uiSnapshot.isUsingFront,
                    mode = uiSnapshot.extensionMode,
                    isPortraitMode = uiSnapshot.captureMode == CameraCaptureMode.PORTRAIT,
                    flashMode = uiSnapshot.flashMode
                )
            } else {
                extensionSession.unbind()
                controller.openCamera(
                    lens = lens,
                    aspectRatio = uiSnapshot.aspectRatio,
                    resolutionTier = uiSnapshot.resolutionTier,
                    fps = uiSnapshot.frameRateFps,
                    preserveExposureSteps = uiSnapshot.exposureSteps,
                    initialZoomRatio = uiSnapshot.activeLensZoomRatio
                )
            }
        }
    }

    val startVideoRecording: (Boolean) -> Unit = { withAudio ->
        val size = controller.getCurrentVideoSize()
        val recW = minOf(size.width, size.height).coerceAtLeast(480)
        val recH = maxOf(size.width, size.height).coerceAtLeast(640)
        val tmpFile = File(context.cacheDir, "lutcam_${System.currentTimeMillis()}.mp4")
        val started = renderer.startRecording(
            file = tmpFile,
            width = recW,
            height = recH,
            includeAudio = withAudio,
            fps = state.frameRateFps
        )
        if (started) {
            CameraSoundPlayer.playRecordTone(context, start = true)
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            controller.setRecordingMode(true)
            cameraVm.onVideoRecordingStarted(withAudio)
        } else {
            cameraVm.postStatus(
                if (isIndonesian) "Gagal memulai perekam video" else "Could not start video recorder"
            )
        }
    }

    val stopVideoRecording: () -> Unit = {
        CameraSoundPlayer.playRecordTone(context, start = false)
        renderer.stopRecording()
        controller.setRecordingMode(false)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraPermissionRequestedOnce = true
        hasCameraPermission = granted
        if (granted) cameraVm.detectHardwareIfNeeded()
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraVm.setMicPermissionDeniedNotice(!granted)
        if (pendingRecordAfterMicPrompt) {
            pendingRecordAfterMicPrompt = false
            startVideoRecording(granted)
        }
    }

    // Request camera permission cleanly on entry
    LaunchedEffect(Unit) {
        if (!hasCameraPermission && !cameraPermissionRequestedOnce) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        } else if (hasCameraPermission) {
            cameraVm.detectHardwareIfNeeded()
        }
    }

    // Thermal throttling monitor (API 29+)
    DisposableEffect(context) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pm != null) {
            cameraVm.setThermalThrottled(pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE)
            val listener = PowerManager.OnThermalStatusChangedListener { status ->
                cameraVm.setThermalThrottled(status >= PowerManager.THERMAL_STATUS_MODERATE)
            }
            runCatching { pm.addThermalStatusListener(listener) }
            onDispose { runCatching { pm.removeThermalStatusListener(listener) } }
        } else {
            onDispose {}
        }
    }

    // Horizon Level sensor
    val levelSensor = remember(context) {
        CameraLevelSensor(context) { deg -> cameraVm.updateRollDegrees(deg) }
    }
    DisposableEffect(hasCameraPermission, state.showLevel, state.showGalleryOverlay) {
        if (hasCameraPermission && state.showLevel && !state.showGalleryOverlay) levelSensor.start()
        onDispose { levelSensor.stop() }
    }

    // Conservative lens smudge polling in Photo mode (skipped on constrained devices; runs CPU analysis off GL thread)
    LaunchedEffect(hasCameraPermission, state.captureMode, state.showGalleryOverlay, state.isRecording) {
        if (!hasCameraPermission ||
            state.captureMode != CameraCaptureMode.PHOTO ||
            state.showGalleryOverlay ||
            state.isRecording ||
            com.example.ui.theme.isConstrainedDevice(context)
        ) {
            return@LaunchedEffect
        }
        delay(3200L)
        while (true) {
            if (!state.isCapturing && !state.showControlsTray && !state.showGalleryOverlay) {
                renderer.requestPreviewSnapshot(80) { bmp ->
                    if (bmp != null) {
                        scope.launch(kotlinx.coroutines.Dispatchers.Default) {
                            val hazy = smudgeAnalyzer.analyzeFrame(bmp)
                            if (!bmp.isRecycled) bmp.recycle()
                            if (hazy) cameraVm.setLensSmudgeWarning(true)
                        }
                    }
                }
            }
            delay(5500L)
        }
    }

    // Universal Video Stabilizer (hardware OIS/EIS + software Gyro/Accel EIS for all devices)
    val videoStabActive = hasCameraPermission &&
        !state.showGalleryOverlay &&
        state.captureMode == CameraCaptureMode.VIDEO &&
        state.isStabilizationEnabled
    val stabilizerSensor = remember(context) {
        CameraStabilizerSensor(context) { sx, sy, roll ->
            renderer.updateStabilization(
                active = true,
                shiftX = sx,
                shiftY = sy,
                rollRad = roll
            )
        }
    }
    DisposableEffect(videoStabActive) {
        if (videoStabActive) {
            renderer.updateStabilization(active = true)
            stabilizerSensor.start()
        } else {
            stabilizerSensor.stop()
            renderer.updateStabilization(active = false)
        }
        onDispose {
            stabilizerSensor.stop()
        }
    }

    // Sync CubeLut + intensity + skin tone protection + Log + Night/HDR + stabilization + mirror
    LaunchedEffect(state.selectedLutId, allLuts) {
        val id = state.selectedLutId
        val lutItem = id?.let { allLuts.find { it.id == id } }
        val cube = lutItem?.let { runCatching { lutProvider(it) }.getOrNull() }
        activeCubeLut = cube
        renderer.updateLut(cube)
    }
    LaunchedEffect(state.lutIntensity) { renderer.updateIntensity(state.lutIntensity) }
    LaunchedEffect(state.skinToneProtection) { renderer.updateSkinToneProtection(state.skinToneProtection) }
    LaunchedEffect(state.isUsingFront) { renderer.updateMirrorHorizontal(state.isUsingFront) }
    LaunchedEffect(state.captureMode, state.isLogProfileEnabled) {
        renderer.updateLogProfile(
            state.captureMode == CameraCaptureMode.VIDEO && state.isLogProfileEnabled
        )
    }
    LaunchedEffect(nightToneBoost, hdrToneBoost) {
        renderer.updateToneEnhancement(nightAmount = nightToneBoost, hdrAmount = hdrToneBoost)
    }
    LaunchedEffect(state.isStabilizationEnabled, state.captureMode) {
        controller.setStabilizationEnabled(
            state.captureMode == CameraCaptureMode.VIDEO && state.isStabilizationEnabled
        )
    }
    LaunchedEffect(nightToneBoost, hdrToneBoost, state.captureMode) {
        controller.setSceneHints(
            nightLowLight = state.captureMode == CameraCaptureMode.PHOTO && state.extensionMode == CameraExtensionMode.NIGHT,
            hdr = state.captureMode == CameraCaptureMode.PHOTO && state.extensionMode == CameraExtensionMode.HDR
        )
    }
    LaunchedEffect(state.flashMode, useCameraXExtension) {
        if (useCameraXExtension) extensionSession.updateFlash(state.flashMode)
        else controller.setFlashMode(state.flashMode)
    }
    LaunchedEffect(state.exposureSteps) { controller.setExposureCompensationSteps(state.exposureSteps) }

    // Open, update, or release active camera pipeline cleanly without duplicate opens
    val latestOpenActivePipeline by rememberUpdatedState(openActivePipeline)
    val latestStopVideoRecording by rememberUpdatedState(stopVideoRecording)

    LaunchedEffect(
        hasCameraPermission,
        activeSurfaceTexture,
        state.selectedLens?.key,
        state.aspectRatio,
        state.resolutionTier,
        state.frameRateFps,
        useCameraXExtension,
        state.extensionMode,
        state.captureMode,
        state.showGalleryOverlay
    ) {
        if (state.showGalleryOverlay) {
            extensionSession.unbind()
            controller.closeCamera()
        } else if (!state.isRecording) {
            openActivePipeline()
        }
    }

    // Genuine circular RAM pre-capture buffer for Foto Live (stops automatically on pause/gallery/video)
    val shouldRunLiveBuffer = hasCameraPermission &&
        activeSurfaceTexture != null &&
        state.captureMode != CameraCaptureMode.VIDEO &&
        state.isLivePhotoEnabled &&
        !state.showGalleryOverlay &&
        !state.isRecording &&
        state.selectedLens != null

    LaunchedEffect(
        shouldRunLiveBuffer,
        state.selectedLens?.key,
        state.aspectRatio,
        state.livePhotoAudioEnabled,
        state.livePhotoQuality,
        state.livePhotoDurationSec,
        state.livePhotoBatterySaver,
        resumeNonce
    ) {
        if (!shouldRunLiveBuffer) {
            renderer.detachLiveEngine()
            liveBufferEngine = null
            if (!state.isLivePhotoEnabled) {
                cameraVm.setLivePhotoStatus(LivePhotoStatus.OFF)
            }
            return@LaunchedEffect
        }
        delay(350L)
        val vSize = controller.getCurrentVideoSize()
        val highQ = state.livePhotoQuality == LivePhotoQuality.HIGH && !state.livePhotoBatterySaver
        val lw = minOf(vSize.width, vSize.height).coerceIn(480, if (highQ) 720 else 540)
        val lh = maxOf(vSize.width, vSize.height).coerceIn(640, if (highQ) 960 else 720)
        val targetFps = if (state.livePhotoBatterySaver) 24 else 30
        val micOk = state.livePhotoAudioEnabled &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val preWindowCapMs = (state.livePhotoDurationSec * 500L) + 900L

        val engine = LivePhotoRingBufferEngine(
            videoWidth = lw,
            videoHeight = lh,
            includeAudio = micOk,
            targetFps = targetFps,
            maxPreBufferMs = preWindowCapMs,
            onStatusChanged = cameraVm::setLivePhotoStatus
        )
        val prepared = withContext(Dispatchers.Default) { engine.prepare() }
        if (prepared) {
            liveBufferEngine = engine
            renderer.attachLiveBufferEngine(engine)
        } else {
            liveBufferEngine = null
            cameraVm.setLivePhotoStatus(LivePhotoStatus.OFF)
        }
    }

    DisposableEffect(lifecycleOwner, hasCameraPermission) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    glViewHolder[0]?.onResume()
                    if (hasCameraPermission && !cameraVm.uiState.value.showGalleryOverlay) {
                        cameraVm.detectHardwareIfNeeded()
                        latestOpenActivePipeline()
                        resumeNonce++
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    renderer.detachLiveEngine()
                    liveBufferEngine = null
                    if (cameraVm.uiState.value.isRecording) latestStopVideoRecording()
                    extensionSession.unbind()
                    controller.closeCamera()
                    glViewHolder[0]?.onPause()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            renderer.detachLiveEngine()
            liveBufferEngine = null
            if (cameraVm.uiState.value.isRecording) latestStopVideoRecording()
            extensionSession.shutdown()
            controller.stopThread()
            glViewHolder[0]?.onPause()
            glViewHolder[0] = null
            renderer.releaseSurfaceTexture()
        }
    }

    val performShutterAction: () -> Unit = {
        if (state.captureMode == CameraCaptureMode.VIDEO) {
            if (state.isRecording) {
                stopVideoRecording()
            } else {
                val micOk = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (!micOk) {
                    pendingRecordAfterMicPrompt = true
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                } else {
                    startVideoRecording(true)
                }
            }
        } else if (!state.isCapturing) {
            cameraVm.startCountdown {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                val activeEngine = liveBufferEngine
                val canCaptureLive = state.isLivePhotoEnabled &&
                    state.livePhotoSaveAsLive &&
                    activeEngine != null &&
                    activeEngine.isBuffering
                val micOkForLive = state.livePhotoAudioEnabled &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                // Skip synthetic click sound when Foto Live records microphone audio so audio stays pure
                if (!(canCaptureLive && micOkForLive)) {
                    CameraSoundPlayer.playShutterClick(context)
                }
                cameraVm.triggerShutterFlash()
                renderer.requestPreviewSnapshot(260) { snap ->
                    if (snap != null) cameraVm.triggerCaptureFlyAnimation(snap)
                }
                if (canCaptureLive && activeEngine != null) {
                    val halfMs = state.livePhotoDurationSec * 500L
                    val liveTmp = File(context.cacheDir, "lutlive_${System.currentTimeMillis()}.mp4")
                    cameraVm.beginLivePhotoBurst(liveTmp.absolutePath)
                    activeEngine.captureWindow(
                        preWindowMs = halfMs,
                        postWindowMs = halfMs,
                        outputFile = liveTmp
                    ) { ok, keyOffsetMs, _ ->
                        cameraVm.onLivePhotoRingMuxed(liveTmp, ok, keyOffsetMs, isIndonesian)
                    }
                } else if (state.isLivePhotoEnabled && state.livePhotoSaveAsLive && activeEngine == null) {
                    cameraVm.postStatus(
                        if (isIndonesian) "Buffer Foto Live belum siap · Foto utama disimpan"
                        else "Live Photo buffer not ready · Main photo saved"
                    )
                }

                val onCapturedBytes: (ByteArray) -> Unit = { bytes ->
                    cameraVm.saveCapturedPhotoBytes(
                        jpegBytes = bytes,
                        lut = activeCubeLut,
                        fullViewportAspect = fullViewportAspect,
                        isIndonesian = isIndonesian,
                        nightToneBoost = nightToneBoost,
                        hdrToneBoost = hdrToneBoost,
                        hasLiveBurst = canCaptureLive
                    )
                }
                if (useCameraXExtension) {
                    extensionSession.capturePhoto(onCapturedBytes)
                } else {
                    controller.capturePhoto(onCapturedBytes)
                }
            }
        }
    }

    // Hardware volume keys as shutter
    val latestPerformShutterAction by rememberUpdatedState(performShutterAction)
    DisposableEffect(state.volumeShutterEnabled, hasCameraPermission, state.showGalleryOverlay) {
        if (hasCameraPermission && state.volumeShutterEnabled && !state.showGalleryOverlay) {
            onRegisterVolumeShutter {
                latestPerformShutterAction()
                true
            }
        } else {
            onRegisterVolumeShutter(null)
        }
        onDispose { onRegisterVolumeShutter(null) }
    }

    val handleQuickControlAction: (CameraQuickControl) -> Unit = { ctrl ->
        when (ctrl) {
            CameraQuickControl.NIGHT_MODE -> cameraVm.toggleNightMode()
            CameraQuickControl.FLASH -> cameraVm.cycleFlashMode(isIndonesian)
            CameraQuickControl.HDR_MODE -> cameraVm.toggleHdrMode()
            CameraQuickControl.LIVE_PHOTO -> {
                val turningOn = !cameraVm.uiState.value.isLivePhotoEnabled
                cameraVm.toggleLivePhoto()
                if (turningOn && cameraVm.uiState.value.livePhotoAudioEnabled) {
                    val micOk = ContextCompat.checkSelfPermission(
                        context, Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!micOk) {
                        pendingRecordAfterMicPrompt = false
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
            }
            CameraQuickControl.STABILIZER -> cameraVm.toggleStabilizer()
            CameraQuickControl.LOG_PROFILE -> cameraVm.toggleLogProfile()
            CameraQuickControl.TIMER -> cameraVm.cycleTimer()
            CameraQuickControl.EXPOSURE -> cameraVm.setShowExposureControlPill(!state.showExposureControlPill)
            CameraQuickControl.RATIO -> cameraVm.cycleAspectRatio()
            CameraQuickControl.RESOLUTION -> cameraVm.cycleResolutionTier()
            CameraQuickControl.COLOR_FILTER -> cameraVm.toggleLutPanel()
            CameraQuickControl.GRID -> cameraVm.toggleGrid()
            CameraQuickControl.LEVEL -> cameraVm.toggleLevel()
            CameraQuickControl.FOCUS_LOCK -> {
                if (state.aeAfLocked) {
                    cameraVm.unlockAeAf()
                    controller.unlockAeAf()
                } else if (previewContainerSize.width > 0 && previewContainerSize.height > 0) {
                    cameraVm.onTapFocus(
                        Offset(previewContainerSize.width / 2f, previewContainerSize.height / 2f),
                        lock = true
                    )
                    controller.triggerTapFocus(0.5f, 0.5f, lockAeAf = true)
                }
            }
            CameraQuickControl.FORMAT -> cameraVm.togglePhotoFormat(isIndonesian)
            CameraQuickControl.FRAME_RATE -> cameraVm.toggleFrameRateFps(isIndonesian)
        }
    }

    val switchLensSmoothly: (com.example.camera.PhysicalLensInfo, Float, Float) -> Unit = { target, displayZ, lensZ ->
        if (!state.isRecording && target.key != state.selectedLens?.key) {
            renderer.requestPreviewSnapshot(420) { snap ->
                cameraVm.selectLens(target, snap, displayZoom = displayZ, lensZoomRatio = lensZ)
            }
            extensionSession.setZoomRatio(if (useCameraXExtension) displayZ else lensZ)
        }
    }

    val applyContinuousZoom: (Float) -> Unit = { targetDisplay ->
        zoomAnimJob?.cancel()
        val snapState = cameraVm.uiState.value
        val curLens = snapState.selectedLens
        if (curLens != null) {
            val clamped = targetDisplay.coerceIn(snapState.minEffectiveZoom, snapState.maxEffectiveZoom)
            val lensList = if (snapState.isUsingFront) {
                snapState.hardwareReport?.frontLenses.orEmpty()
            } else {
                snapState.hardwareReport?.backLenses.orEmpty()
            }
            val uwLens = lensList.firstOrNull { it.isUltraWide }
            val primaryLens = if (snapState.isUsingFront) {
                snapState.hardwareReport?.primaryFrontLens
            } else {
                snapState.hardwareReport?.primaryBackLens
            }
            if (clamped < 0.88f && !curLens.isUltraWide && uwLens != null && curLens.minZoomRatio > 0.88f) {
                switchLensSmoothly(uwLens, uwLens.relativeZoom, 1.0f)
            } else if (clamped >= 0.96f && curLens.isUltraWide && primaryLens != null && curLens.relativeZoom * curLens.maxZoomRatio < clamped) {
                val targetPrimaryZ = (clamped / primaryLens.relativeZoom).coerceIn(primaryLens.minZoomRatio, primaryLens.maxZoomRatio)
                switchLensSmoothly(primaryLens, clamped, targetPrimaryZ)
            } else {
                val lensZoom = (clamped / curLens.relativeZoom.coerceAtLeast(0.4f))
                    .coerceIn(curLens.minZoomRatio, curLens.maxZoomRatio)
                cameraVm.applyZoomOnActiveLens(clamped, lensZoom)
                if (useCameraXExtension) {
                    extensionSession.setZoomRatio(lensZoom)
                } else {
                    controller.setZoomRatio(lensZoom)
                }
            }
        }
    }

    val selectZoomPresetSmoothly: (ZoomPresetOption) -> Unit = { preset ->
        zoomAnimJob?.cancel()
        val curState = cameraVm.uiState.value
        val curLens = curState.selectedLens
        if (curLens == null || curLens.key != preset.targetLens.key) {
            switchLensSmoothly(preset.targetLens, preset.displayZoom, preset.lensZoomRatio)
        } else {
            val startDisplay = curState.currentZoomRatio
            val targetDisplay = preset.displayZoom
            zoomAnimJob = scope.launch {
                val anim = Animatable(startDisplay)
                anim.animateTo(
                    targetValue = targetDisplay,
                    animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
                ) {
                    val v = value
                    val lensZ = (v / curLens.relativeZoom.coerceAtLeast(0.4f))
                        .coerceIn(curLens.minZoomRatio, curLens.maxZoomRatio)
                    cameraVm.applyZoomOnActiveLens(v, lensZ)
                    if (useCameraXExtension) {
                        extensionSession.setZoomRatio(lensZ)
                    } else {
                        controller.setZoomRatio(lensZ)
                    }
                }
            }
        }
    }

    val flipCameraSmoothly: () -> Unit = {
        if (!state.isRecording) {
            zoomAnimJob?.cancel()
            renderer.requestPreviewSnapshot(420) { snap ->
                cameraVm.flipFrontBack(snap)
            }
        }
    }

    BackHandler {
        when {
            state.showGalleryOverlay -> cameraVm.setShowGalleryOverlay(false)
            state.showControlsTray -> cameraVm.setShowControlsTray(false)
            state.showLutPanel -> cameraVm.setShowLutPanel(false)
            state.isRecording -> stopVideoRecording()
            else -> onBack()
        }
    }

    if (!hasCameraPermission) {
        CameraPermissionScreen(
            isPermanentlyDenied = cameraPermissionRequestedOnce,
            isIndonesian = isIndonesian,
            onRequestPermission = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
            onOpenSettings = {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                }
                runCatching { context.startActivity(intent) }
            },
            onBack = onBack
        )
        return
    }

    val activeLenses = remember(state.hardwareReport, state.isUsingFront) {
        if (state.isUsingFront) state.hardwareReport?.frontLenses.orEmpty()
        else state.hardwareReport?.backLenses.orEmpty()
    }
    val supportsPortrait = state.hardwareReport?.supportsPortraitMode == true

    // True black canvas so photo colors read accurately regardless of app theme
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { rootSize = it }
            .testTag("camera_screen")
    ) {
        val isLandscapeWindow = maxWidth > maxHeight

        // Centered Viewfinder Container (default 4:3, rounded 24.dp, zero tint/blur overlay)
        val previewModifier = when (state.aspectRatio) {
            CameraAspectRatio.RATIO_FULL -> Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(24.dp))
            else -> {
                val targetRatio = if (isLandscapeWindow) {
                    state.aspectRatio.heightRatio.toFloat() / state.aspectRatio.widthRatio.toFloat()
                } else {
                    state.aspectRatio.widthRatio.toFloat() / state.aspectRatio.heightRatio.toFloat()
                }
                Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .aspectRatio(targetRatio)
                    .clip(RoundedCornerShape(24.dp))
            }
        }

        Box(
            modifier = previewModifier
                .onSizeChanged { previewContainerSize = it }
                .pointerInput(
                    state.selectedLens?.key,
                    state.minEffectiveZoom,
                    state.maxEffectiveZoom,
                    useCameraXExtension
                ) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            if (event.changes.count { it.pressed } >= 2) {
                                val zoomDelta = event.calculateZoom()
                                if (abs(zoomDelta - 1f) > 0.002f) {
                                    applyContinuousZoom(cameraVm.uiState.value.currentZoomRatio * zoomDelta)
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
                .pointerInput(state.selectedLens?.key, state.isRecording, supportsPortrait) {
                    var dragTotalX = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { dragTotalX = 0f },
                        onDragEnd = {
                            if (!state.isRecording && abs(dragTotalX) > 72f) {
                                val order = buildList {
                                    add(CameraCaptureMode.PHOTO)
                                    add(CameraCaptureMode.VIDEO)
                                    if (supportsPortrait) add(CameraCaptureMode.PORTRAIT)
                                }
                                val cur = order.indexOf(state.captureMode).coerceAtLeast(0)
                                val nextIdx = if (dragTotalX < 0f) {
                                    (cur + 1).coerceAtMost(order.lastIndex)
                                } else {
                                    (cur - 1).coerceAtLeast(0)
                                }
                                if (nextIdx != cur) {
                                    cameraVm.setCaptureMode(order[nextIdx])
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                            dragTotalX = 0f
                        },
                        onDragCancel = { dragTotalX = 0f }
                    ) { _, dragX ->
                        dragTotalX += dragX
                    }
                }
                .pointerInput(state.selectedLens?.key) {
                    detectTapGestures(
                        onTap = { pos ->
                            if (previewContainerSize.width > 0 && previewContainerSize.height > 0) {
                                val nx = pos.x / previewContainerSize.width.toFloat()
                                val ny = pos.y / previewContainerSize.height.toFloat()
                                cameraVm.onTapFocus(pos, lock = false)
                                controller.triggerTapFocus(nx, ny, lockAeAf = false)
                            }
                        },
                        onLongPress = { pos ->
                            if (previewContainerSize.width > 0 && previewContainerSize.height > 0) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                val nx = pos.x / previewContainerSize.width.toFloat()
                                val ny = pos.y / previewContainerSize.height.toFloat()
                                cameraVm.onTapFocus(pos, lock = true)
                                controller.triggerTapFocus(nx, ny, lockAeAf = true)
                            }
                        }
                    )
                }
        ) {
            AndroidView(
                factory = { ctx ->
                    CameraGlSurfaceView(ctx).also { view ->
                        glViewHolder[0] = view
                        renderer.attachView(view)
                        view.setRenderer(renderer)
                        view.renderMode = android.opengl.GLSurfaceView.RENDERMODE_WHEN_DIRTY
                    }
                },
                onRelease = { view ->
                    view.onPause()
                    if (glViewHolder[0] === view) glViewHolder[0] = null
                },
                modifier = Modifier.fillMaxSize()
            )

            // ~300 ms optical lens switch crossfade overlay (smooth EV/AWB handoff)
            val crossfadeAlpha by animateFloatAsState(
                targetValue = state.lensCrossfadeAlpha,
                animationSpec = tween(300, easing = FastOutSlowInEasing),
                label = "lens_crossfade"
            )
            state.lensCrossfadeBitmap?.takeIf { !it.isRecycled && crossfadeAlpha > 0.01f }?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = crossfadeAlpha }
                )
            }

            if (state.showGrid) CameraGridOverlay()
            if (state.showLevel) CameraHorizonLevelOverlay(rollDegrees, Modifier.align(Alignment.Center))

            if (state.focusIndicatorVisible && state.focusPoint != null) {
                FocusReticleOverlay(
                    point = state.focusPoint ?: Offset.Zero,
                    isLocked = state.aeAfLocked,
                    exposureSteps = state.exposureSteps,
                    exposureRange = state.selectedLens?.aeCompensationRange,
                    isIndonesian = isIndonesian,
                    onExposureChange = cameraVm::setExposureSteps,
                    onToggleLock = {
                        cameraVm.unlockAeAf()
                        controller.unlockAeAf()
                    }
                )
            }

            AnimatedVisibility(
                visible = state.showShutterFlash,
                enter = fadeIn(tween(40)),
                exit = fadeOut(tween(110)),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(modifier = Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.65f)))
            }

            if (state.countdownRemaining > 0) {
                Text(
                    text = "${state.countdownRemaining}",
                    color = Color.White,
                    fontSize = 88.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }

        // Photo fly-to-gallery-thumbnail animation overlay
        state.flyCaptureBitmap?.takeIf { !it.isRecycled }?.let { flyBmp ->
            val progress = remember(flyBmp) { Animatable(0f) }
            LaunchedEffect(flyBmp) {
                progress.animateTo(1f, tween(340, easing = FastOutSlowInEasing))
            }
            val startX = (rootSize.width / 2f) - 90f
            val startY = (rootSize.height / 2f) - 90f
            val endX = 48f
            val endY = (rootSize.height - 230f).coerceAtLeast(100f)
            val curX = lerp(startX, endX, progress.value)
            val curY = lerp(startY, endY, progress.value)
            val s = lerp(1f, 0.24f, progress.value)
            Image(
                bitmap = flyBmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .offset { IntOffset(curX.roundToInt(), curY.roundToInt()) }
                    .size(180.dp)
                    .graphicsLayer {
                        scaleX = s
                        scaleY = s
                        alpha = 1f - (progress.value * 0.18f)
                    }
                    .clip(RoundedCornerShape(lerp(24f, 90f, progress.value).dp))
                    .border(2.dp, Color.White, RoundedCornerShape(lerp(24f, 90f, progress.value).dp))
            )
        }

        // Customizable Top Bar (under status bar, 16.dp from edges)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CameraTopBar(
                state = state,
                isIndonesian = isIndonesian,
                reduceBlur = reduceBlur,
                onBack = {
                    if (state.isRecording) stopVideoRecording()
                    onBack()
                },
                onControlClick = handleQuickControlAction,
                onOpenSettingsTray = { cameraVm.setShowControlsTray(true) }
            )

            AnimatedVisibility(visible = state.lensSmudgeWarning && !state.isRecording) {
                CleanLensBanner(
                    isIndonesian = isIndonesian,
                    onDismiss = {
                        smudgeAnalyzer.markDismissed()
                        cameraVm.setLensSmudgeWarning(false)
                    },
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            AnimatedVisibility(visible = state.micPermissionDeniedNotice && state.captureMode == CameraCaptureMode.VIDEO) {
                Surface(
                    onClick = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                    shape = CircleShape,
                    color = Color(0xCC241C10),
                    border = BorderStroke(1.dp, Color(0x66FFB74D)),
                    modifier = Modifier.padding(top = 8.dp, start = 16.dp, end = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.MicOff, contentDescription = null, tint = Color(0xFFFFB74D), modifier = Modifier.size(15.dp))
                        Text(
                            text = if (isIndonesian) "Video tanpa audio · Ketuk izinkan mikrofon" else "Muted video · Tap to allow mic",
                            color = Color.White,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            AnimatedVisibility(visible = state.cameraInUseBusy && state.cameraError != null) {
                Surface(
                    onClick = { openActivePipeline() },
                    shape = CircleShape,
                    color = Color(0xCC2A1418),
                    border = BorderStroke(1.dp, Color(0xFFFF453A)),
                    modifier = Modifier.padding(top = 8.dp, start = 16.dp, end = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Text(
                            text = if (isIndonesian) "Kamera dipakai app lain · Ketuk coba lagi" else "Camera busy · Tap to retry",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            AnimatedVisibility(visible = state.statusMessage != null || (state.cameraError != null && !state.cameraInUseBusy)) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xDC12141B),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                    modifier = Modifier.padding(top = 8.dp, start = 16.dp, end = 16.dp)
                ) {
                    Text(
                        text = state.statusMessage ?: state.cameraError.orEmpty(),
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }

        // Bottom Controls HUD: Smart Zoom Bar -> [Gallery Thumb · Shutter · Flip Camera] -> Mode Switcher BELOW Shutter
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            // Expandable LUT film-strip cleanly above zoom & shutter controls
            AnimatedVisibility(
                visible = state.showLutPanel && !state.isRecording,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 198.dp)
            ) {
                CameraLutFilmStripPanel(
                    allLuts = allLuts,
                    selectedLutId = state.selectedLutId,
                    lutIntensity = state.lutIntensity,
                    skinToneProtection = state.skinToneProtection,
                    saveMode = state.saveMode,
                    filterTab = state.lutPanelFilter,
                    isIndonesian = isIndonesian,
                    reduceBlur = reduceBlur,
                    lutProvider = lutProvider,
                    onSelectFilterTab = cameraVm::setLutPanelFilter,
                    onSelectLut = cameraVm::selectLut,
                    onIntensityChange = cameraVm::setLutIntensity,
                    onToggleSkinToneProtection = cameraVm::toggleSkinToneProtection,
                    onToggleSaveOriginal = cameraVm::toggleSaveOriginalWithLut,
                    onToggleFavorite = onToggleFavorite,
                    onClose = { cameraVm.setShowLutPanel(false) }
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
            ) {
                if (!state.isRecording) {
                    SmartZoomControlBar(
                        presets = state.zoomPresets,
                        currentZoomRatio = state.currentZoomRatio,
                        minZoom = state.minEffectiveZoom,
                        maxZoom = state.maxEffectiveZoom,
                        showSlider = state.showZoomSlider,
                        enabled = !state.isCapturing,
                        reduceBlur = reduceBlur,
                        isIndonesian = isIndonesian,
                        onSelectPreset = selectZoomPresetSmoothly,
                        onContinuousZoomChange = applyContinuousZoom,
                        onToggleSlider = cameraVm::toggleZoomSlider
                    )
                    Spacer(Modifier.height(12.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LastCaptureThumbnailButton(
                        thumbnail = state.lastCaptureThumbnail,
                        isVideo = state.lastCaptureIsVideo,
                        isIndonesian = isIndonesian,
                        reduceBlur = reduceBlur,
                        onClick = { if (!state.isRecording) cameraVm.setShowGalleryOverlay(true) }
                    )

                    CameraShutterButton(
                        mode = state.captureMode,
                        isRecording = state.isRecording,
                        isCapturing = state.isCapturing,
                        isIndonesian = isIndonesian,
                        onClick = performShutterAction
                    )

                    CameraGlassCircleButton(
                        onClick = flipCameraSmoothly,
                        contentDescription = if (isIndonesian) "Ganti kamera depan/belakang" else "Switch camera",
                        sizeDp = 52,
                        reduceBlur = reduceBlur,
                        modifier = Modifier.testTag("camera_flip_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Cameraswitch,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                // Mode Switcher ("Foto" · "Video" [· "Potret"]) directly BELOW the Shutter button
                CaptureModeSwitcher(
                    mode = state.captureMode,
                    supportsPortrait = supportsPortrait,
                    isIndonesian = isIndonesian,
                    enabled = !state.isRecording,
                    reduceBlur = reduceBlur,
                    onSelectMode = { mode ->
                        cameraVm.setCaptureMode(mode)
                        if (mode == CameraCaptureMode.VIDEO) {
                            val micOk = ContextCompat.checkSelfPermission(
                                context, Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (!micOk) {
                                pendingRecordAfterMicPrompt = false
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    }
                )
            }
        }

        // iOS 27 Liquid Glass Settings & All Controls Sheet
        AnimatedVisibility(
            visible = state.showControlsTray,
            enter = fadeIn(tween(180)) + slideInVertically(tween(240)) { it / 2 },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(200)) { it / 2 }
        ) {
            CameraControlsTraySheet(
                state = state,
                isIndonesian = isIndonesian,
                reduceBlur = reduceBlur,
                onControlClick = handleQuickControlAction,
                onExposureStepsChange = cameraVm::setExposureSteps,
                onExtensionModeChange = cameraVm::setExtensionMode,
                onSaveModeChange = cameraVm::setSaveMode,
                onToggleVolumeShutter = cameraVm::toggleVolumeShutter,
                onToggleLivePhotoAudio = cameraVm::toggleLivePhotoAudio,
                onLivePhotoDurationChange = cameraVm::setLivePhotoDurationSec,
                onLivePhotoQualityChange = cameraVm::setLivePhotoQuality,
                onToggleLivePhotoSaveAsLive = cameraVm::toggleLivePhotoSaveAsLive,
                onToggleLivePhotoBatterySaver = cameraVm::toggleLivePhotoBatterySaver,
                onDismiss = { cameraVm.setShowControlsTray(false) }
            )
        }

        // Full-Screen In-App iOS 27 Gallery (expands from bottom-left thumbnail)
        AnimatedVisibility(
            visible = state.showGalleryOverlay,
            enter = scaleIn(
                initialScale = 0.14f,
                transformOrigin = TransformOrigin(0.12f, 0.90f),
                animationSpec = tween(250, easing = FastOutSlowInEasing)
            ) + fadeIn(tween(200)),
            exit = scaleOut(
                targetScale = 0.14f,
                transformOrigin = TransformOrigin(0.12f, 0.90f),
                animationSpec = tween(220, easing = FastOutSlowInEasing)
            ) + fadeOut(tween(180))
        ) {
            CameraGalleryScreen(
                initialItems = galleryItems,
                initialSelectedUri = null,
                isIndonesian = isIndonesian,
                reduceBlur = reduceBlur,
                onRefreshItems = cameraVm::refreshGalleryItems,
                onOpenInEditor = { uri, isVideo ->
                    cameraVm.setShowGalleryOverlay(false)
                    onOpenInEditor(uri, isVideo)
                },
                onClose = { cameraVm.setShowGalleryOverlay(false) }
            )
        }
    }
}
