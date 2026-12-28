package com.example.camera

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.view.Surface
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Hardware-accelerated real-time OpenGL LUT video recorder.
 * Uses MediaCodec (H.264 Surface input) + optional AudioRecord (AAC) + MediaMuxer.
 * Zero extra dependencies; records the exact graded OpenGL frame directly on the GPU.
 */
class CameraGlVideoRecorder(
    private val outputFile: File,
    val videoWidth: Int,
    val videoHeight: Int,
    private val includeAudio: Boolean,
    private val fps: Int = 30
) {
    private val recording = AtomicBoolean(false)
    private val muxerLock = Any()

    private var videoEncoder: MediaCodec? = null
    private var videoInputSurface: Surface? = null
    private var videoTrackIndex = -1

    private var audioEncoder: MediaCodec? = null
    private var audioRecord: AudioRecord? = null
    private var audioTrackIndex = -1
    private var audioThread: Thread? = null

    private var muxer: MediaMuxer? = null
    private var muxerStarted = false
    private var videoSamplesWritten = 0
    private var audioSamplesWritten = 0
    private var videoDrainThread: Thread? = null
    private var encoderEglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var startTimestampNs: Long = -1L
    private var lastPtsNs: Long = -1L
    private val encodedWidth = (videoWidth / 2) * 2
    private val encodedHeight = (videoHeight / 2) * 2

    val isRecording: Boolean get() = recording.get()

    /**
     * Prepares encoders and muxer. Must be called before the GL thread creates its EGLSurface.
     */
    fun prepare(): Boolean {
        return runCatching {
            val evenW = encodedWidth.coerceAtLeast(2)
            val evenH = encodedHeight.coerceAtLeast(2)
            val bitRate = computeBitrate(evenW, evenH, fps)

            val videoFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, evenW, evenH).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            val vCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            vCodec.configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            videoInputSurface = vCodec.createInputSurface()
            vCodec.start()
            videoEncoder = vCodec

            if (includeAudio) {
                prepareAudio()
            }

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            true
        }.getOrElse {
            releaseInternal()
            false
        }
    }

    @SuppressLint("MissingPermission")
    private fun prepareAudio() {
        runCatching {
            val sampleRate = 44100
            val channelConfig = AudioFormat.CHANNEL_IN_MONO
            val pcmEncoding = AudioFormat.ENCODING_PCM_16BIT
            val minBuf = AudioRecord.getMinBufferSize(sampleRate, channelConfig, pcmEncoding)
            if (minBuf <= 0) return

            val aFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, maxOf(minBuf, 8192))
            }
            val aCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            aCodec.configure(aFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            aCodec.start()
            audioEncoder = aCodec

            val recorder = AudioRecord(
                MediaRecorder.AudioSource.CAMCORDER,
                sampleRate,
                channelConfig,
                pcmEncoding,
                maxOf(minBuf * 2, 8192)
            )
            if (recorder.state == AudioRecord.STATE_INITIALIZED) {
                audioRecord = recorder
            } else {
                recorder.release()
                aCodec.stop()
                aCodec.release()
                audioEncoder = null
            }
        }.onFailure {
            runCatching { audioRecord?.release() }
            runCatching { audioEncoder?.stop(); audioEncoder?.release() }
            audioRecord = null
            audioEncoder = null
        }
    }

    /**
     * Attaches the MediaCodec input Surface as an EGLWindowSurface on the active GL thread.
     */
    fun attachOnGlThread(display: EGLDisplay, config: EGLConfig): Boolean {
        val surface = videoInputSurface ?: return false
        eglDisplay = display
        val attrs = intArrayOf(EGL14.EGL_NONE)
        encoderEglSurface = EGL14.eglCreateWindowSurface(display, config, surface, attrs, 0)
        if (encoderEglSurface == EGL14.EGL_NO_SURFACE) {
            return false
        }
        startTimestampNs = -1L
        lastPtsNs = -1L
        recording.set(true)

        videoDrainThread = Thread({ drainVideoLoop() }, "LutCamVideoDrain").apply { start() }
        if (audioRecord != null && audioEncoder != null) {
            audioThread = Thread({ recordAndDrainAudioLoop() }, "LutCamAudioDrain").apply { start() }
        }
        return true
    }

    /**
     * Switches EGL draw target to encoder surface, invokes [drawFrame], sets presentation timestamp,
     * swaps buffers, and restores previous screen EGL surface. Must run on the GL thread.
     */
    fun renderFrameOnGlThread(
        timestampNs: Long,
        restoreDisplay: EGLDisplay,
        restoreDrawSurface: EGLSurface,
        restoreReadSurface: EGLSurface,
        restoreContext: EGLContext,
        drawFrame: (Int, Int) -> Unit
    ) {
        if (!recording.get() || encoderEglSurface == EGL14.EGL_NO_SURFACE) return
        val safeTs = if (timestampNs > 0L) timestampNs else System.nanoTime()
        if (startTimestampNs < 0L) startTimestampNs = safeTs
        val rawRel = (safeTs - startTimestampNs).coerceAtLeast(0L)
        val relPtsNs = if (lastPtsNs >= 0L && rawRel <= lastPtsNs) {
            lastPtsNs + 1_000_000L
        } else {
            rawRel
        }
        lastPtsNs = relPtsNs

        if (!EGL14.eglMakeCurrent(eglDisplay, encoderEglSurface, encoderEglSurface, restoreContext)) {
            return
        }
        drawFrame(encodedWidth.coerceAtLeast(2), encodedHeight.coerceAtLeast(2))
        EGLExt.eglPresentationTimeANDROID(eglDisplay, encoderEglSurface, relPtsNs)
        EGL14.eglSwapBuffers(eglDisplay, encoderEglSurface)

        EGL14.eglMakeCurrent(restoreDisplay, restoreDrawSurface, restoreReadSurface, restoreContext)
    }

    fun detachEglOnGlThread() {
        if (encoderEglSurface != EGL14.EGL_NO_SURFACE && eglDisplay != EGL14.EGL_NO_DISPLAY) {
            runCatching { EGL14.eglDestroySurface(eglDisplay, encoderEglSurface) }
        }
        encoderEglSurface = EGL14.EGL_NO_SURFACE
    }

    fun stopAndFinalize(): Boolean {
        if (!recording.getAndSet(false)) return outputFile.exists() && outputFile.length() > 0L
        runCatching { videoEncoder?.signalEndOfInputStream() }
        runCatching { videoDrainThread?.join(2500) }
        runCatching { audioThread?.join(2000) }
        val hadFrames = releaseInternal()
        if (!hadFrames) {
            runCatching { outputFile.delete() }
            return false
        }
        return outputFile.exists() && outputFile.length() > 0L
    }

    private fun tryStartMuxerLocked() {
        if (muxerStarted) return
        val hasAudio = audioEncoder != null
        val readyVideo = videoTrackIndex >= 0
        val readyAudio = !hasAudio || audioTrackIndex >= 0
        if (readyVideo && readyAudio) {
            muxer?.start()
            muxerStarted = true
            (muxerLock as Object).notifyAll()
        }
    }

    private fun drainVideoLoop() {
        val codec = videoEncoder ?: return
        val info = MediaCodec.BufferInfo()
        var eosTryAgainCount = 0
        while (true) {
            val idx = try {
                codec.dequeueOutputBuffer(info, 15_000L)
            } catch (_: Throwable) {
                break
            }
            when {
                idx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!recording.get()) {
                        eosTryAgainCount++
                        if (eosTryAgainCount > 40) break
                    }
                }
                idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    eosTryAgainCount = 0
                    synchronized(muxerLock) {
                        if (videoTrackIndex < 0) {
                            videoTrackIndex = muxer?.addTrack(codec.outputFormat) ?: -1
                            tryStartMuxerLocked()
                        }
                    }
                }
                idx >= 0 -> {
                    eosTryAgainCount = 0
                    val outBuf = codec.getOutputBuffer(idx)
                    if (outBuf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        synchronized(muxerLock) {
                            if (!muxerStarted && recording.get()) {
                                try {
                                    (muxerLock as Object).wait(800)
                                } catch (_: InterruptedException) {
                                }
                            }
                            if (muxerStarted && videoTrackIndex >= 0) {
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                val wrote = runCatching {
                                    muxer?.writeSampleData(videoTrackIndex, outBuf, info)
                                    true
                                }.getOrDefault(false)
                                if (wrote) videoSamplesWritten++
                            }
                        }
                    }
                    codec.releaseOutputBuffer(idx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
            }
        }
    }

    private fun recordAndDrainAudioLoop() {
        val recorder = audioRecord ?: return
        val codec = audioEncoder ?: return
        val info = MediaCodec.BufferInfo()
        val pcmChunk = ByteArray(4096)
        val audioStartNs = System.nanoTime()
        runCatching { recorder.startRecording() }

        while (recording.get()) {
            val read = recorder.read(pcmChunk, 0, pcmChunk.size)
            if (read > 0) {
                val inIdx = try {
                    codec.dequeueInputBuffer(10_000L)
                } catch (_: Throwable) {
                    -1
                }
                if (inIdx >= 0) {
                    val inBuf = codec.getInputBuffer(inIdx)
                    inBuf?.clear()
                    inBuf?.put(pcmChunk, 0, read)
                    val ptsUs = ((System.nanoTime() - audioStartNs) / 1000L).coerceAtLeast(0L)
                    codec.queueInputBuffer(inIdx, 0, read, ptsUs, 0)
                }
            }
            drainAudioOutput(codec, info, false)
        }

        // Send EOS to audio encoder
        val eosIdx = runCatching { codec.dequeueInputBuffer(10_000L) }.getOrDefault(-1)
        if (eosIdx >= 0) {
            val ptsUs = ((System.nanoTime() - audioStartNs) / 1000L).coerceAtLeast(0L)
            runCatching { codec.queueInputBuffer(eosIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM) }
        }
        drainAudioOutput(codec, info, true)
        runCatching { recorder.stop() }
    }

    private fun drainAudioOutput(codec: MediaCodec, info: MediaCodec.BufferInfo, untilEos: Boolean) {
        var eosRetries = 0
        while (true) {
            val outIdx = try {
                codec.dequeueOutputBuffer(info, if (untilEos) 10_000L else 0L)
            } catch (_: Throwable) {
                break
            }
            when {
                outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!untilEos) break
                    eosRetries++
                    if (eosRetries > 35) break
                }
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    eosRetries = 0
                    synchronized(muxerLock) {
                        if (audioTrackIndex < 0) {
                            audioTrackIndex = muxer?.addTrack(codec.outputFormat) ?: -1
                            tryStartMuxerLocked()
                        }
                    }
                }
                outIdx >= 0 -> {
                    eosRetries = 0
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        synchronized(muxerLock) {
                            if (muxerStarted && audioTrackIndex >= 0) {
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                val wrote = runCatching {
                                    muxer?.writeSampleData(audioTrackIndex, outBuf, info)
                                    true
                                }.getOrDefault(false)
                                if (wrote) audioSamplesWritten++
                            }
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
            }
        }
    }

    private fun releaseInternal(): Boolean {
        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }
        audioRecord = null

        runCatching { audioEncoder?.stop() }
        runCatching { audioEncoder?.release() }
        audioEncoder = null

        runCatching { videoEncoder?.stop() }
        runCatching { videoEncoder?.release() }
        videoEncoder = null

        runCatching { videoInputSurface?.release() }
        videoInputSurface = null

        var validRecording = false
        synchronized(muxerLock) {
            val hasRequiredVideo = videoTrackIndex >= 0 && videoSamplesWritten > 0
            val hasRequiredAudio = audioTrackIndex < 0 || audioSamplesWritten > 0
            if (muxerStarted && hasRequiredVideo && hasRequiredAudio) {
                validRecording = runCatching {
                    muxer?.stop()
                    true
                }.getOrDefault(false)
            }
            runCatching { muxer?.release() }
            muxer = null
            muxerStarted = false
            videoTrackIndex = -1
            audioTrackIndex = -1
        }
        return validRecording
    }

    private fun computeBitrate(w: Int, h: Int, fps: Int): Int {
        val pixels = w.toLong() * h.toLong()
        return when {
            pixels >= 1920L * 1080L -> 10_000_000
            pixels >= 1280L * 720L -> 6_000_000
            else -> 3_500_000
        } * (fps.coerceAtLeast(24) / 30).coerceAtLeast(1)
    }
}
