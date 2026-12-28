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
import android.os.Bundle
import android.view.Surface
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Real hardware-accelerated circular pre-capture ring buffer for iPhone-style Foto Live (Live Photo).
 *
 * How it works:
 * 1. While Foto Live is ON in Photo/Portrait mode, continuously encodes the GL camera stream into
 *    an in-memory circular H.264 (+ optional AAC audio) ring buffer with frequent keyframes (~0.5s).
 * 2. Old packets beyond the configured pre-capture window are automatically pruned at keyframe
 *    boundaries so memory stays flat (~1-2 MB) and zero temp files sit on disk.
 * 3. When shutter is pressed, marks the exact key-photo timestamp without interrupting the encoder,
 *    continues capturing the post-shutter tail (e.g. 1.5s), then muxes `[pre + post]` directly
 *    from compressed packets in milliseconds with accurate audio/video & key-photo synchronization.
 */
class LivePhotoRingBufferEngine(
    videoWidth: Int,
    videoHeight: Int,
    private val includeAudio: Boolean,
    private val targetFps: Int,
    private val maxPreBufferMs: Long = 2200L,
    private val onStatusChanged: (LivePhotoStatus) -> Unit
) {
    private data class EncodedPacket(
        val data: ByteArray,
        val ptsUs: Long,
        val flags: Int
    )

    private val evenWidth = ((videoWidth / 2) * 2).coerceIn(320, 1080)
    private val evenHeight = ((videoHeight / 2) * 2).coerceIn(320, 1440)

    private val running = AtomicBoolean(false)
    private val eglAttached = AtomicBoolean(false)
    private val readyEmitted = AtomicBoolean(false)
    private val frameCounter = AtomicInteger(0)

    private val bufferLock = Any()
    private val videoPackets = ArrayDeque<EncodedPacket>()
    private val audioPackets = ArrayDeque<EncodedPacket>()
    private var videoFormat: MediaFormat? = null
    private var audioFormat: MediaFormat? = null
    private var hasAudioTrack = false

    private var videoEncoder: MediaCodec? = null
    private var videoInputSurface: Surface? = null
    private var audioEncoder: MediaCodec? = null
    private var audioRecord: AudioRecord? = null
    private var videoDrainThread: Thread? = null
    private var audioThread: Thread? = null

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var encoderEglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    private var clockOriginNs: Long = System.nanoTime()
    private var lastVideoPtsNs: Long = -1L
    private val keyframeIntervalFrames = (targetFps / 2).coerceIn(10, 16)

    val isBuffering: Boolean get() = running.get()
    val isReady: Boolean get() = readyEmitted.get()

    fun currentClockPtsUs(): Long =
        ((System.nanoTime() - clockOriginNs) / 1000L).coerceAtLeast(0L)

    fun prepare(): Boolean {
        if (running.get()) return true
        return runCatching {
            val bitrate = computeBitrate(evenWidth, evenHeight, targetFps)
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, evenWidth, evenHeight).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, targetFps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            val vCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            vCodec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            videoInputSurface = vCodec.createInputSurface()
            vCodec.start()
            videoEncoder = vCodec

            if (includeAudio) {
                prepareAudio()
            }
            onStatusChanged(LivePhotoStatus.ON)
            true
        }.getOrElse {
            stopAndRelease()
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
                setInteger(MediaFormat.KEY_BIT_RATE, 96_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, maxOf(minBuf, 8192))
            }
            val aCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            aCodec.configure(aFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            aCodec.start()

            val recorder = AudioRecord(
                MediaRecorder.AudioSource.CAMCORDER,
                sampleRate,
                channelConfig,
                pcmEncoding,
                maxOf(minBuf * 2, 8192)
            )
            if (recorder.state == AudioRecord.STATE_INITIALIZED) {
                audioEncoder = aCodec
                audioRecord = recorder
                hasAudioTrack = true
            } else {
                recorder.release()
                aCodec.stop()
                aCodec.release()
            }
        }.onFailure {
            runCatching { audioRecord?.release() }
            runCatching { audioEncoder?.stop(); audioEncoder?.release() }
            audioRecord = null
            audioEncoder = null
            hasAudioTrack = false
        }
    }

    fun attachOnGlThread(display: EGLDisplay, config: EGLConfig): Boolean {
        if (eglAttached.get()) return true
        val surface = videoInputSurface ?: return false
        eglDisplay = display
        encoderEglSurface = EGL14.eglCreateWindowSurface(display, config, surface, intArrayOf(EGL14.EGL_NONE), 0)
        if (encoderEglSurface == EGL14.EGL_NO_SURFACE) return false

        clockOriginNs = System.nanoTime()
        lastVideoPtsNs = -1L
        frameCounter.set(0)
        readyEmitted.set(false)
        eglAttached.set(true)
        running.set(true)

        videoDrainThread = Thread({ drainVideoLoop() }, "LiveBufVideoDrain").apply { start() }
        if (audioRecord != null && audioEncoder != null) {
            audioThread = Thread({ recordAndDrainAudioLoop() }, "LiveBufAudioDrain").apply { start() }
        }
        return true
    }

    fun renderFrameOnGlThread(
        restoreDisplay: EGLDisplay,
        restoreDrawSurface: EGLSurface,
        restoreReadSurface: EGLSurface,
        restoreContext: EGLContext,
        drawFrame: (Int, Int) -> Unit
    ) {
        if (!running.get() || !eglAttached.get() || encoderEglSurface == EGL14.EGL_NO_SURFACE) return

        val rawRelNs = (System.nanoTime() - clockOriginNs).coerceAtLeast(0L)
        val ptsNs = if (lastVideoPtsNs >= 0L && rawRelNs <= lastVideoPtsNs) {
            lastVideoPtsNs + 1_000_000L
        } else {
            rawRelNs
        }
        lastVideoPtsNs = ptsNs

        val count = frameCounter.incrementAndGet()
        if (count % keyframeIntervalFrames == 0) {
            runCatching {
                videoEncoder?.setParameters(Bundle().apply {
                    putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
                })
            }
        }

        if (!EGL14.eglMakeCurrent(eglDisplay, encoderEglSurface, encoderEglSurface, restoreContext)) {
            return
        }
        drawFrame(evenWidth, evenHeight)
        EGLExt.eglPresentationTimeANDROID(eglDisplay, encoderEglSurface, ptsNs)
        EGL14.eglSwapBuffers(eglDisplay, encoderEglSurface)

        EGL14.eglMakeCurrent(restoreDisplay, restoreDrawSurface, restoreReadSurface, restoreContext)
    }

    fun detachEglOnGlThread() {
        eglAttached.set(false)
        if (encoderEglSurface != EGL14.EGL_NO_SURFACE && eglDisplay != EGL14.EGL_NO_DISPLAY) {
            runCatching { EGL14.eglDestroySurface(eglDisplay, encoderEglSurface) }
        }
        encoderEglSurface = EGL14.EGL_NO_SURFACE
    }

    /**
     * Marks shutter instant inside the active circular buffer, waits [postWindowMs] for trailing
     * frames, and muxes `[preWindowMs before shutter + postWindowMs after shutter]` into [outputFile].
     * Calls [onComplete] with `(success, keyPhotoOffsetMs, hasAudio)`.
     */
    fun captureWindow(
        preWindowMs: Long,
        postWindowMs: Long,
        outputFile: File,
        onComplete: (success: Boolean, keyPhotoOffsetMs: Long, hasAudio: Boolean) -> Unit
    ) {
        val capturePtsUs = currentClockPtsUs()
        Thread({
            runCatching {
                val sleepStepMs = 50L
                var elapsed = 0L
                val targetWaitMs = (postWindowMs + 110L).coerceAtLeast(350L)
                while (running.get() && elapsed < targetWaitMs) {
                    Thread.sleep(sleepStepMs)
                    elapsed += sleepStepMs
                }
                val (ok, keyOffsetMs, audioWritten) = buildMuxedClip(
                    outputFile = outputFile,
                    capturePtsUs = capturePtsUs,
                    preWindowUs = preWindowMs * 1000L,
                    postWindowUs = postWindowMs * 1000L
                )
                onComplete(ok, keyOffsetMs, audioWritten)
            }.onFailure {
                runCatching { outputFile.delete() }
                onComplete(false, 0L, false)
            }
        }, "LivePhotoMuxWorker").start()
    }

    private fun buildMuxedClip(
        outputFile: File,
        capturePtsUs: Long,
        preWindowUs: Long,
        postWindowUs: Long
    ): Triple<Boolean, Long, Boolean> {
        val vFmt: MediaFormat
        val aFmt: MediaFormat?
        val selectedVideo: List<EncodedPacket>
        val selectedAudio: List<EncodedPacket>
        val startPtsUs: Long

        synchronized(bufferLock) {
            vFmt = videoFormat ?: return Triple(false, 0L, false)
            if (videoPackets.isEmpty()) return Triple(false, 0L, false)

            val desiredStartUs = (capturePtsUs - preWindowUs).coerceAtLeast(0L)
            val desiredEndUs = capturePtsUs + postWindowUs

            // Pick the latest keyframe at or before desiredStartUs; fallback to earliest keyframe in buffer
            var chosenIdx = -1
            for (i in videoPackets.indices) {
                val pkt = videoPackets[i]
                if ((pkt.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0) {
                    if (pkt.ptsUs <= desiredStartUs) {
                        chosenIdx = i
                    } else if (chosenIdx == -1) {
                        chosenIdx = i
                        break
                    } else {
                        break
                    }
                }
            }
            if (chosenIdx == -1) return Triple(false, 0L, false)

            startPtsUs = videoPackets[chosenIdx].ptsUs
            selectedVideo = buildList {
                for (i in chosenIdx until videoPackets.size) {
                    val p = videoPackets[i]
                    if (p.ptsUs <= desiredEndUs + 200_000L) add(p)
                }
            }
            if (selectedVideo.isEmpty()) return Triple(false, 0L, false)

            val lastVideoUs = selectedVideo.last().ptsUs
            aFmt = audioFormat
            selectedAudio = if (aFmt != null && audioPackets.isNotEmpty()) {
                audioPackets.filter { it.ptsUs in startPtsUs..lastVideoUs }
            } else {
                emptyList()
            }
        }

        var muxer: MediaMuxer? = null
        var started = false
        var videoWritten = 0
        var audioWritten = 0
        val ok = runCatching {
            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val vTrack = muxer!!.addTrack(vFmt)
            val aTrack = if (aFmt != null && selectedAudio.isNotEmpty()) {
                muxer!!.addTrack(aFmt)
            } else -1
            muxer!!.start()
            started = true

            val info = MediaCodec.BufferInfo()
            var lastVOutPts = -1L
            for (pkt in selectedVideo) {
                var relPts = (pkt.ptsUs - startPtsUs).coerceAtLeast(0L)
                if (relPts <= lastVOutPts) relPts = lastVOutPts + 1000L
                lastVOutPts = relPts
                info.set(0, pkt.data.size, relPts, pkt.flags)
                val buf = ByteBuffer.wrap(pkt.data, 0, pkt.data.size)
                muxer!!.writeSampleData(vTrack, buf, info)
                videoWritten++
            }

            if (aTrack >= 0) {
                var lastAOutPts = -1L
                for (pkt in selectedAudio) {
                    var relPts = (pkt.ptsUs - startPtsUs).coerceAtLeast(0L)
                    if (relPts <= lastAOutPts) relPts = lastAOutPts + 1000L
                    lastAOutPts = relPts
                    info.set(0, pkt.data.size, relPts, pkt.flags)
                    val buf = ByteBuffer.wrap(pkt.data, 0, pkt.data.size)
                    muxer!!.writeSampleData(aTrack, buf, info)
                    audioWritten++
                }
            }
            videoWritten > 0
        }.getOrDefault(false)

        if (started && videoWritten > 0) {
            runCatching { muxer?.stop() }
        }
        runCatching { muxer?.release() }

        if (!ok || !outputFile.exists() || outputFile.length() == 0L) {
            runCatching { outputFile.delete() }
            return Triple(false, 0L, false)
        }
        val keyOffsetMs = ((capturePtsUs - startPtsUs) / 1000L).coerceAtLeast(0L)
        return Triple(true, keyOffsetMs, audioWritten > 0)
    }

    private fun drainVideoLoop() {
        val codec = videoEncoder ?: return
        val info = MediaCodec.BufferInfo()
        val pruneKeepWindowUs = (maxPreBufferMs + 1_300L) * 1000L

        while (running.get()) {
            val idx = try {
                codec.dequeueOutputBuffer(info, 20_000L)
            } catch (_: Throwable) {
                break
            }
            if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                synchronized(bufferLock) {
                    videoFormat = codec.outputFormat
                }
            } else if (idx >= 0) {
                val outBuf = codec.getOutputBuffer(idx)
                if (outBuf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    val copy = ByteArray(info.size)
                    outBuf.position(info.offset)
                    outBuf.limit(info.offset + info.size)
                    outBuf.get(copy)
                    val ptsUs = info.presentationTimeUs.coerceAtLeast(0L)
                    val flags = info.flags

                    var becameReady = false
                    synchronized(bufferLock) {
                        videoPackets.addLast(EncodedPacket(copy, ptsUs, flags))
                        pruneLocked(pruneKeepWindowUs)
                        if (!readyEmitted.get() && videoFormat != null && videoPackets.size >= 6) {
                            val span = videoPackets.last().ptsUs - videoPackets.first().ptsUs
                            val hasKf = videoPackets.any { (it.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0 }
                            if (hasKf && span >= 300_000L) {
                                readyEmitted.set(true)
                                becameReady = true
                            }
                        }
                    }
                    if (becameReady) {
                        onStatusChanged(LivePhotoStatus.READY)
                    }
                }
                runCatching { codec.releaseOutputBuffer(idx, false) }
                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun recordAndDrainAudioLoop() {
        val recorder = audioRecord ?: return
        val codec = audioEncoder ?: return
        val info = MediaCodec.BufferInfo()
        val pcmChunk = ByteArray(4096)
        runCatching { recorder.startRecording() }

        while (running.get()) {
            val read = runCatching { recorder.read(pcmChunk, 0, pcmChunk.size) }.getOrDefault(-1)
            if (read > 0) {
                val inIdx = runCatching { codec.dequeueInputBuffer(8_000L) }.getOrDefault(-1)
                if (inIdx >= 0) {
                    val inBuf = codec.getInputBuffer(inIdx)
                    inBuf?.clear()
                    inBuf?.put(pcmChunk, 0, read)
                    val ptsUs = currentClockPtsUs()
                    runCatching { codec.queueInputBuffer(inIdx, 0, read, ptsUs, 0) }
                }
            }
            while (running.get()) {
                val outIdx = runCatching { codec.dequeueOutputBuffer(info, 0L) }.getOrDefault(-1)
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    synchronized(bufferLock) {
                        audioFormat = codec.outputFormat
                    }
                } else if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        val copy = ByteArray(info.size)
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        outBuf.get(copy)
                        synchronized(bufferLock) {
                            audioPackets.addLast(
                                EncodedPacket(
                                    data = copy,
                                    ptsUs = info.presentationTimeUs.coerceAtLeast(0L),
                                    flags = info.flags
                                )
                            )
                        }
                    }
                    runCatching { codec.releaseOutputBuffer(outIdx, false) }
                } else {
                    break
                }
            }
        }
        runCatching { recorder.stop() }
    }

    private fun pruneLocked(keepWindowUs: Long) {
        if (videoPackets.size <= 30) return
        val newestUs = videoPackets.last().ptsUs
        val cutoffUs = newestUs - keepWindowUs
        if (cutoffUs <= 0L) return

        // Find the newest keyframe at or before cutoffUs so pruned head always starts on a keyframe
        var dropUntilIdx = -1
        for (i in videoPackets.indices) {
            val pkt = videoPackets[i]
            if (pkt.ptsUs <= cutoffUs && (pkt.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0) {
                dropUntilIdx = i
            } else if (pkt.ptsUs > cutoffUs) {
                break
            }
        }
        if (dropUntilIdx > 0) {
            repeat(dropUntilIdx) { videoPackets.removeFirst() }
            val minKeptUs = videoPackets.firstOrNull()?.ptsUs ?: Long.MAX_VALUE
            while (audioPackets.isNotEmpty() && audioPackets.first().ptsUs < minKeptUs) {
                audioPackets.removeFirst()
            }
        }
    }

    fun stopAndRelease() {
        val wasRunning = running.getAndSet(false)
        eglAttached.set(false)
        readyEmitted.set(false)

        if (wasRunning) {
            runCatching { videoEncoder?.signalEndOfInputStream() }
        }
        runCatching { videoDrainThread?.join(550) }
        runCatching { audioThread?.join(400) }
        videoDrainThread = null
        audioThread = null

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

        synchronized(bufferLock) {
            videoPackets.clear()
            audioPackets.clear()
            videoFormat = null
            audioFormat = null
        }
        onStatusChanged(LivePhotoStatus.OFF)
    }

    private fun computeBitrate(w: Int, h: Int, fps: Int): Int {
        val pixels = w.toLong() * h.toLong()
        val base = when {
            pixels >= 1280L * 720L -> 4_500_000
            pixels >= 720L * 960L -> 3_800_000
            else -> 2_400_000
        }
        return if (fps <= 24) (base * 4) / 5 else base
    }
}
