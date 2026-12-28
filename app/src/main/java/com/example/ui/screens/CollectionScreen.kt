package com.example.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.preview.LutPreviewEngine
import com.example.data.repository.ReferencePhoto
import com.example.domain.lut.CubeLut
import com.example.domain.model.DownloadStatus
import com.example.domain.model.LutCategory
import com.example.domain.model.LutFolder
import com.example.domain.model.LutItem
import com.example.domain.model.SampleScene
import com.example.ui.adaptive.LocalLutWindowInfo
import com.example.ui.components.CollectionIconBadge
import com.example.ui.components.CollectionPalette
import com.example.ui.components.CreateEditCollectionDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.LutGridCard
import com.example.ui.components.PresetRemixDialog
import com.example.ui.components.PrimaryGradientButton
import com.example.ui.components.ReferenceGalleryContent
import com.example.ui.strings.LutStrings
import com.example.ui.theme.LabBlack
import com.example.ui.theme.LabBlue
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabInkPrimary
import com.example.ui.theme.LabInkSecondary
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LocalIsDarkMode

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CollectionScreen(
    allLuts: List<LutItem>,
    folders: List<LutFolder>,
    isIndonesian: Boolean,
    strings: LutStrings,
    previewEngine: LutPreviewEngine,
    lutProvider: suspend (LutItem) -> CubeLut,
    onOpenLut: (String) -> Unit,
    onToggleFavorite: (LutItem) -> Unit,
    onDownload: (LutItem) -> Unit,
    onCancelDownload: (String) -> Unit,
    onImportUri: (Uri, String) -> Unit,
    onExportZip: (List<LutItem>, String) -> Unit,
    onCreateFolder: (String) -> Unit,
    onCreateFolderMeta: (name: String, description: String, colorHex: Long, iconKey: String) -> Unit = { name, _, _, _ -> onCreateFolder(name) },
    onUpdateFolder: (folderId: String, name: String, description: String, colorHex: Long, iconKey: String) -> Unit = { _, _, _, _, _ -> },
    onDeleteFolder: (String) -> Unit,
    references: List<ReferencePhoto> = emptyList(),
    onImportReference: (Uri, String, String, List<String>) -> Unit = { _, _, _, _ -> },
    onDeleteReference: (ReferencePhoto) -> Unit = {},
    loadReferenceBitmap: suspend (ReferencePhoto) -> Bitmap? = { null },
    onSaveGeneratedLut: (String, LutCategory, CubeLut, String) -> Unit = { _, _, _, _ -> },
    onOpenColorMatch: (ReferencePhoto) -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(bottom = 110.dp)
) {
    val context = LocalContext.current
    val isDark = LocalIsDarkMode.current
    val windowInfo = LocalLutWindowInfo.current
    val hPad = windowInfo.horizontalPadding
    val gridState = rememberLazyGridState()
    val inkPrimary = if (isDark) Color(0xFFF5F7FC) else LabInkPrimary
    val inkSecondary = if (isDark) Color(0xFF9EA9BF) else LabInkSecondary
    val outlineInk = if (isDark) Color(0xFFF5F7FC) else LabBlue
    val cardSurface = if (isDark) Color(0xCC1B1F29) else Color.White.copy(alpha = 0.78f)
    val tabAccent = if (isDark) Color(0xFF0A84FF) else LabBlue

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var editingFolder by remember { mutableStateOf<LutFolder?>(null) }
    var selectedTagFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var openedFolderId by rememberSaveable { mutableStateOf<String?>(null) }
    var showRemixDialog by remember { mutableStateOf(false) }
    var remixSampleBitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(showRemixDialog) {
        if (showRemixDialog && remixSampleBitmap == null) {
            remixSampleBitmap = previewEngine.loadSampleBitmap(SampleScene.PORTRAIT, maxWidth = 640)
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            var name = "imported.cube"
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) {
                    name = cursor.getString(idx) ?: name
                }
            }
            onImportUri(uri, name)
        }
    }

    val favorites = remember(allLuts) { allLuts.filter { it.isFavorite && !it.isHidden } }
    val favoriteTags = remember(favorites) {
        favorites
            .flatMap { it.allTags }
            .groupingBy { it.lowercase() }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }
    }
    val filteredFavorites = remember(favorites, selectedTagFilter) {
        val tag = selectedTagFilter
        if (tag == null) favorites
        else favorites.filter { lut -> lut.allTags.any { it.equals(tag, ignoreCase = true) } }
    }
    val downloads = remember(allLuts) { allLuts.filter { it.downloadStatus == DownloadStatus.COMPLETED && !it.isHidden } }
    val imported = remember(allLuts) { allLuts.filter { it.isImported && !it.isHidden } }

    val tabs = listOf(
        "${strings.collectionFavorites} (${favorites.size})",
        "${strings.collectionFolders} (${folders.size})",
        "${strings.collectionDownloads} (${downloads.size})",
        "${strings.collectionImported} (${imported.size})",
        "${if (isIndonesian) "Referensi" else "References"} (${references.size})"
    )

    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        // Header + Import / Remix / Export ZIP actions (FlowRow wraps cleanly at 320dp or 200% font scale)
        Column(modifier = Modifier.padding(horizontal = hPad, vertical = 12.dp)) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(strings.navCollection, style = MaterialTheme.typography.displayLarge, color = inkPrimary)
                OutlinedButton(
                    onClick = { showRemixDialog = true },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, outlineInk.copy(alpha = 0.55f)),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("collection_remix_button")
                ) {
                    Icon(Icons.Rounded.Layers, contentDescription = null, tint = outlineInk, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Remix", color = outlineInk, maxLines = 1)
                }
            }
            Spacer(Modifier.height(10.dp))
            val exportAction: () -> Unit = {
                val pack = when (selectedTab) {
                    0 -> filteredFavorites
                    1 -> {
                        val f = folders.find { it.id == openedFolderId }
                        if (f != null) allLuts.filter { it.id in f.lutIds } else favorites
                    }
                    2 -> downloads
                    3 -> imported
                    else -> favorites
                }
                val zipName = when {
                    selectedTab == 1 && openedFolderId != null -> {
                        val name = folders.find { it.id == openedFolderId }?.name?.lowercase()?.replace(" ", "_") ?: "koleksi"
                        "lutstudio_${name}.zip"
                    }
                    selectedTab == 0 && selectedTagFilter != null -> "lutstudio_tag_${selectedTagFilter}.zip"
                    else -> "lutstudio_koleksi.zip"
                }
                onExportZip(pack, zipName)
            }
            if (windowInfo.widthDp < 340.dp) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PrimaryGradientButton(
                        text = strings.importLut,
                        icon = Icons.Rounded.FileUpload,
                        onClick = { importLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth().testTag("collection_import_button")
                    )
                    OutlinedButton(
                        onClick = exportAction,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, outlineInk.copy(alpha = 0.65f)),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("collection_export_zip_button")
                    ) {
                        Icon(Icons.Rounded.FolderZip, contentDescription = null, tint = outlineInk, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.exportZip, color = outlineInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryGradientButton(
                        text = strings.importLut,
                        icon = Icons.Rounded.FileUpload,
                        onClick = { importLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.weight(1f).testTag("collection_import_button")
                    )
                    OutlinedButton(
                        onClick = exportAction,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, outlineInk.copy(alpha = 0.65f)),
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag("collection_export_zip_button")
                    ) {
                        Icon(Icons.Rounded.FolderZip, contentDescription = null, tint = outlineInk, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.exportZip, color = outlineInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        ScrollableTabRow(
            selectedTabIndex = selectedTab,
            edgePadding = hPad,
            containerColor = Color.Transparent,
            contentColor = tabAccent
        ) {
            tabs.forEachIndexed { idx, title ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = {
                        selectedTab = idx
                        openedFolderId = null
                    },
                    text = { Text(title, maxLines = 1, color = if (selectedTab == idx) inkPrimary else inkSecondary) }
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        if (selectedTab == 4) {
            ReferenceGalleryContent(
                references = references,
                activeEditorBitmap = remixSampleBitmap,
                isIndonesian = isIndonesian,
                onImportReference = onImportReference,
                onDeleteReference = onDeleteReference,
                onSendToColorMatch = { ref -> onOpenColorMatch(ref) },
                loadRefBitmap = loadReferenceBitmap,
                contentPadding = contentPadding
            )
        } else if (selectedTab == 1 && openedFolderId == null) {
            LazyColumn(
                contentPadding = PaddingValues(
                    start = hPad, end = hPad, bottom = contentPadding.calculateBottomPadding()
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "create_folder_btn", contentType = "action") {
                    OutlinedButton(
                        onClick = { showCreateFolderDialog = true },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, outlineInk.copy(alpha = 0.65f)),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, tint = outlineInk)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.createFolder, color = outlineInk)
                    }
                }
                if (folders.isEmpty()) {
                    item(key = "folders_empty", contentType = "empty") {
                        EmptyStateView(
                            icon = Icons.Rounded.Folder,
                            title = strings.collectionFolders,
                            subtitle = strings.emptyFolders
                        )
                    }
                } else {
                    items(folders, key = { it.id }, contentType = { "folder_card" }) { folder ->
                                val tint = CollectionPalette.colorFor(folder.colorHex)
                                Surface(
                                    onClick = { openedFolderId = folder.id },
                                    shape = RoundedCornerShape(22.dp),
                                    color = cardSurface,
                                    border = BorderStroke(1.dp, if (isDark) Color(0x22FFFFFF) else tint.copy(alpha = 0.22f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("collection_folder_${folder.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        CollectionIconBadge(
                                            colorHex = folder.colorHex,
                                            iconKey = folder.iconKey,
                                            size = 46.dp
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                folder.name,
                                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = inkPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (folder.description.isNotBlank()) {
                                                Text(
                                                    folder.description,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = inkSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Text(
                                                "${folder.lutIds.size} LUT",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = tint
                                            )
                                        }
                                        IconButton(
                                            onClick = { editingFolder = folder },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.Edit,
                                                contentDescription = if (isIndonesian) "Edit koleksi" else "Edit collection",
                                                tint = inkSecondary
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeleteFolder(folder.id) },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = strings.adminDelete, tint = LabCoral)
                                        }
                                    }
                                }
                            }
                        }
                    }
        } else {
            val activeFolder = if (selectedTab == 1 && openedFolderId != null) {
                folders.find { it.id == openedFolderId }
            } else null

            // Opened custom collection header bar
            if (activeFolder != null) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = cardSurface,
                    border = BorderStroke(1.dp, CollectionPalette.colorFor(activeFolder.colorHex).copy(alpha = 0.28f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = hPad)
                        .padding(bottom = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { openedFolderId = null }) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = if (isIndonesian) "Kembali ke koleksi" else "Back to collections",
                                tint = inkPrimary
                            )
                        }
                        CollectionIconBadge(
                            colorHex = activeFolder.colorHex,
                            iconKey = activeFolder.iconKey,
                            size = 38.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                activeFolder.name,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = activeFolder.description.ifBlank { "${activeFolder.lutIds.size} LUT" },
                                style = MaterialTheme.typography.labelSmall,
                                color = inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { editingFolder = activeFolder }) {
                            Icon(
                                Icons.Rounded.Edit,
                                contentDescription = if (isIndonesian) "Edit koleksi" else "Edit collection",
                                tint = inkSecondary
                            )
                        }
                    }
                }
            }

            // Tag filter strip on Favorites tab
            if (selectedTab == 0 && favoriteTags.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = hPad),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                ) {
                    item(key = "tag_filter_all") {
                        FilterChip(
                            selected = selectedTagFilter == null,
                            onClick = { selectedTagFilter = null },
                            label = { Text(if (isIndonesian) "Semua (${favorites.size})" else "All (${favorites.size})", maxLines = 1) },
                            shape = CircleShape,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tabAccent,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("collection_tag_all")
                        )
                    }
                    items(favoriteTags, key = { it.first }) { (tag, count) ->
                        FilterChip(
                            selected = selectedTagFilter?.equals(tag, ignoreCase = true) == true,
                            onClick = {
                                selectedTagFilter = if (selectedTagFilter?.equals(tag, ignoreCase = true) == true) null else tag
                            },
                            label = { Text("#$tag ($count)", maxLines = 1) },
                            shape = CircleShape,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tabAccent,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }

            val activeList = remember(selectedTab, filteredFavorites, downloads, imported, activeFolder, allLuts) {
                when (selectedTab) {
                    0 -> filteredFavorites
                    1 -> allLuts.filter { it.id in (activeFolder?.lutIds.orEmpty()) }
                    2 -> downloads
                    else -> imported
                }
            }
            val emptyMsg = when (selectedTab) {
                0 -> strings.emptyFavorites
                2 -> strings.emptyDownloads
                3 -> strings.emptyImported
                else -> strings.emptyFolders
            }
            val emptyIcon = when (selectedTab) {
                0 -> Icons.Rounded.FavoriteBorder
                2 -> Icons.Rounded.DownloadDone
                else -> Icons.Rounded.Folder
            }

            val gridGap = if (windowInfo.widthDp < 340.dp) 8.dp else 12.dp
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(windowInfo.gridColumns),
                contentPadding = PaddingValues(
                    start = hPad, end = hPad, bottom = contentPadding.calculateBottomPadding()
                ),
                horizontalArrangement = Arrangement.spacedBy(gridGap),
                verticalArrangement = Arrangement.spacedBy(gridGap),
                modifier = Modifier.fillMaxSize()
            ) {
                if (activeList.isEmpty()) {
                    item(
                        key = "collection_empty_$selectedTab",
                        span = { GridItemSpan(maxLineSpan) },
                        contentType = "empty"
                    ) {
                        EmptyStateView(icon = emptyIcon, title = emptyMsg, subtitle = "")
                    }
                } else {
                    items(activeList, key = { it.id }, contentType = { "lut_card" }) { lut ->
                        LutGridCard(
                            item = lut,
                            strings = strings,
                            isIndonesian = isIndonesian,
                            previewEngine = previewEngine,
                            lutProvider = { lutProvider(lut) },
                            onClick = { onOpenLut(lut.id) },
                            onToggleFavorite = { onToggleFavorite(lut) },
                            onDownload = { onDownload(lut) },
                            onCancelDownload = { onCancelDownload(lut.id) }
                        )
                    }
                }
            }
        }
    }

    if (showCreateFolderDialog || editingFolder != null) {
        val target = editingFolder
        CreateEditCollectionDialog(
            initialFolder = target,
            isIndonesian = isIndonesian,
            cancelLabel = strings.cancel,
            onDismiss = {
                showCreateFolderDialog = false
                editingFolder = null
            },
            onSave = { name, desc, colorHex, iconKey ->
                if (target != null) {
                    onUpdateFolder(target.id, name, desc, colorHex, iconKey)
                } else {
                    onCreateFolderMeta(name, desc, colorHex, iconKey)
                }
                showCreateFolderDialog = false
                editingFolder = null
            }
        )
    }

    if (showRemixDialog) {
        PresetRemixDialog(
            initialLut = favorites.firstOrNull() ?: allLuts.firstOrNull { !it.isHidden },
            allLuts = allLuts,
            previewSource = remixSampleBitmap,
            isIndonesian = isIndonesian,
            lutProvider = lutProvider,
            onSaveRemixedLut = { name, category, cube, sources ->
                onSaveGeneratedLut(
                    name,
                    category,
                    cube,
                    "Remix: ${sources.joinToString(" + ")}"
                )
            },
            onDismiss = { showRemixDialog = false }
        )
    }
}
