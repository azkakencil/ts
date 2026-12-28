package com.example.camera

import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class CameraGalleryFilter {
    ALL,
    PHOTOS,
    VIDEOS,
    FAVORITES,
    LUT_RESULTS
}

data class CameraGalleryItem(
    val uri: Uri,
    val displayName: String,
    val isVideo: Boolean,
    val dateAddedMillis: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val mimeType: String,
    val durationMs: Long = 0L,
    val isLutResult: Boolean = false,
    val isFavorite: Boolean = false,
    val liveVideoPath: String? = null,
    val liveKeyOffsetMs: Long = 1500L
) {
    val isLivePhoto: Boolean get() = !isVideo && !liveVideoPath.isNullOrBlank()
}

data class CameraGalleryExifInfo(
    val resolutionLabel: String,
    val fileSizeLabel: String,
    val dateLabel: String,
    val formatLabel: String,
    val cameraModel: String?,
    val focalLength: String?,
    val aperture: String?,
    val shutterSpeed: String?,
    val iso: String?
)

sealed class DeleteMediaResult {
    data object Deleted : DeleteMediaResult()
    data class NeedsUserPermission(val intentSender: IntentSender) : DeleteMediaResult()
    data object Failed : DeleteMediaResult()
}

/**
 * Zero-permission MediaStore reader & action repository for photos/videos created by LutStudio.
 * Persists user favorites in SharedPreferences so zero broad storage permissions are needed.
 */
object CameraGalleryRepository {

    private const val PREFS_NAME = "lutstudio_camera_gallery_prefs"
    private const val KEY_FAVORITES = "favorite_uris"
    private const val KEY_LIVE_PREFIX = "live_clip_"
    private const val KEY_LIVE_OFFSET_PREFIX = "live_offset_"

    fun getFavoriteUris(context: Context): Set<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getStringSet(KEY_FAVORITES, emptySet())?.toSet() ?: emptySet()
    }

    fun toggleFavorite(context: Context, uri: Uri): Set<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = prefs.getStringSet(KEY_FAVORITES, emptySet())?.toMutableSet() ?: mutableSetOf()
        val key = uri.toString()
        if (!current.add(key)) {
            current.remove(key)
        }
        prefs.edit().putStringSet(KEY_FAVORITES, current).apply()
        return current
    }

    fun linkLivePhotoClip(
        context: Context,
        stillUri: Uri,
        liveVideoPath: String,
        keyOffsetMs: Long = 1500L
    ) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_LIVE_PREFIX + stillUri.toString(), liveVideoPath)
            .putLong(KEY_LIVE_OFFSET_PREFIX + stillUri.toString(), keyOffsetMs.coerceAtLeast(0L))
            .apply()
    }

    fun getLivePhotoPath(context: Context, stillUri: Uri): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val path = prefs.getString(KEY_LIVE_PREFIX + stillUri.toString(), null) ?: return null
        val file = java.io.File(path)
        return if (file.exists() && file.length() > 0L) path else null
    }

    fun getLivePhotoKeyOffsetMs(context: Context, stillUri: Uri): Long {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getLong(KEY_LIVE_OFFSET_PREFIX + stillUri.toString(), 1500L)
    }

    private fun removeLivePhotoClip(context: Context, stillUri: Uri) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = KEY_LIVE_PREFIX + stillUri.toString()
        val offKey = KEY_LIVE_OFFSET_PREFIX + stillUri.toString()
        val path = prefs.getString(key, null)
        prefs.edit().remove(key).remove(offKey).apply()
        if (!path.isNullOrBlank()) {
            // Only delete underlying file if no other saved URI references it
            val stillInUse = prefs.all.any { (k, v) -> k.startsWith(KEY_LIVE_PREFIX) && v == path }
            if (!stillInUse) {
                runCatching { java.io.File(path).delete() }
            }
        }
    }

    suspend fun loadItems(context: Context): List<CameraGalleryItem> = withContext(Dispatchers.IO) {
        val favs = getFavoriteUris(context)
        val resolver = context.contentResolver
        val items = mutableListOf<CameraGalleryItem>()

        fun queryCollection(uri: Uri, isVideo: Boolean) {
            val proj = buildList {
                add(MediaStore.MediaColumns._ID)
                add(MediaStore.MediaColumns.DISPLAY_NAME)
                add(MediaStore.MediaColumns.DATE_ADDED)
                add(MediaStore.MediaColumns.SIZE)
                add(MediaStore.MediaColumns.WIDTH)
                add(MediaStore.MediaColumns.HEIGHT)
                add(MediaStore.MediaColumns.MIME_TYPE)
                if (isVideo) add(MediaStore.Video.Media.DURATION)
            }.toTypedArray()

            val selection: String
            val selectionArgs: Array<String>
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? OR ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?"
                selectionArgs = arrayOf("%LutStudio%", "LUTSTUDIO_%")
            } else {
                selection = "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?"
                selectionArgs = arrayOf("LUTSTUDIO_%")
            }

            runCatching {
                resolver.query(
                    uri,
                    proj,
                    selection,
                    selectionArgs,
                    "${MediaStore.MediaColumns.DATE_ADDED} DESC"
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                    val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                    val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                    val wIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
                    val hIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
                    val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                    val durIdx = if (isVideo) cursor.getColumnIndex(MediaStore.Video.Media.DURATION) else -1

                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idIdx)
                        val name = cursor.getString(nameIdx) ?: continue
                        val size = cursor.getLong(sizeIdx)
                        if (size <= 0L) continue
                        val itemUri = ContentUris.withAppendedId(uri, id)
                        val dateSec = cursor.getLong(dateIdx)
                        val mime = cursor.getString(mimeIdx) ?: if (isVideo) "video/mp4" else "image/jpeg"
                        val duration = if (durIdx >= 0) cursor.getLong(durIdx) else 0L
                        val isLut = name.contains("_LUT", ignoreCase = true) || isVideo
                        val livePath = if (!isVideo) getLivePhotoPath(context, itemUri) else null
                        val liveOffset = if (livePath != null) getLivePhotoKeyOffsetMs(context, itemUri) else 0L
                        items.add(
                            CameraGalleryItem(
                                uri = itemUri,
                                displayName = name,
                                isVideo = isVideo,
                                dateAddedMillis = dateSec * 1000L,
                                sizeBytes = size,
                                width = cursor.getInt(wIdx),
                                height = cursor.getInt(hIdx),
                                mimeType = mime,
                                durationMs = duration,
                                isLutResult = isLut,
                                isFavorite = favs.contains(itemUri.toString()),
                                liveVideoPath = livePath,
                                liveKeyOffsetMs = liveOffset
                            )
                        )
                    }
                }
            }
        }

        queryCollection(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, isVideo = false)
        queryCollection(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, isVideo = true)

        items.sortedByDescending { it.dateAddedMillis }
    }

    suspend fun readExifInfo(
        context: Context,
        item: CameraGalleryItem
    ): CameraGalleryExifInfo = withContext(Dispatchers.IO) {
        val dateFmt = SimpleDateFormat("dd MMM yyyy · HH:mm", Locale.getDefault())
        val sizeMb = item.sizeBytes / (1024.0 * 1024.0)
        val sizeStr = if (sizeMb >= 1.0) {
            String.format(Locale.US, "%.2f MB", sizeMb)
        } else {
            "${(item.sizeBytes / 1024L).coerceAtLeast(1L)} KB"
        }
        val resLabel = if (item.width > 0 && item.height > 0) "${item.width} × ${item.height}" else "—"
        val fmtLabel = when {
            item.isVideo -> "MP4 (H.264)"
            item.mimeType.contains("heic", ignoreCase = true) || item.displayName.endsWith(".heic", true) -> "HEIF"
            else -> "JPEG 100"
        }

        if (item.isVideo) {
            return@withContext CameraGalleryExifInfo(
                resolutionLabel = resLabel,
                fileSizeLabel = sizeStr,
                dateLabel = dateFmt.format(Date(item.dateAddedMillis)),
                formatLabel = fmtLabel,
                cameraModel = Build.MODEL,
                focalLength = null,
                aperture = null,
                shutterSpeed = null,
                iso = null
            )
        }

        var model: String? = null
        var focal: String? = null
        var aperture: String? = null
        var shutter: String? = null
        var iso: String? = null

        runCatching {
            context.contentResolver.openInputStream(item.uri)?.use { stream ->
                val exif = ExifInterface(stream)
                model = exif.getAttribute(ExifInterface.TAG_MODEL) ?: Build.MODEL
                exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, -1.0).takeIf { it > 0.0 }?.let {
                    focal = String.format(Locale.US, "%.1f mm", it)
                }
                exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, -1.0).takeIf { it > 0.0 }?.let {
                    aperture = String.format(Locale.US, "f/%.1f", it)
                }
                exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, -1.0).takeIf { it > 0.0 }?.let { sec ->
                    shutter = if (sec < 1.0) "1/${kotlin.math.round(1.0 / sec).toInt()}s" else String.format(Locale.US, "%.1fs", sec)
                }
                iso = (exif.getAttribute("PhotographicSensitivity")
                    ?: exif.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS))?.let { "ISO $it" }
            }
        }

        CameraGalleryExifInfo(
            resolutionLabel = resLabel,
            fileSizeLabel = sizeStr,
            dateLabel = dateFmt.format(Date(item.dateAddedMillis)),
            formatLabel = fmtLabel,
            cameraModel = model ?: Build.MODEL,
            focalLength = focal,
            aperture = aperture,
            shutterSpeed = shutter,
            iso = iso
        )
    }

    fun shareMedia(context: Context, item: CameraGalleryItem, chooserTitle: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = item.mimeType
            putExtra(Intent.EXTRA_STREAM, item.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, chooserTitle))
        }
    }

    fun shareLiveVideo(context: Context, livePath: String, chooserTitle: String) {
        val file = java.io.File(livePath)
        if (!file.exists()) return
        val contentUri = runCatching {
            androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
        }.getOrNull() ?: return
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, chooserTitle))
        }
    }

    suspend fun exportLiveClipAsVideo(context: Context, livePath: String): Uri? = withContext(Dispatchers.IO) {
        val src = java.io.File(livePath)
        if (!src.exists() || src.length() == 0L) return@withContext null
        val displayName = "LUTSTUDIO_LIVE_${System.currentTimeMillis()}.mp4"
        val resolver = context.contentResolver
        val values = android.content.ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${android.os.Environment.DIRECTORY_MOVIES}/LutStudio")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val uri = runCatching { resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) }.getOrNull()
            ?: return@withContext null
        val ok = runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                java.io.FileInputStream(src).use { input -> input.copyTo(out) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                resolver.update(
                    uri,
                    android.content.ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) },
                    null,
                    null
                )
            }
            true
        }.getOrDefault(false)
        if (!ok) {
            runCatching { resolver.delete(uri, null, null) }
            return@withContext null
        }
        uri
    }

    suspend fun saveNewKeyPhotoFromLiveClip(
        context: Context,
        item: CameraGalleryItem,
        frameTimeMs: Long
    ): Uri? = withContext(Dispatchers.IO) {
        val path = item.liveVideoPath ?: return@withContext null
        val retriever = android.media.MediaMetadataRetriever()
        val bmp = runCatching {
            retriever.setDataSource(path)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getFrameAtTime(frameTimeMs * 1000L, android.media.MediaMetadataRetriever.OPTION_CLOSEST)
            } else {
                retriever.getFrameAtTime(frameTimeMs * 1000L)
            }
        }.getOrNull()
        runCatching { retriever.release() }
        if (bmp == null) return@withContext null

        val name = "LUTSTUDIO_KEY_${System.currentTimeMillis()}.jpg"
        val resolver = context.contentResolver
        val values = android.content.ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${android.os.Environment.DIRECTORY_PICTURES}/LutStudio")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = runCatching { resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) }.getOrNull()
            ?: run { bmp.recycle(); return@withContext null }
        val ok = runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 100, out)
            } ?: false
        }.getOrDefault(false)
        bmp.recycle()
        if (!ok) {
            runCatching { resolver.delete(uri, null, null) }
            return@withContext null
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                resolver.update(
                    uri,
                    android.content.ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
                    null,
                    null
                )
            }
        }
        linkLivePhotoClip(context, uri, path, frameTimeMs)
        uri
    }

    suspend fun deleteMedia(context: Context, item: CameraGalleryItem): DeleteMediaResult =
        withContext(Dispatchers.IO) {
            try {
                val rows = context.contentResolver.delete(item.uri, null, null)
                if (rows > 0) {
                    if (!item.isVideo) removeLivePhotoClip(context, item.uri)
                    DeleteMediaResult.Deleted
                } else {
                    DeleteMediaResult.Failed
                }
            } catch (sec: SecurityException) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && sec is RecoverableSecurityException) {
                    DeleteMediaResult.NeedsUserPermission(sec.userAction.actionIntent.intentSender)
                } else {
                    DeleteMediaResult.Failed
                }
            } catch (_: Throwable) {
                DeleteMediaResult.Failed
            }
        }

    fun formatDateGroupHeader(millis: Long, isIndonesian: Boolean): String {
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply { timeInMillis = millis }

        val sameYear = now.get(Calendar.YEAR) == target.get(Calendar.YEAR)
        val dayDiff = now.get(Calendar.DAY_OF_YEAR) - target.get(Calendar.DAY_OF_YEAR)
        if (sameYear && dayDiff == 0) {
            return if (isIndonesian) "Hari Ini" else "Today"
        }
        if (sameYear && dayDiff == 1) {
            return if (isIndonesian) "Kemarin" else "Yesterday"
        }
        val locale = if (isIndonesian) Locale("id", "ID") else Locale.US
        return SimpleDateFormat("dd MMM yyyy", locale).format(Date(millis))
    }
}
