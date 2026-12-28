package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.preview.LutPreviewEngine
import com.example.domain.lut.ProceduralLutGenerator
import com.example.domain.model.LutCategory
import com.example.domain.model.LutRecipe
import com.example.domain.model.SampleScene
import com.example.ui.CreatorState
import com.example.ui.adaptive.LocalLutWindowInfo
import com.example.ui.components.BeforeAfterImageView
import com.example.ui.strings.LutStrings
import com.example.ui.theme.LabBlue
import com.example.ui.theme.LabBlueDark
import com.example.ui.theme.LabInkPrimary
import com.example.ui.theme.LabInkSecondary
import com.example.ui.theme.LocalIsDarkMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Clean, lightweight LUT crafting screen.
 * Keeps LUT generation off the main thread, uses flat low-overdraw cards,
 * supports Light & Dark mode, and groups sliders into Basic / Tone tabs.
 */
@Composable
fun CreatorScreen(
    state: CreatorState,
    isIndonesian: Boolean,
    strings: LutStrings,
    previewEngine: LutPreviewEngine,
    onUpdateRecipe: ((LutRecipe) -> LutRecipe) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onReset: () -> Unit,
    onNameChange: (String) -> Unit,
    onCategoryChange: (LutCategory) -> Unit,
    onSampleSceneChange: (SampleScene) -> Unit,
    onSaveLut: () -> Unit,
    onBack: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(bottom = 110.dp)
) {
    val isDark = LocalIsDarkMode.current
    val inkPrimary = if (isDark) Color(0xFFF3F6FC) else LabInkPrimary
    val inkSecondary = if (isDark) Color(0xFF9EA9BF) else LabInkSecondary
    val cardBg = if (isDark) Color(0xFF191F2B) else Color.White.copy(alpha = 0.94f)
    val cardBorder = BorderStroke(0.8.dp, if (isDark) Color(0x22FFFFFF) else Color(0x140E1530))
    val accent = if (isDark) LabBlueDark else LabBlue

    var splitFraction by remember { mutableFloatStateOf(0.5f) }
    var isHoldingOriginal by remember { mutableStateOf(false) }
    var sliderTab by remember { mutableIntStateOf(0) } // 0 = Basic, 1 = Color & Tone
    var beforeBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var proxyBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var afterBitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(state.sampleScene) {
        val fast = previewEngine.loadSampleBitmap(state.sampleScene, maxWidth = 360)
        proxyBitmap = fast
        beforeBitmap = previewEngine.loadSampleBitmap(state.sampleScene, maxWidth = 600)
    }

    // Generate LUT & render preview off the main thread for smooth slider dragging
    LaunchedEffect(beforeBitmap, proxyBitmap, state.recipe) {
        val src = beforeBitmap ?: return@LaunchedEffect
        val fastSrc = proxyBitmap ?: src
        val cube = withContext(Dispatchers.Default) {
            ProceduralLutGenerator.generateFromRecipe(state.recipe, size = 17, title = state.lutName)
        }
        if (fastSrc !== src && !fastSrc.isRecycled) {
            afterBitmap = previewEngine.applyLutToBitmap(fastSrc, cube, 1f)
            delay(85L)
        }
        if (!src.isRecycled) {
            afterBitmap = previewEngine.applyLutToBitmap(src, cube, 1f)
        }
    }

    val hPad = LocalLutWindowInfo.current.horizontalPadding

    val headerBlock: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = hPad, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                if (onBack != null) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("creator_back_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = if (isIndonesian) "Kembali" else "Back",
                            tint = inkPrimary
                        )
                    }
                }
                Text(
                    text = if (isIndonesian) "Racik LUT" else strings.creatorTitle,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onUndo, enabled = state.undoStack.isNotEmpty()) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = strings.undo, tint = if (state.undoStack.isNotEmpty()) inkPrimary else inkSecondary.copy(alpha = 0.4f))
                }
                IconButton(onClick = onRedo, enabled = state.redoStack.isNotEmpty()) {
                    Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = strings.redo, tint = if (state.redoStack.isNotEmpty()) inkPrimary else inkSecondary.copy(alpha = 0.4f))
                }
                IconButton(onClick = onReset) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = strings.creatorReset, tint = inkPrimary)
                }
            }
        }
    }

    val sampleRowBlock: @Composable () -> Unit = {
        LazyRow(
            contentPadding = PaddingValues(horizontal = hPad),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(SampleScene.entries, key = { it.name }, contentType = { "scene_chip" }) { scene ->
                val label = when (scene) {
                    SampleScene.PORTRAIT -> if (isIndonesian) "Potret" else "Portrait"
                    SampleScene.LANDSCAPE -> if (isIndonesian) "Lanskap" else "Landscape"
                    SampleScene.FOOD -> if (isIndonesian) "Makanan" else "Food"
                    SampleScene.NIGHT -> if (isIndonesian) "Malam" else "Night"
                }
                FilterChip(
                    selected = state.sampleScene == scene,
                    onClick = { onSampleSceneChange(scene) },
                    label = { Text(label, maxLines = 1, style = MaterialTheme.typography.labelMedium) },
                    shape = CircleShape,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = accent,
                        selectedLabelColor = Color.White
                    ),
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }
    }

    val controlsBlock: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
        item(key = "creator_sliders", contentType = "sliders") {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = hPad),
                shape = RoundedCornerShape(20.dp),
                color = cardBg,
                border = cardBorder
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Clean 2-tab switcher so controls stay compact & scannable
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape)
                            .background(if (isDark) Color(0x16FFFFFF) else Color(0x0D0E1530))
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(
                            if (isIndonesian) "Dasar" else "Basic",
                            if (isIndonesian) "Warna & Nada" else "Color & Tone"
                        ).forEachIndexed { idx, title ->
                            val selected = sliderTab == idx
                            Surface(
                                onClick = { sliderTab = idx },
                                shape = CircleShape,
                                color = if (selected) (if (isDark) Color(0xFF283142) else Color.White) else Color.Transparent,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (selected) inkPrimary else inkSecondary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    if (sliderTab == 0) {
                        SimpleSliderRow(strings.creatorExposure, state.recipe.exposure, -1.5f..1.5f, "EV", inkPrimary, accent) { v ->
                            onUpdateRecipe { it.copy(exposure = v) }
                        }
                        SimpleSliderRow(strings.creatorContrast, state.recipe.contrast, -1f..1f, "", inkPrimary, accent) { v ->
                            onUpdateRecipe { it.copy(contrast = v) }
                        }
                        SimpleSliderRow(strings.creatorSaturation, state.recipe.saturation, -1f..1f, "", inkPrimary, accent) { v ->
                            onUpdateRecipe { it.copy(saturation = v) }
                        }
                    } else {
                        SimpleSliderRow(strings.creatorTemperature, state.recipe.temperature, -1f..1f, "", inkPrimary, accent) { v ->
                            onUpdateRecipe { it.copy(temperature = v) }
                        }
                        SimpleSliderRow(strings.creatorTint, state.recipe.tint, -1f..1f, "", inkPrimary, accent) { v ->
                            onUpdateRecipe { it.copy(tint = v) }
                        }
                        SimpleSliderRow(strings.creatorShadows, state.recipe.shadows, -1f..1f, "", inkPrimary, accent) { v ->
                            onUpdateRecipe { it.copy(shadows = v) }
                        }
                        SimpleSliderRow(strings.creatorHighlights, state.recipe.highlights, -1f..1f, "", inkPrimary, accent) { v ->
                            onUpdateRecipe { it.copy(highlights = v) }
                        }
                    }
                }
            }
        }

        item(key = "creator_save_card", contentType = "save_card") {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = hPad),
                shape = RoundedCornerShape(20.dp),
                color = cardBg,
                border = cardBorder
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = state.lutName,
                        onValueChange = onNameChange,
                        label = { Text(if (isIndonesian) "Nama LUT" else "LUT Name") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = accent,
                            unfocusedBorderColor = if (isDark) Color(0x28FFFFFF) else Color(0x200E1530)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("creator_name_input")
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(LutCategory.entries.take(8), key = { it.name }, contentType = { "category_chip" }) { cat ->
                            FilterChip(
                                selected = state.category == cat,
                                onClick = { onCategoryChange(cat) },
                                label = { Text(cat.label(isIndonesian), maxLines = 1, style = MaterialTheme.typography.labelMedium) },
                                shape = CircleShape,
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                    Button(
                        onClick = onSaveLut,
                        enabled = !state.isSaving,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("creator_save_button")
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (state.isSaving) "…" else strings.creatorSave,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useSplit = maxWidth >= 760.dp || (maxWidth >= 560.dp && maxWidth > maxHeight)
        if (useSplit) {
            Column(modifier = Modifier.fillMaxSize()) {
                headerBlock()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1.05f)
                            .fillMaxHeight()
                            .padding(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .padding(horizontal = hPad),
                            contentAlignment = Alignment.Center
                        ) {
                            BeforeAfterImageView(
                                beforeBitmap = beforeBitmap,
                                afterBitmap = afterBitmap,
                                splitFraction = splitFraction,
                                onSplitChange = { splitFraction = it },
                                beforeLabel = strings.before,
                                afterLabel = strings.after,
                                isHoldingOriginal = isHoldingOriginal,
                                onHoldOriginalChange = { isHoldingOriginal = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(4f / 3f)
                            )
                        }
                        sampleRowBlock()
                    }
                    LazyColumn(
                        modifier = Modifier
                            .weight(0.95f)
                            .fillMaxHeight(),
                        contentPadding = contentPadding,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        content = controlsBlock
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "creator_header", contentType = "header") { headerBlock() }
                item(key = "creator_preview", contentType = "preview") {
                    BeforeAfterImageView(
                        beforeBitmap = beforeBitmap,
                        afterBitmap = afterBitmap,
                        splitFraction = splitFraction,
                        onSplitChange = { splitFraction = it },
                        beforeLabel = strings.before,
                        afterLabel = strings.after,
                        isHoldingOriginal = isHoldingOriginal,
                        onHoldOriginalChange = { isHoldingOriginal = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = hPad)
                            .heightIn(max = 300.dp)
                            .aspectRatio(4f / 3f)
                    )
                }
                item(key = "creator_sample_row", contentType = "sample_row") { sampleRowBlock() }
                controlsBlock()
            }
        }
    }
}

@Composable
private fun SimpleSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    suffix: String,
    inkPrimary: Color,
    accent: Color,
    onChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), color = inkPrimary)
            Text(
                text = String.format(Locale.US, "%+.2f%s", value, suffix),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = accent
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = accent.copy(alpha = 0.18f)
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}
