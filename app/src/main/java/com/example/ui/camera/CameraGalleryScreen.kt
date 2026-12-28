package com.example.ui.camera

import android.app.Activity
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MotionPhotosOn
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.camera.CameraGalleryExifInfo
import com.example.camera.CameraGalleryFilter
import com.example.camera.CameraGalleryItem
import com.example.camera.CameraGalleryRepository
import com.example.camera.DeleteMediaResult
import com.example.ui.theme.LabCoral
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private sealed interface GalleryGridEntry {
    data class Header(val key: String, val title: String) : GalleryGridEntry
    data class Media(val item: CameraGalleryItem) : GalleryGridEntry
}

private val GalleryActiveBlue = Color(0xFF8FA9FF)

/**
 * Full-screen iOS 27 in-app Gallery launched from the camera thumbnail:
 * - Tight 2.dp grid grouped by date with 2-finger pinch to cycle 3 / 5 / 7 columns.
 * - Floating bottom glass filter capsule: Semua, Foto, Video, Favorit, Hasil LUT.
 * - Full-screen pager viewer: swipe left/right, pinch or double-tap zoom, swipe down to dismiss,
 *   and bottom bar with Bagikan, Favorit, Info, Edit, and Hapus (with confirmation dialog).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraGalleryScreen(
    initialItems: List<CameraGalleryItem>,
    initialSelectedUri: Uri? = null,
    isIndonesian: Boolean,
    reduceBlur: Boolean,
    onRefreshItems: () -> Unit,
    onOpenInEditor: (Uri, Boolean) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var items by remember(initialItems) { mutableStateOf(initialItems) }
    var activeFilter by remember { mutableStateOf(CameraGalleryFilter.ALL) }
    var columnCount by remember { mutableIntStateOf(3) }
    var viewerStartUri by remember { mutableStateOf(initialSelectedUri) }
    var itemPendingDelete by remember { mutableStateOf<CameraGalleryItem?>(null) }
    var exifSheetItem by remember { mutableStateOf<CameraGalleryItem?>(null) }
    var exifInfo by remember { mutableStateOf<CameraGalleryExifInfo?>(null) }
    var pendingDeleteAfterAuth by remember { mutableStateOf<CameraGalleryItem?>(null) }
    var liveShareItem by remember { mutableStateOf<CameraGalleryItem?>(null) }
    var keyPhotoPickerItem by remember { mutableStateOf<CameraGalleryItem?>(null) }
    var galleryNotice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(galleryNotice) {
        if (galleryNotice != null) {
            delay(2400L)
            galleryNotice = null
        }
    }

    val deletePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            pendingDeleteAfterAuth?.let { deleted ->
                items = items.filterNot { it.uri == deleted.uri }
                if (viewerStartUri == deleted.uri) {
                    viewerStartUri = items.firstOrNull()?.uri
                }
                onRefreshItems()
            }
        }
        pendingDeleteAfterAuth = null
    }

    val systemPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { picked ->
        if (picked != null) {
            val mime = context.contentResolver.getType(picked).orEmpty()
            onOpenInEditor(picked, mime.startsWith("video/"))
        }
    }

    LaunchedEffect(exifSheetItem?.uri) {
        val target = exifSheetItem
        exifInfo = if (target != null) {
            CameraGalleryRepository.readExifInfo(context, target)
        } else null
    }

    val filteredItems = remember(items, activeFilter) {
        when (activeFilter) {
            CameraGalleryFilter.ALL -> items
            CameraGalleryFilter.PHOTOS -> items.filter { !it.isVideo }
            CameraGalleryFilter.VIDEOS -> items.filter { it.isVideo }
            CameraGalleryFilter.FAVORITES -> items.filter { it.isFavorite }
            CameraGalleryFilter.LUT_RESULTS -> items.filter { it.isLutResult }
        }
    }

    val gridEntries = remember(filteredItems, isIndonesian) {
        val list = mutableListOf<GalleryGridEntry>()
        var lastHeader: String? = null
        for (item in filteredItems) {
            val h = CameraGalleryRepository.formatDateGroupHeader(item.dateAddedMillis, isIndonesian)
            if (h != lastHeader) {
                list.add(GalleryGridEntry.Header("hdr_${h}_${item.dateAddedMillis}", h))
                lastHeader = h
            }
            list.add(GalleryGridEntry.Media(item))
        }
        list
    }

    BackHandler {
        when {
            keyPhotoPickerItem != null -> keyPhotoPickerItem = null
            liveShareItem != null -> liveShareItem = null
            exifSheetItem != null -> exifSheetItem = null
            itemPendingDelete != null -> itemPendingDelete = null
            viewerStartUri != null -> viewerStartUri = null
            else -> onClose()
        }
    }

    val toggleFav: (CameraGalleryItem) -> Unit = { target ->
        val updatedFavs = CameraGalleryRepository.toggleFavorite(context, target.uri)
        items = items.map { it.copy(isFavorite = updatedFavs.contains(it.uri.toString())) }
        onRefreshItems()
    }

    val performDelete: (CameraGalleryItem) -> Unit = { target ->
        scope.launch {
            when (val res = CameraGalleryRepository.deleteMedia(context, target)) {
                DeleteMediaResult.Deleted -> {
                    items = items.filterNot { it.uri == target.uri }
                    if (viewerStartUri == target.uri) {
                        viewerStartUri = items.firstOrNull()?.uri
                    }
                    onRefreshItems()
                }
                is DeleteMediaResult.NeedsUserPermission -> {
                    pendingDeleteAfterAuth = target
                    deletePermissionLauncher.launch(
                        IntentSenderRequest.Builder(res.intentSender).build()
                    )
                }
                DeleteMediaResult.Failed -> Unit
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("camera_gallery_screen")
    ) {
        // 1. Tight 2.dp Date-Grouped Grid View with Pinch to toggle 3 / 5 / 7 columns
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CameraGlassCircleButton(
                        onClick = onClose,
                        contentDescription = if (isIndonesian) "Tutup galeri" else "Close gallery",
                        sizeDp = 44,
                        reduceBlur = reduceBlur,
                        modifier = Modifier.testTag("gallery_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = if (isIndonesian) "Galeri" else "Photos",
                            color = Color.White,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = if (isIndonesian) "${filteredItems.size} item · ${columnCount} kolom"
                            else "${filteredItems.size} items · ${columnCount} cols",
                            color = Color.White.copy(alpha = 0.65f),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Quick column indicator chip (also tappable as fallback alongside pinch)
                    Surface(
                        onClick = {
                            columnCount = when (columnCount) {
                                3 -> 5
                                5 -> 7
                                else -> 3
                            }
                        },
                        shape = CircleShape,
                        color = Color.White.copy(alpha = if (reduceBlur) 0.14f else 0.18f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        ) {
                            Text(
                                text = "${columnCount}×",
                                color = GalleryActiveBlue,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }

                    Surface(
                        onClick = {
                            runCatching {
                                systemPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                )
                            }
                        },
                        shape = CircleShape,
                        color = Color.White.copy(alpha = if (reduceBlur) 0.14f else 0.18f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhotoLibrary,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isIndonesian) "Impor" else "Import",
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                        }
                    }
                }
            }

            if (gridEntries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.36f),
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = if (isIndonesian) "Belum ada foto atau video" else "No photos or videos yet",
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Text(
                            text = if (isIndonesian) "Ambil foto dari kamera atau impor media dari perangkat." else "Capture with the camera or import media from device.",
                            color = Color.White.copy(alpha = 0.62f),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columnCount),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    contentPadding = PaddingValues(start = 2.dp, end = 2.dp, top = 4.dp, bottom = 110.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            var accScale = 1f
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                accScale = 1f
                                do {
                                    val event = awaitPointerEvent()
                                    if (event.changes.count { it.pressed } >= 2) {
                                        val zoom = event.calculateZoom()
                                        if (zoom != 1f) {
                                            accScale *= zoom
                                            if (accScale < 0.80f) {
                                                columnCount = when (columnCount) {
                                                    3 -> 5
                                                    5 -> 7
                                                    else -> 7
                                                }
                                                accScale = 1f
                                            } else if (accScale > 1.24f) {
                                                columnCount = when (columnCount) {
                                                    7 -> 5
                                                    5 -> 3
                                                    else -> 3
                                                }
                                                accScale = 1f
                                            }
                                            event.changes.forEach { it.consume() }
                                        }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }
                ) {
                    items(
                        items = gridEntries,
                        key = { entry ->
                            when (entry) {
                                is GalleryGridEntry.Header -> entry.key
                                is GalleryGridEntry.Media -> entry.item.uri.toString()
                            }
                        },
                        span = { entry ->
                            when (entry) {
                                is GalleryGridEntry.Header -> GridItemSpan(maxLineSpan)
                                is GalleryGridEntry.Media -> GridItemSpan(1)
                            }
                        }
                    ) { entry ->
                        when (entry) {
                            is GalleryGridEntry.Header -> {
                                Text(
                                    text = entry.title,
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                                )
                            }
                            is GalleryGridEntry.Media -> {
                                GalleryGridTile(
                                    item = entry.item,
                                    compact = columnCount >= 7,
                                    onClick = { viewerStartUri = entry.item.uri }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom Floating Glass Filter Capsule: Semua, Foto, Video, Favorit, Hasil LUT
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = CircleShape,
                color = Color(if (reduceBlur) 0xEB151822 else 0xD2151822),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                shadowElevation = 10.dp
            ) {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val filters = listOf(
                        CameraGalleryFilter.ALL to if (isIndonesian) "Semua" else "All",
                        CameraGalleryFilter.PHOTOS to if (isIndonesian) "Foto" else "Photos",
                        CameraGalleryFilter.VIDEOS to "Video",
                        CameraGalleryFilter.FAVORITES to if (isIndonesian) "Favorit" else "Favorites",
                        CameraGalleryFilter.LUT_RESULTS to if (isIndonesian) "Hasil LUT" else "LUT"
                    )
                    filters.forEach { (filter, label) ->
                        val selected = activeFilter == filter
                        Surface(
                            onClick = { activeFilter = filter },
                            shape = CircleShape,
                            color = if (selected) GalleryActiveBlue.copy(alpha = 0.28f) else Color.Transparent,
                            border = if (selected) BorderStroke(1.dp, GalleryActiveBlue) else null,
                            modifier = Modifier.heightIn(min = 42.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) GalleryActiveBlue else Color.White.copy(alpha = 0.85f),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Full-Screen Single Photo / Video Viewer
        AnimatedVisibility(
            visible = viewerStartUri != null && filteredItems.isNotEmpty(),
            enter = scaleIn(initialScale = 0.92f) + fadeIn(),
            exit = scaleOut(targetScale = 0.92f) + fadeOut()
        ) {
            val startIndex = remember(viewerStartUri, filteredItems) {
                filteredItems.indexOfFirst { it.uri == viewerStartUri }.coerceAtLeast(0)
            }
            val pagerState = rememberPagerState(initialPage = startIndex) { filteredItems.size }
            LaunchedEffect(viewerStartUri) {
                val target = filteredItems.indexOfFirst { it.uri == viewerStartUri }
                if (target >= 0 && pagerState.currentPage != target) {
                    pagerState.scrollToPage(target)
                }
            }
            val currentItem = filteredItems.getOrNull(pagerState.currentPage)

            var dragOffsetY by remember { mutableFloatStateOf(0f) }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = (1f - (dragOffsetY / 600f).coerceIn(0f, 0.55f))))
            ) {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 0,
                    modifier = Modifier
                        .fillMaxSize()
                        .offset { IntOffset(0, dragOffsetY.roundToInt()) }
                ) { page ->
                    val pageItem = filteredItems[page]
                    SingleMediaPage(
                        item = pageItem,
                        isActivePage = pagerState.currentPage == page,
                        isIndonesian = isIndonesian,
                        onOpenKeyPhotoPicker = { keyPhotoPickerItem = pageItem },
                        onExportLiveVideo = { target ->
                            val path = target.liveVideoPath ?: return@SingleMediaPage
                            scope.launch {
                                val exported = CameraGalleryRepository.exportLiveClipAsVideo(context, path)
                                if (exported != null) {
                                    onRefreshItems()
                                    galleryNotice = if (isIndonesian) {
                                        "Video Foto Live diekspor ke Movies/LutStudio"
                                    } else {
                                        "Live Photo video exported to Movies/LutStudio"
                                    }
                                } else {
                                    galleryNotice = if (isIndonesian) {
                                        "Gagal mengekspor video"
                                    } else {
                                        "Video export failed"
                                    }
                                }
                            }
                        },
                        onSwipeDownDismiss = { viewerStartUri = null },
                        onVerticalDragChanged = { dragOffsetY = it }
                    )
                }

                // Top Header in Single Viewer
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CameraGlassCircleButton(
                        onClick = { viewerStartUri = null },
                        contentDescription = if (isIndonesian) "Kembali ke grid" else "Back to grid",
                        sizeDp = 44,
                        reduceBlur = reduceBlur
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    currentItem?.let { item ->
                        Surface(
                            shape = CircleShape,
                            color = Color(0x9912141C),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
                        ) {
                            Text(
                                text = CameraGalleryRepository.formatDateGroupHeader(item.dateAddedMillis, isIndonesian),
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }

                    Spacer(Modifier.size(44.dp))
                }

                // Bottom Action Row: Bagikan, Favorit, Info, Edit, Hapus
                currentItem?.let { item ->
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(if (reduceBlur) 0xEB151822 else 0xD2151822),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                            shadowElevation = 10.dp
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ViewerActionButton(
                                    icon = Icons.Rounded.Share,
                                    label = if (isIndonesian) "Bagikan" else "Share",
                                    tint = Color.White,
                                    onClick = {
                                        if (item.isLivePhoto && !item.liveVideoPath.isNullOrBlank()) {
                                            liveShareItem = item
                                        } else {
                                            CameraGalleryRepository.shareMedia(
                                                context,
                                                item,
                                                if (isIndonesian) "Bagikan Media" else "Share Media"
                                            )
                                        }
                                    }
                                )
                                ViewerActionButton(
                                    icon = if (item.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    label = if (isIndonesian) "Favorit" else "Favorite",
                                    tint = if (item.isFavorite) LabCoral else Color.White,
                                    onClick = { toggleFav(item) }
                                )
                                ViewerActionButton(
                                    icon = Icons.Rounded.Info,
                                    label = "Info",
                                    tint = Color.White,
                                    onClick = { exifSheetItem = item }
                                )
                                ViewerActionButton(
                                    icon = Icons.Rounded.Tune,
                                    label = "Edit",
                                    tint = GalleryActiveBlue,
                                    onClick = { onOpenInEditor(item.uri, item.isVideo) }
                                )
                                ViewerActionButton(
                                    icon = Icons.Rounded.DeleteOutline,
                                    label = if (isIndonesian) "Hapus" else "Delete",
                                    tint = LabCoral,
                                    onClick = { itemPendingDelete = item }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Delete Confirmation Dialog (always required)
        itemPendingDelete?.let { target ->
            AlertDialog(
                onDismissRequest = { itemPendingDelete = null },
                containerColor = Color(0xF5151822),
                titleContentColor = Color.White,
                textContentColor = Color.White.copy(alpha = 0.85f),
                title = {
                    Text(
                        text = if (isIndonesian) "Hapus Item Ini?" else "Delete This Item?",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    )
                },
                text = {
                    Text(
                        text = if (isIndonesian) {
                            "Foto atau video akan dihapus permanen dari galeri perangkat."
                        } else {
                            "This photo or video will be permanently deleted from your device gallery."
                        }
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val toDelete = target
                            itemPendingDelete = null
                            performDelete(toDelete)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = LabCoral)
                    ) {
                        Text(if (isIndonesian) "Hapus" else "Delete", color = Color.White)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { itemPendingDelete = null }) {
                        Text(if (isIndonesian) "Batal" else "Cancel", color = Color.White)
                    }
                }
            )
        }

        // Info EXIF Modal Bottom Sheet
        if (exifSheetItem != null) {
            ModalBottomSheet(
                onDismissRequest = { exifSheetItem = null },
                containerColor = Color(0xFF141822),
                contentColor = Color.White
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (isIndonesian) "Informasi Media" else "Media Info",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                    exifInfo?.let { info ->
                        InfoRow(if (isIndonesian) "Tanggal" else "Date", info.dateLabel)
                        InfoRow(if (isIndonesian) "Format" else "Format", info.formatLabel)
                        InfoRow(if (isIndonesian) "Resolusi" else "Resolution", info.resolutionLabel)
                        InfoRow(if (isIndonesian) "Ukuran" else "File Size", info.fileSizeLabel)
                        info.cameraModel?.let { InfoRow(if (isIndonesian) "Perangkat" else "Device", it) }
                        val optics = listOfNotNull(info.focalLength, info.aperture, info.shutterSpeed, info.iso)
                        if (optics.isNotEmpty()) {
                            InfoRow(if (isIndonesian) "Eksposur" else "Exposure", optics.joinToString(" · "))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }

        // Live Photo Share & Export Choice Dialog
        liveShareItem?.let { target ->
            AlertDialog(
                onDismissRequest = { liveShareItem = null },
                containerColor = Color(0xF5151822),
                titleContentColor = Color.White,
                textContentColor = Color.White.copy(alpha = 0.85f),
                title = {
                    Text(
                        text = if (isIndonesian) "Bagikan / Ekspor Foto Live" else "Share / Export Live Photo",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            onClick = {
                                liveShareItem = null
                                CameraGalleryRepository.shareMedia(
                                    context,
                                    target,
                                    if (isIndonesian) "Bagikan Foto" else "Share Photo"
                                )
                            },
                            shape = RoundedCornerShape(16.dp),
                            color = Color.White.copy(alpha = 0.10f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (isIndonesian) "Bagikan Sebagai Foto (JPEG)" else "Share as Still Photo (JPEG)",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                            )
                        }
                        Surface(
                            onClick = {
                                liveShareItem = null
                                target.liveVideoPath?.let { p ->
                                    CameraGalleryRepository.shareLiveVideo(
                                        context,
                                        p,
                                        if (isIndonesian) "Bagikan Video Foto Live" else "Share Live Video"
                                    )
                                }
                            },
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0x26FFD60A),
                            border = BorderStroke(1.dp, Color(0x88FFD60A)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (isIndonesian) "Bagikan Video Foto Live (MP4)" else "Share Live Photo Video (MP4)",
                                color = Color(0xFFFFD60A),
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                            )
                        }
                        Surface(
                            onClick = {
                                val path = target.liveVideoPath
                                liveShareItem = null
                                if (path != null) {
                                    scope.launch {
                                        val exported = CameraGalleryRepository.exportLiveClipAsVideo(context, path)
                                        if (exported != null) {
                                            onRefreshItems()
                                            galleryNotice = if (isIndonesian) {
                                                "Video Foto Live diekspor ke Movies/LutStudio"
                                            } else {
                                                "Live Photo video exported to Movies/LutStudio"
                                            }
                                        }
                                    }
                                }
                            },
                            shape = RoundedCornerShape(16.dp),
                            color = GalleryActiveBlue.copy(alpha = 0.18f),
                            border = BorderStroke(1.dp, GalleryActiveBlue.copy(alpha = 0.7f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (isIndonesian) "Simpan Video ke Movies/LutStudio" else "Save Video to Movies/LutStudio",
                                color = GalleryActiveBlue,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { liveShareItem = null }) {
                        Text(if (isIndonesian) "Tutup" else "Close", color = Color.White)
                    }
                }
            )
        }

        // Key Photo Frame Picker Sheet (Pilih Foto Utama)
        keyPhotoPickerItem?.let { liveItem ->
            KeyPhotoPickerSheet(
                item = liveItem,
                isIndonesian = isIndonesian,
                onSaveNewKeyPhoto = { chosenTimeMs ->
                    scope.launch {
                        val savedUri = CameraGalleryRepository.saveNewKeyPhotoFromLiveClip(
                            context = context,
                            item = liveItem,
                            frameTimeMs = chosenTimeMs
                        )
                        keyPhotoPickerItem = null
                        if (savedUri != null) {
                            onRefreshItems()
                            viewerStartUri = savedUri
                            galleryNotice = if (isIndonesian) {
                                "Foto utama baru berhasil disimpan"
                            } else {
                                "New key photo saved"
                            }
                        } else {
                            galleryNotice = if (isIndonesian) {
                                "Gagal menyimpan foto utama baru"
                            } else {
                                "Failed to save key photo"
                            }
                        }
                    }
                },
                onDismiss = { keyPhotoPickerItem = null }
            )
        }

        // Floating toast confirmation notice
        AnimatedVisibility(
            visible = galleryNotice != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 64.dp, start = 20.dp, end = 20.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = Color(0xEC141822),
                border = BorderStroke(1.dp, GalleryActiveBlue.copy(alpha = 0.7f))
            ) {
                Text(
                    text = galleryNotice.orEmpty(),
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                )
            }
        }
    }
}

@Composable
private fun GalleryGridTile(
    item: CameraGalleryItem,
    compact: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val thumbSize = if (compact) 160 else 320
    val thumbRequest = remember(item.uri, thumbSize) {
        ImageRequest.Builder(context)
            .data(item.uri)
            .size(thumbSize)
            .crossfade(false)
            .build()
    }
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .background(Color(0xFF14171F))
            .clickable(onClick = onClick)
    ) {
        AsyncImage(
            model = thumbRequest,
            contentDescription = item.displayName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        if (!compact && item.isLutResult && !item.isVideo) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.56f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoFixHigh,
                        contentDescription = null,
                        tint = GalleryActiveBlue,
                        modifier = Modifier.size(10.dp)
                    )
                    Text(
                        text = "LUT",
                        color = Color.White,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        if (!compact && item.isLivePhoto) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.60f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MotionPhotosOn,
                        contentDescription = null,
                        tint = Color(0xFFFFD60A),
                        modifier = Modifier.size(10.dp)
                    )
                    Text(
                        text = "LIVE",
                        color = Color.White,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        if (item.isFavorite) {
            Icon(
                imageVector = Icons.Rounded.Favorite,
                contentDescription = null,
                tint = LabCoral,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(if (compact) 11.dp else 14.dp)
            )
        }
        if (item.isVideo) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(if (compact) 10.dp else 12.dp)
                    )
                    if (!compact && item.durationMs > 0L) {
                        val s = (item.durationMs / 1000L).toInt()
                        Text(
                            text = String.format("%d:%02d", s / 60, s % 60),
                            color = Color.White,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SingleMediaPage(
    item: CameraGalleryItem,
    isActivePage: Boolean,
    isIndonesian: Boolean,
    onOpenKeyPhotoPicker: () -> Unit,
    onExportLiveVideo: (CameraGalleryItem) -> Unit,
    onSwipeDownDismiss: () -> Unit,
    onVerticalDragChanged: (Float) -> Unit
) {
    if (item.isVideo) {
        val context = LocalContext.current
        var isPlaying by remember(item.uri) { mutableStateOf(false) }
        val exoPlayer = remember(item.uri, isActivePage) {
            if (!isActivePage) null
            else ExoPlayer.Builder(context).build().apply {
                setMediaItem(MediaItem.fromUri(item.uri))
                repeatMode = Player.REPEAT_MODE_ONE
                prepare()
            }
        }
        LaunchedEffect(isActivePage) {
            if (!isActivePage && exoPlayer?.isPlaying == true) {
                exoPlayer.pause()
                isPlaying = false
            }
        }
        DisposableEffect(exoPlayer) {
            onDispose { exoPlayer?.release() }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(item.uri) {
                    var dragY = 0f
                    detectVerticalDragGestures(
                        onDragStart = { dragY = 0f },
                        onDragEnd = {
                            if (dragY > 180f) onSwipeDownDismiss()
                            dragY = 0f
                            onVerticalDragChanged(0f)
                        },
                        onDragCancel = {
                            dragY = 0f
                            onVerticalDragChanged(0f)
                        }
                    ) { _, delta ->
                        dragY = (dragY + delta).coerceAtLeast(0f)
                        onVerticalDragChanged(dragY)
                    }
                }
        ) {
            if (exoPlayer != null) {
                AndroidView(
                    factory = { ctx ->
                        TextureView(ctx).also { tv -> exoPlayer.setVideoTextureView(tv) }
                    },
                    onRelease = { tv -> exoPlayer.clearVideoTextureView(tv) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(
                            if (item.width > 0 && item.height > 0) item.width.toFloat() / item.height.toFloat()
                            else 9f / 16f
                        )
                )
            }
            CameraGlassCircleButton(
                onClick = {
                    val player = exoPlayer ?: return@CameraGlassCircleButton
                    if (player.isPlaying) {
                        player.pause()
                        isPlaying = false
                    } else {
                        player.play()
                        isPlaying = true
                    }
                },
                contentDescription = if (isPlaying) "Pause" else "Play",
                sizeDp = 64
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(32.dp)
                )
            }
        }
        return
    }

    val context = LocalContext.current
    var scale by remember(item.uri) { mutableFloatStateOf(1f) }
    var offset by remember(item.uri) { mutableStateOf(Offset.Zero) }
    var isPlayingLive by remember(item.uri) { mutableStateOf(false) }
    var firstFrameRendered by remember(item.uri) { mutableStateOf(false) }
    var liveVideoAspect by remember(item.uri) {
        mutableFloatStateOf(
            if (item.width > 0 && item.height > 0) item.width.toFloat() / item.height.toFloat()
            else 3f / 4f
        )
    }

    val liveExoPlayer = remember(item.liveVideoPath, isActivePage) {
        val path = item.liveVideoPath
        if (!isActivePage || path.isNullOrBlank()) null
        else ExoPlayer.Builder(context).build().apply {
            volume = 1f
            setMediaItem(MediaItem.fromUri(Uri.fromFile(java.io.File(path))))
            repeatMode = Player.REPEAT_MODE_OFF
            addListener(object : Player.Listener {
                override fun onRenderedFirstFrame() {
                    firstFrameRendered = true
                }

                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    if (videoSize.width > 0 && videoSize.height > 0) {
                        liveVideoAspect = videoSize.width.toFloat() / videoSize.height.toFloat()
                    }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) {
                        isPlayingLive = false
                        seekTo(0L)
                        pause()
                    }
                }
            })
            prepare()
        }
    }

    LaunchedEffect(isActivePage) {
        if (!isActivePage && isPlayingLive) {
            liveExoPlayer?.pause()
            liveExoPlayer?.seekTo(0L)
            isPlayingLive = false
        }
    }

    DisposableEffect(liveExoPlayer) {
        onDispose { liveExoPlayer?.release() }
    }

    val videoLayerAlpha by animateFloatAsState(
        targetValue = if (isPlayingLive && firstFrameRendered) 1f else 0f,
        animationSpec = tween(140),
        label = "live_video_fade"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(item.uri, liveExoPlayer) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.2f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    },
                    onLongPress = {
                        if (liveExoPlayer != null) {
                            liveExoPlayer.seekTo(0L)
                            liveExoPlayer.play()
                            isPlayingLive = true
                        }
                    }
                )
            }
            .pointerInput(item.uri) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextScale = (scale * zoom).coerceIn(1f, 4f)
                    if (nextScale > 1.02f) {
                        scale = nextScale
                        offset += pan
                    } else {
                        scale = 1f
                        offset = Offset.Zero
                        if (pan.y > 26f) {
                            onVerticalDragChanged(pan.y)
                        }
                    }
                }
            }
            .pointerInput(item.uri, scale) {
                if (scale <= 1.05f) {
                    var dragY = 0f
                    detectVerticalDragGestures(
                        onDragStart = { dragY = 0f },
                        onDragEnd = {
                            if (dragY > 180f) onSwipeDownDismiss()
                            dragY = 0f
                            onVerticalDragChanged(0f)
                        },
                        onDragCancel = {
                            dragY = 0f
                            onVerticalDragChanged(0f)
                        }
                    ) { _, delta ->
                        dragY = (dragY + delta).coerceAtLeast(0f)
                        onVerticalDragChanged(dragY)
                    }
                }
            }
    ) {
        val viewerImageRequest = remember(item.uri) {
            ImageRequest.Builder(context)
                .data(item.uri)
                .size(2048)
                .crossfade(false)
                .build()
        }
        AsyncImage(
            model = viewerImageRequest,
            contentDescription = item.displayName,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                }
        )

        if (liveExoPlayer != null) {
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).also { tv -> liveExoPlayer.setVideoTextureView(tv) }
                },
                onRelease = { tv -> liveExoPlayer.clearVideoTextureView(tv) },
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(liveVideoAspect.coerceIn(0.4f, 2.2f))
                    .graphicsLayer { alpha = videoLayerAlpha }
            )
        }

        if (item.isLivePhoto && liveExoPlayer != null) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(start = 16.dp, top = 66.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = {
                        if (isPlayingLive) {
                            liveExoPlayer.pause()
                            liveExoPlayer.seekTo(0L)
                            isPlayingLive = false
                        } else {
                            liveExoPlayer.seekTo(0L)
                            liveExoPlayer.play()
                            isPlayingLive = true
                        }
                    },
                    shape = CircleShape,
                    color = if (isPlayingLive) GalleryActiveBlue.copy(alpha = 0.30f) else Color(0x9912141C),
                    border = BorderStroke(
                        1.dp,
                        if (isPlayingLive) GalleryActiveBlue else Color(0xAAFFD60A)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MotionPhotosOn,
                            contentDescription = if (isIndonesian) "Putar FotoLive" else "Play Live Photo",
                            tint = if (isPlayingLive) GalleryActiveBlue else Color(0xFFFFD60A),
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (isPlayingLive) {
                                if (isIndonesian) "LIVE · Putar" else "LIVE · Playing"
                            } else "LIVE",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (isPlayingLive) {
                            Icon(
                                imageVector = Icons.Rounded.VolumeUp,
                                contentDescription = null,
                                tint = GalleryActiveBlue,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }

                Surface(
                    onClick = onOpenKeyPhotoPicker,
                    shape = CircleShape,
                    color = Color(0x9912141C),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoCamera,
                            contentDescription = null,
                            tint = GalleryActiveBlue,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (isIndonesian) "Foto Utama" else "Key Photo",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Surface(
                    onClick = { onExportLiveVideo(item) },
                    shape = CircleShape,
                    color = Color(0x9912141C),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (isIndonesian) "Ekspor" else "Export",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KeyPhotoPickerSheet(
    item: CameraGalleryItem,
    isIndonesian: Boolean,
    onSaveNewKeyPhoto: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val path = item.liveVideoPath ?: return
    var durationMs by remember(path) { mutableLongStateOf(3000L) }
    var selectedMs by remember(path) { mutableLongStateOf(item.liveKeyOffsetMs.coerceAtLeast(0L)) }
    var previewBitmap by remember(path) { mutableStateOf<Bitmap?>(null) }
    var loadingFrame by remember(path) { mutableStateOf(true) }

    LaunchedEffect(path) {
        withContext(Dispatchers.IO) {
            runCatching {
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(path)
                val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()?.coerceAtLeast(500L) ?: 3000L
                durationMs = dur
                if (selectedMs > dur) selectedMs = dur / 2L
                retriever.release()
            }
        }
    }

    LaunchedEffect(path, selectedMs) {
        loadingFrame = true
        val bmp = withContext(Dispatchers.IO) {
            runCatching {
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(path)
                val frame = retriever.getFrameAtTime(
                    selectedMs * 1000L,
                    MediaMetadataRetriever.OPTION_CLOSEST
                )
                retriever.release()
                frame
            }.getOrNull()
        }
        val old = previewBitmap
        previewBitmap = bmp
        if (old != null && old !== bmp && !old.isRecycled) old.recycle()
        loadingFrame = false
    }

    DisposableEffect(path) {
        onDispose {
            previewBitmap?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF141822),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (isIndonesian) "Pilih Foto Utama (Key Photo)" else "Choose Key Photo",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = Color.White
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.Black)
            ) {
                val safeBmp = previewBitmap?.takeIf { !it.isRecycled }
                if (safeBmp != null) {
                    Image(
                        bitmap = safeBmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                if (loadingFrame) {
                    CircularProgressIndicator(
                        color = GalleryActiveBlue,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = String.format(java.util.Locale.US, "%.2fs", selectedMs / 1000f),
                    color = Color(0xFFFFD60A),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isIndonesian) {
                        "Shutter asli: ${String.format(java.util.Locale.US, "%.2fs", item.liveKeyOffsetMs / 1000f)}"
                    } else {
                        "Original shutter: ${String.format(java.util.Locale.US, "%.2fs", item.liveKeyOffsetMs / 1000f)}"
                    },
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 11.sp
                )
            }
            Slider(
                value = selectedMs.toFloat(),
                onValueChange = { selectedMs = it.toLong() },
                valueRange = 0f..durationMs.toFloat().coerceAtLeast(500f),
                colors = SliderDefaults.colors(
                    thumbColor = Color(0xFFFFD60A),
                    activeTrackColor = Color(0xFFFFD60A),
                    inactiveTrackColor = Color.White.copy(alpha = 0.24f)
                )
            )
            Button(
                onClick = { onSaveNewKeyPhoto(selectedMs) },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = GalleryActiveBlue),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Text(
                    text = if (isIndonesian) "Simpan Sebagai Foto Utama" else "Save as Key Photo",
                    color = Color(0xFF0E1320),
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun ViewerActionButton(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(21.dp)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Color.White.copy(alpha = 0.65f), style = MaterialTheme.typography.bodySmall)
        Text(value, color = Color.White, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
    }
}
