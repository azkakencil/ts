package com.example.data.io

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class PhotoExportFormat(val label: String, val extension: String, val mimeType: String) {
    JPEG("JPG", ".jpg", "image/jpeg"),
    PNG("PNG", ".png", "image/png"),
    WEBP("WebP", ".webp", "image/webp")
}

enum class PhotoExportResolution(val labelId: String, val labelEn: String, val maxLongEdgePx: Int) {
    ORIGINAL("Asli", "Original", 4096),
    HD_1080P("1080p", "1080p", 1920),
    UHD_4K("4K", "4K", 3840);

    fun label(isIndonesian: Boolean): String = if (isIndonesian) labelId else labelEn
}

enum class ExportFramePreset(val labelId: String, val labelEn: String) {
    NONE("Asli", "Original"),
    FILM_BORDER("Border Film", "Film Border"),
    POLAROID("Polaroid", "Polaroid"),
    IG_4_5("IG 4:5", "IG 4:5"),
    STORY_9_16("Story 9:16", "Story 9:16");

    fun label(isIndonesian: Boolean): String = if (isIndonesian) labelId else labelEn
}

data class PhotoExportOptions(
    val format: PhotoExportFormat = PhotoExportFormat.JPEG,
    val quality: Int = 92,
    val resolution: PhotoExportResolution = PhotoExportResolution.ORIGINAL,
    val includeWatermark: Boolean = false,
    val watermarkText: String = "LutStudio",
    val framePreset: ExportFramePreset = ExportFramePreset.NONE
)

/**
 * OOM-safe image decoding (bounds check + inSampleSize + EXIF rotation) and multi-format
 * JPG / PNG / WebP export to MediaStore Pictures/LutStudio/ or Android Share Sheet.
 */
object PhotoExportManager {

    suspend fun decodeSafeBitmap(
        context: Context,
        uri: Uri,
        maxLongEdge: Int
    ): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            val safeCap = maxLongEdge.coerceIn(256, 4096)
            var sampleSize = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > safeCap * 2) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            } ?: return@runCatching null

            // Respect EXIF orientation without loading extra full copy unless rotated
            val orientation = runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    ExifInterface(stream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                } ?: ExifInterface.ORIENTATION_NORMAL
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

            val rotated = applyExifOrientation(raw, orientation)
            if (rotated !== raw) raw.recycle()

            val longEdge = maxOf(rotated.width, rotated.height)
            if (longEdge <= safeCap) {
                rotated
            } else {
                val scale = safeCap.toFloat() / longEdge.toFloat()
                val nw = (rotated.width * scale).toInt().coerceAtLeast(1)
                val nh = (rotated.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(rotated, nw, nh, true).also {
                    if (it !== rotated) rotated.recycle()
                }
            }
        }.getOrNull()
    }

    /**
     * Applies cinematic export frames (Film Border, Polaroid, IG 4:5, Story 9:16) and/or custom
     * creator watermark text off the main thread.
     */
    suspend fun applyFrameAndWatermark(
        source: Bitmap,
        framePreset: ExportFramePreset,
        includeWatermark: Boolean,
        watermarkText: String
    ): Bitmap = withContext(Dispatchers.Default) {
        if (source.isRecycled) return@withContext source
        val trimmedWm = watermarkText.trim().ifEmpty { "LutStudio" }.take(36)
        if (framePreset == ExportFramePreset.NONE && !includeWatermark) {
            return@withContext source
        }

        val sw = source.width
        val sh = source.height
        val minEdge = min(sw, sh).toFloat()

        val (outW, outH, drawLeft, drawTop, drawW, drawH, bgColor) = when (framePreset) {
            ExportFramePreset.NONE -> FrameLayout(sw, sh, 0f, 0f, sw.toFloat(), sh.toFloat(), Color.TRANSPARENT)
            ExportFramePreset.FILM_BORDER -> {
                val pad = (minEdge * 0.055f).roundToInt()
                val w = sw + pad * 2
                val h = sh + pad * 2
                FrameLayout(w, h, pad.toFloat(), pad.toFloat(), sw.toFloat(), sh.toFloat(), Color.rgb(18, 19, 23))
            }
            ExportFramePreset.POLAROID -> {
                val pad = (minEdge * 0.065f).roundToInt()
                val chin = (minEdge * 0.17f).roundToInt()
                val w = sw + pad * 2
                val h = sh + pad + chin
                FrameLayout(w, h, pad.toFloat(), pad.toFloat(), sw.toFloat(), sh.toFloat(), Color.rgb(252, 250, 246))
            }
            ExportFramePreset.IG_4_5 -> {
                val targetRatio = 4f / 5f
                val pad = (minEdge * 0.04f).roundToInt()
                val baseW = max(sw.toFloat(), sh * targetRatio)
                val baseH = baseW / targetRatio
                val w = (baseW + pad * 2).roundToInt()
                val h = (baseH + pad * 2).roundToInt()
                val scale = min((w - pad * 2f) / sw, (h - pad * 2f) / sh)
                val dw = sw * scale
                val dh = sh * scale
                FrameLayout(w, h, (w - dw) / 2f, (h - dh) / 2f, dw, dh, Color.WHITE)
            }
            ExportFramePreset.STORY_9_16 -> {
                val targetRatio = 9f / 16f
                val pad = (minEdge * 0.045f).roundToInt()
                val baseW = max(sw.toFloat(), sh * targetRatio)
                val baseH = baseW / targetRatio
                val w = (baseW + pad * 2).roundToInt()
                val h = (baseH + pad * 2).roundToInt()
                val scale = min((w - pad * 2f) / sw, (h - pad * 2f) / sh)
                val dw = sw * scale
                val dh = sh * scale
                FrameLayout(w, h, (w - dw) / 2f, (h - dh) / 2f, dw, dh, Color.rgb(12, 14, 18))
            }
        }

        // Prevent accidental OOM on huge canvas expansions (cap long edge at 4096px)
        val capScale = min(1f, 4096f / max(outW, outH).toFloat())
        val finalW = (outW * capScale).roundToInt().coerceAtLeast(1)
        val finalH = (outH * capScale).roundToInt().coerceAtLeast(1)
        val out = Bitmap.createBitmap(finalW, finalH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        if (capScale < 1f) canvas.scale(capScale, capScale)

        if (framePreset != ExportFramePreset.NONE) {
            canvas.drawColor(bgColor)
        }
        val dstRect = RectF(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH)
        canvas.drawBitmap(source, null, dstRect, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))

        // Subtle cinema edge hairlines on Film Border
        if (framePreset == ExportFramePreset.FILM_BORDER) {
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(65, 255, 255, 255)
                style = Paint.Style.STROKE
                strokeWidth = max(1.5f, minEdge * 0.0025f)
            }
            canvas.drawRect(dstRect, linePaint)
        }

        if (includeWatermark) {
            val isLightBg = framePreset == ExportFramePreset.POLAROID || framePreset == ExportFramePreset.IG_4_5
            val textSizePx = (min(outW, outH) * 0.032f).coerceIn(18f, 96f)
            val wmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.textSize = textSizePx
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                letterSpacing = 0.06f
                if (framePreset == ExportFramePreset.POLAROID) {
                    color = Color.argb(215, 34, 38, 48)
                    textAlign = Paint.Align.CENTER
                } else if (isLightBg) {
                    color = Color.argb(190, 28, 32, 42)
                    textAlign = Paint.Align.CENTER
                } else if (framePreset == ExportFramePreset.FILM_BORDER || framePreset == ExportFramePreset.STORY_9_16) {
                    color = Color.argb(200, 240, 244, 252)
                    textAlign = Paint.Align.CENTER
                } else {
                    color = Color.argb(210, 255, 255, 255)
                    textAlign = Paint.Align.RIGHT
                    setShadowLayer(textSizePx * 0.25f, 0f, textSizePx * 0.08f, Color.argb(165, 0, 0, 0))
                }
            }

            when (framePreset) {
                ExportFramePreset.POLAROID,
                ExportFramePreset.IG_4_5,
                ExportFramePreset.FILM_BORDER,
                ExportFramePreset.STORY_9_16 -> {
                    val bottomSpace = (outH - (drawTop + drawH)).coerceAtLeast(textSizePx * 1.4f)
                    val baseline = (drawTop + drawH) + (bottomSpace * 0.52f) + (textSizePx * 0.34f)
                    canvas.drawText(trimmedWm, outW / 2f, baseline.coerceAtMost(outH - textSizePx * 0.35f), wmPaint)
                }
                ExportFramePreset.NONE -> {
                    val margin = textSizePx * 0.9f
                    canvas.drawText(trimmedWm, outW - margin, outH - margin, wmPaint)
                }
            }
        }
        out
    }

    private data class FrameLayout(
        val outW: Int,
        val outH: Int,
        val drawLeft: Float,
        val drawTop: Float,
        val drawW: Float,
        val drawH: Float,
        val bgColor: Int
    )

    suspend fun saveExportToGallery(
        context: Context,
        baseName: String,
        bitmap: Bitmap,
        options: PhotoExportOptions
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = SafeFileManager.sanitizeFileName(baseName, options.format.extension)
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, options.format.mimeType)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/LutStudio")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Gagal menyimpan foto ke Galeri.")

            resolver.openOutputStream(uri)?.use { out ->
                compressBitmap(bitmap, options.format, options.quality, out)
            } ?: throw IllegalStateException("Gagal membuka file hasil ekspor.")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            uri
        }
    }

    suspend fun shareExportViaSheet(
        context: Context,
        baseName: String,
        bitmap: Bitmap,
        options: PhotoExportOptions,
        chooserTitle: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = SafeFileManager.sanitizeFileName(baseName, options.format.extension)
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, fileName)
            file.outputStream().use { out ->
                compressBitmap(bitmap, options.format, options.quality, out)
            }
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            withContext(Dispatchers.Main) {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = options.format.mimeType
                    putExtra(Intent.EXTRA_STREAM, contentUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(intent, chooserTitle).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
            }
            Unit
        }
    }

    private fun compressBitmap(
        bitmap: Bitmap,
        format: PhotoExportFormat,
        quality: Int,
        out: java.io.OutputStream
    ) {
        val q = quality.coerceIn(50, 100)
        val compressFormat = when (format) {
            PhotoExportFormat.JPEG -> Bitmap.CompressFormat.JPEG
            PhotoExportFormat.PNG -> Bitmap.CompressFormat.PNG
            PhotoExportFormat.WEBP -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
        }
        bitmap.compress(compressFormat, q, out)
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }
        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }
}
