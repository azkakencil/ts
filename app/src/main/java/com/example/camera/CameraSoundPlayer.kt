package com.example.camera

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Original synthesized acoustic shutter and video chime generator (no copyrighted sound files).
 * Respects device ringer mode so silent/vibrate users aren't interrupted.
 */
object CameraSoundPlayer {

    private val sampleRate = 22050

    fun playShutterClick(context: Context) {
        if (!isRingerNormal(context)) return
        val pcm = synthesizeShutterPcm()
        playPcmAsync(pcm)
    }

    fun playRecordTone(context: Context, start: Boolean) {
        if (!isRingerNormal(context)) return
        val pcm = synthesizeRecordTone(start)
        playPcmAsync(pcm)
    }

    private fun isRingerNormal(context: Context): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return true
        return am.ringerMode == AudioManager.RINGER_MODE_NORMAL
    }

    private fun synthesizeShutterPcm(): ShortArray {
        val durationSec = 0.042
        val count = (sampleRate * durationSec).toInt()
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            // Two-stage crisp damped resonance (tactile glass-blade click)
            val env1 = exp(-t * 145.0)
            val env2 = if (t > 0.014) exp(-(t - 0.014) * 185.0) else 0.0
            val s1 = sin(2.0 * PI * 1450.0 * t) * 0.55 + sin(2.0 * PI * 3200.0 * t) * 0.25
            val s2 = sin(2.0 * PI * 2150.0 * (t - 0.014)) * 0.45
            val v = ((s1 * env1 + s2 * env2) * 0.42).coerceIn(-1.0, 1.0)
            out[i] = (v * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun synthesizeRecordTone(start: Boolean): ShortArray {
        val durationSec = 0.095
        val count = (sampleRate * durationSec).toInt()
        val out = ShortArray(count)
        val f0 = if (start) 740.0 else 920.0
        val f1 = if (start) 980.0 else 680.0
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            val freq = f0 + (f1 - f0) * (t / durationSec)
            val env = sin(PI * (t / durationSec)) * exp(-t * 12.0)
            val v = sin(2.0 * PI * freq * t) * env * 0.30
            out[i] = (v * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun playPcmAsync(pcm: ShortArray) {
        Thread({
            runCatching {
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(pcm.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep(130L)
                track.stop()
                track.release()
            }
        }, "LutCamSound").start()
    }
}
