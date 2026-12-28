package com.example.camera

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import com.example.domain.lut.CubeLut
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

data class CameraCaptureSaveResult(
    val primaryUri: Uri?,
    val secondaryUri: Uri?,
    val thumbnail: Bitmap?,
    val savedOriginal: Boolean,
    val savedLut: Boolean,
    val lowStorage: Boolean = false
)

private data class OpticalExifSnapshot(
    val make: String?,
    val model: String?,
    val dateTime: String?,
    val dateTimeOriginal: String?,
    val subSecTime: String?,
    val focalLength: String?,
    val fNumber: String?,
    val exposureTime: String?,
    val isoSpeed: String?
)

/**
 * Zero-permission MediaStore saver for ultra-detailed JPEG (quality 100) / HEIF photos
 * and real-time LUT-graded MP4 videos into Pictures/LutStudio & Movies/LutStudio.
 * Uses streaming row-strip buffers (~2 MB scratch instead of full-frame IntArrays) to prevent
 * OOM and GC freezes even on very high megapixel sensors.
 */
object CameraMediaSaver {

    private const val MIN_REQUIRED_BYTES = 32L * 1024L * 1024L
    private const val STRIP_ROWS = 128

    fun hasAvailableStorage(context: Context): Boolean {
        return runCatching {
            val dir = context.filesDir ?: Environment.getDataDirectory()
            val stat = StatFs(dir.path)
            stat.availableBytes >= MIN_REQUIRED_BYTES
        }.getOrDefault(true)
    }

    private fun timestamp(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())

    /**
     * Saves captured frame according to [saveMode] and [photoFormat] (JPEG quality 100 or HEIF).
     * Applies skin-safe luminance micro-detail enhancement when [ultraDetailClarity] is enabled
     * without artificial pixel upscaling or heavy RAM spikes.
     */
    suspend fun saveCapturedPhoto(
        context: Context,
        jpegBytes: ByteArray,
        lut: CubeLut?,
        lutIntensity: Float,
        skinToneProtection: Boolean,
        saveMode: CameraSaveMode,
        aspectRatio: CameraAspectRatio,
        fullViewportAspect: Float,
        photoFormat: CameraPhotoFormat,
        isFrontMirrored: Boolean,
        nightToneBoost: Float = 0f,
        hdrToneBoost: Float = 0f,
        ultraDetailClarity: Boolean = true
    ): CameraCaptureSaveResult = withContext(Dispatchers.IO) {
        if (!hasAvailableStorage(context)) {
            return@withContext CameraCaptureSaveResult(
                primaryUri = null,
                secondaryUri = null,
                thumbnail = null,
                savedOriginal = false,
                savedLut = false,
                lowStorage = true
            )
        }

        val stamp = timestamp()
        val hasLut = lut != null && lutIntensity > 0.005f
        val shouldSaveOriginal = saveMode == CameraSaveMode.ORIGINAL_ONLY ||
            saveMode == CameraSaveMode.LUT_AND_ORIGINAL ||
            !hasLut
        val shouldSaveLut = hasLut && (saveMode == CameraSaveMode.LUT_ONLY ||
            saveMode == CameraSaveMode.LUT_AND_ORIGINAL)

        var origUri: Uri? = null
        var lutUri: Uri? = null

        val orientation = readExifOrientation(jpegBytes)
        val exifSnapshot = readOpticalExifSnapshot(jpegBytes)

        val canFastWriteRawBytes = shouldSaveOriginal &&
            !shouldSaveLut &&
            !ultraDetailClarity &&
            photoFormat == CameraPhotoFormat.JPEG &&
            aspectRatio == CameraAspectRatio.RATIO_4_3 &&
            !isFrontMirrored &&
            nightToneBoost <= 0.01f &&
            hdrToneBoost <= 0.01f

        if (canFastWriteRawBytes) {
            origUri = writeJpegBytesToGallery(context, "LUTSTUDIO_${stamp}_ORIG.jpg", jpegBytes)
            val thumb = decodeOrientedBitmap(
                jpegBytes = jpegBytes,
                orientation = orientation,
                isFrontMirrored = isFrontMirrored,
                maxLongEdge = 320,
                requireMutable = false
            )
            return@withContext CameraCaptureSaveResult(
                primaryUri = origUri,
                secondaryUri = null,
                thumbnail = thumb,
                savedOriginal = origUri != null,
                savedLut = false,
                lowStorage = false
            )
        }

        val rawRotated = decodeOrientedBitmap(
            jpegBytes = jpegBytes,
            orientation = orientation,
            isFrontMirrored = isFrontMirrored,
            maxLongEdge = 8192,
            requireMutable = true
        )
        val rawFramed = rawRotated?.let {
            applyAspectRatioCropIfNeeded(it, aspectRatio, fullViewportAspect)
        }
        if (rawFramed !== rawRotated && rawRotated != null && !rawRotated.isRecycled) {
            rawRotated.recycle()
        }
        val framedBitmap = rawFramed?.let { ensureMutableArgb8888(it) }

        if (framedBitmap != null) {
            withContext(Dispatchers.Default) {
                if (nightToneBoost > 0.01f || hdrToneBoost > 0.01f) {
                    applySoftwareToneAssistInPlace(framedBitmap, nightToneBoost, hdrToneBoost)
                }
                if (ultraDetailClarity) {
                    applyUltraDetailOpticalInPlace(
                        bitmap = framedBitmap,
                        strength = 0.72f,
                        skinProtection = skinToneProtection
                    )
                }
            }
        }

        if (shouldSaveOriginal) {
            origUri = if (framedBitmap != null) {
                writeImageBitmapToGallery(
                    context = context,
                    baseName = "LUTSTUDIO_${stamp}_ORIG",
                    bitmap = framedBitmap,
                    format = photoFormat,
                    exifSnapshot = exifSnapshot
                )
            } else {
                writeJpegBytesToGallery(context, "LUTSTUDIO_${stamp}_ORIG.jpg", jpegBytes)
            }
        }

        if (framedBitmap != null && shouldSaveLut && lut != null) {
            withContext(Dispatchers.Default) {
                applyCubeLutInPlace(
                    bitmap = framedBitmap,
                    lut = lut,
                    intensity = lutIntensity,
                    skinToneProtection = skinToneProtection
                )
            }
            lutUri = writeImageBitmapToGallery(
                context = context,
                baseName = "LUTSTUDIO_${stamp}_LUT",
                bitmap = framedBitmap,
                format = photoFormat,
                exifSnapshot = exifSnapshot
            )
        }

        val thumb = framedBitmap?.let { createCompactThumbnail(it, 240) }
        if (framedBitmap != null && !framedBitmap.isRecycled) {
            framedBitmap.recycle()
        }

        CameraCaptureSaveResult(
            primaryUri = lutUri ?: origUri,
            secondaryUri = if (lutUri != null) origUri else null,
            thumbnail = thumb,
            savedOriginal = origUri != null,
            savedLut = lutUri != null,
            lowStorage = false
        )
    }

    suspend fun saveRecordedVideo(
        context: Context,
        tempMp4File: File
    ): Pair<Uri?, Bitmap?> = withContext(Dispatchers.IO) {
        if (!tempMp4File.exists() || tempMp4File.length() == 0L || !hasAvailableStorage(context)) {
            return@withContext null to null
        }
        val displayName = "LUTSTUDIO_${timestamp()}.mp4"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/LutStudio")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val uri = runCatching {
            resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
        }.getOrNull() ?: return@withContext null to null

        val ok = runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(tempMp4File).use { input ->
                    input.copyTo(out)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val doneValues = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                resolver.update(uri, doneValues, null, null)
            }
            true
        }.getOrDefault(false)

        if (!ok) {
            runCatching { resolver.delete(uri, null, null) }
            return@withContext null to null
        }

        val thumb = runCatching {
            val retriever = android.media.MediaMetadataRetriever()
            retriever.setDataSource(tempMp4File.absolutePath)
            val frame = retriever.getFrameAtTime(0L)
            retriever.release()
            frame?.let { createCompactThumbnail(it, 240).also { t -> if (t !== frame) frame.recycle() } }
        }.getOrNull()

        runCatching { tempMp4File.delete() }
        uri to thumb
    }

    suspend fun saveLivePhotoClip(
        context: Context,
        stillUris: List<Uri>,
        tempMp4File: File,
        keyOffsetMs: Long = 1500L
    ): String? = withContext(Dispatchers.IO) {
        if (stillUris.isEmpty() || !tempMp4File.exists() || tempMp4File.length() == 0L) {
            runCatching { tempMp4File.delete() }
            return@withContext null
        }
        val dir = File(context.filesDir, "live_photos").apply { mkdirs() }
        val dest = File(dir, "LIVE_${timestamp()}.mp4")
        val copied = runCatching {
            tempMp4File.copyTo(dest, overwrite = true)
            true
        }.getOrDefault(false)
        runCatching { tempMp4File.delete() }
        if (!copied || !dest.exists() || dest.length() == 0L) {
            runCatching { dest.delete() }
            return@withContext null
        }
        stillUris.forEach { uri ->
            CameraGalleryRepository.linkLivePhotoClip(context, uri, dest.absolutePath, keyOffsetMs)
        }
        dest.absolutePath
    }

    private fun readExifOrientation(bytes: ByteArray): Int = runCatching {
        ByteArrayInputStream(bytes).use { stream ->
            ExifInterface(stream).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    private fun readOpticalExifSnapshot(bytes: ByteArray): OpticalExifSnapshot? = runCatching {
        ByteArrayInputStream(bytes).use { stream ->
            val exif = ExifInterface(stream)
            OpticalExifSnapshot(
                make = exif.getAttribute(ExifInterface.TAG_MAKE),
                model = exif.getAttribute(ExifInterface.TAG_MODEL),
                dateTime = exif.getAttribute(ExifInterface.TAG_DATETIME),
                dateTimeOriginal = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL),
                subSecTime = exif.getAttribute(ExifInterface.TAG_SUBSEC_TIME),
                focalLength = exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH),
                fNumber = exif.getAttribute(ExifInterface.TAG_F_NUMBER),
                exposureTime = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME),
                isoSpeed = @Suppress("DEPRECATION") exif.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS)
            )
        }
    }.getOrNull()

    private fun copyOpticalExifToUri(context: Context, uri: Uri, snap: OpticalExifSnapshot?) {
        if (snap == null) return
        runCatching {
            context.contentResolver.openFileDescriptor(uri, "rw")?.use { pfd ->
                val exif = ExifInterface(pfd.fileDescriptor)
                snap.make?.let { exif.setAttribute(ExifInterface.TAG_MAKE, it) }
                snap.model?.let { exif.setAttribute(ExifInterface.TAG_MODEL, it) }
                snap.dateTime?.let { exif.setAttribute(ExifInterface.TAG_DATETIME, it) }
                snap.dateTimeOriginal?.let { exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, it) }
                snap.subSecTime?.let { exif.setAttribute(ExifInterface.TAG_SUBSEC_TIME, it) }
                snap.focalLength?.let { exif.setAttribute(ExifInterface.TAG_FOCAL_LENGTH, it) }
                snap.fNumber?.let { exif.setAttribute(ExifInterface.TAG_F_NUMBER, it) }
                snap.exposureTime?.let { exif.setAttribute(ExifInterface.TAG_EXPOSURE_TIME, it) }
                snap.isoSpeed?.let { @Suppress("DEPRECATION") exif.setAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS, it) }
                exif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
                exif.saveAttributes()
            }
        }
    }

    private fun ensureMutableArgb8888(bitmap: Bitmap): Bitmap {
        if (bitmap.isMutable && bitmap.config == Bitmap.Config.ARGB_8888) return bitmap
        val copy = bitmap.copy(Bitmap.Config.ARGB_8888, true)
        if (copy != null && copy !== bitmap && !bitmap.isRecycled) {
            bitmap.recycle()
        }
        return copy ?: bitmap
    }

    private fun decodeOrientedBitmap(
        jpegBytes: ByteArray,
        orientation: Int,
        isFrontMirrored: Boolean,
        maxLongEdge: Int,
        requireMutable: Boolean
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, bounds)
        var sampleSize = 1
        val longEdge = maxOf(bounds.outWidth, bounds.outHeight)
        while (longEdge / sampleSize > maxLongEdge) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = requireMutable
        }
        val decoded = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, opts) ?: return null

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        }
        if (isFrontMirrored) {
            matrix.postScale(-1f, 1f)
        }
        if (matrix.isIdentity) return decoded
        val transformed = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (transformed !== decoded) decoded.recycle()
        return transformed
    }

    private fun applyAspectRatioCropIfNeeded(
        source: Bitmap,
        ratio: CameraAspectRatio,
        fullViewportAspect: Float
    ): Bitmap {
        if (ratio == CameraAspectRatio.RATIO_4_3) return source
        val isPortrait = source.height >= source.width
        val targetAspect = when (ratio) {
            CameraAspectRatio.RATIO_FULL -> {
                val safeFull = fullViewportAspect.coerceIn(0.40f, 0.72f)
                if (isPortrait) safeFull else (1f / safeFull)
            }
            else -> if (isPortrait) {
                ratio.widthRatio.toFloat() / ratio.heightRatio.toFloat()
            } else {
                ratio.heightRatio.toFloat() / ratio.widthRatio.toFloat()
            }
        }
        val currentAspect = source.width.toFloat() / source.height.toFloat()
        if (abs(currentAspect - targetAspect) < 0.03f) return source

        val cropW: Int
        val cropH: Int
        if (currentAspect > targetAspect) {
            cropH = source.height
            cropW = (cropH * targetAspect).toInt().coerceIn(1, source.width)
        } else {
            cropW = source.width
            cropH = (cropW / targetAspect).toInt().coerceIn(1, source.height)
        }
        val x = (source.width - cropW) / 2
        val y = (source.height - cropH) / 2
        return Bitmap.createBitmap(source, x, y, cropW, cropH)
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun computeSkinWeight(r: Float, g: Float, b: Float): Float {
        val mx = maxOf(r, maxOf(g, b))
        val mn = minOf(r, minOf(g, b))
        val chroma = mx - mn
        val luma = 0.299f * r + 0.587f * g + 0.114f * b
        val warmOrder = smoothstep(0f, 0.08f, r - g) * smoothstep(0f, 0.06f, g - b)
        val chromaGate = smoothstep(0.04f, 0.12f, chroma) * (1f - smoothstep(0.45f, 0.68f, chroma))
        val lumaGate = smoothstep(0.12f, 0.25f, luma) * (1f - smoothstep(0.85f, 0.96f, luma))
        return (warmOrder * chromaGate * lumaGate).coerceIn(0f, 1f)
    }

    /**
     * Streaming 3-row luminance micro-detail & optical acutance pass.
     * Enhances fine texture (eyes, hair, foliage, architecture) with skin-tone protection
     * and noise-coring so photos achieve crisp 120MP-grade optical clarity using < 2.5 MB scratch RAM.
     */
    private fun applyUltraDetailOpticalInPlace(
        bitmap: Bitmap,
        strength: Float,
        skinProtection: Boolean
    ) {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 8 || h < 8 || strength <= 0.01f) return

        val inv255 = 1f / 255f
        val rowPx = IntArray(w)
        val outStrip = IntArray(w * minOf(STRIP_ROWS, h))
        var prevLuma = FloatArray(w)
        var currLuma = FloatArray(w)
        var nextLuma = FloatArray(w)

        // Seed row 0 into currLuma and prevLuma
        bitmap.getPixels(rowPx, 0, w, 0, 0, w, 1)
        for (x in 0 until w) {
            val c = rowPx[x]
            val l = (0.299f * ((c ushr 16) and 0xFF) +
                0.587f * ((c ushr 8) and 0xFF) +
                0.114f * (c and 0xFF)) * inv255
            currLuma[x] = l
            prevLuma[x] = l
        }

        var stripStartY = 0
        while (stripStartY < h) {
            val rowsInStrip = minOf(STRIP_ROWS, h - stripStartY)
            bitmap.getPixels(outStrip, 0, w, 0, stripStartY, w, rowsInStrip)

            for (localY in 0 until rowsInStrip) {
                val y = stripStartY + localY
                val rowOff = localY * w

                if (y + 1 < h) {
                    if (localY + 1 < rowsInStrip) {
                        val nextOff = (localY + 1) * w
                        for (x in 0 until w) {
                            val c = outStrip[nextOff + x]
                            nextLuma[x] = (0.299f * ((c ushr 16) and 0xFF) +
                                0.587f * ((c ushr 8) and 0xFF) +
                                0.114f * (c and 0xFF)) * inv255
                        }
                    } else {
                        bitmap.getPixels(rowPx, 0, w, 0, y + 1, w, 1)
                        for (x in 0 until w) {
                            val c = rowPx[x]
                            nextLuma[x] = (0.299f * ((c ushr 16) and 0xFF) +
                                0.587f * ((c ushr 8) and 0xFF) +
                                0.114f * (c and 0xFF)) * inv255
                        }
                    }
                } else {
                    System.arraycopy(currLuma, 0, nextLuma, 0, w)
                }

                for (x in 1 until w - 1) {
                    val centerL = currLuma[x]
                    val blur = (prevLuma[x - 1] + 2f * prevLuma[x] + prevLuma[x + 1] +
                        2f * currLuma[x - 1] + 4f * centerL + 2f * currLuma[x + 1] +
                        nextLuma[x - 1] + 2f * nextLuma[x] + nextLuma[x + 1]) * 0.0625f
                    val hp = centerL - blur
                    val absHp = abs(hp)
                    if (absHp < 0.004f) continue

                    // Soft-knee noise coring keeps flat surfaces & shadows smooth
                    val cored = if (absHp < 0.011f) hp * 0.25f else hp
                    val toneGate = smoothstep(0.03f, 0.12f, centerL) * (1f - smoothstep(0.88f, 0.98f, centerL))
                    if (toneGate <= 0.01f) continue

                    val c = outStrip[rowOff + x]
                    val a = c ushr 24
                    val r = ((c ushr 16) and 0xFF) * inv255
                    val g = ((c ushr 8) and 0xFF) * inv255
                    val b = (c and 0xFF) * inv255

                    val skinAtten = if (skinProtection) {
                        1f - 0.72f * computeSkinWeight(r, g, b)
                    } else {
                        1f
                    }
                    val delta = (cored * strength * toneGate * skinAtten).coerceIn(-0.095f, 0.095f)
                    val nr = ((r + delta) * 255f).toInt().coerceIn(0, 255)
                    val ng = ((g + delta) * 255f).toInt().coerceIn(0, 255)
                    val nb = ((b + delta) * 255f).toInt().coerceIn(0, 255)
                    outStrip[rowOff + x] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
                }

                // Rotate row references without allocations
                val tmp = prevLuma
                prevLuma = currLuma
                currLuma = nextLuma
                nextLuma = tmp
            }

            bitmap.setPixels(outStrip, 0, w, 0, stripStartY, w, rowsInStrip)
            stripStartY += rowsInStrip
        }
    }

    private fun applyCubeLutInPlace(
        bitmap: Bitmap,
        lut: CubeLut,
        intensity: Float,
        skinToneProtection: Boolean
    ) {
        val w = bitmap.width
        val h = bitmap.height
        val strip = IntArray(w * minOf(STRIP_ROWS, h))
        val baseT = intensity.coerceIn(0f, 1f)
        val rgb = FloatArray(3)
        val inv255 = 1f / 255f

        var y = 0
        while (y < h) {
            val rows = minOf(STRIP_ROWS, h - y)
            bitmap.getPixels(strip, 0, w, 0, y, w, rows)
            val count = w * rows
            for (i in 0 until count) {
                val c = strip[i]
                val a = c ushr 24
                val r = ((c ushr 16) and 0xFF) * inv255
                val g = ((c ushr 8) and 0xFF) * inv255
                val b = (c and 0xFF) * inv255
                lut.sampleTetrahedral(r, g, b, rgb)
                val effT = if (skinToneProtection) {
                    baseT * (1f - 0.55f * computeSkinWeight(r, g, b))
                } else {
                    baseT
                }
                val nr = ((r + (rgb[0] - r) * effT) * 255f).toInt().coerceIn(0, 255)
                val ng = ((g + (rgb[1] - g) * effT) * 255f).toInt().coerceIn(0, 255)
                val nb = ((b + (rgb[2] - b) * effT) * 255f).toInt().coerceIn(0, 255)
                strip[i] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
            }
            bitmap.setPixels(strip, 0, w, 0, y, w, rows)
            y += rows
        }
    }

    private fun applySoftwareToneAssistInPlace(
        bitmap: Bitmap,
        nightAmt: Float,
        hdrAmt: Float
    ) {
        val w = bitmap.width
        val h = bitmap.height
        val strip = IntArray(w * minOf(STRIP_ROWS, h))
        val inv255 = 1f / 255f

        var y = 0
        while (y < h) {
            val rows = minOf(STRIP_ROWS, h - y)
            bitmap.getPixels(strip, 0, w, 0, y, w, rows)
            val count = w * rows
            for (i in 0 until count) {
                val c = strip[i]
                val a = c ushr 24
                var r = ((c ushr 16) and 0xFF) * inv255
                var g = ((c ushr 8) and 0xFF) * inv255
                var b = (c and 0xFF) * inv255
                if (nightAmt > 0.01f) {
                    val mixT = (nightAmt * 0.75f).coerceIn(0f, 1f)
                    val lr = (Math.pow(r.toDouble(), 0.76).toFloat() * 1.06f).coerceIn(0f, 1f)
                    val lg = (Math.pow(g.toDouble(), 0.76).toFloat() * 1.06f).coerceIn(0f, 1f)
                    val lb = (Math.pow(b.toDouble(), 0.76).toFloat() * 1.06f).coerceIn(0f, 1f)
                    r += (lr - r) * mixT
                    g += (lg - g) * mixT
                    b += (lb - b) * mixT
                }
                if (hdrAmt > 0.01f) {
                    val luma = 0.299f * r + 0.587f * g + 0.114f * b
                    val shadowLift = (1f - smoothstep(0f, 0.45f, luma)) * 0.14f
                    val highlightPull = smoothstep(0.68f, 1f, luma) * 0.10f
                    val delta = (shadowLift - highlightPull) * hdrAmt
                    r = (r + delta).coerceIn(0f, 1f)
                    g = (g + delta).coerceIn(0f, 1f)
                    b = (b + delta).coerceIn(0f, 1f)
                }
                val nr = (r * 255f).toInt().coerceIn(0, 255)
                val ng = (g * 255f).toInt().coerceIn(0, 255)
                val nb = (b * 255f).toInt().coerceIn(0, 255)
                strip[i] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
            }
            bitmap.setPixels(strip, 0, w, 0, y, w, rows)
            y += rows
        }
    }

    private fun writeImageBitmapToGallery(
        context: Context,
        baseName: String,
        bitmap: Bitmap,
        format: CameraPhotoFormat,
        exifSnapshot: OpticalExifSnapshot?
    ): Uri? {
        if (format == CameraPhotoFormat.HEIF && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val heicUri = tryWriteBitmapAsHeic(context, "$baseName.heic", bitmap)
            if (heicUri != null) return heicUri
        }
        val uri = writeBitmapToGallery(context, "$baseName.jpg", bitmap, 100)
        if (uri != null) {
            copyOpticalExifToUri(context, uri, exifSnapshot)
        }
        return uri
    }

    private fun tryWriteBitmapAsHeic(
        context: Context,
        displayName: String,
        bitmap: Bitmap
    ): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        val tempFile = File(context.cacheDir, "tmp_${System.nanoTime()}.heic")
        val evenW = (bitmap.width / 2) * 2
        val evenH = (bitmap.height / 2) * 2
        if (evenW < 16 || evenH < 16) return null

        val encodedOk = runCatching {
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_IMAGE_ANDROID_HEIC, evenW, evenH).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, ((evenW.toLong() * evenH.toLong()) * 4L).coerceIn(4_000_000L, 45_000_000L).toInt())
                setInteger(MediaFormat.KEY_FRAME_RATE, 1)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 0)
            }
            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_IMAGE_ANDROID_HEIC)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = codec.createInputSurface()
            codec.start()

            val canvas: Canvas = surface.lockHardwareCanvas()
            canvas.drawBitmap(bitmap, 0f, 0f, null)
            surface.unlockCanvasAndPost(canvas)
            codec.signalEndOfInputStream()

            val muxer = MediaMuxer(tempFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_HEIF)
            var track = -1
            var started = false
            var samplesWritten = 0
            val info = MediaCodec.BufferInfo()
            var tryAgainCount = 0
            while (true) {
                val idx = codec.dequeueOutputBuffer(info, 250_000L)
                if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    started = true
                    tryAgainCount = 0
                } else if (idx >= 0) {
                    tryAgainCount = 0
                    val buf = codec.getOutputBuffer(idx)
                    if (started && buf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        muxer.writeSampleData(track, buf, info)
                        samplesWritten++
                    }
                    codec.releaseOutputBuffer(idx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                } else if (idx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    tryAgainCount++
                    if (tryAgainCount > 6) break
                }
            }
            codec.stop()
            codec.release()
            surface.release()
            if (started && samplesWritten > 0) muxer.stop()
            muxer.release()
            samplesWritten > 0 && tempFile.exists() && tempFile.length() > 0L
        }.getOrDefault(false)

        if (!encodedOk) {
            runCatching { tempFile.delete() }
            return null
        }

        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/heic")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/LutStudio")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = runCatching {
            resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        }.getOrNull() ?: run {
            runCatching { tempFile.delete() }
            return null
        }

        val copied = runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(tempFile).use { input -> input.copyTo(out) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            }
            true
        }.getOrDefault(false)

        runCatching { tempFile.delete() }
        if (!copied) {
            runCatching { resolver.delete(uri, null, null) }
            return null
        }
        return uri
    }

    private fun writeBitmapToGallery(
        context: Context,
        displayName: String,
        bitmap: Bitmap,
        quality: Int
    ): Uri? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/LutStudio")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = runCatching {
            resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        }.getOrNull() ?: return null

        val ok = runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            } ?: false
        }.getOrDefault(false)

        if (!ok) {
            runCatching { resolver.delete(uri, null, null) }
            return null
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                resolver.update(
                    uri,
                    ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
                    null,
                    null
                )
            }
        }
        return uri
    }

    private fun writeJpegBytesToGallery(
        context: Context,
        displayName: String,
        jpegBytes: ByteArray
    ): Uri? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/LutStudio")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = runCatching {
            resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        }.getOrNull() ?: return null

        val ok = runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                out.write(jpegBytes)
                out.flush()
            } != null
        }.getOrDefault(false)

        if (!ok) {
            runCatching { resolver.delete(uri, null, null) }
            return null
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                resolver.update(
                    uri,
                    ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
                    null,
                    null
                )
            }
        }
        return uri
    }

    private fun createCompactThumbnail(source: Bitmap, maxEdge: Int): Bitmap {
        val longEdge = maxOf(source.width, source.height)
        if (longEdge <= maxEdge) return source.copy(Bitmap.Config.ARGB_8888, false)
        val scale = maxEdge.toFloat() / longEdge.toFloat()
        val w = (source.width * scale).toInt().coerceAtLeast(1)
        val h = (source.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, w, h, true)
    }
}

