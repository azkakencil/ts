package com.example.ui.camera

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Exposure
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.HdrOn
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.MotionPhotosOn
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.PhotoSizeSelectLarge
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tonality
import androidx.compose.material.icons.rounded.VideoStable
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.camera.CameraAspectRatio
import com.example.camera.CameraCaptureMode
import com.example.camera.CameraExtensionMode
import com.example.camera.CameraFlashMode
import com.example.camera.CameraPhotoFormat
import com.example.camera.CameraQuickControl
import com.example.camera.CameraResolutionTier
import com.example.camera.CameraSaveMode
import com.example.camera.CameraUiState
import com.example.camera.LivePhotoQuality
import com.example.camera.LivePhotoStatus
import com.example.ui.theme.LocalReduceMotion
import kotlin.math.roundToInt

private val TopActiveBlue = Color(0xFF8FA9FF)
private val LiveGold = Color(0xFFFFD60A)
private val LiveSavedGreen = Color(0xFF34C759)
private val IosSheetGlass = Color(0xEE11141F)
private val IosSheetLite = Color(0xF811141F)
private val IosCardSurface = Color(0x16FFFFFF)

/**
 * Single Unified iOS 27 Top Navigation Bar:
 * - Left: 44.dp Liquid Glass Back circle.
 * - Right: ONE single compact translucent Liquid Glass capsule containing all mode-specific
 *   quick controls + divider + 6-dot (2x3) Settings button at the far right end.
 */
@Composable
fun CameraTopBar(
    state: CameraUiState,
    isIndonesian: Boolean,
    reduceBlur: Boolean,
    onBack: () -> Unit,
    onControlClick: (CameraQuickControl) -> Unit,
    onOpenSettingsTray: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeTopControls = remember(state.captureMode) {
        if (state.captureMode == CameraCaptureMode.VIDEO) {
            CameraQuickControl.VIDEO_TOP_BAR
        } else {
            CameraQuickControl.PHOTO_TOP_BAR
        }
    }

    val reduceMotion = LocalReduceMotion.current
    val shouldPulseLive = !reduceMotion &&
        state.isLivePhotoEnabled &&
        state.livePhotoStatus == LivePhotoStatus.ON &&
        state.captureMode != CameraCaptureMode.VIDEO
    val pulseAlpha = if (shouldPulseLive) {
        rememberInfiniteTransition(label = "live_nav_pulse").animateFloat(
            initialValue = 0.45f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
            label = "live_pulse_alpha"
        ).value
    } else 1.0f

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CameraGlassCircleButton(
            onClick = onBack,
            contentDescription = if (isIndonesian) "Kembali" else "Back",
            sizeDp = 44,
            reduceBlur = reduceBlur,
            modifier = Modifier.testTag("camera_back_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }

        if (state.isRecording) {
            val mins = state.recordingDurationSec / 60
            val secs = state.recordingDurationSec % 60
            Surface(
                shape = CircleShape,
                color = Color(0xD41B0D0F),
                border = BorderStroke(1.dp, Color(0x99FF453A)),
                modifier = Modifier.padding(horizontal = 8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .background(Color(0xFFFF453A), CircleShape)
                    )
                    Text(
                        text = String.format("%02d:%02d", mins, secs),
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        )
                    )
                    if (!state.recordingHasAudio) {
                        Icon(
                            imageVector = Icons.Rounded.MicOff,
                            contentDescription = if (isIndonesian) "Tanpa audio" else "Muted",
                            tint = Color(0xFFFFB74D),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.size(44.dp))
        } else {
            // Single unified compact translucent iOS 27 Liquid Glass capsule on the right
            Surface(
                shape = CircleShape,
                color = Color(if (reduceBlur) 0xDC131722 else 0x8F131722),
                border = BorderStroke(
                    1.dp,
                    Brush.linearGradient(
                        listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.14f))
                    )
                ),
                shadowElevation = if (reduceBlur) 2.dp else 8.dp,
                modifier = Modifier
                    .padding(start = 10.dp)
                    .testTag("camera_unified_top_capsule")
            ) {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 5.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    activeTopControls.forEach { control ->
                        val spec = resolveControlVisual(control, state, isIndonesian)
                        val isLive = control == CameraQuickControl.LIVE_PHOTO
                        val tint = when {
                            isLive && state.livePhotoStatus == LivePhotoStatus.SAVED -> LiveSavedGreen
                            isLive && state.isLivePhotoEnabled -> LiveGold
                            spec.isActive -> TopActiveBlue
                            else -> Color.White.copy(alpha = 0.90f)
                        }
                        val bgTint = when {
                            isLive && state.isLivePhotoEnabled -> tint.copy(alpha = 0.18f)
                            spec.isActive -> TopActiveBlue.copy(alpha = 0.20f)
                            else -> Color.Transparent
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .heightIn(min = 36.dp)
                                .clip(CircleShape)
                                .background(bgTint)
                                .clickable { onControlClick(control) }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("camera_top_${control.name.lowercase()}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = spec.icon,
                                        contentDescription = spec.label,
                                        tint = tint,
                                        modifier = Modifier
                                            .size(16.dp)
                                            .graphicsLayer {
                                                if (isLive && (state.livePhotoStatus == LivePhotoStatus.ON || state.livePhotoStatus == LivePhotoStatus.PROCESSING)) {
                                                    alpha = pulseAlpha
                                                    scaleX = 0.94f + 0.12f * pulseAlpha
                                                    scaleY = 0.94f + 0.12f * pulseAlpha
                                                }
                                            }
                                    )
                                    if (isLive && state.isLivePhotoEnabled) {
                                        val dotColor = when (state.livePhotoStatus) {
                                            LivePhotoStatus.READY -> LiveGold
                                            LivePhotoStatus.PROCESSING -> TopActiveBlue
                                            LivePhotoStatus.SAVED -> LiveSavedGreen
                                            LivePhotoStatus.ON -> LiveGold.copy(alpha = pulseAlpha)
                                            LivePhotoStatus.OFF -> Color.Transparent
                                        }
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .offset(x = 2.dp, y = (-2).dp)
                                                .size(5.dp)
                                                .clip(CircleShape)
                                                .background(dotColor)
                                        )
                                    }
                                }
                                if (spec.compactNavLabel != null) {
                                    Text(
                                        text = spec.compactNavLabel,
                                        color = tint,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    // Thin hairline divider inside unified capsule
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .width(1.dp)
                            .height(18.dp)
                            .background(Color.White.copy(alpha = 0.20f))
                    )

                    // 6-dot (2 columns x 3 rows) Settings button integrated inside the far right
                    val settingsBg = if (state.showControlsTray) TopActiveBlue.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.08f)
                    val dotColor = if (state.showControlsTray) TopActiveBlue else Color.White
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .clickable(onClick = onOpenSettingsTray)
                            .padding(2.dp)
                            .testTag("camera_open_tray_button")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(settingsBg)
                        ) {
                            Canvas(modifier = Modifier.size(14.dp)) {
                                val r = 1.65.dp.toPx()
                                val colX = listOf(size.width * 0.30f, size.width * 0.70f)
                                val rowY = listOf(size.height * 0.20f, size.height * 0.50f, size.height * 0.80f)
                                for (x in colX) {
                                    for (y in rowY) {
                                        drawCircle(
                                            color = dotColor,
                                            radius = r,
                                            center = Offset(x, y)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Redesigned iOS 27 Liquid Glass Camera Settings Sheet:
 * - Frosted deep glass modal with hairline specular border, grouped rounded cards,
 *   segmented pill controls, live status badge, and dedicated Foto Live settings.
 */
@Composable
fun CameraControlsTraySheet(
    state: CameraUiState,
    isIndonesian: Boolean,
    reduceBlur: Boolean,
    onControlClick: (CameraQuickControl) -> Unit,
    onExposureStepsChange: (Int) -> Unit,
    onExtensionModeChange: (CameraExtensionMode) -> Unit,
    onSaveModeChange: (CameraSaveMode) -> Unit,
    onToggleVolumeShutter: () -> Unit,
    onToggleLivePhotoAudio: () -> Unit,
    onLivePhotoDurationChange: (Int) -> Unit,
    onLivePhotoQualityChange: (LivePhotoQuality) -> Unit,
    onToggleLivePhotoSaveAsLive: () -> Unit,
    onToggleLivePhotoBatterySaver: () -> Unit,
    onDismiss: () -> Unit
) {
    var sheetDragY by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.52f))
            .clickable(onClick = onDismiss)
            .testTag("camera_controls_tray_backdrop")
    ) {
        Surface(
            shape = RoundedCornerShape(38.dp),
            color = if (reduceBlur) IosSheetLite else IosSheetGlass,
            border = BorderStroke(
                1.dp,
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.38f), Color.White.copy(alpha = 0.10f))
                )
            ),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 10.dp, vertical = 10.dp)
                .heightIn(max = 660.dp)
                .offset { IntOffset(0, sheetDragY.roundToInt()) }
                .clickable(enabled = false, onClick = {})
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            if (sheetDragY > 140f) onDismiss()
                            sheetDragY = 0f
                        },
                        onDragCancel = { sheetDragY = 0f }
                    ) { _, delta ->
                        sheetDragY = (sheetDragY + delta).coerceAtLeast(0f)
                    }
                }
                .testTag("camera_controls_tray_sheet")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Handle & iOS 27 Floating Circular Header
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.34f))
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(TopActiveBlue.copy(alpha = 0.20f))
                                    .border(1.dp, TopActiveBlue.copy(alpha = 0.55f), CircleShape)
                            ) {
                                Canvas(modifier = Modifier.size(16.dp)) {
                                    val r = 1.8.dp.toPx()
                                    val colX = listOf(size.width * 0.28f, size.width * 0.72f)
                                    val rowY = listOf(size.height * 0.20f, size.height * 0.50f, size.height * 0.80f)
                                    for (x in colX) {
                                        for (y in rowY) {
                                            drawCircle(color = TopActiveBlue, radius = r, center = Offset(x, y))
                                        }
                                    }
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = if (isIndonesian) "Pengaturan Kamera" else "Camera Settings",
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = (-0.2).sp
                                    )
                                )
                                Text(
                                    text = state.selectedLens?.let {
                                        "${it.label} · ${it.megapixelLabel} · ${state.aspectRatio.label}"
                                    } ?: state.aspectRatio.label,
                                    color = TopActiveBlue,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onDismiss)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .border(0.8.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = if (isIndonesian) "Tutup" else "Close",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // Section 1: 4-Column Circular iOS 27 Control Center Orbs (Bulat, bukan kotak)
                val rows = remember { CameraQuickControl.ALL_TRAY_CONTROLS.chunked(4) }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowItems.forEach { control ->
                                val spec = resolveControlVisual(control, state, isIndonesian)
                                val accent = if (control == CameraQuickControl.LIVE_PHOTO && spec.isActive) {
                                    LiveGold
                                } else {
                                    TopActiveBlue
                                }
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Surface(
                                        onClick = { onControlClick(control) },
                                        shape = CircleShape,
                                        color = if (spec.isActive) accent.copy(alpha = 0.24f) else IosCardSurface,
                                        border = BorderStroke(
                                            1.dp,
                                            if (spec.isActive) accent.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.18f)
                                        ),
                                        modifier = Modifier
                                            .size(54.dp)
                                            .testTag("tray_ctrl_${control.name.lowercase()}")
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                            Icon(
                                                imageVector = spec.icon,
                                                contentDescription = spec.label,
                                                tint = if (spec.isActive) accent else Color.White,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = spec.label,
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = if (spec.isActive) accent.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.08f)
                                    ) {
                                        Text(
                                            text = spec.shortValue,
                                            color = if (spec.isActive) accent else Color.White.copy(alpha = 0.62f),
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            repeat(4 - rowItems.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }

                // Section 2: EV Exposure Pill-Rounded Glass Card
                val range = state.selectedLens?.aeCompensationRange
                if (range != null && range.upper > range.lower) {
                    Surface(
                        shape = RoundedCornerShape(30.dp),
                        color = IosCardSurface,
                        border = BorderStroke(0.9.dp, Color.White.copy(alpha = 0.14f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(TopActiveBlue.copy(alpha = 0.18f))
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Exposure,
                                            contentDescription = null,
                                            tint = TopActiveBlue,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Text(
                                        text = if (isIndonesian) "Kompensasi Eksposur" else "Exposure Compensation",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = TopActiveBlue.copy(alpha = 0.18f)
                                    ) {
                                        Text(
                                            text = "${formatEvSteps(state.exposureSteps, state.selectedLens?.aeCompensationStep)} EV",
                                            color = TopActiveBlue,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                        )
                                    }
                                    if (state.exposureSteps != 0) {
                                        Surface(
                                            onClick = { onExposureStepsChange(0) },
                                            shape = CircleShape,
                                            color = Color.White.copy(alpha = 0.14f),
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Text(
                                                text = "Reset",
                                                color = Color.White,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            Slider(
                                value = state.exposureSteps.toFloat(),
                                onValueChange = { onExposureStepsChange(it.roundToInt()) },
                                valueRange = range.lower.toFloat()..range.upper.toFloat(),
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = TopActiveBlue,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.22f)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                // Section 3: Dedicated iOS 27 Foto Live Configuration Pill Card
                Surface(
                    shape = RoundedCornerShape(30.dp),
                    color = IosCardSurface,
                    border = BorderStroke(
                        0.9.dp,
                        if (state.isLivePhotoEnabled) LiveGold.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.14f)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val liveStatusLabel = when (state.livePhotoStatus) {
                            LivePhotoStatus.OFF -> if (isIndonesian) "Mati" else "Off"
                            LivePhotoStatus.ON -> if (isIndonesian) "Menyiapkan Buffer" else "Buffering"
                            LivePhotoStatus.READY -> if (isIndonesian) "Buffer Siap" else "Buffer Ready"
                            LivePhotoStatus.PROCESSING -> if (isIndonesian) "Menyimpan..." else "Saving..."
                            LivePhotoStatus.SAVED -> if (isIndonesian) "Tersimpan" else "Saved"
                        }
                        val liveStatusColor = when (state.livePhotoStatus) {
                            LivePhotoStatus.OFF -> Color.White.copy(alpha = 0.52f)
                            LivePhotoStatus.ON -> TopActiveBlue
                            LivePhotoStatus.READY -> LiveGold
                            LivePhotoStatus.PROCESSING -> TopActiveBlue
                            LivePhotoStatus.SAVED -> LiveSavedGreen
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (state.isLivePhotoEnabled) LiveGold.copy(alpha = 0.22f)
                                            else Color.White.copy(alpha = 0.10f)
                                        )
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MotionPhotosOn,
                                        contentDescription = null,
                                        tint = if (state.isLivePhotoEnabled) LiveGold else Color.White.copy(alpha = 0.80f),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = if (isIndonesian) "Foto Live (Pre-Capture)" else "Live Photo (Pre-Capture)",
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = liveStatusLabel,
                                        color = liveStatusColor,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            IosPillToggle(
                                checked = state.isLivePhotoEnabled,
                                activeColor = LiveGold,
                                onToggle = { onControlClick(CameraQuickControl.LIVE_PHOTO) }
                            )
                        }

                        AnimatedVisibility(visible = state.isLivePhotoEnabled) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                HorizontalDivider(color = Color.White.copy(alpha = 0.10f))

                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = if (isIndonesian) {
                                            "Durasi Rekam (${state.livePhotoDurationSec / 2f}d sebelum + ${state.livePhotoDurationSec / 2f}d sesudah)"
                                        } else {
                                            "Capture Window (${state.livePhotoDurationSec / 2f}s pre + ${state.livePhotoDurationSec / 2f}s post)"
                                        },
                                        color = Color.White.copy(alpha = 0.72f),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    IosSegmentedBar(
                                        options = listOf(
                                            2 to if (isIndonesian) "2 Detik" else "2s",
                                            3 to if (isIndonesian) "3 Detik (Standar)" else "3s (Std)",
                                            4 to if (isIndonesian) "4 Detik" else "4s"
                                        ),
                                        selected = state.livePhotoDurationSec,
                                        accentColor = LiveGold,
                                        onSelect = onLivePhotoDurationChange
                                    )
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = if (isIndonesian) "Kualitas Video Pendamping" else "Live Clip Quality",
                                        color = Color.White.copy(alpha = 0.72f),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    IosSegmentedBar(
                                        options = listOf(
                                            LivePhotoQuality.STANDARD to if (isIndonesian) LivePhotoQuality.STANDARD.labelId else LivePhotoQuality.STANDARD.labelEn,
                                            LivePhotoQuality.HIGH to if (isIndonesian) LivePhotoQuality.HIGH.labelId else LivePhotoQuality.HIGH.labelEn
                                        ),
                                        selected = state.livePhotoQuality,
                                        accentColor = TopActiveBlue,
                                        onSelect = onLivePhotoQualityChange
                                    )
                                }

                                IosToggleRow(
                                    icon = if (state.livePhotoAudioEnabled) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                                    label = if (isIndonesian) "Rekam Audio Foto Live" else "Record Live Photo Audio",
                                    checked = state.livePhotoAudioEnabled,
                                    activeColor = TopActiveBlue,
                                    onToggle = onToggleLivePhotoAudio
                                )
                                IosToggleRow(
                                    icon = Icons.Rounded.MotionPhotosOn,
                                    label = if (isIndonesian) "Simpan Sebagai Foto Live" else "Save as Live Photo",
                                    checked = state.livePhotoSaveAsLive,
                                    activeColor = LiveGold,
                                    onToggle = onToggleLivePhotoSaveAsLive
                                )
                                IosToggleRow(
                                    icon = Icons.Rounded.BatterySaver,
                                    label = if (isIndonesian) "Mode Hemat Baterai Buffer" else "Buffer Battery Saver",
                                    checked = state.livePhotoBatterySaver,
                                    activeColor = LiveSavedGreen,
                                    onToggle = onToggleLivePhotoBatterySaver
                                )
                            }
                        }
                    }
                }

                // Section 4: CameraX Sensor Processing Pill Card (when supported)
                val report = state.hardwareReport
                if (state.captureMode == CameraCaptureMode.PHOTO && report?.supportsAnyPhotoExtension == true) {
                    Surface(
                        shape = RoundedCornerShape(30.dp),
                        color = IosCardSurface,
                        border = BorderStroke(0.9.dp, Color.White.copy(alpha = 0.14f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (isIndonesian) "Pemrosesan Sensor (CameraX)" else "Sensor Processing (CameraX)",
                                color = Color.White.copy(alpha = 0.78f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            val supported = buildList {
                                add(CameraExtensionMode.OFF)
                                if (report.supportsAutoExtension) add(CameraExtensionMode.AUTO)
                                if (report.supportsHdrExtension) add(CameraExtensionMode.HDR)
                                if (report.supportsNightExtension) add(CameraExtensionMode.NIGHT)
                            }
                            IosSegmentedBar(
                                options = supported.map { it to if (isIndonesian) it.labelId else it.labelEn },
                                selected = state.extensionMode,
                                accentColor = TopActiveBlue,
                                onSelect = onExtensionModeChange
                            )
                        }
                    }
                }

                // Section 5: Save Mode & Volume Shutter Pill Card
                Surface(
                    shape = RoundedCornerShape(30.dp),
                    color = IosCardSurface,
                    border = BorderStroke(0.9.dp, Color.White.copy(alpha = 0.14f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (isIndonesian) "Output Penyimpanan LUT" else "LUT Output Mode",
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        IosSegmentedBar(
                            options = listOf(
                                CameraSaveMode.LUT_AND_ORIGINAL to if (isIndonesian) "Asli + LUT" else "Orig + LUT",
                                CameraSaveMode.LUT_ONLY to if (isIndonesian) "LUT Saja" else "LUT Only",
                                CameraSaveMode.ORIGINAL_ONLY to if (isIndonesian) "Asli Saja" else "Orig Only"
                            ),
                            selected = state.saveMode,
                            accentColor = TopActiveBlue,
                            onSelect = onSaveModeChange
                        )
                        HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                        IosToggleRow(
                            icon = Icons.Rounded.VolumeUp,
                            label = if (isIndonesian) "Tombol Volume sebagai Shutter" else "Volume Keys as Shutter",
                            checked = state.volumeShutterEnabled,
                            activeColor = TopActiveBlue,
                            onToggle = onToggleVolumeShutter
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> IosSegmentedBar(
    options: List<Pair<T, String>>,
    selected: T,
    accentColor: Color,
    onSelect: (T) -> Unit
) {
    Surface(
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.34f),
        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.12f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            options.forEach { (value, label) ->
                val active = value == selected
                Surface(
                    onClick = { onSelect(value) },
                    shape = CircleShape,
                    color = if (active) accentColor.copy(alpha = 0.28f) else Color.Transparent,
                    border = if (active) BorderStroke(0.9.dp, accentColor.copy(alpha = 0.85f)) else null,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = label,
                            color = if (active) accentColor else Color.White.copy(alpha = 0.82f),
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IosToggleRow(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    activeColor: Color,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable(onClick = onToggle)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(if (checked) activeColor.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.10f))
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (checked) activeColor else Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = label,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        IosPillToggle(checked = checked, activeColor = activeColor, onToggle = onToggle)
    }
}

@Composable
private fun IosPillToggle(
    checked: Boolean,
    activeColor: Color,
    onToggle: () -> Unit
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) activeColor else Color.White.copy(alpha = 0.22f),
        animationSpec = tween(180),
        label = "ios_toggle_track"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 2.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "ios_toggle_thumb"
    )
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .width(46.dp)
            .height(28.dp)
            .clip(CircleShape)
            .background(trackColor)
            .clickable(onClick = onToggle)
            .padding(vertical = 2.dp)
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(24.dp)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

private data class ControlVisualSpec(
    val icon: ImageVector,
    val label: String,
    val shortValue: String,
    val isActive: Boolean,
    val compactNavLabel: String? = null
)

private fun resolveControlVisual(
    control: CameraQuickControl,
    state: CameraUiState,
    isIndonesian: Boolean
): ControlVisualSpec {
    val label = if (isIndonesian) control.labelId else control.labelEn
    return when (control) {
        CameraQuickControl.NIGHT_MODE -> {
            val active = state.extensionMode == CameraExtensionMode.NIGHT
            ControlVisualSpec(
                Icons.Rounded.NightsStay,
                label,
                if (isIndonesian) "Malam" else "Night",
                active,
                compactNavLabel = null
            )
        }
        CameraQuickControl.FLASH -> {
            val icon = when (state.flashMode) {
                CameraFlashMode.AUTO -> Icons.Rounded.FlashAuto
                CameraFlashMode.ON -> Icons.Rounded.FlashOn
                CameraFlashMode.TORCH -> Icons.Rounded.FlashlightOn
                CameraFlashMode.OFF -> Icons.Rounded.FlashOff
            }
            val valText = when (state.flashMode) {
                CameraFlashMode.OFF -> if (isIndonesian) "Mati" else "Off"
                CameraFlashMode.AUTO -> "Auto"
                CameraFlashMode.ON -> if (isIndonesian) "Nyala" else "On"
                CameraFlashMode.TORCH -> if (isIndonesian) "Senter" else "Torch"
            }
            val navShort = when (state.flashMode) {
                CameraFlashMode.AUTO -> "A"
                CameraFlashMode.ON -> "ON"
                CameraFlashMode.TORCH -> "T"
                CameraFlashMode.OFF -> null
            }
            ControlVisualSpec(icon, label, valText, state.flashMode != CameraFlashMode.OFF, navShort)
        }
        CameraQuickControl.HDR_MODE -> {
            val active = state.extensionMode == CameraExtensionMode.HDR
            ControlVisualSpec(
                Icons.Rounded.HdrOn,
                label,
                "HDR",
                active,
                compactNavLabel = "HDR"
            )
        }
        CameraQuickControl.LIVE_PHOTO -> {
            val shortStatus = when (state.livePhotoStatus) {
                LivePhotoStatus.OFF -> if (isIndonesian) "Mati" else "Off"
                LivePhotoStatus.ON -> "Buffer"
                LivePhotoStatus.READY -> "LIVE"
                LivePhotoStatus.PROCESSING -> "..."
                LivePhotoStatus.SAVED -> "OK"
            }
            val navBadge = when {
                !state.isLivePhotoEnabled -> null
                state.livePhotoStatus == LivePhotoStatus.SAVED -> "OK"
                else -> "LIVE"
            }
            ControlVisualSpec(
                Icons.Rounded.MotionPhotosOn,
                label,
                shortStatus,
                state.isLivePhotoEnabled,
                compactNavLabel = navBadge
            )
        }
        CameraQuickControl.STABILIZER -> {
            ControlVisualSpec(
                Icons.Rounded.VideoStable,
                label,
                if (state.isStabilizationEnabled) "Stabil" else if (isIndonesian) "Mati" else "Off",
                state.isStabilizationEnabled,
                compactNavLabel = null
            )
        }
        CameraQuickControl.LOG_PROFILE -> {
            ControlVisualSpec(
                Icons.Rounded.Tonality,
                label,
                "LOG",
                state.isLogProfileEnabled,
                compactNavLabel = "LOG"
            )
        }
        CameraQuickControl.TIMER -> {
            val valText = if (state.timerSeconds > 0) "${state.timerSeconds}s" else if (isIndonesian) "Mati" else "Off"
            ControlVisualSpec(Icons.Rounded.Timer, label, valText, state.timerSeconds > 0)
        }
        CameraQuickControl.EXPOSURE -> {
            val evText = formatEvSteps(state.exposureSteps, state.selectedLens?.aeCompensationStep)
            ControlVisualSpec(
                Icons.Rounded.Exposure,
                label,
                evText,
                state.exposureSteps != 0 || state.showExposureControlPill
            )
        }
        CameraQuickControl.RATIO -> {
            ControlVisualSpec(
                Icons.Rounded.AspectRatio,
                label,
                state.aspectRatio.label,
                state.aspectRatio != CameraAspectRatio.RATIO_4_3
            )
        }
        CameraQuickControl.RESOLUTION -> {
            val valText = if (state.resolutionTier == CameraResolutionTier.MAX) {
                state.selectedLens?.megapixelLabel ?: "Maks"
            } else {
                "12MP"
            }
            ControlVisualSpec(
                Icons.Rounded.PhotoSizeSelectLarge,
                label,
                valText,
                state.resolutionTier == CameraResolutionTier.MAX
            )
        }
        CameraQuickControl.COLOR_FILTER -> {
            val active = state.selectedLutId != null || state.showLutPanel
            ControlVisualSpec(
                Icons.Rounded.AutoFixHigh,
                label,
                "LUT",
                active,
                compactNavLabel = "LUT"
            )
        }
        CameraQuickControl.GRID -> {
            ControlVisualSpec(
                Icons.Rounded.GridOn,
                label,
                if (state.showGrid) "3×3" else if (isIndonesian) "Mati" else "Off",
                state.showGrid
            )
        }
        CameraQuickControl.LEVEL -> {
            ControlVisualSpec(
                Icons.Rounded.Straighten,
                label,
                if (state.showLevel) "On" else if (isIndonesian) "Mati" else "Off",
                state.showLevel
            )
        }
        CameraQuickControl.FOCUS_LOCK -> {
            ControlVisualSpec(
                if (state.aeAfLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                label,
                if (state.aeAfLocked) "AE/AF" else "Auto",
                state.aeAfLocked
            )
        }
        CameraQuickControl.FORMAT -> {
            ControlVisualSpec(
                Icons.Rounded.HighQuality,
                label,
                state.photoFormat.label,
                state.photoFormat == CameraPhotoFormat.HEIF
            )
        }
        CameraQuickControl.FRAME_RATE -> {
            ControlVisualSpec(
                Icons.Rounded.Speed,
                label,
                "${state.frameRateFps}",
                state.frameRateFps >= 60
            )
        }
    }
}

fun formatEvSteps(steps: Int, stepRational: android.util.Rational?): String {
    if (steps == 0) return "0.0"
    val step = stepRational?.toFloat() ?: (1f / 3f)
    val ev = steps * step
    return String.format(java.util.Locale.US, "%+.1f", ev)
}
