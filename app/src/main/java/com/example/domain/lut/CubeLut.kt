package com.example.domain.lut

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Immutable 3D LUT container storing RGB triplets in standard Adobe .cube order:
 * red varies fastest, then green, then blue.
 */
class CubeLut(
    val size: Int,
    val data: FloatArray,
    val title: String = "LutStudio",
    val domainMin: FloatArray = floatArrayOf(0f, 0f, 0f),
    val domainMax: FloatArray = floatArrayOf(1f, 1f, 1f)
) {
    init {
        require(size in MIN_GRID_SIZE..MAX_GRID_SIZE) {
            "Ukuran LUT tidak didukung: $size. Gunakan ukuran $MIN_GRID_SIZE sampai $MAX_GRID_SIZE."
        }
        require(data.size == size * size * size * 3) {
            "Jumlah data LUT tidak sesuai: diharapkan ${size * size * size * 3}, ditemukan ${data.size}."
        }
    }

    private val maxIdx: Float = (size - 1).toFloat()
    private val lastIdx: Int = size - 1
    private val stepG: Int = size * 3
    private val stepB: Int = size * size * 3
    private val isStandardDomain: Boolean =
        domainMin[0] == 0f && domainMin[1] == 0f && domainMin[2] == 0f &&
            domainMax[0] == 1f && domainMax[1] == 1f && domainMax[2] == 1f
    private val invSpanR: Float = (domainMax[0] - domainMin[0]).let { if (it <= 1e-6f) 0f else 1f / it }
    private val invSpanG: Float = (domainMax[1] - domainMin[1]).let { if (it <= 1e-6f) 0f else 1f / it }
    private val invSpanB: Float = (domainMax[2] - domainMin[2]).let { if (it <= 1e-6f) 0f else 1f / it }

    private fun clamp01(v: Float): Float = if (v <= 0f) 0f else if (v >= 1f) 1f else v

    private fun normAxis(value: Float, min: Float, invSpan: Float): Float {
        if (invSpan == 0f) return clamp01(value)
        return clamp01((value - min) * invSpan)
    }

    /**
     * Standard trilinear interpolation in 3D RGB cube space.
     */
    fun sampleTrilinear(rIn: Float, gIn: Float, bIn: Float, outRgb: FloatArray) {
        val m = maxIdx
        val rx = (if (isStandardDomain) clamp01(rIn) else normAxis(rIn, domainMin[0], invSpanR)) * m
        val gx = (if (isStandardDomain) clamp01(gIn) else normAxis(gIn, domainMin[1], invSpanG)) * m
        val bx = (if (isStandardDomain) clamp01(bIn) else normAxis(bIn, domainMin[2], invSpanB)) * m

        val last = lastIdx
        val r0 = rx.toInt().let { if (it > last) last else it }
        val g0 = gx.toInt().let { if (it > last) last else it }
        val b0 = bx.toInt().let { if (it > last) last else it }
        val r1 = if (r0 < last) r0 + 1 else last
        val g1 = if (g0 < last) g0 + 1 else last
        val b1 = if (b0 < last) b0 + 1 else last

        val fr = rx - r0
        val fg = gx - g0
        val fb = bx - b0

        val d = data
        val br0 = r0 * 3
        val br1 = r1 * 3
        val bg0 = g0 * stepG
        val bg1 = g1 * stepG
        val bb0 = b0 * stepB
        val bb1 = b1 * stepB

        val i000 = bb0 + bg0 + br0
        val i100 = bb0 + bg0 + br1
        val i010 = bb0 + bg1 + br0
        val i110 = bb0 + bg1 + br1
        val i001 = bb1 + bg0 + br0
        val i101 = bb1 + bg0 + br1
        val i011 = bb1 + bg1 + br0
        val i111 = bb1 + bg1 + br1

        val c00r = d[i000] + (d[i100] - d[i000]) * fr
        val c10r = d[i010] + (d[i110] - d[i010]) * fr
        val c01r = d[i001] + (d[i101] - d[i001]) * fr
        val c11r = d[i011] + (d[i111] - d[i011]) * fr
        val c0r = c00r + (c10r - c00r) * fg
        outRgb[0] = clamp01(c0r + ((c01r + (c11r - c01r) * fg) - c0r) * fb)

        val c00g = d[i000 + 1] + (d[i100 + 1] - d[i000 + 1]) * fr
        val c10g = d[i010 + 1] + (d[i110 + 1] - d[i010 + 1]) * fr
        val c01g = d[i001 + 1] + (d[i101 + 1] - d[i001 + 1]) * fr
        val c11g = d[i011 + 1] + (d[i111 + 1] - d[i011 + 1]) * fr
        val c0g = c00g + (c10g - c00g) * fg
        outRgb[1] = clamp01(c0g + ((c01g + (c11g - c01g) * fg) - c0g) * fb)

        val c00b = d[i000 + 2] + (d[i100 + 2] - d[i000 + 2]) * fr
        val c10b = d[i010 + 2] + (d[i110 + 2] - d[i010 + 2]) * fr
        val c01b = d[i001 + 2] + (d[i101 + 2] - d[i001 + 2]) * fr
        val c11b = d[i011 + 2] + (d[i111 + 2] - d[i011 + 2]) * fr
        val c0b = c00b + (c10b - c00b) * fg
        outRgb[2] = clamp01(c0b + ((c01b + (c11b - c01b) * fg) - c0b) * fb)
    }

    /**
     * Higher-precision tetrahedral interpolation preserving neutral grey diagonal accuracy.
     * Optimized with unrolled RGB channels and precomputed strides for smooth CPU previews.
     */
    fun sampleTetrahedral(rIn: Float, gIn: Float, bIn: Float, outRgb: FloatArray) {
        val m = maxIdx
        val rx = (if (isStandardDomain) clamp01(rIn) else normAxis(rIn, domainMin[0], invSpanR)) * m
        val gx = (if (isStandardDomain) clamp01(gIn) else normAxis(gIn, domainMin[1], invSpanG)) * m
        val bx = (if (isStandardDomain) clamp01(bIn) else normAxis(bIn, domainMin[2], invSpanB)) * m

        val last = lastIdx
        val r0 = rx.toInt().let { if (it > last) last else it }
        val g0 = gx.toInt().let { if (it > last) last else it }
        val b0 = bx.toInt().let { if (it > last) last else it }
        val r1 = if (r0 < last) r0 + 1 else last
        val g1 = if (g0 < last) g0 + 1 else last
        val b1 = if (b0 < last) b0 + 1 else last

        val fr = rx - r0
        val fg = gx - g0
        val fb = bx - b0

        val d = data
        val br0 = r0 * 3
        val br1 = r1 * 3
        val bg0 = g0 * stepG
        val bg1 = g1 * stepG
        val bb0 = b0 * stepB
        val bb1 = b1 * stepB

        val i000 = bb0 + bg0 + br0
        val i111 = bb1 + bg1 + br1

        val iA: Int
        val iB: Int
        val w1: Float
        val w2: Float
        val w3: Float
        if (fr > fg) {
            if (fg > fb) {
                iA = bb0 + bg0 + br1 // c100
                iB = bb0 + bg1 + br1 // c110
                w1 = fr; w2 = fg; w3 = fb
            } else if (fr > fb) {
                iA = bb0 + bg0 + br1 // c100
                iB = bb1 + bg0 + br1 // c101
                w1 = fr; w2 = fb; w3 = fg
            } else {
                iA = bb1 + bg0 + br0 // c001
                iB = bb1 + bg0 + br1 // c101
                w1 = fb; w2 = fr; w3 = fg
            }
        } else {
            if (fb > fg) {
                iA = bb1 + bg0 + br0 // c001
                iB = bb1 + bg1 + br0 // c011
                w1 = fb; w2 = fg; w3 = fr
            } else if (fb > fr) {
                iA = bb0 + bg1 + br0 // c010
                iB = bb1 + bg1 + br0 // c011
                w1 = fg; w2 = fb; w3 = fr
            } else {
                iA = bb0 + bg1 + br0 // c010
                iB = bb0 + bg1 + br1 // c110
                w1 = fg; w2 = fr; w3 = fb
            }
        }

        val c0r = d[i000]
        val cAr = d[iA]
        val cBr = d[iB]
        outRgb[0] = clamp01(c0r + w1 * (cAr - c0r) + w2 * (cBr - cAr) + w3 * (d[i111] - cBr))

        val c0g = d[i000 + 1]
        val cAg = d[iA + 1]
        val cBg = d[iB + 1]
        outRgb[1] = clamp01(c0g + w1 * (cAg - c0g) + w2 * (cBg - cAg) + w3 * (d[i111 + 1] - cBg))

        val c0b = d[i000 + 2]
        val cAb = d[iA + 2]
        val cBb = d[iB + 2]
        outRgb[2] = clamp01(c0b + w1 * (cAb - c0b) + w2 * (cBb - cAb) + w3 * (d[i111 + 2] - cBb))
    }

    /**
     * Bakes a 0..1 blend intensity directly into a new CubeLut for SmoothCam export.
     */
    fun bakeIntensity(intensity: Float): CubeLut {
        val t = intensity.coerceIn(0f, 1f)
        if (t >= 0.999f) return this
        val out = FloatArray(data.size)
        val denom = (size - 1).toFloat()
        var p = 0
        for (b in 0 until size) {
            val bf = b / denom
            for (g in 0 until size) {
                val gf = g / denom
                for (r in 0 until size) {
                    val rf = r / denom
                    out[p] = (rf + (data[p] - rf) * t).coerceIn(0f, 1f)
                    out[p + 1] = (gf + (data[p + 1] - gf) * t).coerceIn(0f, 1f)
                    out[p + 2] = (bf + (data[p + 2] - bf) * t).coerceIn(0f, 1f)
                    p += 3
                }
            }
        }
        return CubeLut(size, out, title, domainMin.copyOf(), domainMax.copyOf())
    }

    /**
     * Packs RGB data into RGBA byte buffer suitable for GL_TEXTURE_3D / GL_TEXTURE_2D upload.
     */
    fun toRgbaByteBuffer(): ByteBuffer {
        val count = size * size * size
        val buffer = ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder())
        var p = 0
        for (i in 0 until count) {
            buffer.put((data[p].coerceIn(0f, 1f) * 255f).roundToInt().toByte())
            buffer.put((data[p + 1].coerceIn(0f, 1f) * 255f).roundToInt().toByte())
            buffer.put((data[p + 2].coerceIn(0f, 1f) * 255f).roundToInt().toByte())
            buffer.put(255.toByte())
            p += 3
        }
        buffer.position(0)
        return buffer
    }

    /**
     * Serializes LUT to standard Adobe .cube text format.
     */
    fun toCubeString(exportTitle: String = title): String {
        val sb = StringBuilder(size * size * size * 30 + 160)
        sb.appendLine("# Generated by LutStudio")
        sb.appendLine("TITLE \"${exportTitle.replace("\"", "'")}\"")
        sb.appendLine("LUT_3D_SIZE $size")
        sb.appendLine(
            String.format(
                Locale.US,
                "DOMAIN_MIN %.6f %.6f %.6f",
                domainMin[0], domainMin[1], domainMin[2]
            )
        )
        sb.appendLine(
            String.format(
                Locale.US,
                "DOMAIN_MAX %.6f %.6f %.6f",
                domainMax[0], domainMax[1], domainMax[2]
            )
        )
        var p = 0
        val count = size * size * size
        for (i in 0 until count) {
            sb.append(
                String.format(
                    Locale.US,
                    "%.6f %.6f %.6f\n",
                    data[p].coerceIn(0f, 1f),
                    data[p + 1].coerceIn(0f, 1f),
                    data[p + 2].coerceIn(0f, 1f)
                )
            )
            p += 3
        }
        return sb.toString()
    }

    /**
     * Resamples this 3D LUT to another supported cube size (e.g., 33/65 -> 17) using
     * tetrahedral interpolation for compact cloud cross-device distribution.
     */
    fun resampleTo(targetSize: Int): CubeLut {
        require(targetSize in MIN_GRID_SIZE..MAX_GRID_SIZE) { "Ukuran LUT tidak didukung: $targetSize." }
        if (targetSize == size) return this
        val out = FloatArray(targetSize * targetSize * targetSize * 3)
        val denom = (targetSize - 1).toFloat()
        val rgb = FloatArray(3)
        var p = 0
        for (b in 0 until targetSize) {
            val bf = b / denom
            for (g in 0 until targetSize) {
                val gf = g / denom
                for (r in 0 until targetSize) {
                    val rf = r / denom
                    sampleTetrahedral(rf, gf, bf, rgb)
                    out[p++] = rgb[0]
                    out[p++] = rgb[1]
                    out[p++] = rgb[2]
                }
            }
        }
        return CubeLut(targetSize, out, title, domainMin.copyOf(), domainMax.copyOf())
    }

    /**
     * Compact 4-decimal .cube string (~105 KB for 17^3) optimized for inline Firestore sync.
     */
    fun toCompactCubeString(exportTitle: String = title): String {
        val sb = StringBuilder(size * size * size * 22 + 120)
        sb.appendLine("TITLE \"${exportTitle.replace("\"", "'")}\"")
        sb.appendLine("LUT_3D_SIZE $size")
        var p = 0
        val count = size * size * size
        for (i in 0 until count) {
            sb.append(
                String.format(
                    Locale.US,
                    "%.4f %.4f %.4f\n",
                    data[p].coerceIn(0f, 1f),
                    data[p + 1].coerceIn(0f, 1f),
                    data[p + 2].coerceIn(0f, 1f)
                )
            )
            p += 3
        }
        return sb.toString()
    }

    companion object {
        const val MIN_GRID_SIZE = 2
        const val MAX_GRID_SIZE = 129
        val SUPPORTED_SIZES = setOf(17, 33, 65)

        fun identity(size: Int = 17, title: String = "Identity"): CubeLut {
            require(size in MIN_GRID_SIZE..MAX_GRID_SIZE)
            val data = FloatArray(size * size * size * 3)
            val denom = (size - 1).toFloat()
            var p = 0
            for (b in 0 until size) {
                val bf = b / denom
                for (g in 0 until size) {
                    val gf = g / denom
                    for (r in 0 until size) {
                        data[p++] = r / denom
                        data[p++] = gf
                        data[p++] = bf
                    }
                }
            }
            return CubeLut(size, data, title)
        }
    }
}
