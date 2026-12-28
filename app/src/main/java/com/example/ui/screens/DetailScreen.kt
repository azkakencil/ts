package com.example.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.io.SafeFileManager
import com.example.data.preview.LutPreviewEngine
import com.example.domain.editor.LutAnalysisReport
import com.example.domain.editor.SmartLutAnalyzer
import com.example.domain.lut.CubeLut
import com.example.domain.model.LutCategory
import com.example.domain.model.LutFolder
import com.example.domain.model.LutItem
import com.example.domain.model.SampleScene
import com.example.ui.adaptive.LocalLutWindowInfo
import com.example.ui.components.BeforeAfterImageView
import com.example.ui.components.CardDownloadButton
import com.example.ui.components.GlassDropletSlider
import com.example.ui.components.GlassSurface
import com.example.ui.components.LiquidFavoriteButton
import com.example.ui.components.LutGridCard
import com.example.ui.components.PresetRemixDialog
import com.example.ui.components.PrimaryGradientButton
import com.example.ui.components.SmartLutAnalyzerSheet
import com.example.ui.strings.LutStrings
import com.example.ui.theme.LabBlack
import com.example.ui.theme.LabBlue
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabInkPrimary
import com.example.ui.theme.LabInkSecondary
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabViolet
import com.example.ui.theme.LocalIsDarkMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    item: LutItem,
    similarLuts: List<LutItem>,
    folders: List<LutFolder>,
    isIndonesian: Boolean,
    strings: LutStrings,
    previewEngine: LutPreviewEngine,
    lutProvider: suspend (LutItem) -> CubeLut,
    onBack: () -> Unit,
    onToggleFavorite: (LutItem) -> Unit,
    onDownload: (LutItem, Int) -> Unit,
    onCancelDownload: (String) -> Unit,
    onShareSmoothCam: (LutItem, Int) -> Unit,
    onExportSaf: (Uri, LutItem, Int) -> Unit,
    onOpenInStudio: (String) -> Unit,
    onOpenSimilar: (String) -> Unit,
    onToggleFolderMembership: (LutFolder, String) -> Unit,
    onAddTag: (LutItem, String) -> Unit = { _, _ -> },
    onRemoveTag: (LutItem, String) -> Unit = { _, _ -> },
    onCreateFolderAndAdd: (name: String, description: String, colorHex: Long, iconKey: String, lutId: String) -> Unit = { _, _, _, _, _ -> },
    allLuts: List<LutItem> = emptyList(),
    onSaveGeneratedLut: (String, LutCategory, CubeLut, String) -> Unit = { _, _, _, _ -> },
    loadUserBitmap: suspend (Uri, Int) -> Bitmap? = { _, _ -> null },
    embeddedInPane: Boolean = false
) {
    if (!embeddedInPane) {
        BackHandler { onBack() }
    }

    val isDark = LocalIsDarkMode.current
    val inkPrimary = if (isDark) Color(0xFFF3F6FC) else LabInkPrimary
    val inkSecondary = if (isDark) Color(0xFFA0ABBF) else LabInkSecondary
    val cardSurface = if (isDark) Color(0xFF171C28) else LabSurface
    val cardBorder = if (isDark) Color(0x26FFFFFF) else Color(0x140E1530)
    val outlineInk = if (isDark) Color(0xFFF3F6FC) else LabBlack
    val scope = rememberCoroutineScope()

    var intensity by remember(item.id) { mutableFloatStateOf(item.recommendedIntensity.toFloat()) }
    var splitFraction by remember { mutableFloatStateOf(0.5f) }
    var isHoldingOriginal by remember { mutableStateOf(false) }
    var showSmoothCamSheet by remember { mutableStateOf(false) }
    var showManualGuide by remember { mutableStateOf(false) }
    var showFolderDialog by remember { mutableStateOf(false) }
    var analysisReport by remember { mutableStateOf<LutAnalysisReport?>(null) }
    var isAnalyzing by remember { mutableStateOf(false) }
    var showRemixDialog by remember { mutableStateOf(false) }

    var customPhotoUri by rememberSaveable { mutableStateOf<String?>(null) }
    var activeSample by remember(item.id) { mutableStateOf(item.previewSample) }
    var beforeBitmap by remember(item.id) { mutableStateOf<Bitmap?>(null) }
    var proxyBitmap by remember(item.id) { mutableStateOf<Bitmap?>(null) }
    var afterBitmap by remember(item.id) { mutableStateOf<Bitmap?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            customPhotoUri = uri.toString()
        }
    }

    val safLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            onExportSaf(uri, item, intensity.roundToInt())
            showSmoothCamSheet = false
        }
    }

    val proxyMaxWidth = if (previewEngine.isConstrainedDevice) 240 else 380
    val fullMaxWidth = if (previewEngine.isConstrainedDevice) 600 else 840

    LaunchedEffect(item.id, activeSample, customPhotoUri) {
        val uriStr = customPhotoUri
        if (uriStr != null) {
            val parsed = runCatching { Uri.parse(uriStr) }.getOrNull()
            val loadedFull = parsed?.let { loadUserBitmap(it, fullMaxWidth) }
            if (loadedFull != null) {
                val loadedProxy = parsed.let { loadUserBitmap(it, proxyMaxWidth) } ?: loadedFull
                proxyBitmap = loadedProxy
                beforeBitmap = loadedFull
                return@LaunchedEffect
            } else {
                customPhotoUri = null
            }
        }
        proxyBitmap = previewEngine.loadSampleBitmap(activeSample, maxWidth = proxyMaxWidth)
        beforeBitmap = previewEngine.loadSampleBitmap(activeSample, maxWidth = fullMaxWidth)
    }

    LaunchedEffect(item.id, intensity.roundToInt(), beforeBitmap, proxyBitmap) {
        val src = beforeBitmap ?: return@LaunchedEffect
        val fastSrc = proxyBitmap ?: src
        val cube = lutProvider(item)
        val t = intensity / 100f
        if (fastSrc !== src && !fastSrc.isRecycled) {
            afterBitmap = previewEngine.applyLutToBitmap(fastSrc, cube, t)
            delay(100L)
        }
        if (!src.isRecycled) {
            afterBitmap = previewEngine.applyLutToBitmap(src, cube, t)
        }
    }

    val windowInfo = LocalLutWindowInfo.current
    val hPad = windowInfo.horizontalPadding
    val isUltraCompact = windowInfo.widthDp < 340.dp
    val analyzeAction: () -> Unit = {
        val src = beforeBitmap
        val after = afterBitmap
        if (src != null && after != null && !isAnalyzing) {
            isAnalyzing = true
            scope.launch {
                val pool = if (allLuts.isNotEmpty()) allLuts else similarLuts
                val report = withContext(Dispatchers.Default) {
                    SmartLutAnalyzer.analyze(src, after, item, pool)
                }
                analysisReport = report
                isAnalyzing = false
            }
        }
    }

    val topBarContent: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isUltraCompact) 8.dp else 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (!embeddedInPane) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("detail_back_button")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = inkPrimary)
                }
            } else {
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = item.category.label(isIndonesian),
                style = MaterialTheme.typography.titleMedium,
                color = inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                textAlign = TextAlign.Center
            )
            Row {
                IconButton(onClick = { showFolderDialog = true }) {
                    Icon(Icons.Rounded.CreateNewFolder, contentDescription = strings.collectionFolders, tint = inkPrimary)
                }
                LiquidFavoriteButton(
                    isFavorite = item.isFavorite,
                    contentDescription = if (item.isFavorite) strings.favoriteRemove else strings.favoriteAdd,
                    onToggle = { onToggleFavorite(item) }
                )
            }
        }
    }

    val detailsBody: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
        // Header + Intensity Control
        item(key = "detail_header_intensity", contentType = "intensity_card") {
            Column(modifier = Modifier.padding(horizontal = hPad)) {
                Text(
                    text = item.name,
                    style = if (isUltraCompact) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.displayLarge,
                    color = inkPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = item.description,
                    style = MaterialTheme.typography.bodyLarge,
                    color = inkSecondary
                )
                Spacer(Modifier.height(14.dp))

                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(strings.intensity, style = MaterialTheme.typography.titleMedium, color = inkPrimary)
                            Text(
                                "${intensity.roundToInt()}%",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = LabBlue
                            )
                        }
                        GlassDropletSlider(
                            value = intensity,
                            onValueChange = { intensity = it },
                            valueRange = 0f..100f,
                            testTag = "detail_intensity_slider"
                        )
                    }
                }
            }
        }

        // Primary Actions: Kirim ke SmoothCam + Download + Open in Editor
        item(key = "detail_actions", contentType = "actions") {
            Column(
                modifier = Modifier.padding(horizontal = hPad),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PrimaryGradientButton(
                    text = strings.sendToSmoothCam,
                    icon = Icons.Rounded.IosShare,
                    onClick = { showSmoothCamSheet = true },
                    modifier = Modifier.fillMaxWidth().testTag("send_smoothcam_button")
                )
                if (isUltraCompact) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CardDownloadButton(
                            status = item.downloadStatus,
                            strings = strings,
                            onDownload = { onDownload(item, intensity.roundToInt()) },
                            onCancel = { onCancelDownload(item.id) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedButton(
                            onClick = { onOpenInStudio(item.id) },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, outlineInk.copy(alpha = 0.65f)),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, tint = outlineInk, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.navStudio, color = outlineInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = analyzeAction,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, outlineInk.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("detail_analyze_button")
                        ) {
                            Icon(Icons.Rounded.AutoGraph, contentDescription = null, tint = outlineInk, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isAnalyzing) "..." else if (isIndonesian) "Analisis" else "Analyze", color = outlineInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = { showRemixDialog = true },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, outlineInk.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("detail_remix_button")
                        ) {
                            Icon(Icons.Rounded.Layers, contentDescription = null, tint = outlineInk, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Remix", color = outlineInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CardDownloadButton(
                            status = item.downloadStatus,
                            strings = strings,
                            onDownload = { onDownload(item, intensity.roundToInt()) },
                            onCancel = { onCancelDownload(item.id) },
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = { onOpenInStudio(item.id) },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, outlineInk.copy(alpha = 0.65f)),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, tint = outlineInk, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.navStudio, color = outlineInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = analyzeAction,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, outlineInk.copy(alpha = 0.55f)),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("detail_analyze_button")
                        ) {
                            Icon(Icons.Rounded.AutoGraph, contentDescription = null, tint = outlineInk, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isAnalyzing) "..." else if (isIndonesian) "Analisis" else "Analyze", color = outlineInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = { showRemixDialog = true },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, outlineInk.copy(alpha = 0.55f)),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("detail_remix_button")
                        ) {
                            Icon(Icons.Rounded.Layers, contentDescription = null, tint = outlineInk, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Remix", color = outlineInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // Tags (Built-in + editable custom user tags)
        item(key = "detail_tags", contentType = "tags") {
            var showTagDialog by remember { mutableStateOf(false) }
            val allLibraryTags = remember(allLuts) {
                allLuts.flatMap { it.allTags }.distinctBy { it.lowercase() }
            }
            FlowRow(
                modifier = Modifier.padding(horizontal = hPad),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item.tags.forEach { tag ->
                    Surface(
                        shape = CircleShape,
                        color = cardSurface,
                        border = BorderStroke(1.dp, cardBorder)
                    ) {
                        Text(
                            text = "#$tag",
                            style = MaterialTheme.typography.labelMedium,
                            color = inkSecondary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
                item.userTags.forEach { tag ->
                    Surface(
                        onClick = { showTagDialog = true },
                        shape = CircleShape,
                        color = LabBlue.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, LabBlue.copy(alpha = 0.42f))
                    ) {
                        Text(
                            text = "#$tag",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = LabBlue,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
                Surface(
                    onClick = { showTagDialog = true },
                    shape = CircleShape,
                    color = cardSurface,
                    border = BorderStroke(1.dp, LabBlue.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("detail_manage_tags_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "+ Tag",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = LabBlue
                        )
                    }
                }
            }
            if (showTagDialog) {
                com.example.ui.components.TagManagerDialog(
                    item = item,
                    allLibraryTags = allLibraryTags,
                    isIndonesian = isIndonesian,
                    onAddTag = { onAddTag(item, it) },
                    onRemoveTag = { onRemoveTag(item, it) },
                    onDismiss = { showTagDialog = false }
                )
            }
        }

        // Technical Metadata Card
        item(key = "detail_tech_info", contentType = "tech_info") {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = hPad),
                shape = RoundedCornerShape(24.dp),
                color = cardSurface,
                border = BorderStroke(1.dp, cardBorder)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(strings.technicalInfo, style = MaterialTheme.typography.titleLarge, color = inkPrimary)
                    TechRow(strings.creator, item.author)
                    TechRow(strings.license, item.license)
                    TechRow(strings.format, item.format.extension.uppercase())
                    TechRow(strings.gridSize, "${item.gridSize} × ${item.gridSize} × ${item.gridSize}")
                    TechRow(strings.fileSize, "${(item.fileSizeBytes / 1024L).coerceAtLeast(1L)} KB")
                    TechRow(strings.inputProfile, item.inputProfile.label(isIndonesian))
                    TechRow(strings.recommendedIntensity, "${item.recommendedIntensity}%")
                    TechRow(strings.version, "v${item.version}")
                }
            }
        }

        // Similar LUTs
        if (similarLuts.isNotEmpty()) {
            item(key = "detail_similar_section", contentType = "similar_row") {
                Column {
                    Text(
                        text = strings.similarLuts,
                        style = MaterialTheme.typography.titleLarge,
                        color = inkPrimary,
                        modifier = Modifier.padding(horizontal = hPad)
                    )
                    Spacer(Modifier.height(10.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = hPad),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(similarLuts, key = { it.id }, contentType = { "lut_card" }) { sim ->
                            LutGridCard(
                                item = sim,
                                strings = strings,
                                isIndonesian = isIndonesian,
                                previewEngine = previewEngine,
                                lutProvider = { lutProvider(sim) },
                                onClick = { onOpenSimilar(sim.id) },
                                onToggleFavorite = { onToggleFavorite(sim) },
                                onDownload = { onDownload(sim, sim.recommendedIntensity) },
                                onCancelDownload = { onCancelDownload(sim.id) },
                                modifier = Modifier.width(if (isUltraCompact) 160.dp else 180.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    val previewControlsContent: @Composable (Boolean, Modifier) -> Unit = { twoPane, rowModifier ->
        val sampleOptions = remember(strings) {
            listOf(
                SampleScene.PORTRAIT to strings.samplePortrait,
                SampleScene.LANDSCAPE to strings.sampleLandscape,
                SampleScene.FOOD to strings.sampleFood,
                SampleScene.NIGHT to strings.sampleNight
            )
        }
        LazyRow(
            modifier = rowModifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = if (twoPane) 0.dp else hPad),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item(key = "pick_image_btn") {
                Surface(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    shape = CircleShape,
                    color = LabBlue.copy(alpha = if (isDark) 0.24f else 0.12f),
                    border = BorderStroke(1.dp, LabBlue.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("detail_change_image_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AddPhotoAlternate,
                            contentDescription = strings.changeImage,
                            tint = if (isDark) LabCyan else LabBlue,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = strings.changeImage,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = if (isDark) LabCyan else LabBlue,
                            maxLines = 1
                        )
                    }
                }
            }
            if (customPhotoUri != null) {
                item(key = "reset_image_btn") {
                    Surface(
                        onClick = {
                            customPhotoUri = null
                            activeSample = item.previewSample
                        },
                        shape = CircleShape,
                        color = cardSurface,
                        border = BorderStroke(1.dp, cardBorder),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("detail_reset_image_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RestartAlt,
                                contentDescription = strings.resetImage,
                                tint = inkSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = strings.resetImage,
                                style = MaterialTheme.typography.labelLarge,
                                color = inkPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            items(sampleOptions, key = { it.first.name }) { (scene, label) ->
                val isSelected = customPhotoUri == null && activeSample == scene
                Surface(
                    onClick = {
                        customPhotoUri = null
                        activeSample = scene
                    },
                    shape = CircleShape,
                    color = if (isSelected) outlineInk else cardSurface,
                    border = BorderStroke(1.dp, if (isSelected) outlineInk else cardBorder),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("detail_sample_${scene.name.lowercase()}")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = if (isSelected) (if (isDark) LabBlack else Color.White) else inkSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .then(if (embeddedInPane) Modifier else Modifier.windowInsetsPadding(WindowInsets.safeDrawing))
    ) {
        val useTwoPane = !embeddedInPane && (maxWidth >= 720.dp || (maxWidth >= 560.dp && maxWidth > maxHeight))
        if (useTwoPane) {
            Column(modifier = Modifier.fillMaxSize()) {
                topBarContent()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1.05f)
                            .fillMaxHeight()
                            .padding(start = hPad, end = 4.dp, top = 8.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        BeforeAfterImageView(
                            beforeBitmap = beforeBitmap,
                            afterBitmap = afterBitmap,
                            splitFraction = splitFraction,
                            onSplitChange = { splitFraction = it },
                            beforeLabel = strings.before,
                            afterLabel = "${strings.after} ${intensity.roundToInt()}%",
                            isHoldingOriginal = isHoldingOriginal,
                            onHoldOriginalChange = { isHoldingOriginal = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .aspectRatio(4f / 3f)
                        )
                        previewControlsContent(true, Modifier)
                    }
                    LazyColumn(
                        modifier = Modifier.weight(0.95f).fillMaxHeight(),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        content = detailsBody
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = if (embeddedInPane) 28.dp else 36.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item(key = "detail_topbar", contentType = "topbar") { topBarContent() }
                item(key = "detail_before_after", contentType = "preview") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        BeforeAfterImageView(
                            beforeBitmap = beforeBitmap,
                            afterBitmap = afterBitmap,
                            splitFraction = splitFraction,
                            onSplitChange = { splitFraction = it },
                            beforeLabel = strings.before,
                            afterLabel = "${strings.after} ${intensity.roundToInt()}%",
                            isHoldingOriginal = isHoldingOriginal,
                            onHoldOriginalChange = { isHoldingOriginal = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = hPad)
                                .heightIn(max = 380.dp)
                                .aspectRatio(4f / 3f)
                        )
                        previewControlsContent(false, Modifier)
                    }
                }
                detailsBody()
            }
        }
    }

    // 3-Path Kirim ke SmoothCam Bottom Sheet (Share Sheet, SAF, Manual Guide)
    if (showSmoothCamSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSmoothCamSheet = false },
            containerColor = LabSurface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(strings.smoothCamSheetTitle, style = MaterialTheme.typography.headlineMedium, color = LabInkPrimary)
                Text(strings.smoothCamSheetNote, style = MaterialTheme.typography.bodyMedium, color = LabInkSecondary)

                ExportOptionCard(
                    icon = Icons.Rounded.IosShare,
                    accent = LabBlue,
                    title = strings.smoothCamShareTitle,
                    desc = strings.smoothCamShareDesc,
                    onClick = {
                        onShareSmoothCam(item, intensity.roundToInt())
                        showSmoothCamSheet = false
                    }
                )
                ExportOptionCard(
                    icon = Icons.Rounded.FolderOpen,
                    accent = LabViolet,
                    title = strings.smoothCamSafTitle,
                    desc = strings.smoothCamSafDesc,
                    onClick = {
                        val fileName = SafeFileManager.sanitizeFileName(
                            "${item.name}_${intensity.roundToInt()}pct",
                            ".cube"
                        )
                        safLauncher.launch(fileName)
                    }
                )
                ExportOptionCard(
                    icon = Icons.Rounded.MenuBook,
                    accent = LabCyan,
                    title = strings.smoothCamGuideTitle,
                    desc = strings.smoothCamGuideDesc,
                    onClick = {
                        onDownload(item, intensity.roundToInt())
                        showSmoothCamSheet = false
                        showManualGuide = true
                    }
                )
            }
        }
    }

    if (showManualGuide) {
        AlertDialog(
            onDismissRequest = { showManualGuide = false },
            title = { Text(strings.smoothCamGuideTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    GuideStepRow("1", strings.smoothCamStep1)
                    GuideStepRow("2", strings.smoothCamStep2)
                    GuideStepRow("3", strings.smoothCamStep3)
                }
            },
            confirmButton = {
                TextButton(onClick = { showManualGuide = false }) { Text("OK") }
            }
        )
    }

    analysisReport?.let { report ->
        SmartLutAnalyzerSheet(
            report = report,
            isIndonesian = isIndonesian,
            onApplySuggestedIntensity = { pct ->
                intensity = pct.toFloat()
                analysisReport = null
            },
            onPickAlternative = { alt ->
                analysisReport = null
                onOpenSimilar(alt.id)
            },
            onDismiss = { analysisReport = null }
        )
    }

    if (showRemixDialog) {
        PresetRemixDialog(
            initialLut = item,
            allLuts = if (allLuts.isNotEmpty()) allLuts else listOf(item) + similarLuts,
            previewSource = beforeBitmap,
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

    if (showFolderDialog) {
        var showQuickCreate by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showFolderDialog = false },
            title = {
                Text(
                    if (isIndonesian) "Simpan ke Koleksi" else "Save to Collections",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (folders.isEmpty()) {
                        Text(
                            if (isIndonesian) "Belum ada koleksi kustom. Buat satu sekarang untuk mengelompokkan LUT favorit Anda."
                            else "No custom collections yet. Create one now to organize your favorite LUTs.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = inkSecondary
                        )
                    } else {
                        folders.forEach { folder ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = item.id in folder.lutIds,
                                    onCheckedChange = { onToggleFolderMembership(folder, item.id) }
                                )
                                com.example.ui.components.CollectionIconBadge(
                                    colorHex = folder.colorHex,
                                    iconKey = folder.iconKey,
                                    size = 34.dp
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(folder.name, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium))
                                    Text(
                                        folder.description.ifBlank { "${folder.lutIds.size} LUT" },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = inkSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    TextButton(
                        onClick = { showQuickCreate = true },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("detail_quick_create_collection")
                    ) {
                        Text(if (isIndonesian) "+ Buat Koleksi Baru" else "+ New Collection")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showFolderDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text(if (isIndonesian) "Selesai" else "Done") }
            }
        )
        if (showQuickCreate) {
            com.example.ui.components.CreateEditCollectionDialog(
                initialFolder = null,
                isIndonesian = isIndonesian,
                cancelLabel = strings.cancel,
                onDismiss = { showQuickCreate = false },
                onSave = { name, desc, colorHex, iconKey ->
                    onCreateFolderAndAdd(name, desc, colorHex, iconKey, item.id)
                    showQuickCreate = false
                }
            )
        }
    }
}

@Composable
private fun TechRow(label: String, value: String) {
    val isDark = LocalIsDarkMode.current
    val inkPrimary = if (isDark) Color(0xFFF3F6FC) else LabInkPrimary
    val inkSecondary = if (isDark) Color(0xFFA0ABBF) else LabInkSecondary
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = inkSecondary,
            modifier = Modifier.weight(0.45f).padding(end = 8.dp)
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = inkPrimary,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.55f)
        )
    }
}

@Composable
private fun ExportOptionCard(
    icon: ImageVector,
    accent: Color,
    title: String,
    desc: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = accent.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(44.dp).background(accent.copy(alpha = 0.16f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent)
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = LabInkPrimary)
                Text(desc, style = MaterialTheme.typography.bodyMedium, color = LabInkSecondary)
            }
        }
    }
}

@Composable
private fun GuideStepRow(number: String, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier.size(28.dp).background(LabBlue.copy(alpha = 0.14f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(number, style = MaterialTheme.typography.labelLarge, color = LabBlue)
        }
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = LabInkPrimary)
    }
}


