package com.example.camera

import android.content.Context
import android.graphics.SurfaceTexture
import android.view.Surface
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.Executors

/**
 * Optional CameraX Vendor Extensions controller for hardware HDR, Night, Auto, and Portrait (Bokeh)
 * when the current device advertises support via [ExtensionsManager].
 * Feeds frames directly into the existing OpenGL ES 3D LUT [SurfaceTexture].
 */
class CameraXExtensionSession(
    private val context: Context,
    private val onPreviewAspectChanged: (Float) -> Unit,
    private val onError: (String) -> Unit
) {
    private val executor = Executors.newSingleThreadExecutor()
    private var cameraProvider: ProcessCameraProvider? = null
    private var extensionsManager: ExtensionsManager? = null
    private var imageCapture: ImageCapture? = null
    private var boundCamera: Camera? = null
    private var previewSurface: Surface? = null
    @Volatile private var desiredZoomRatio: Float = 1.0f

    fun bind(
        lifecycleOwner: LifecycleOwner,
        surfaceTexture: SurfaceTexture,
        isFront: Boolean,
        mode: CameraExtensionMode,
        isPortraitMode: Boolean,
        flashMode: CameraFlashMode
    ) {
        val extMode = when {
            isPortraitMode -> ExtensionMode.BOKEH
            mode == CameraExtensionMode.HDR -> ExtensionMode.HDR
            mode == CameraExtensionMode.NIGHT -> ExtensionMode.NIGHT
            mode == CameraExtensionMode.AUTO -> ExtensionMode.AUTO
            else -> ExtensionMode.NONE
        }

        val mainExecutor = ContextCompat.getMainExecutor(context)
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            val provider = runCatching { providerFuture.get() }.getOrNull() ?: run {
                onError("CameraX unavailable")
                return@addListener
            }
            cameraProvider = provider

            val extFuture = ExtensionsManager.getInstanceAsync(context, provider)
            extFuture.addListener({
                val mgr = runCatching { extFuture.get() }.getOrNull()
                extensionsManager = mgr
                val baseSelector = if (isFront) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                val finalSelector = if (mgr != null && extMode != ExtensionMode.NONE && mgr.isExtensionAvailable(baseSelector, extMode)) {
                    mgr.getExtensionEnabledCameraSelector(baseSelector, extMode)
                } else {
                    baseSelector
                }

                val preview = Preview.Builder().build().apply {
                    setSurfaceProvider { req ->
                        val res = req.resolution
                        surfaceTexture.setDefaultBufferSize(res.width, res.height)
                        previewSurface?.release()
                        val surface = Surface(surfaceTexture)
                        previewSurface = surface
                        val aspect = res.height.toFloat() / res.width.toFloat().coerceAtLeast(1f)
                        onPreviewAspectChanged(aspect)
                        req.provideSurface(surface, executor) {
                            surface.release()
                            if (previewSurface === surface) previewSurface = null
                        }
                    }
                }

                val camFlash = when (flashMode) {
                    CameraFlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
                    CameraFlashMode.ON, CameraFlashMode.TORCH -> ImageCapture.FLASH_MODE_ON
                    else -> ImageCapture.FLASH_MODE_OFF
                }
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .setFlashMode(camFlash)
                    .setJpegQuality(100)
                    .build()
                imageCapture = capture

                runCatching {
                    provider.unbindAll()
                    boundCamera = provider.bindToLifecycle(lifecycleOwner, finalSelector, preview, capture)
                    boundCamera?.cameraControl?.setZoomRatio(desiredZoomRatio)
                }.onFailure { err ->
                    onError(err.localizedMessage ?: "CameraX bind failed")
                }
            }, mainExecutor)
        }, mainExecutor)
    }

    fun setZoomRatio(ratio: Float) {
        desiredZoomRatio = ratio
        runCatching { boundCamera?.cameraControl?.setZoomRatio(ratio) }
    }

    fun updateFlash(flashMode: CameraFlashMode) {
        imageCapture?.flashMode = when (flashMode) {
            CameraFlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
            CameraFlashMode.ON, CameraFlashMode.TORCH -> ImageCapture.FLASH_MODE_ON
            else -> ImageCapture.FLASH_MODE_OFF
        }
    }

    fun capturePhoto(onBytesReady: (ByteArray) -> Unit) {
        val cap = imageCapture ?: return
        cap.takePicture(
            executor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val bytes = runCatching {
                        val buffer = image.planes[0].buffer
                        ByteArray(buffer.remaining()).also { buffer.get(it) }
                    }.getOrNull()
                    image.close()
                    if (bytes != null) onBytesReady(bytes)
                }

                override fun onError(exception: ImageCaptureException) {
                    onError(exception.localizedMessage ?: "Extension capture failed")
                }
            }
        )
    }

    fun unbind() {
        runCatching { cameraProvider?.unbindAll() }
        boundCamera = null
        imageCapture = null
        runCatching { previewSurface?.release() }
        previewSurface = null
    }

    fun shutdown() {
        unbind()
        executor.shutdown()
    }
}
