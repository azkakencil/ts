package com.example.ui.camera

import android.graphics.Bitmap
import android.util.Range
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.camera.CameraCaptureMode
import com.example.camera.PhysicalLensInfo
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabViolet
import com.example.ui.theme.LocalReduceMotion
import kotlin.math.abs
import kotlin.math.roundToInt

private val ActiveLightBlue = Color(0xFF8FA9FF)
private val GlassRimBrush = Brush.linearGradient(
    listOf(Color(0xC0FFFFFF), Color(0x24FFFFFF), Color(0x5CE0EAFF))
)
private val GlassFillBrush = Brush.verticalGradient(
    listOf(Color(0x42FFFFFF), Color(0x1C171B26), Color(0x520E1118))
)
private val PrismSweepBrush = Brush.sweepGradient(
    listOf(Color(0xFF00C7BE), LabAmber, LabCoral, LabViolet, Color(0xFF00C7BE))
)

/**
 * Circular iOS 27 Liquid Glass icon button with guaranteed 48.dp touch target and
 * thermal/low-spec blur downgrade support.
 */
@Composable
fun CameraGlassCircleButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    isActive: Boolean = false,
    sizeDp: Int = 48,
    reduceBlur: Boolean = false,
    content: @Composable () -> Unit
) {
    val reduceMotion = LocalReduceMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduceMotion) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessHigh),
        label = "glass_btn_scale"
    )
    val borderColor = if (isActive) {
        Brush.linearGradient(listOf(ActiveLightBlue, ActiveLightBlue.copy(alpha = 0.65f)))
    } else {
        GlassRimBrush
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(sizeDp.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(
                if (reduceBlur) Modifier
                else Modifier.shadow(
                    elevation = if (pressed) 2.dp else 8.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.45f),
                    spotColor = Color.Black.copy(alpha = 0.55f)
                )
            )
            .clip(CircleShape)
            .background(if (reduceBlur) Color(0xC812151E) else Color(0x6612151E))
            .background(if (reduceBlur) Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent)) else GlassFillBrush)
            .border(1.1.dp, borderColor, CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(color = Color.White),
                onClick = onClick
            )
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

/**
 * Strictly optical lens pill with spring-sliding active marker.
 * Shows ONLY physically detected lenses (e.g. 0.6x, 1x, 3x).
 * Hidden completely when only 1 rear lens is exposed by Camera2.
 */
@Composable
fun OpticalZoomPill(
    lenses: List<PhysicalLensInfo>,
    selectedLens: PhysicalLensInfo?,
    enabled: Boolean,
    reduceBlur: Boolean,
    onSelectLens: (PhysicalLensInfo) -> Unit,
    modifier: Modifier = Modifier
) {
    if (lenses.size <= 1) return
    val activeIdx = lenses.indexOfFirst { it.key == selectedLens?.key }.coerceAtLeast(0)
    val slotSize = 48.dp
    val visualCircleSize = 38.dp
    val spacing = 2.dp
    val indicatorOffset by animateDpAsState(
        targetValue = (slotSize + spacing) * activeIdx,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "optical_lens_indicator"
    )

    Surface(
        shape = CircleShape,
        color = Color(if (reduceBlur) 0xDA12151E else 0x8A12151E),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
        modifier = modifier.testTag("camera_optical_zoom_pill")
    ) {
        Box(
            modifier = Modifier.padding(3.dp)
        ) {
            // Sliding spring active indicator circle centered inside the 48.dp slot
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .size(slotSize)
            ) {
                Box(
                    modifier = Modifier
                        .size(visualCircleSize)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.22f))
                        .border(1.dp, ActiveLightBlue.copy(alpha = 0.85f), CircleShape)
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(spacing),
                verticalAlignment = Alignment.CenterVertically
            ) {
                lenses.forEachIndexed { idx, lens ->
                    val isSelected = idx == activeIdx
                    val textColor by animateColorAsState(
                        targetValue = if (isSelected) ActiveLightBlue else Color.White.copy(alpha = 0.86f),
                        animationSpec = tween(150),
                        label = "lens_label_color"
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(slotSize)
                            .clip(CircleShape)
                            .clickable(enabled = enabled) { onSelectLens(lens) }
                            .testTag("camera_lens_${lens.label}")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(visualCircleSize)
                        ) {
                            Text(
                                text = if (isSelected) lens.label else lens.label.removeSuffix("x"),
                                color = textColor,
                                fontSize = if (isSelected) 11.sp else 11.sp,
                                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                softWrap = false,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Smart iOS 27 hardware Zoom Bar:
 * - Shows device-supported zoom presets (e.g., 0.5x, 1x, 2x, 5x).
 * - Animates indicator cleanly with spring motion, centered identically on each 48.dp touch slot.
 * - Tapping the active preset reveals a synchronized precision Zoom Slider.
 * - Displays truthful optical vs hardware zoom indicator without fabricating optical support.
 */
@Composable
fun SmartZoomControlBar(
    presets: List<com.example.camera.ZoomPresetOption>,
    currentZoomRatio: Float,
    minZoom: Float,
    maxZoom: Float,
    showSlider: Boolean,
    enabled: Boolean,
    reduceBlur: Boolean,
    isIndonesian: Boolean,
    onSelectPreset: (com.example.camera.ZoomPresetOption) -> Unit,
    onContinuousZoomChange: (Float) -> Unit,
    onToggleSlider: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (presets.size <= 1 && maxZoom <= minZoom + 0.05f) return

    val activeIdx = remember(presets, currentZoomRatio) {
        if (presets.isEmpty()) 0
        else presets.indices.minByOrNull { abs(presets[it].displayZoom - currentZoomRatio) } ?: 0
    }
    val activePreset = presets.getOrNull(activeIdx)
    val nearPreset = activePreset != null && abs(activePreset.displayZoom - currentZoomRatio) < 0.16f
    val activeText = if (nearPreset && activePreset != null) {
        activePreset.label
    } else {
        com.example.camera.CameraLensDetector.formatZoomValue(currentZoomRatio)
    }

    val slotSize = 48.dp
    val visualCircleSize = 38.dp
    val spacing = 2.dp
    val indicatorOffset by animateDpAsState(
        targetValue = (slotSize + spacing) * activeIdx,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium),
        label = "smart_zoom_indicator"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
    ) {
        if (showSlider && maxZoom > minZoom + 0.05f) {
            val isOpticalNow = nearPreset && (activePreset?.isOptical == true)
            Surface(
                shape = CircleShape,
                color = Color(if (reduceBlur) 0xE0131722 else 0x99131722),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                modifier = Modifier
                    .width(268.dp)
                    .testTag("camera_zoom_slider_card")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = activeText,
                        color = ActiveLightBlue,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        softWrap = false,
                        maxLines = 1
                    )
                    androidx.compose.material3.Slider(
                        value = currentZoomRatio.coerceIn(minZoom, maxZoom),
                        onValueChange = { if (enabled) onContinuousZoomChange(it) },
                        valueRange = minZoom..maxZoom,
                        colors = androidx.compose.material3.SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = ActiveLightBlue,
                            inactiveTrackColor = Color.White.copy(alpha = 0.24f)
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (isOpticalNow) {
                            if (isIndonesian) "Optik" else "Optical"
                        } else {
                            "Zoom"
                        },
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        softWrap = false,
                        maxLines = 1
                    )
                }
            }
        }

        Surface(
            shape = CircleShape,
            color = Color(if (reduceBlur) 0xDA12151E else 0x8A12151E),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
            modifier = Modifier.testTag("camera_smart_zoom_pill")
        ) {
            Box(
                modifier = Modifier.padding(3.dp)
            ) {
                if (presets.isNotEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .offset(x = indicatorOffset)
                            .size(slotSize)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(visualCircleSize)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.22f))
                                .border(1.dp, ActiveLightBlue.copy(alpha = 0.85f), CircleShape)
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(spacing),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    presets.forEachIndexed { idx, preset ->
                        val isSelected = idx == activeIdx
                        val textColor by animateColorAsState(
                            targetValue = if (isSelected) ActiveLightBlue else Color.White.copy(alpha = 0.88f),
                            animationSpec = tween(150),
                            label = "smart_zoom_text"
                        )
                        val labelToShow = if (isSelected) activeText else preset.label.removeSuffix("x")
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(slotSize)
                                .clip(CircleShape)
                                .clickable(enabled = enabled) {
                                    if (isSelected && nearPreset) {
                                        onToggleSlider()
                                    } else {
                                        onSelectPreset(preset)
                                    }
                                }
                                .testTag("camera_zoom_${preset.label}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(visualCircleSize)
                                    .clip(CircleShape)
                                    .background(
                                        if (!isSelected) Color.White.copy(alpha = 0.08f) else Color.Transparent
                                    )
                            ) {
                                Text(
                                    text = labelToShow,
                                    color = textColor,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                    softWrap = false,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}


/**
 * Swipeable iOS 27 Glass Mode Capsule (Foto, Video, and Potret only when supported).
 */
@Composable
fun CaptureModeSwitcher(
    mode: CameraCaptureMode,
    supportsPortrait: Boolean,
    isIndonesian: Boolean,
    enabled: Boolean,
    reduceBlur: Boolean,
    onSelectMode: (CameraCaptureMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val modes = remember(supportsPortrait, isIndonesian) {
        buildList {
            add(CameraCaptureMode.PHOTO to if (isIndonesian) "Foto" else "Photo")
            add(CameraCaptureMode.VIDEO to "Video")
            if (supportsPortrait) {
                add(CameraCaptureMode.PORTRAIT to if (isIndonesian) "Potret" else "Portrait")
            }
        }
    }
    Surface(
        shape = CircleShape,
        color = Color(if (reduceBlur) 0xDA12151E else 0x8A12151E),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            modes.forEach { (itemMode, label) ->
                val active = mode == itemMode
                Surface(
                    onClick = { if (enabled) onSelectMode(itemMode) },
                    shape = CircleShape,
                    color = if (active) Color.White.copy(alpha = 0.20f) else Color.Transparent,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 38.dp)
                        .testTag("camera_mode_${itemMode.name.lowercase()}")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = label,
                            color = if (active) ActiveLightBlue else Color.White.copy(alpha = 0.78f),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                letterSpacing = 0.4.sp
                            )
                        )
                    }
                }
            }
        }
    }
}

/**
 * 76.dp white Shutter button with 4.dp outer ring.
 * Inner disk shrinks lightly on press; red morphing to rounded square in Video mode.
 */
@Composable
fun CameraShutterButton(
    mode: CameraCaptureMode,
    isRecording: Boolean,
    isCapturing: Boolean,
    isIndonesian: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalReduceMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && !reduceMotion) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessHigh),
        label = "shutter_press_scale"
    )
    val innerSize by animateDpAsState(
        targetValue = when {
            isRecording -> 28.dp
            pressed -> 54.dp
            else -> 60.dp
        },
        animationSpec = tween(160),
        label = "shutter_inner_size"
    )
    val innerCorner by animateDpAsState(
        targetValue = if (isRecording) 9.dp else 30.dp,
        animationSpec = tween(180),
        label = "shutter_inner_corner"
    )
    val innerColor = when {
        mode == CameraCaptureMode.VIDEO -> Color(0xFFFF453A)
        isCapturing -> Color.White.copy(alpha = 0.65f)
        else -> Color.White
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(76.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.20f))
            .border(4.dp, Color.White, CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .testTag("camera_shutter_button")
    ) {
        Box(
            modifier = Modifier
                .size(innerSize)
                .clip(RoundedCornerShape(innerCorner))
                .background(innerColor)
        )
    }
}

/**
 * Bottom-left 52.dp circular gallery thumbnail with thin white rim.
 */
@Composable
fun LastCaptureThumbnailButton(
    thumbnail: Bitmap?,
    isVideo: Boolean,
    isIndonesian: Boolean,
    reduceBlur: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalReduceMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduceMotion) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessHigh),
        label = "gallery_thumb_scale"
    )
    val safeThumb = thumbnail?.takeIf { !it.isRecycled }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(52.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(Color(if (reduceBlur) 0xDA141822 else 0x8A141822))
            .border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(color = Color.White),
                onClick = onClick
            )
            .testTag("camera_last_capture_thumb")
    ) {
        if (safeThumb != null) {
            Image(
                bitmap = safeThumb.asImageBitmap(),
                contentDescription = if (isIndonesian) "Buka galeri" else "Open gallery",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (isVideo) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f))
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        } else {
            Icon(
                imageVector = Icons.Rounded.PhotoLibrary,
                contentDescription = if (isIndonesian) "Buka galeri" else "Open gallery",
                tint = Color.White.copy(alpha = 0.92f),
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
fun CameraGridOverlay(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val color = Color.White.copy(alpha = 0.30f)
        val stroke = 1.dp.toPx()
        val thirdW = size.width / 3f
        val thirdH = size.height / 3f
        drawLine(color, Offset(thirdW, 0f), Offset(thirdW, size.height), stroke)
        drawLine(color, Offset(thirdW * 2f, 0f), Offset(thirdW * 2f, size.height), stroke)
        drawLine(color, Offset(0f, thirdH), Offset(size.width, thirdH), stroke)
        drawLine(color, Offset(0f, thirdH * 2f), Offset(size.width, thirdH * 2f), stroke)
    }
}

@Composable
fun CameraHorizonLevelOverlay(
    rollDegrees: Float,
    modifier: Modifier = Modifier
) {
    val isLevel = abs(rollDegrees) <= 1.2f
    val color = if (isLevel) ActiveLightBlue else Color.White.copy(alpha = 0.72f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .height(24.dp)
    ) {
        Canvas(
            modifier = Modifier
                .width(120.dp)
                .height(18.dp)
                .graphicsLayer { rotationZ = -rollDegrees.coerceIn(-45f, 45f) }
        ) {
            val cy = size.height / 2f
            val stroke = if (isLevel) 2.2.dp.toPx() else 1.4.dp.toPx()
            drawLine(color, Offset(0f, cy), Offset(size.width * 0.35f, cy), stroke, StrokeCap.Round)
            drawLine(color, Offset(size.width * 0.65f, cy), Offset(size.width, cy), stroke, StrokeCap.Round)
            if (isLevel) {
                drawCircle(color, radius = 2.5.dp.toPx(), center = Offset(size.width / 2f, cy))
            }
        }
    }
}

/**
 * Tap-to-focus reticle with AE/AF Lock badge AND vertical drag EV exposure bar directly beside it.
 */
@Composable
fun FocusReticleOverlay(
    point: Offset,
    isLocked: Boolean,
    exposureSteps: Int,
    exposureRange: Range<Int>?,
    isIndonesian: Boolean,
    onExposureChange: (Int) -> Unit,
    onToggleLock: () -> Unit,
    modifier: Modifier = Modifier
) {
    val color = if (isLocked) ActiveLightBlue else Color.White
    var evAccum by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier.offset {
            IntOffset((point.x - 40.dp.toPx()).roundToInt(), (point.y - 40.dp.toPx()).roundToInt())
        }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(74.dp)
                        .border(if (isLocked) 2.dp else 1.5.dp, color, RoundedCornerShape(12.dp))
                )
                if (isLocked) {
                    Spacer(Modifier.height(4.dp))
                    Surface(
                        onClick = onToggleLock,
                        shape = CircleShape,
                        color = ActiveLightBlue
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = if (isIndonesian) "Buka kunci AE/AF" else "Unlock AE/AF",
                                tint = Color(0xFF0E1320),
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = "AE/AF",
                                color = Color(0xFF0E1320),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }

            if (exposureRange != null && exposureRange.upper > exposureRange.lower) {
                val rangeSpan = (exposureRange.upper - exposureRange.lower).coerceAtLeast(1)
                val fraction = ((exposureSteps - exposureRange.lower).toFloat() / rangeSpan.toFloat())
                    .coerceIn(0f, 1f)
                Spacer(Modifier.width(10.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(34.dp)
                        .height(110.dp)
                        .clip(CircleShape)
                        .background(Color(0x9012151E))
                        .pointerInput(exposureRange, exposureSteps) {
                            detectVerticalDragGestures(
                                onDragStart = { evAccum = 0f },
                                onDragEnd = { evAccum = 0f },
                                onDragCancel = { evAccum = 0f }
                            ) { change, dragY ->
                                change.consume()
                                evAccum -= dragY
                                val stepPx = 10f
                                val deltaSteps = (evAccum / stepPx).toInt()
                                if (deltaSteps != 0) {
                                    evAccum -= deltaSteps * stepPx
                                    val next = (exposureSteps + deltaSteps)
                                        .coerceIn(exposureRange.lower, exposureRange.upper)
                                    onExposureChange(next)
                                }
                            }
                        }
                ) {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .fillMaxHeight(0.76f)
                            .background(Color.White.copy(alpha = 0.28f), CircleShape)
                    )
                    Icon(
                        imageVector = Icons.Rounded.WbSunny,
                        contentDescription = if (isIndonesian) "Geser vertikal untuk Exposure" else "Slide vertically for EV",
                        tint = ActiveLightBlue,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .offset(y = (-12 - fraction * 68f).dp)
                            .size(18.dp)
                    )
                }
            }
        }
    }
}

/**
 * Reliable conservative smudge warning chip ("Bersihkan lensa").
 */
@Composable
fun CleanLensBanner(
    isIndonesian: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CircleShape,
        color = Color(0xDC1B1E28),
        border = BorderStroke(1.dp, ActiveLightBlue.copy(alpha = 0.6f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.CleaningServices,
                contentDescription = null,
                tint = ActiveLightBlue,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = if (isIndonesian) "Bersihkan lensa" else "Clean lens",
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = if (isIndonesian) "Tutup" else "Dismiss",
                    tint = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

@Composable
fun CameraPermissionScreen(
    isPermanentlyDenied: Boolean,
    isIndonesian: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    onBack: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(24.dp)
    ) {
        CameraGlassCircleButton(
            onClick = onBack,
            contentDescription = if (isIndonesian) "Kembali" else "Back",
            sizeDp = 44,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 24.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(76.dp)
                    .background(Color(0xFF151923), CircleShape)
                    .border(2.dp, PrismSweepBrush, CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CameraAlt,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(34.dp)
                )
            }
            Text(
                text = if (isIndonesian) "Akses Kamera Diperlukan" else "Camera Access Needed",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                textAlign = TextAlign.Center
            )
            Text(
                text = if (isIndonesian) {
                    "LutStudio membutuhkan izin kamera untuk preview LUT real-time dan deteksi lensa optik. Izin mikrofon hanya diminta saat merekam video."
                } else {
                    "LutStudio needs camera permission for real-time LUT preview and optical lens detection. Microphone access is only requested when recording video."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.72f),
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = if (isPermanentlyDenied) onOpenSettings else onRequestPermission,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF3D6BFF),
                    contentColor = Color.White
                ),
                modifier = Modifier.heightIn(min = 50.dp)
            ) {
                Text(
                    text = if (isPermanentlyDenied) {
                        if (isIndonesian) "Buka Pengaturan" else "Open Settings"
                    } else {
                        if (isIndonesian) "Izinkan Kamera" else "Allow Camera"
                    },
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 18.dp)
                )
            }
        }
    }
}
