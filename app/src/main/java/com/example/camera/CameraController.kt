package com.example.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.hardware.display.DisplayManager
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Range
import android.util.Size
import android.view.Display
import android.view.Surface
import kotlin.math.abs

/**
 * Direct Camera2 controller enforcing strict optical-only physical lenses:
 * - Zero digital zoom / zero free pinch zoom: CONTROL_ZOOM_RATIO locked to 1.0f and
 *   SCALER_CROP_REGION locked to full active sensor array.
 * - Anti auto-switching: pins physicalCameraId (API 28+) or opens standalone physical IDs.
 * - Clarity: max resolution JPEG 100 capture, OIS + video stab, continuous AF, face detection,
 *   and moderate noise reduction/sharpening so skin textures stay natural.
 */
class CameraController(
    context: Context,
    private val onError: (message: String, cameraInUse: Boolean) -> Unit,
    private val onPreviewAspectChanged: (Float) -> Unit
) {
    private val appContext = context.applicationContext
    private val cameraManager = appContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    private val displayManager = appContext.getSystemService(DisplayManager::class.java)

    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewSurface: Surface? = null
    private var surfaceTexture: SurfaceTexture? = null
    private var imageReader: ImageReader? = null
    private var previewBuilder: CaptureRequest.Builder? = null

    private var activeLens: PhysicalLensInfo? = null
    private var activeFlashMode: CameraFlashMode = CameraFlashMode.OFF
    private var activeExposureSteps: Int = 0
    private var activeResolutionTier: CameraResolutionTier = CameraResolutionTier.MAX
    private var activeFps: Int = 30
    private var aeAfLocked: Boolean = false
    private var targetFpsRange: Range<Int>? = null
    private var previewSize: Size = Size(1280, 960)
    private var isRecordingMode: Boolean = false
    private var stabilizationEnabled: Boolean = true
    private var nightLowLightHint: Boolean = false
    private var hdrSceneHint: Boolean = false
    private var supportedSceneModes: IntArray = intArrayOf()
    private var activeZoomRatio: Float = 1.0f

    @Volatile private var openGeneration: Long = 0L
    @Volatile private var pendingPhotoCallback: ((ByteArray) -> Unit)? = null

    fun startThread() {
        if (backgroundThread != null) return
        val thread = HandlerThread("LutStudioCamera2").apply { start() }
        backgroundThread = thread
        backgroundHandler = Handler(thread.looper)
    }

    fun stopThread() {
        closeCamera()
        backgroundThread?.quitSafely()
        runCatching { backgroundThread?.join(500) }
        backgroundThread = null
        backgroundHandler = null
    }

    fun attachSurfaceTexture(st: SurfaceTexture) {
        surfaceTexture = st
    }

    @SuppressLint("MissingPermission")
    fun openCamera(
        lens: PhysicalLensInfo,
        aspectRatio: CameraAspectRatio,
        resolutionTier: CameraResolutionTier = activeResolutionTier,
        fps: Int = activeFps,
        preserveExposureSteps: Int = activeExposureSteps,
        initialZoomRatio: Float = 1.0f
    ) {
        startThread()
        val manager = cameraManager ?: run {
            onError("Camera service unavailable", false)
            return
        }
        val st = surfaceTexture ?: return
        val handler = backgroundHandler ?: return

        val gen = ++openGeneration
        closeCameraInternal(bumpGeneration = false)
        activeLens = lens
        activeResolutionTier = resolutionTier
        activeFps = fps
        activeZoomRatio = initialZoomRatio.coerceIn(lens.minZoomRatio, lens.maxZoomRatio)
        aeAfLocked = false
        // Preserve exposure offset seamlessly across lens switches, clamped to target lens range
        activeExposureSteps = preserveExposureSteps.coerceIn(
            lens.aeCompensationRange.lower,
            lens.aeCompensationRange.upper
        )

        val chars = runCatching {
            val lookupId = lens.physicalCameraId ?: lens.cameraId
            manager.getCameraCharacteristics(lookupId)
        }.getOrNull() ?: runCatching {
            manager.getCameraCharacteristics(lens.cameraId)
        }.getOrNull() ?: return

        supportedSceneModes = chars.get(CameraCharacteristics.CONTROL_AVAILABLE_SCENE_MODES) ?: intArrayOf()
        targetFpsRange = chooseFpsRange(chars, fps, lowLight = nightLowLightHint)
        val streamMap = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val chosenPreview = chooseOptimalPreviewSize(
            streamMap?.getOutputSizes(SurfaceTexture::class.java)?.filterNotNull().orEmpty(),
            aspectRatio
        )
        previewSize = chosenPreview
        st.setDefaultBufferSize(chosenPreview.width, chosenPreview.height)

        val chosenJpeg = chooseOptimalJpegSize(
            streamMap?.getOutputSizes(ImageFormat.JPEG)?.filterNotNull().orEmpty(),
            resolutionTier
        )
        imageReader?.close()
        imageReader = ImageReader.newInstance(chosenJpeg.width, chosenJpeg.height, ImageFormat.JPEG, 2).apply {
            setOnImageAvailableListener({ reader ->
                val img = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                val bytes = try {
                    val buf = img.planes[0].buffer
                    ByteArray(buf.remaining()).also { buf.get(it) }
                } catch (_: Throwable) {
                    null
                } finally {
                    img.close()
                }
                val cb = pendingPhotoCallback
                pendingPhotoCallback = null
                if (bytes != null && cb != null) {
                    cb(bytes)
                }
            }, handler)
        }

        val displayRotDeg = displayRotationDegrees()
        val isSwapped = ((lens.sensorOrientation - displayRotDeg + 360) % 180) != 0
        val effectiveAspect = if (isSwapped) {
            chosenPreview.height.toFloat() / chosenPreview.width.toFloat()
        } else {
            chosenPreview.width.toFloat() / chosenPreview.height.toFloat()
        }
        onPreviewAspectChanged(effectiveAspect)

        try {
            manager.openCamera(
                lens.cameraId,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        if (gen != openGeneration) {
                            runCatching { camera.close() }
                            return
                        }
                        cameraDevice = camera
                        createCaptureSession(camera, lens, gen)
                    }

                    override fun onDisconnected(camera: CameraDevice) {
                        camera.close()
                        if (cameraDevice === camera) cameraDevice = null
                    }

                    override fun onError(camera: CameraDevice, error: Int) {
                        camera.close()
                        if (cameraDevice === camera) cameraDevice = null
                        if (gen == openGeneration) {
                            val inUse = error == ERROR_CAMERA_IN_USE || error == ERROR_MAX_CAMERAS_IN_USE
                            onError("Camera error ($error)", inUse)
                        }
                    }
                },
                handler
            )
        } catch (cae: CameraAccessException) {
            val inUse = cae.reason == CameraAccessException.CAMERA_IN_USE ||
                cae.reason == CameraAccessException.MAX_CAMERAS_IN_USE
            onError(cae.localizedMessage ?: "Camera unavailable", inUse)
        } catch (err: Throwable) {
            onError(err.localizedMessage ?: "Failed to open camera", false)
        }
    }

    private fun createCaptureSession(camera: CameraDevice, lens: PhysicalLensInfo, gen: Long) {
        val st = surfaceTexture ?: return
        val reader = imageReader ?: return
        val handler = backgroundHandler ?: return

        previewSurface?.release()
        val pSurface = Surface(st)
        previewSurface = pSurface
        val targets = listOf(pSurface, reader.surface)

        val callback = object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) {
                if (cameraDevice !== camera || gen != openGeneration) {
                    runCatching { session.close() }
                    return
                }
                captureSession = session
                val template = if (isRecordingMode) {
                    CameraDevice.TEMPLATE_RECORD
                } else {
                    CameraDevice.TEMPLATE_PREVIEW
                }
                runCatching {
                    val builder = camera.createCaptureRequest(template).apply {
                        addTarget(pSurface)
                        applyStrictOpticalSettings(this, lens, isStillCapture = false)
                    }
                    previewBuilder = builder
                    session.setRepeatingRequest(builder.build(), null, handler)
                }.onFailure { err ->
                    onError(err.localizedMessage ?: "Preview failed", false)
                }
            }

            override fun onConfigureFailed(session: CameraCaptureSession) {
                onError("Camera session configuration failed", false)
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && lens.physicalCameraId != null) {
            runCatching {
                val outConfigs = targets.map { target ->
                    OutputConfiguration(target).apply {
                        setPhysicalCameraId(lens.physicalCameraId)
                    }
                }
                val sessionConfig = SessionConfiguration(
                    SessionConfiguration.SESSION_REGULAR,
                    outConfigs,
                    { runnable -> handler.post(runnable) },
                    callback
                )
                camera.createCaptureSession(sessionConfig)
            }.onFailure {
                @Suppress("DEPRECATION")
                runCatching { camera.createCaptureSession(targets, callback, handler) }
            }
        } else {
            @Suppress("DEPRECATION")
            runCatching { camera.createCaptureSession(targets, callback, handler) }
        }
    }

    private fun applyStrictOpticalSettings(
        builder: CaptureRequest.Builder,
        lens: PhysicalLensInfo,
        isStillCapture: Boolean
    ) {
        val clampedZoom = activeZoomRatio.coerceIn(lens.minZoomRatio, lens.maxZoomRatio)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, clampedZoom) }
            runCatching { builder.set(CaptureRequest.SCALER_CROP_REGION, lens.activeArraySize) }
        } else {
            runCatching { builder.set(CaptureRequest.SCALER_CROP_REGION, computeZoomCropRect(lens.activeArraySize, clampedZoom)) }
        }

        if (!isStillCapture) {
            targetFpsRange?.let { fps ->
                runCatching { builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fps) }
            }
        }

        // Optional hardware scene hints for fallback Night / HDR when CameraX vendor extension isn't active
        val canUseNightScene = nightLowLightHint &&
            supportedSceneModes.contains(CameraMetadata.CONTROL_SCENE_MODE_NIGHT)
        val canUseHdrScene = hdrSceneHint &&
            supportedSceneModes.contains(CameraMetadata.CONTROL_SCENE_MODE_HDR)
        if (canUseNightScene) {
            builder.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_USE_SCENE_MODE)
            builder.set(CaptureRequest.CONTROL_SCENE_MODE, CameraMetadata.CONTROL_SCENE_MODE_NIGHT)
        } else if (canUseHdrScene) {
            builder.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_USE_SCENE_MODE)
            builder.set(CaptureRequest.CONTROL_SCENE_MODE, CameraMetadata.CONTROL_SCENE_MODE_HDR)
        } else {
            builder.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
        }

        builder.set(
            CaptureRequest.CONTROL_CAPTURE_INTENT,
            when {
                isStillCapture -> CameraMetadata.CONTROL_CAPTURE_INTENT_STILL_CAPTURE
                isRecordingMode -> CameraMetadata.CONTROL_CAPTURE_INTENT_VIDEO_RECORD
                else -> CameraMetadata.CONTROL_CAPTURE_INTENT_PREVIEW
            }
        )

        // Continuous autofocus
        if (lens.supportsAf) {
            builder.set(
                CaptureRequest.CONTROL_AF_MODE,
                if (isRecordingMode) CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                else CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE
            )
        }

        // Face detection for reliable human AF/AE metering without skin alteration
        if (lens.supportsFaceDetect) {
            runCatching {
                builder.set(
                    CaptureRequest.STATISTICS_FACE_DETECT_MODE,
                    CameraMetadata.STATISTICS_FACE_DETECT_MODE_SIMPLE
                )
            }
        }

        // Optical stabilization + Video stabilization governed by Stabilizer toggle
        if (stabilizationEnabled) {
            if (lens.supportsOis) {
                runCatching {
                    builder.set(
                        CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                        CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON
                    )
                }
            }
            if (isRecordingMode && lens.supportsVideoStabilization) {
                runCatching {
                    builder.set(
                        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                        CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON
                    )
                }
            }
        } else {
            if (lens.supportsOis) {
                runCatching {
                    builder.set(
                        CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                        CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_OFF
                    )
                }
            }
            if (lens.supportsVideoStabilization) {
                runCatching {
                    builder.set(
                        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                        CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF
                    )
                }
            }
        }

        // Full ISP micro-detail & aberration correction on still captures while keeping preview fast
        runCatching {
            if (isStillCapture) {
                builder.set(CaptureRequest.EDGE_MODE, CameraMetadata.EDGE_MODE_HIGH_QUALITY)
                builder.set(CaptureRequest.NOISE_REDUCTION_MODE, CameraMetadata.NOISE_REDUCTION_MODE_HIGH_QUALITY)
                builder.set(
                    CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE,
                    CameraMetadata.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY
                )
                builder.set(CaptureRequest.SHADING_MODE, CameraMetadata.SHADING_MODE_HIGH_QUALITY)
            } else {
                builder.set(CaptureRequest.EDGE_MODE, CameraMetadata.EDGE_MODE_FAST)
                builder.set(CaptureRequest.NOISE_REDUCTION_MODE, CameraMetadata.NOISE_REDUCTION_MODE_FAST)
            }
        }

        runCatching { builder.set(CaptureRequest.CONTROL_AWB_MODE, CameraMetadata.CONTROL_AWB_MODE_AUTO) }

        applyFlashToRequest(builder, lens, activeFlashMode)
        if (lens.aeCompensationRange.contains(activeExposureSteps)) {
            builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, activeExposureSteps)
        }
        if (lens.supportsAeLock) {
            builder.set(CaptureRequest.CONTROL_AE_LOCK, aeAfLocked)
        }
        if (lens.supportsAwLock) {
            builder.set(CaptureRequest.CONTROL_AWB_LOCK, aeAfLocked)
        }
    }

    private fun applyFlashToRequest(
        builder: CaptureRequest.Builder,
        lens: PhysicalLensInfo,
        mode: CameraFlashMode
    ) {
        if (!lens.hasFlash) {
            builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF)
            builder.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
            return
        }
        when (mode) {
            CameraFlashMode.OFF -> {
                builder.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
                builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF)
            }
            CameraFlashMode.AUTO -> {
                builder.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON_AUTO_FLASH)
                builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF)
            }
            CameraFlashMode.ON -> {
                builder.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON_ALWAYS_FLASH)
                builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_SINGLE)
            }
            CameraFlashMode.TORCH -> {
                builder.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
                builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH)
            }
        }
    }

    fun setFlashMode(mode: CameraFlashMode) {
        activeFlashMode = mode
        updateRepeatingRequest()
    }

    fun setRecordingMode(enabled: Boolean) {
        isRecordingMode = enabled
        updateRepeatingRequest()
    }

    fun setStabilizationEnabled(enabled: Boolean) {
        stabilizationEnabled = enabled
        updateRepeatingRequest()
    }

    fun setSceneHints(nightLowLight: Boolean, hdr: Boolean) {
        nightLowLightHint = nightLowLight
        hdrSceneHint = hdr
        updateRepeatingRequest()
    }

    fun setExposureCompensationSteps(steps: Int) {
        val lens = activeLens ?: return
        activeExposureSteps = steps.coerceIn(lens.aeCompensationRange.lower, lens.aeCompensationRange.upper)
        updateRepeatingRequest()
    }

    /**
     * Smooth real-time hardware zoom on the currently open CaptureSession (no session restart!).
     */
    fun setZoomRatio(zoomRatio: Float) {
        val lens = activeLens
        activeZoomRatio = if (lens != null) {
            zoomRatio.coerceIn(lens.minZoomRatio, lens.maxZoomRatio)
        } else {
            zoomRatio.coerceAtLeast(0.5f)
        }
        updateRepeatingRequest()
    }

    private fun computeZoomCropRect(active: Rect, zoom: Float): Rect {
        val safeZoom = zoom.coerceAtLeast(1.0f)
        if (safeZoom <= 1.001f) return active
        val cropW = (active.width() / safeZoom).toInt().coerceIn(32, active.width())
        val cropH = (active.height() / safeZoom).toInt().coerceIn(32, active.height())
        val dx = (active.width() - cropW) / 2
        val dy = (active.height() - cropH) / 2
        return Rect(active.left + dx, active.top + dy, active.left + dx + cropW, active.top + dy + cropH)
    }

    fun triggerTapFocus(normX: Float, normY: Float, lockAeAf: Boolean) {
        val session = captureSession ?: return
        val builder = previewBuilder ?: return
        val lens = activeLens ?: return
        val handler = backgroundHandler ?: return

        aeAfLocked = lockAeAf
        val regionBounds = computeZoomCropRect(lens.activeArraySize, activeZoomRatio.coerceAtLeast(1.0f))
        val boxHalf = (minOf(regionBounds.width(), regionBounds.height()) * 0.08f).toInt().coerceAtLeast(24)
        val cx = (regionBounds.left + normX.coerceIn(0f, 1f) * regionBounds.width()).toInt()
        val cy = (regionBounds.top + normY.coerceIn(0f, 1f) * regionBounds.height()).toInt()
        val rect = Rect(
            (cx - boxHalf).coerceAtLeast(regionBounds.left),
            (cy - boxHalf).coerceAtLeast(regionBounds.top),
            (cx + boxHalf).coerceAtMost(regionBounds.right),
            (cy + boxHalf).coerceAtMost(regionBounds.bottom)
        )
        val metering = arrayOf(MeteringRectangle(rect, MeteringRectangle.METERING_WEIGHT_MAX))

        runCatching {
            builder.set(CaptureRequest.CONTROL_AF_REGIONS, metering)
            builder.set(CaptureRequest.CONTROL_AE_REGIONS, metering)
            if (lens.supportsAf) {
                builder.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_AUTO)
                builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_START)
            }
            if (lens.supportsAeLock) {
                builder.set(CaptureRequest.CONTROL_AE_LOCK, lockAeAf)
            }
            if (lens.supportsAwLock) {
                builder.set(CaptureRequest.CONTROL_AWB_LOCK, lockAeAf)
            }
            session.capture(builder.build(), null, handler)
            builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_IDLE)
            session.setRepeatingRequest(builder.build(), null, handler)
        }
    }

    fun unlockAeAf() {
        aeAfLocked = false
        val lens = activeLens ?: return
        val builder = previewBuilder ?: return
        val handler = backgroundHandler ?: return
        val session = captureSession ?: return
        runCatching {
            if (lens.supportsAf) {
                builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_CANCEL)
                session.capture(builder.build(), null, handler)
                builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_IDLE)
                builder.set(
                    CaptureRequest.CONTROL_AF_MODE,
                    if (isRecordingMode) CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                    else CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                )
            }
            if (lens.supportsAeLock) builder.set(CaptureRequest.CONTROL_AE_LOCK, false)
            if (lens.supportsAwLock) builder.set(CaptureRequest.CONTROL_AWB_LOCK, false)
            session.setRepeatingRequest(builder.build(), null, handler)
        }
    }

    fun capturePhoto(onBytesReady: (ByteArray) -> Unit) {
        val camera = cameraDevice ?: return
        val session = captureSession ?: return
        val reader = imageReader ?: return
        val lens = activeLens ?: return
        val handler = backgroundHandler ?: return

        pendingPhotoCallback = onBytesReady
        runCatching {
            val captureBuilder = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                addTarget(reader.surface)
                applyStrictOpticalSettings(this, lens, isStillCapture = true)
                set(CaptureRequest.JPEG_ORIENTATION, computeJpegOrientation(lens))
                set(CaptureRequest.JPEG_QUALITY, 100.toByte())
            }
            session.capture(
                captureBuilder.build(),
                object : CameraCaptureSession.CaptureCallback() {
                    override fun onCaptureCompleted(
                        session: CameraCaptureSession,
                        request: CaptureRequest,
                        result: TotalCaptureResult
                    ) {
                        updateRepeatingRequest()
                    }
                },
                handler
            )
        }.onFailure { err ->
            pendingPhotoCallback = null
            onError(err.localizedMessage ?: "Capture failed", false)
        }
    }

    fun closeCamera() {
        closeCameraInternal(bumpGeneration = true)
    }

    private fun closeCameraInternal(bumpGeneration: Boolean) {
        if (bumpGeneration) openGeneration++
        runCatching { captureSession?.close() }
        captureSession = null
        previewBuilder = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        runCatching { previewSurface?.release() }
        previewSurface = null
        runCatching { imageReader?.close() }
        imageReader = null
    }

    fun getCurrentVideoSize(): Size = previewSize

    private fun updateRepeatingRequest() {
        val session = captureSession ?: return
        val builder = previewBuilder ?: return
        val lens = activeLens ?: return
        val handler = backgroundHandler ?: return
        runCatching {
            applyStrictOpticalSettings(builder, lens, isStillCapture = false)
            session.setRepeatingRequest(builder.build(), null, handler)
        }
    }

    private fun displayRotationDegrees(): Int {
        val rot = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        return when (rot) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
    }

    private fun computeJpegOrientation(lens: PhysicalLensInfo): Int {
        val deviceDeg = displayRotationDegrees()
        return if (lens.facing == CameraMetadata.LENS_FACING_FRONT) {
            (lens.sensorOrientation + deviceDeg) % 360
        } else {
            (lens.sensorOrientation - deviceDeg + 360) % 360
        }
    }

    private fun chooseFpsRange(
        chars: CameraCharacteristics,
        desiredFps: Int,
        lowLight: Boolean = false
    ): Range<Int>? {
        val ranges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            ?: return null
        if (lowLight) {
            ranges.filter { it.lower <= 15 && it.upper in 24..30 }.maxByOrNull { it.upper }?.let { return it }
        }
        if (desiredFps >= 60) {
            ranges.firstOrNull { it.lower == 60 && it.upper == 60 }?.let { return it }
            ranges.filter { it.upper >= 60 }.minByOrNull { it.upper - it.lower }?.let { return it }
        }
        return ranges.firstOrNull { it.lower == 30 && it.upper == 30 }
            ?: ranges.filter { it.upper >= 30 }.minByOrNull { it.upper - it.lower }
            ?: ranges.maxByOrNull { it.upper }
    }

    private fun chooseOptimalPreviewSize(sizes: List<Size>, ratio: CameraAspectRatio): Size {
        if (sizes.isEmpty()) return Size(1280, 960)
        // Always select high-res 4:3 sensor stream (1440x1080 or 1280x960) so framing crop stays crisp
        val maxSide = if (activeFps >= 60) 1280 else 1920
        val bounded = sizes.filter { it.width <= maxSide && it.height <= 1440 && it.width >= 640 }
        val pool = bounded.ifEmpty { sizes }
        val sensor43 = 4f / 3f
        return pool.minByOrNull { s ->
            val a = s.width.toFloat() / s.height.toFloat()
            val aspectPenalty = abs(a - sensor43) * 12f
            val resDiff = abs(s.width - 1440) / 1000f
            aspectPenalty + resDiff
        } ?: Size(1280, 960)
    }

    private fun chooseOptimalJpegSize(sizes: List<Size>, tier: CameraResolutionTier): Size {
        if (sizes.isEmpty()) return Size(4000, 3000)
        return when (tier) {
            CameraResolutionTier.MAX -> sizes.maxByOrNull { it.width.toLong() * it.height.toLong() }
                ?: Size(4000, 3000)
            CameraResolutionTier.BALANCED -> {
                val targetPixels = 12_200_000L
                sizes.minByOrNull { abs(it.width.toLong() * it.height.toLong() - targetPixels) }
                    ?: Size(4000, 3000)
            }
        }
    }
}
