package com.example.ui.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FaceRetouchingNatural
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.camera.CameraLutFilterTab
import com.example.camera.CameraSaveMode
import com.example.domain.lut.CubeLut
import com.example.domain.model.LutItem
import com.example.ui.components.FilmStripCache
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabViolet
import com.example.ui.theme.LocalReduceMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val LutActiveBlue = Color(0xFF8FA9FF)
private val LutPrismBrush = Brush.sweepGradient(
    listOf(Color(0xFF00C7BE), LabAmber, LabCoral, LabViolet, Color(0xFF00C7BE))
)

/**
 * Floating Liquid Glass "LUTs" capsule matching the LutStudio AI sparkle aesthetic,
 * positioned 12.dp directly above the 52.dp Gallery thumbnail on the bottom-left.
 */
@Composable
fun FloatingCameraLutsCapsule(
    isOpen: Boolean,
    hasActiveLut: Boolean,
    reduceBlur: Boolean,
    isIndonesian: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalReduceMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduceMotion) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessHigh),
        label = "camera_luts_capsule_scale"
    )

    Surface(
        shape = CircleShape,
        color = if (reduceBlur) Color(0xEB141822) else Color(0xBA141822),
        border = if (hasActiveLut || isOpen) {
            BorderStroke(1.35.dp, LutPrismBrush)
        } else {
            BorderStroke(1.dp, Color.White.copy(alpha = 0.30f))
        },
        shadowElevation = if (reduceBlur) 2.dp else 6.dp,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(color = Color.White),
                onClick = onClick
            )
            .testTag("camera_luts_button")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = if (isOpen) Icons.Rounded.Close else Icons.Rounded.AutoFixHigh,
                contentDescription = if (isIndonesian) "Buka strip LUTs" else "Open LUTs strip",
                tint = if (hasActiveLut) LutActiveBlue else Color.White,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "LUTs",
                color = if (hasActiveLut) LutActiveBlue else Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * Expandable iOS 27 Liquid Glass LUT Film-Strip Panel:
 * - Live LUT preview strip, Favorites filter & heart toggle, "Tanpa LUT"
 * - Real-time GPU Intensity slider (0..100%)
 * - Skin Tone Protection toggle + Save Original alongside LUT toggle
 */
@Composable
fun CameraLutFilmStripPanel(
    allLuts: List<LutItem>,
    selectedLutId: String?,
    lutIntensity: Float,
    skinToneProtection: Boolean,
    saveMode: CameraSaveMode,
    filterTab: CameraLutFilterTab,
    isIndonesian: Boolean,
    reduceBlur: Boolean,
    lutProvider: suspend (LutItem) -> CubeLut,
    onSelectFilterTab: (CameraLutFilterTab) -> Unit,
    onSelectLut: (String?) -> Unit,
    onIntensityChange: (Float) -> Unit,
    onToggleSkinToneProtection: () -> Unit,
    onToggleSaveOriginal: () -> Unit,
    onToggleFavorite: (LutItem) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val sampleBase = remember {
        runCatching {
            val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
            val raw = BitmapFactory.decodeResource(context.resources, R.drawable.img_sample_portrait, opts)
            if (raw != null) {
                Bitmap.createScaledBitmap(raw, 96, 96, true).also { if (it !== raw) raw.recycle() }
            } else null
        }.getOrNull()
    }

    val displayedLuts = remember(allLuts, filterTab) {
        val visible = allLuts.filter { !it.isHidden }
        when (filterTab) {
            CameraLutFilterTab.ALL -> visible.sortedByDescending { it.popularityScore }.take(60)
            CameraLutFilterTab.FAVORITES -> visible.filter { it.isFavorite }
        }
    }
    val selectedLut = remember(allLuts, selectedLutId) { allLuts.find { it.id == selectedLutId } }

    Surface(
        shape = RoundedCornerShape(26.dp),
        color = if (reduceBlur) Color(0xF5131620) else Color(0xE2131620),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .testTag("camera_lut_panel")
    ) {
        Column(
            modifier = Modifier.padding(top = 10.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header row: Semua / Favorit, Skin Tone Protection chip, Save Original chip, Favorite heart, Close
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(
                        CameraLutFilterTab.ALL to if (isIndonesian) "Semua" else "All",
                        CameraLutFilterTab.FAVORITES to if (isIndonesian) "Favorit" else "Favs"
                    ).forEach { (tab, label) ->
                        val active = filterTab == tab
                        Surface(
                            onClick = { onSelectFilterTab(tab) },
                            shape = CircleShape,
                            color = if (active) LutActiveBlue else Color.White.copy(alpha = 0.14f),
                            modifier = Modifier.heightIn(min = 34.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = label,
                                    color = if (active) Color(0xFF0E1320) else Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (selectedLut != null) {
                        IconButton(
                            onClick = { onToggleFavorite(selectedLut) },
                            modifier = Modifier.testTag("camera_lut_favorite_toggle")
                        ) {
                            Icon(
                                imageVector = if (selectedLut.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = if (isIndonesian) "Favorit LUT" else "Favorite LUT",
                                tint = if (selectedLut.isFavorite) LabCoral else Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    IconButton(onClick = onClose) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = if (isIndonesian) "Tutup panel LUT" else "Close LUT panel",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Skin Tone Protection & Save Original toggles
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val skinBg by animateColorAsState(
                    if (skinToneProtection) LutActiveBlue.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f),
                    label = "skin_protect_bg"
                )
                Surface(
                    onClick = onToggleSkinToneProtection,
                    shape = CircleShape,
                    color = skinBg,
                    border = BorderStroke(
                        1.dp,
                        if (skinToneProtection) LutActiveBlue else Color.White.copy(alpha = 0.16f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("camera_skin_tone_protection_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FaceRetouchingNatural,
                            contentDescription = null,
                            tint = if (skinToneProtection) LutActiveBlue else Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isIndonesian) "Skin Tone Protection" else "Skin Tone Protection",
                            color = if (skinToneProtection) LutActiveBlue else Color.White.copy(alpha = 0.84f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                val saveOrig = saveMode == CameraSaveMode.LUT_AND_ORIGINAL
                Surface(
                    onClick = onToggleSaveOriginal,
                    shape = CircleShape,
                    color = if (saveOrig) LutActiveBlue.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f),
                    border = BorderStroke(
                        1.dp,
                        if (saveOrig) LutActiveBlue else Color.White.copy(alpha = 0.16f)
                    ),
                    modifier = Modifier.testTag("camera_save_original_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = null,
                            tint = if (saveOrig) LutActiveBlue else Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (saveOrig) {
                                if (isIndonesian) "+ Asli" else "+ Orig"
                            } else {
                                if (isIndonesian) "LUT Saja" else "LUT Only"
                            },
                            color = if (saveOrig) LutActiveBlue else Color.White.copy(alpha = 0.84f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Film-strip horizontal thumbnails
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "camera_no_lut") {
                    val isSelected = selectedLutId == null
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(64.dp)
                            .clickable { onSelectLut(null) }
                            .testTag("camera_lut_none")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(58.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.12f))
                                .border(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) LutActiveBlue else Color.White.copy(alpha = 0.25f),
                                    shape = RoundedCornerShape(14.dp)
                                )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Block,
                                contentDescription = null,
                                tint = if (isSelected) LutActiveBlue else Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = if (isIndonesian) "Tanpa LUT" else "No LUT",
                            color = if (isSelected) LutActiveBlue else Color.White.copy(alpha = 0.85f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (displayedLuts.isEmpty() && filterTab == CameraLutFilterTab.FAVORITES) {
                    item(key = "camera_fav_empty") {
                        Box(
                            modifier = Modifier
                                .height(72.dp)
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isIndonesian) "Belum ada LUT favorit" else "No favorite LUTs yet",
                                color = Color.White.copy(alpha = 0.65f),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                } else {
                    items(displayedLuts, key = { it.id }) { item ->
                        CameraLutThumbItem(
                            item = item,
                            sampleBase = sampleBase,
                            isSelected = selectedLutId == item.id,
                            lutProvider = lutProvider,
                            onClick = { onSelectLut(item.id) }
                        )
                    }
                }
            }

            // Real-time LUT Intensity Slider
            if (selectedLut != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (isIndonesian) "Intensitas" else "Intensity",
                        color = Color.White.copy(alpha = 0.84f),
                        fontSize = 11.sp
                    )
                    Slider(
                        value = lutIntensity,
                        onValueChange = onIntensityChange,
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = LutActiveBlue,
                            activeTrackColor = LutActiveBlue,
                            inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("camera_lut_intensity_slider")
                    )
                    Text(
                        text = "${(lutIntensity * 100f).roundToInt()}%",
                        color = LutActiveBlue,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        modifier = Modifier.width(38.dp),
                        textAlign = TextAlign.End
                    )
                }
            }
        }
    }
}

@Composable
private fun CameraLutThumbItem(
    item: LutItem,
    sampleBase: Bitmap?,
    isSelected: Boolean,
    lutProvider: suspend (LutItem) -> CubeLut,
    onClick: () -> Unit
) {
    val cacheKey = "cam_strip_${item.id}"
    var thumb by remember(cacheKey) { mutableStateOf(FilmStripCache.get(cacheKey)) }
    LaunchedEffect(cacheKey, sampleBase) {
        if (thumb != null || sampleBase == null || sampleBase.isRecycled) return@LaunchedEffect
        val rendered = withContext(Dispatchers.Default) {
            FilmStripCache.renderSemaphore.withPermit {
                FilmStripCache.get(cacheKey)?.let { return@withPermit it }
                val lut = runCatching { lutProvider(item) }.getOrNull() ?: return@withPermit null
                val w = sampleBase.width
                val h = sampleBase.height
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val pixels = IntArray(w * h)
                sampleBase.getPixels(pixels, 0, w, 0, 0, w, h)
                val rgb = FloatArray(3)
                val inv = 1f / 255f
                for (i in pixels.indices) {
                    val c = pixels[i]
                    val r = ((c ushr 16) and 0xFF) * inv
                    val g = ((c ushr 8) and 0xFF) * inv
                    val b = (c and 0xFF) * inv
                    lut.sampleTrilinear(r, g, b, rgb)
                    pixels[i] = (0xFF shl 24) or
                        ((rgb[0] * 255f).toInt().coerceIn(0, 255) shl 16) or
                        ((rgb[1] * 255f).toInt().coerceIn(0, 255) shl 8) or
                        (rgb[2] * 255f).toInt().coerceIn(0, 255)
                }
                out.setPixels(pixels, 0, w, 0, 0, w, h)
                FilmStripCache.put(cacheKey, out)
                out
            }
        }
        thumb = rendered
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(64.dp)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF1F2430))
                .border(
                    width = if (isSelected) 2.dp else 1.dp,
                    color = if (isSelected) LutActiveBlue else Color.White.copy(alpha = 0.25f),
                    shape = RoundedCornerShape(14.dp)
                )
        ) {
            val bmp = thumb ?: sampleBase
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (item.isFavorite) {
                Icon(
                    imageVector = Icons.Rounded.Favorite,
                    contentDescription = null,
                    tint = LabCoral,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(12.dp)
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = item.name,
            color = if (isSelected) LutActiveBlue else Color.White.copy(alpha = 0.85f),
            fontSize = 10.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
