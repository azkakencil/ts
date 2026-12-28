package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

@Immutable
data class HistogramData(
    val red: FloatArray,
    val green: FloatArray,
    val blue: FloatArray,
    val luma: FloatArray,
    val shadowClipPct: Float,
    val highlightClipPct: Float
) {
    val hasShadowWarning: Boolean get() = shadowClipPct >= 2.0f
    val hasHighlightWarning: Boolean get() = highlightClipPct >= 2.0f

    companion object {
        private const val BINS = 48

        suspend fun computeFrom(bitmap: Bitmap): HistogramData = withContext(Dispatchers.Default) {
            val empty = FloatArray(BINS)
            if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
                return@withContext HistogramData(empty, empty, empty, empty, 0f, 0f)
            }
            val w = bitmap.width
            val h = bitmap.height
            // Keep sampling bounded (~4,096 pixels) so it completes in ~1-2ms even on 30Hz low-spec phones
            val step = max(1, max(w, h) / 64)
            val rBins = IntArray(BINS)
            val gBins = IntArray(BINS)
            val bBins = IntArray(BINS)
            val lBins = IntArray(BINS)
            var total = 0
            var crushed = 0
            var blown = 0
            val binScale = (BINS - 1) / 255f

            val rowPixels = IntArray(w)
            var y = 0
            while (y < h) {
                bitmap.getPixels(rowPixels, 0, w, 0, y, w, 1)
                var x = 0
                while (x < w) {
                    val p = rowPixels[x]
                    val r = AndroidColor.red(p)
                    val g = AndroidColor.green(p)
                    val b = AndroidColor.blue(p)
                    val lum = (0.299f * r + 0.587f * g + 0.114f * b).roundToInt().coerceIn(0, 255)
                    rBins[(r * binScale).roundToInt()]++
                    gBins[(g * binScale).roundToInt()]++
                    bBins[(b * binScale).roundToInt()]++
                    lBins[(lum * binScale).roundToInt()]++
                    if (lum <= 6) crushed++
                    if (lum >= 249) blown++
                    total++
                    x += step
                }
                y += step
            }

            if (total == 0) {
                return@withContext HistogramData(empty, empty, empty, empty, 0f, 0f)
            }

            // Normalize ignoring extreme pure-black/white spikes slightly for better midtone readability
            var maxCount = 1
            for (i in 1 until BINS - 1) {
                if (rBins[i] > maxCount) maxCount = rBins[i]
                if (gBins[i] > maxCount) maxCount = gBins[i]
                if (bBins[i] > maxCount) maxCount = bBins[i]
                if (lBins[i] > maxCount) maxCount = lBins[i]
            }
            val invMax = 1f / maxCount.toFloat()
            val rf = FloatArray(BINS) { (rBins[it] * invMax).coerceIn(0f, 1f) }
            val gf = FloatArray(BINS) { (gBins[it] * invMax).coerceIn(0f, 1f) }
            val bf = FloatArray(BINS) { (bBins[it] * invMax).coerceIn(0f, 1f) }
            val lf = FloatArray(BINS) { (lBins[it] * invMax).coerceIn(0f, 1f) }

            HistogramData(
                red = rf,
                green = gf,
                blue = bf,
                luma = lf,
                shadowClipPct = (crushed * 100f) / total,
                highlightClipPct = (blown * 100f) / total
            )
        }
    }
}

@Composable
fun HistogramScopeCard(
    data: HistogramData,
    isIndonesian: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xCC0D1017),
        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.2f)),
        modifier = modifier
            .width(172.dp)
            .testTag("photo_editor_histogram_card")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "HISTOGRAM",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    ),
                    color = Color.White.copy(alpha = 0.78f)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "S:${data.shadowClipPct.roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = if (data.hasShadowWarning) Color(0xFF60A5FA) else Color.White.copy(alpha = 0.55f)
                    )
                    Text(
                        text = "H:${data.highlightClipPct.roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = if (data.hasHighlightWarning) Color(0xFFFF6B6B) else Color.White.copy(alpha = 0.55f)
                    )
                }
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                val w = size.width
                val h = size.height
                val bins = data.luma.size
                if (bins < 2) return@Canvas
                val dx = w / (bins - 1).toFloat()

                // Subtle vertical quartile grid lines
                for (q in 1..3) {
                    val x = w * (q / 4f)
                    drawLine(
                        color = Color.White.copy(alpha = 0.1f),
                        start = Offset(x, 0f),
                        end = Offset(x, h),
                        strokeWidth = 1f
                    )
                }

                fun drawChannel(values: FloatArray, strokeColor: Color, fillColor: Color?) {
                    val linePath = Path()
                    val fillPath = if (fillColor != null) Path() else null
                    values.forEachIndexed { idx, v ->
                        val x = idx * dx
                        val y = h - (v * (h - 2f)) - 1f
                        if (idx == 0) {
                            linePath.moveTo(x, y)
                            fillPath?.moveTo(x, h)
                            fillPath?.lineTo(x, y)
                        } else {
                            linePath.lineTo(x, y)
                            fillPath?.lineTo(x, y)
                        }
                    }
                    fillPath?.lineTo(w, h)
                    fillPath?.close()
                    if (fillPath != null && fillColor != null) {
                        drawPath(fillPath, color = fillColor)
                    }
                    drawPath(
                        linePath,
                        color = strokeColor,
                        style = Stroke(width = 1.6f, cap = StrokeCap.Round)
                    )
                }

                drawChannel(data.red, Color(0xCCF87171), Color(0x28F87171))
                drawChannel(data.green, Color(0xCC4ADE80), Color(0x244ADE80))
                drawChannel(data.blue, Color(0xCC60A5FA), Color(0x2860A5FA))
                drawChannel(data.luma, Color.White.copy(alpha = 0.85f), null)
            }

            if (data.hasHighlightWarning || data.hasShadowWarning) {
                val warningText = when {
                    data.hasHighlightWarning && data.hasShadowWarning ->
                        if (isIndonesian) "Over & underexposed" else "Clipped highs & lows"
                    data.hasHighlightWarning ->
                        if (isIndonesian) "Highlight berlebih!" else "Highlights clipped!"
                    else ->
                        if (isIndonesian) "Bayangan terlalu gelap" else "Shadows crushed"
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = if (data.hasHighlightWarning) Color(0xFFFF8A65) else Color(0xFF60A5FA),
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = warningText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = if (data.hasHighlightWarning) Color(0xFFFFAB91) else Color(0xFF93C5FD),
                        maxLines = 1
                    )
                }
            }
        }
    }
}
