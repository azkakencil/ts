package com.example.camera

import android.graphics.Bitmap
import kotlin.math.abs

/**
 * Reliable conservative lens smudge / haze detector.
 * Only triggers when a well-lit frame exhibits sustained low micro-contrast AND elevated diffuse veil
 * across multiple consecutive samples (avoids false positives in dark scenes or smooth walls).
 */
class CameraSmudgeAnalyzer {

    private var consecutiveHazyFrames = 0
    private var lastDismissedAtMs = 0L

    fun markDismissed() {
        consecutiveHazyFrames = 0
        lastDismissedAtMs = System.currentTimeMillis()
    }

    fun reset() {
        consecutiveHazyFrames = 0
    }

    /**
     * Evaluates a downscaled preview frame (e.g. 96x96).
     * Returns true ONLY if high confidence that the lens surface has hazy smear/smudge.
     */
    fun analyzeFrame(bmp: Bitmap): Boolean {
        if (bmp.isRecycled || bmp.width < 24 || bmp.height < 24) return false
        if (System.currentTimeMillis() - lastDismissedAtMs < 45_000L) return false

        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)

        var sumLuma = 0.0
        var minLuma = 255
        var maxLuma = 0
        var edgeSum = 0.0
        var samples = 0

        for (y in 2 until h - 2 step 2) {
            val rowOff = y * w
            for (x in 2 until w - 2 step 2) {
                val c = pixels[rowOff + x]
                val l = (((c ushr 16) and 0xFF) * 77 + ((c ushr 8) and 0xFF) * 150 + (c and 0xFF) * 29) ushr 8
                val cRight = pixels[rowOff + x + 2]
                val lRight = (((cRight ushr 16) and 0xFF) * 77 + ((cRight ushr 8) and 0xFF) * 150 + (cRight and 0xFF) * 29) ushr 8
                val cDown = pixels[(y + 2) * w + x]
                val lDown = (((cDown ushr 16) and 0xFF) * 77 + ((cDown ushr 8) and 0xFF) * 150 + (cDown and 0xFF) * 29) ushr 8

                sumLuma += l
                if (l < minLuma) minLuma = l
                if (l > maxLuma) maxLuma = l
                edgeSum += (abs(l - lRight) + abs(l - lDown)) * 0.5
                samples++
            }
        }
        if (samples < 100) return false

        val avgLuma = sumLuma / samples
        val avgEdge = edgeSum / samples
        val dynamicRange = maxLuma - minLuma

        // Smudge / fingerprint smear signature:
        // 1. Not a dark lens cap / low light scene (avgLuma in 55..235)
        // 2. Elevated black floor (minLuma >= 34 — optical veiling glare lifts shadows)
        // 3. Very low micro-edge sharpness (avgEdge < 2.1) despite moderate dynamic range (< 125)
        val isVeiledSmudge = avgLuma in 55.0..235.0 &&
            minLuma >= 34 &&
            dynamicRange in 18..125 &&
            avgEdge < 2.1

        if (isVeiledSmudge) {
            consecutiveHazyFrames++
        } else {
            consecutiveHazyFrames = 0
        }
        return consecutiveHazyFrames >= 3
    }
}
