package com.example.camera

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix as AndroidMatrix
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLDisplay
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.domain.lut.CubeLut
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig as KhronosEglConfig
import javax.microedition.khronos.egl.EGLDisplay as KhronosEglDisplay
import javax.microedition.khronos.opengles.GL10

/**
 * Real-time OpenGL ES 3.0 (with ES 2.0 2D-atlas fallback) camera preview renderer.
 * Renders the Camera2 / CameraX SurfaceTexture through the active 3D CubeLut with optional
 * skin-tone protection directly on the GPU and tees graded frames to [CameraGlVideoRecorder].
 */
class CameraGlRenderer(
    private val onSurfaceTextureReady: (SurfaceTexture) -> Unit,
    private val onRecordingStoppedFile: (File, Boolean) -> Unit
) : GLSurfaceView.Renderer {

    @Volatile private var pendingLut: CubeLut? = null
    @Volatile private var hasLut: Boolean = false
    @Volatile private var intensity: Float = 0.85f
    @Volatile private var skinToneProtect: Boolean = true
    @Volatile private var mirrorHorizontal: Boolean = false
    @Volatile private var logProfileEnabled: Boolean = false
    @Volatile private var nightBoost: Float = 0f
    @Volatile private var hdrBoost: Float = 0f
    @Volatile private var stabilizationActive: Boolean = false
    @Volatile private var stabShiftX: Float = 0f
    @Volatile private var stabShiftY: Float = 0f
    @Volatile private var stabRollRad: Float = 0f
    @Volatile private var sensorToViewAspect: Float = 3f / 4f

    @Volatile private var pendingRecorder: CameraGlVideoRecorder? = null
    @Volatile private var stopRecordingRequested = false
    @Volatile private var activeRecorder: CameraGlVideoRecorder? = null
    @Volatile private var activeOutputFile: File? = null
    @Volatile private var pendingLiveEngine: LivePhotoRingBufferEngine? = null
    @Volatile private var activeLiveEngine: LivePhotoRingBufferEngine? = null
    @Volatile private var detachLiveEngineRequested = false
    @Volatile private var pendingSnapshotCallback: ((Bitmap?) -> Unit)? = null
    @Volatile private var pendingSnapshotMaxDim: Int = 512

    private var glSurfaceViewRef: GLSurfaceView? = null
    private var surfaceTexture: SurfaceTexture? = null
    private val frameAvailable = AtomicBoolean(false)

    private var isEs3 = false
    private var programOes = 0
    private var cameraTexId = 0
    private var lutTexId = 0
    private var lutSize = 17
    private var viewWidth = 1
    private var viewHeight = 1
    private var sampleFboId = 0
    private var sampleTexId = 0
    private var sampleFboW = 0
    private var sampleFboH = 0
    private var sampleReadBuffer: ByteBuffer? = null

    private val stMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
    private val vertexMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
    private var recordEglConfig: EGLConfig? = null

    private val quadBuffer: FloatBuffer = ByteBuffer.allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
            position(0)
        }

    private val uvBuffer: FloatBuffer = ByteBuffer.allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f))
            position(0)
        }

    fun attachView(view: GLSurfaceView) {
        glSurfaceViewRef = view
    }

    fun updateLut(lut: CubeLut?) {
        if (lut == null) {
            hasLut = false
        } else {
            hasLut = true
            pendingLut = lut
        }
        glSurfaceViewRef?.requestRender()
    }

    fun updateIntensity(value: Float) {
        intensity = value.coerceIn(0f, 1f)
        glSurfaceViewRef?.requestRender()
    }

    fun updateSkinToneProtection(enabled: Boolean) {
        skinToneProtect = enabled
        glSurfaceViewRef?.requestRender()
    }

    fun updateMirrorHorizontal(mirror: Boolean) {
        mirrorHorizontal = mirror
        glSurfaceViewRef?.requestRender()
    }

    fun updateBufferAspect(widthOverHeight: Float) {
        sensorToViewAspect = widthOverHeight.coerceIn(0.25f, 4f)
        glSurfaceViewRef?.requestRender()
    }

    fun updateLogProfile(enabled: Boolean) {
        logProfileEnabled = enabled
        glSurfaceViewRef?.requestRender()
    }

    fun updateToneEnhancement(nightAmount: Float, hdrAmount: Float) {
        nightBoost = nightAmount.coerceIn(0f, 1f)
        hdrBoost = hdrAmount.coerceIn(0f, 1f)
        glSurfaceViewRef?.requestRender()
    }

    fun updateStabilization(active: Boolean, shiftX: Float = 0f, shiftY: Float = 0f, rollRad: Float = 0f) {
        stabilizationActive = active
        if (active) {
            stabShiftX = shiftX
            stabShiftY = shiftY
            stabRollRad = rollRad
        } else {
            stabShiftX = 0f
            stabShiftY = 0f
            stabRollRad = 0f
        }
        glSurfaceViewRef?.requestRender()
    }

    fun startRecording(
        file: File,
        width: Int,
        height: Int,
        includeAudio: Boolean,
        fps: Int = 30
    ): Boolean {
        if (activeRecorder != null || pendingRecorder != null) return false
        // Pause any live buffer engine first so MediaCodec instances aren't contended
        detachLiveEngine()
        val rec = CameraGlVideoRecorder(
            outputFile = file,
            videoWidth = width,
            videoHeight = height,
            includeAudio = includeAudio,
            fps = fps
        )
        if (!rec.prepare()) return false
        activeOutputFile = file
        pendingRecorder = rec
        return true
    }

    fun stopRecording() {
        stopRecordingRequested = true
        glSurfaceViewRef?.requestRender()
    }

    fun attachLiveBufferEngine(engine: LivePhotoRingBufferEngine?) {
        if (engine == null) {
            detachLiveEngine()
            return
        }
        detachLiveEngineRequested = false
        pendingLiveEngine = engine
        glSurfaceViewRef?.requestRender()
    }

    fun detachLiveEngine() {
        pendingLiveEngine = null
        detachLiveEngineRequested = true
        glSurfaceViewRef?.queueEvent {
            val prev = activeLiveEngine
            activeLiveEngine = null
            detachLiveEngineRequested = false
            prev?.detachEglOnGlThread()
            if (prev != null) {
                Thread({ prev.stopAndRelease() }, "LiveBufRelease").start()
            }
        }
    }

    /**
     * Captures a downscaled live preview frame for 300 ms optical switch crossfades
     * or lens smudge/haze variance analysis.
     */
    fun requestPreviewSnapshot(maxDim: Int = 512, onResult: (Bitmap?) -> Unit) {
        pendingSnapshotMaxDim = maxDim.coerceIn(64, 1080)
        pendingSnapshotCallback = onResult
        glSurfaceViewRef?.requestRender()
    }

    fun releaseSurfaceTexture() {
        runCatching { surfaceTexture?.setOnFrameAvailableListener(null) }
        runCatching { surfaceTexture?.release() }
        surfaceTexture = null
    }

    override fun onSurfaceCreated(gl: GL10?, config: KhronosEglConfig?) {
        val versionStr = GLES20.glGetString(GLES20.GL_VERSION) ?: ""
        isEs3 = versionStr.contains("OpenGL ES 3")
        GLES20.glClearColor(0f, 0f, 0f, 1f)

        programOes = linkProgram(
            if (isEs3) VERT_ES3 else VERT_ES2,
            if (isEs3) FRAG_ES3_OES else FRAG_ES2_OES
        )

        val tex = IntArray(2)
        GLES20.glGenTextures(2, tex, 0)
        cameraTexId = tex[0]
        lutTexId = tex[1]

        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTexId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        uploadLutTexture(CubeLut.identity(17))
        recordEglConfig = chooseRecordableEgl14Config(
            EGL14.eglGetCurrentDisplay(),
            EGL14.eglGetCurrentContext()
        )

        activeRecorder?.let {
            it.detachEglOnGlThread()
            activeRecorder = null
        }
        activeLiveEngine?.let { eng ->
            activeLiveEngine = null
            Thread({ eng.stopAndRelease() }, "LiveBufResetRelease").start()
        }
        sampleFboId = 0
        sampleTexId = 0
        sampleFboW = 0
        sampleFboH = 0
        releaseSurfaceTexture()
        val st = SurfaceTexture(cameraTexId).apply {
            setOnFrameAvailableListener {
                frameAvailable.set(true)
                glSurfaceViewRef?.requestRender()
            }
        }
        surfaceTexture = st
        onSurfaceTextureReady(st)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewWidth = width.coerceAtLeast(1)
        viewHeight = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewWidth, viewHeight)
    }

    override fun onDrawFrame(gl: GL10?) {
        val st = surfaceTexture
        if (st != null && frameAvailable.getAndSet(false)) {
            runCatching {
                st.updateTexImage()
                st.getTransformMatrix(stMatrix)
            }
        }

        pendingLut?.let { lut ->
            uploadLutTexture(lut)
            pendingLut = null
        }

        val currentDisplay = EGL14.eglGetCurrentDisplay()
        val currentDraw = EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW)
        val currentRead = EGL14.eglGetCurrentSurface(EGL14.EGL_READ)
        val currentCtx = EGL14.eglGetCurrentContext()

        if (detachLiveEngineRequested) {
            detachLiveEngineRequested = false
            val prevLive = activeLiveEngine
            activeLiveEngine = null
            prevLive?.detachEglOnGlThread()
            if (prevLive != null) {
                Thread({ prevLive.stopAndRelease() }, "LiveBufDetachRelease").start()
            }
        }

        pendingRecorder?.let { rec ->
            pendingRecorder = null
            val prevLive = activeLiveEngine
            if (prevLive != null) {
                activeLiveEngine = null
                prevLive.detachEglOnGlThread()
                Thread({ prevLive.stopAndRelease() }, "LiveBufRecRelease").start()
            }
            val cfg = recordEglConfig
            if (cfg != null && rec.attachOnGlThread(currentDisplay, cfg)) {
                activeRecorder = rec
            } else {
                val file = activeOutputFile
                activeOutputFile = null
                rec.stopAndFinalize()
                if (file != null) onRecordingStoppedFile(file, false)
            }
        }

        pendingLiveEngine?.let { eng ->
            pendingLiveEngine = null
            if (activeRecorder == null && !detachLiveEngineRequested) {
                val prevLive = activeLiveEngine
                if (prevLive !== eng) {
                    activeLiveEngine = null
                    prevLive?.detachEglOnGlThread()
                    if (prevLive != null) {
                        Thread({ prevLive.stopAndRelease() }, "LiveBufSwapRelease").start()
                    }
                    val cfg = recordEglConfig
                    if (cfg != null && eng.attachOnGlThread(currentDisplay, cfg)) {
                        activeLiveEngine = eng
                    } else {
                        Thread({ eng.stopAndRelease() }, "LiveBufAttachFailRelease").start()
                    }
                }
            } else {
                Thread({ eng.stopAndRelease() }, "LiveBufSkipRelease").start()
            }
        }

        if (stopRecordingRequested) {
            stopRecordingRequested = false
            val rec = activeRecorder
            val file = activeOutputFile
            activeRecorder = null
            activeOutputFile = null
            if (rec != null) {
                rec.detachEglOnGlThread()
                Thread({
                    val ok = rec.stopAndFinalize()
                    if (file != null) onRecordingStoppedFile(file, ok)
                }, "LutCamFinalizeVideo").start()
            }
        }

        GLES20.glViewport(0, 0, viewWidth, viewHeight)
        drawQuad(targetW = viewWidth, targetH = viewHeight)

        val snapCb = pendingSnapshotCallback
        if (snapCb != null) {
            pendingSnapshotCallback = null
            val bmp = readDownscaledFrame(viewWidth, viewHeight, maxDim = pendingSnapshotMaxDim)
            snapCb(bmp)
        }

        val recorder = activeRecorder
        if (recorder != null && recorder.isRecording && st != null) {
            recorder.renderFrameOnGlThread(
                timestampNs = st.timestamp,
                restoreDisplay = currentDisplay,
                restoreDrawSurface = currentDraw,
                restoreReadSurface = currentRead,
                restoreContext = currentCtx
            ) { rw, rh ->
                GLES20.glViewport(0, 0, rw, rh)
                drawQuad(targetW = rw, targetH = rh)
            }
        } else {
            val liveEng = activeLiveEngine
            if (liveEng != null && liveEng.isBuffering && st != null) {
                liveEng.renderFrameOnGlThread(
                    restoreDisplay = currentDisplay,
                    restoreDrawSurface = currentDraw,
                    restoreReadSurface = currentRead,
                    restoreContext = currentCtx
                ) { lw, lh ->
                    GLES20.glViewport(0, 0, lw, lh)
                    drawQuad(targetW = lw, targetH = lh)
                }
            }
        }
    }

    private fun ensureSampleFbo(tw: Int, th: Int): Boolean {
        if (sampleFboId != 0 && sampleTexId != 0 && sampleFboW == tw && sampleFboH == th) {
            return true
        }
        if (sampleFboId != 0) {
            GLES20.glDeleteFramebuffers(1, intArrayOf(sampleFboId), 0)
            sampleFboId = 0
        }
        if (sampleTexId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(sampleTexId), 0)
            sampleTexId = 0
        }
        val fboArr = IntArray(1)
        val texArr = IntArray(1)
        GLES20.glGenFramebuffers(1, fboArr, 0)
        GLES20.glGenTextures(1, texArr, 0)
        val fbo = fboArr[0]
        val tex = texArr[0]
        if (fbo == 0 || tex == 0) return false

        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, tw, th, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo)
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, tex, 0)
        val status = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        if (status != GLES20.GL_FRAMEBUFFER_COMPLETE) {
            GLES20.glDeleteFramebuffers(1, intArrayOf(fbo), 0)
            GLES20.glDeleteTextures(1, intArrayOf(tex), 0)
            return false
        }
        sampleFboId = fbo
        sampleTexId = tex
        sampleFboW = tw
        sampleFboH = th
        return true
    }

    private fun readDownscaledFrame(w: Int, h: Int, maxDim: Int): Bitmap? {
        if (w <= 0 || h <= 0) return null
        val scale = (maxDim.toFloat() / maxOf(w, h).toFloat()).coerceAtMost(1f)
        val tw = (w * scale).toInt().coerceAtLeast(16)
        val th = (h * scale).toInt().coerceAtLeast(16)
        return runCatching {
            if (!ensureSampleFbo(tw, th)) return null
            val needBytes = tw * th * 4
            val buf = sampleReadBuffer?.takeIf { it.capacity() >= needBytes }
                ?: ByteBuffer.allocateDirect(needBytes).order(ByteOrder.LITTLE_ENDIAN).also { sampleReadBuffer = it }
            buf.clear()

            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, sampleFboId)
            GLES20.glViewport(0, 0, tw, th)
            drawQuad(targetW = tw, targetH = th)
            GLES20.glReadPixels(0, 0, tw, th, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glViewport(0, 0, viewWidth, viewHeight)

            buf.rewind()
            val raw = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
            raw.copyPixelsFromBuffer(buf)
            val flipMatrix = AndroidMatrix().apply { postScale(1f, -1f) }
            val result = Bitmap.createBitmap(raw, 0, 0, tw, th, flipMatrix, false)
            if (result !== raw) raw.recycle()
            result
        }.getOrNull()
    }

    private fun drawQuad(targetW: Int, targetH: Int) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        if (programOes == 0) return

        Matrix.setIdentityM(vertexMatrix, 0)
        if (targetH > 0) {
            // Center-crop evenly inside the framed preview viewport without stretching or distortion.
            // Default 4:3 matches 3:4 sensor stream at ~1.0x uncropped.
            val viewAspect = targetW.toFloat() / targetH.toFloat()
            val srcAspect = sensorToViewAspect
            if (srcAspect > viewAspect) {
                Matrix.scaleM(vertexMatrix, 0, srcAspect / viewAspect, 1f, 1f)
            } else {
                Matrix.scaleM(vertexMatrix, 0, 1f, viewAspect / srcAspect, 1f)
            }
        }
        if (mirrorHorizontal) {
            Matrix.scaleM(vertexMatrix, 0, -1f, 1f, 1f)
        }
        if (stabilizationActive) {
            Matrix.translateM(vertexMatrix, 0, stabShiftX, stabShiftY, 0f)
            if (kotlin.math.abs(stabRollRad) > 0.0005f) {
                val rollDeg = Math.toDegrees(stabRollRad.toDouble()).toFloat()
                Matrix.rotateM(vertexMatrix, 0, rollDeg, 0f, 0f, 1f)
            }
            Matrix.scaleM(
                vertexMatrix,
                0,
                CameraStabilizerSensor.OVERSCAN_SCALE,
                CameraStabilizerSensor.OVERSCAN_SCALE,
                1f
            )
        }

        GLES20.glUseProgram(programOes)
        val posLoc = GLES20.glGetAttribLocation(programOes, "aPos")
        val uvLoc = GLES20.glGetAttribLocation(programOes, "aUv")
        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 0, quadBuffer)
        GLES20.glEnableVertexAttribArray(uvLoc)
        GLES20.glVertexAttribPointer(uvLoc, 2, GLES20.GL_FLOAT, false, 0, uvBuffer)

        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(programOes, "uTexMatrix"), 1, false, stMatrix, 0)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(programOes, "uVertMatrix"), 1, false, vertexMatrix, 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTexId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(programOes, "uSource"), 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        if (isEs3) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lutTexId)
        } else {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTexId)
        }
        GLES20.glUniform1i(GLES20.glGetUniformLocation(programOes, "uLut"), 1)
        GLES20.glUniform1f(
            GLES20.glGetUniformLocation(programOes, "uIntensity"),
            if (hasLut) intensity else 0f
        )
        GLES20.glUniform1f(
            GLES20.glGetUniformLocation(programOes, "uSkinProtect"),
            if (hasLut && skinToneProtect) 1.0f else 0.0f
        )
        GLES20.glUniform1f(
            GLES20.glGetUniformLocation(programOes, "uLogProfile"),
            if (logProfileEnabled) 1.0f else 0.0f
        )
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programOes, "uNightBoost"), nightBoost)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programOes, "uHdrBoost"), hdrBoost)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programOes, "uLutSize"), lutSize.toFloat())

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(posLoc)
        GLES20.glDisableVertexAttribArray(uvLoc)
    }

    private fun uploadLutTexture(lut: CubeLut) {
        lutSize = lut.size
        if (isEs3) {
            val buffer = lut.toRgbaByteBuffer()
            GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lutTexId)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_R, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexImage3D(
                GLES30.GL_TEXTURE_3D, 0, GLES30.GL_RGBA8,
                lutSize, lutSize, lutSize, 0,
                GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buffer
            )
        } else {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTexId)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            val atlas = ByteBuffer.allocateDirect(lutSize * lutSize * lutSize * 4).order(ByteOrder.nativeOrder())
            val src = lut.data
            for (g in 0 until lutSize) {
                for (b in 0 until lutSize) {
                    for (r in 0 until lutSize) {
                        val p = (b * lutSize * lutSize + g * lutSize + r) * 3
                        atlas.put((src[p].coerceIn(0f, 1f) * 255f).toInt().toByte())
                        atlas.put((src[p + 1].coerceIn(0f, 1f) * 255f).toInt().toByte())
                        atlas.put((src[p + 2].coerceIn(0f, 1f) * 255f).toInt().toByte())
                        atlas.put(255.toByte())
                    }
                }
            }
            atlas.position(0)
            GLES20.glTexImage2D(
                GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA,
                lutSize * lutSize, lutSize, 0,
                GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, atlas
            )
        }
    }

    private fun chooseRecordableEgl14Config(
        display: EGLDisplay,
        currentContext: android.opengl.EGLContext = EGL14.EGL_NO_CONTEXT
    ): EGLConfig? {
        val configs = arrayOfNulls<EGLConfig>(1)
        val num = IntArray(1)
        if (currentContext != EGL14.EGL_NO_CONTEXT) {
            val cfgId = IntArray(1)
            if (EGL14.eglQueryContext(display, currentContext, EGL14.EGL_CONFIG_ID, cfgId, 0) && cfgId[0] > 0) {
                val byId = intArrayOf(EGL14.EGL_CONFIG_ID, cfgId[0], EGL14.EGL_NONE)
                if (EGL14.eglChooseConfig(display, byId, 0, configs, 0, 1, num, 0) && num[0] > 0 && configs[0] != null) {
                    return configs[0]
                }
            }
        }
        val eglRecordable = 0x3142
        val attribsRecordable = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, if (isEs3) 0x0040 else EGL14.EGL_OPENGL_ES2_BIT,
            eglRecordable, 1,
            EGL14.EGL_NONE
        )
        if (EGL14.eglChooseConfig(display, attribsRecordable, 0, configs, 0, 1, num, 0) && num[0] > 0) {
            return configs[0]
        }
        val fallback = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_NONE
        )
        if (EGL14.eglChooseConfig(display, fallback, 0, configs, 0, 1, num, 0) && num[0] > 0) {
            return configs[0]
        }
        return null
    }

    private fun linkProgram(vertSrc: String, fragSrc: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertSrc)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragSrc)
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        return s
    }

    companion object {
        private const val VERT_ES3 = """#version 300 es
            in vec2 aPos;
            in vec2 aUv;
            uniform mat4 uVertMatrix;
            uniform mat4 uTexMatrix;
            out vec2 vUv;
            void main() {
                gl_Position = uVertMatrix * vec4(aPos, 0.0, 1.0);
                vUv = (uTexMatrix * vec4(aUv, 0.0, 1.0)).xy;
            }
        """

        private const val FRAG_ES3_OES = """#version 300 es
            #extension GL_OES_EGL_image_external_essl3 : require
            precision mediump float;
            precision mediump sampler3D;
            uniform samplerExternalOES uSource;
            uniform sampler3D uLut;
            uniform float uIntensity;
            uniform float uSkinProtect;
            uniform float uLogProfile;
            uniform float uNightBoost;
            uniform float uHdrBoost;
            uniform float uLutSize;
            in vec2 vUv;
            out vec4 fragColor;

            float computeSkinWeight(vec3 c) {
                float mx = max(c.r, max(c.g, c.b));
                float mn = min(c.r, min(c.g, c.b));
                float chroma = mx - mn;
                float luma = dot(c, vec3(0.299, 0.587, 0.114));
                float warmOrder = smoothstep(0.0, 0.08, c.r - c.g) * smoothstep(0.0, 0.06, c.g - c.b);
                float chromaGate = smoothstep(0.04, 0.12, chroma) * (1.0 - smoothstep(0.45, 0.68, chroma));
                float lumaGate = smoothstep(0.12, 0.25, luma) * (1.0 - smoothstep(0.85, 0.96, luma));
                return clamp(warmOrder * chromaGate * lumaGate, 0.0, 1.0);
            }

            vec3 applyLogCurve(vec3 srgb) {
                vec3 lin = pow(clamp(srgb, 0.0, 1.0), vec3(2.2));
                vec3 logEncoded = 0.24 * log2(10.0 * lin + 1.0) + 0.09;
                float luma = dot(logEncoded, vec3(0.299, 0.587, 0.114));
                return clamp(mix(vec3(luma), logEncoded, 0.78), 0.0, 1.0);
            }

            vec3 applyToneAssist(vec3 c, float nightAmt, float hdrAmt) {
                vec3 outCol = c;
                if (nightAmt > 0.01) {
                    vec3 lifted = pow(clamp(outCol, 0.0, 1.0), vec3(0.76)) * 1.06;
                    outCol = clamp(mix(outCol, lifted, nightAmt * 0.75), 0.0, 1.0);
                }
                if (hdrAmt > 0.01) {
                    float luma = dot(outCol, vec3(0.299, 0.587, 0.114));
                    float shadowLift = (1.0 - smoothstep(0.0, 0.45, luma)) * 0.14;
                    float highlightPull = smoothstep(0.68, 1.0, luma) * 0.10;
                    vec3 hdrCol = clamp(outCol + vec3(shadowLift - highlightPull), 0.0, 1.0);
                    outCol = mix(outCol, hdrCol, hdrAmt);
                }
                return outCol;
            }

            void main() {
                vec4 src = texture(uSource, vUv);
                vec3 baseCol = applyToneAssist(src.rgb, uNightBoost, uHdrBoost);
                if (uLogProfile > 0.5) {
                    baseCol = applyLogCurve(baseCol);
                }
                if (uIntensity <= 0.004) {
                    fragColor = vec4(baseCol, 1.0);
                    return;
                }
                vec3 scale = vec3((uLutSize - 1.0) / uLutSize);
                vec3 offset = vec3(0.5 / uLutSize);
                vec3 graded = texture(uLut, clamp(baseCol, 0.0, 1.0) * scale + offset).rgb;
                float skinW = uSkinProtect * computeSkinWeight(baseCol);
                float effIntensity = uIntensity * (1.0 - 0.55 * skinW);
                fragColor = vec4(mix(baseCol, graded, effIntensity), 1.0);
            }
        """

        private const val VERT_ES2 = """
            attribute vec2 aPos;
            attribute vec2 aUv;
            uniform mat4 uVertMatrix;
            uniform mat4 uTexMatrix;
            varying vec2 vUv;
            void main() {
                gl_Position = uVertMatrix * vec4(aPos, 0.0, 1.0);
                vUv = (uTexMatrix * vec4(aUv, 0.0, 1.0)).xy;
            }
        """

        private const val FRAG_ES2_OES = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            uniform samplerExternalOES uSource;
            uniform sampler2D uLut;
            uniform float uIntensity;
            uniform float uSkinProtect;
            uniform float uLogProfile;
            uniform float uNightBoost;
            uniform float uHdrBoost;
            uniform float uLutSize;
            varying vec2 vUv;

            float computeSkinWeight(vec3 c) {
                float mx = max(c.r, max(c.g, c.b));
                float mn = min(c.r, min(c.g, c.b));
                float chroma = mx - mn;
                float luma = dot(c, vec3(0.299, 0.587, 0.114));
                float warmOrder = smoothstep(0.0, 0.08, c.r - c.g) * smoothstep(0.0, 0.06, c.g - c.b);
                float chromaGate = smoothstep(0.04, 0.12, chroma) * (1.0 - smoothstep(0.45, 0.68, chroma));
                float lumaGate = smoothstep(0.12, 0.25, luma) * (1.0 - smoothstep(0.85, 0.96, luma));
                return clamp(warmOrder * chromaGate * lumaGate, 0.0, 1.0);
            }

            vec3 applyLogCurve(vec3 srgb) {
                vec3 lin = pow(clamp(srgb, 0.0, 1.0), vec3(2.2));
                vec3 logEncoded = 0.24 * log2(10.0 * lin + 1.0) + 0.09;
                float luma = dot(logEncoded, vec3(0.299, 0.587, 0.114));
                return clamp(mix(vec3(luma), logEncoded, 0.78), 0.0, 1.0);
            }

            vec3 applyToneAssist(vec3 c, float nightAmt, float hdrAmt) {
                vec3 outCol = c;
                if (nightAmt > 0.01) {
                    vec3 lifted = pow(clamp(outCol, 0.0, 1.0), vec3(0.76)) * 1.06;
                    outCol = clamp(mix(outCol, lifted, nightAmt * 0.75), 0.0, 1.0);
                }
                if (hdrAmt > 0.01) {
                    float luma = dot(outCol, vec3(0.299, 0.587, 0.114));
                    float shadowLift = (1.0 - smoothstep(0.0, 0.45, luma)) * 0.14;
                    float highlightPull = smoothstep(0.68, 1.0, luma) * 0.10;
                    vec3 hdrCol = clamp(outCol + vec3(shadowLift - highlightPull), 0.0, 1.0);
                    outCol = mix(outCol, hdrCol, hdrAmt);
                }
                return outCol;
            }

            void main() {
                vec4 src = texture2D(uSource, vUv);
                vec3 baseCol = applyToneAssist(src.rgb, uNightBoost, uHdrBoost);
                if (uLogProfile > 0.5) {
                    baseCol = applyLogCurve(baseCol);
                }
                if (uIntensity <= 0.004) {
                    gl_FragColor = vec4(baseCol, 1.0);
                    return;
                }
                float maxSlice = uLutSize - 1.0;
                float blueIdx = clamp(baseCol.b, 0.0, 1.0) * maxSlice;
                float slice0 = floor(blueIdx);
                float slice1 = min(slice0 + 1.0, maxSlice);
                float frac = blueIdx - slice0;
                float u0 = (slice0 * uLutSize + clamp(baseCol.r, 0.0, 1.0) * maxSlice + 0.5) / (uLutSize * uLutSize);
                float u1 = (slice1 * uLutSize + clamp(baseCol.r, 0.0, 1.0) * maxSlice + 0.5) / (uLutSize * uLutSize);
                float v = (clamp(baseCol.g, 0.0, 1.0) * maxSlice + 0.5) / uLutSize;
                vec3 g0 = texture2D(uLut, vec2(u0, v)).rgb;
                vec3 g1 = texture2D(uLut, vec2(u1, v)).rgb;
                vec3 graded = mix(g0, g1, frac);
                float skinW = uSkinProtect * computeSkinWeight(baseCol);
                float effIntensity = uIntensity * (1.0 - 0.55 * skinW);
                gl_FragColor = vec4(mix(baseCol, graded, effIntensity), 1.0);
            }
        """
    }
}

class CameraGlSurfaceView(context: Context) : GLSurfaceView(context) {

    @Volatile private var selectedEs3Config = false

    init {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val supportsEs3 = (am?.deviceConfigurationInfo?.reqGlEsVersion ?: 0) >= 0x30000
        setEGLContextClientVersion(if (supportsEs3) 3 else 2)
        setEGLConfigChooser(RecordableConfigChooser(supportsEs3) { es3 -> selectedEs3Config = es3 })
        setEGLContextFactory(object : EGLContextFactory {
            private val EGL_CONTEXT_CLIENT_VERSION = 0x3098
            override fun createContext(
                egl: EGL10,
                display: KhronosEglDisplay,
                eglConfig: KhronosEglConfig
            ): javax.microedition.khronos.egl.EGLContext {
                val ver = if (selectedEs3Config) 3 else 2
                val ctx = egl.eglCreateContext(
                    display,
                    eglConfig,
                    EGL10.EGL_NO_CONTEXT,
                    intArrayOf(EGL_CONTEXT_CLIENT_VERSION, ver, EGL10.EGL_NONE)
                )
                if (ctx != null && ctx != EGL10.EGL_NO_CONTEXT) return ctx
                return egl.eglCreateContext(
                    display,
                    eglConfig,
                    EGL10.EGL_NO_CONTEXT,
                    intArrayOf(EGL_CONTEXT_CLIENT_VERSION, 2, EGL10.EGL_NONE)
                )
            }

            override fun destroyContext(
                egl: EGL10,
                display: KhronosEglDisplay,
                context: javax.microedition.khronos.egl.EGLContext
            ) {
                egl.eglDestroyContext(display, context)
            }
        })
        preserveEGLContextOnPause = false
    }

    private class RecordableConfigChooser(
        private val preferEs3: Boolean,
        private val onConfigPicked: (Boolean) -> Unit
    ) : EGLConfigChooser {
        override fun chooseConfig(egl: EGL10, display: KhronosEglDisplay): KhronosEglConfig {
            val eglRecordable = 0x3142
            val out = arrayOfNulls<KhronosEglConfig>(1)
            val num = IntArray(1)

            if (preferEs3) {
                val es3Recordable = intArrayOf(
                    EGL10.EGL_RED_SIZE, 8,
                    EGL10.EGL_GREEN_SIZE, 8,
                    EGL10.EGL_BLUE_SIZE, 8,
                    EGL10.EGL_ALPHA_SIZE, 8,
                    EGL10.EGL_RENDERABLE_TYPE, 0x0040,
                    eglRecordable, 1,
                    EGL10.EGL_NONE
                )
                if (egl.eglChooseConfig(display, es3Recordable, out, 1, num) && num[0] > 0 && out[0] != null) {
                    onConfigPicked(true)
                    return out[0]!!
                }
                val es3Plain = intArrayOf(
                    EGL10.EGL_RED_SIZE, 8,
                    EGL10.EGL_GREEN_SIZE, 8,
                    EGL10.EGL_BLUE_SIZE, 8,
                    EGL10.EGL_ALPHA_SIZE, 8,
                    EGL10.EGL_RENDERABLE_TYPE, 0x0040,
                    EGL10.EGL_NONE
                )
                if (egl.eglChooseConfig(display, es3Plain, out, 1, num) && num[0] > 0 && out[0] != null) {
                    onConfigPicked(true)
                    return out[0]!!
                }
            }

            onConfigPicked(false)
            val es2Recordable = intArrayOf(
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_RENDERABLE_TYPE, 4,
                eglRecordable, 1,
                EGL10.EGL_NONE
            )
            if (egl.eglChooseConfig(display, es2Recordable, out, 1, num) && num[0] > 0 && out[0] != null) {
                return out[0]!!
            }

            val fallback = intArrayOf(
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_RENDERABLE_TYPE, 4,
                EGL10.EGL_NONE
            )
            if (egl.eglChooseConfig(display, fallback, out, 1, num) && num[0] > 0 && out[0] != null) {
                return out[0]!!
            }
            val any = intArrayOf(EGL10.EGL_NONE)
            egl.eglChooseConfig(display, any, out, 1, num)
            return out[0] ?: error("No suitable EGL config found")
        }
    }
}
