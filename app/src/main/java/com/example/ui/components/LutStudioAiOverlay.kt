package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.AiSuggestedGrading
import com.example.data.preview.LutPreviewEngine
import com.example.domain.lut.CubeLut
import com.example.domain.model.LutCategory
import com.example.domain.model.LutItem
import com.example.ui.ai.AiChatMessage
import com.example.ui.ai.AiChatRole
import com.example.ui.ai.LutStudioAiUiState
import com.example.ui.theme.GlassEffectMode
import com.example.ui.theme.GlassRimGradient
import com.example.ui.theme.GlassRimGradientDark
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabBlack
import com.example.ui.theme.LabBlue
import com.example.ui.theme.LabBlueDark
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabInkPrimary
import com.example.ui.theme.LabInkSecondary
import com.example.ui.theme.LabViolet
import com.example.ui.theme.LocalGlassMode
import com.example.ui.theme.LocalIsDarkMode
import com.example.ui.theme.LocalReduceMotion
import com.example.ui.theme.PlusJakartaSansFontFamily
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Floating "LutStudio AI" optical prism orb at bottom-right + refined editorial colorist chat sheet.
 */
@Composable
fun BoxScope.LutStudioAiOverlay(
    state: LutStudioAiUiState,
    allLuts: List<LutItem>,
    isIndonesian: Boolean,
    showFab: Boolean,
    fabBottomPadding: Dp,
    previewEngine: LutPreviewEngine,
    lutProvider: suspend (LutItem) -> CubeLut,
    onOpenChat: () -> Unit,
    onCloseChat: () -> Unit,
    onSendMessage: (String) -> Unit,
    onAnalyzePhoto: (Uri, String) -> Unit = { _, _ -> },
    onApplyAiGrading: (AiSuggestedGrading, Uri?) -> Unit = { _, _ -> },
    onRetryMessage: (AiChatMessage) -> Unit,
    onResetChat: () -> Unit,
    onOpenLut: (String) -> Unit,
    onTryInEditor: (String) -> Unit,
    onApplyExploreFilter: (query: String?, category: LutCategory?) -> Unit
) {
    val reduceMotion = LocalReduceMotion.current

    if (state.isOpen) {
        BackHandler { onCloseChat() }
    }

    // Floating Optical Prism Trigger Orb
    AnimatedVisibility(
        visible = showFab && !state.isOpen,
        enter = if (reduceMotion) fadeIn(tween(120)) else scaleIn(
            animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
            initialScale = 0.78f
        ) + fadeIn(tween(180)),
        exit = if (reduceMotion) fadeOut(tween(100)) else scaleOut(
            animationSpec = tween(150),
            targetScale = 0.75f
        ) + fadeOut(tween(140)),
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .navigationBarsPadding()
            .padding(end = 18.dp, bottom = fabBottomPadding)
    ) {
        LutStudioAiFloatingButton(
            isIndonesian = isIndonesian,
            reduceMotion = reduceMotion,
            onClick = onOpenChat
        )
    }

    // Subtle Atmospheric Scrim
    AnimatedVisibility(
        visible = state.isOpen,
        enter = fadeIn(tween(if (reduceMotion) 100 else 220)),
        exit = fadeOut(tween(if (reduceMotion) 80 else 180)),
        modifier = Modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.48f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onCloseChat
                )
        )
    }

    // Floating Colorist Studio Sheet
    AnimatedVisibility(
        visible = state.isOpen,
        enter = if (reduceMotion) {
            fadeIn(tween(120))
        } else {
            scaleIn(
                initialScale = 0.88f,
                transformOrigin = TransformOrigin(0.5f, 1f),
                animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
            ) + slideInVertically(
                initialOffsetY = { it / 5 },
                animationSpec = tween(240, easing = FastOutSlowInEasing)
            ) + fadeIn(tween(180))
        },
        exit = if (reduceMotion) {
            fadeOut(tween(100))
        } else {
            scaleOut(
                targetScale = 0.90f,
                transformOrigin = TransformOrigin(0.5f, 1f),
                animationSpec = tween(170, easing = FastOutSlowInEasing)
            ) + slideOutVertically(
                targetOffsetY = { it / 5 },
                animationSpec = tween(170, easing = FastOutSlowInEasing)
            ) + fadeOut(tween(150))
        },
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 12.dp)
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter
        ) {
            LutStudioAiChatPanel(
                state = state,
                allLuts = allLuts,
                isIndonesian = isIndonesian,
                reduceMotion = reduceMotion,
                previewEngine = previewEngine,
                lutProvider = lutProvider,
                onClose = onCloseChat,
                onSendMessage = onSendMessage,
                onAnalyzePhoto = onAnalyzePhoto,
                onApplyAiGrading = { grading, uri ->
                    onCloseChat()
                    onApplyAiGrading(grading, uri)
                },
                onRetryMessage = onRetryMessage,
                onReset = onResetChat,
                onOpenLut = {
                    onCloseChat()
                    onOpenLut(it)
                },
                onTryInEditor = {
                    onCloseChat()
                    onTryInEditor(it)
                },
                onApplyExploreFilter = { q, cat ->
                    onCloseChat()
                    onApplyExploreFilter(q, cat)
                }
            )
        }
    }
}

@Composable
private fun LutStudioAiFloatingButton(
    isIndonesian: Boolean,
    reduceMotion: Boolean,
    onClick: () -> Unit
) {
    val isDark = LocalIsDarkMode.current
    val glassMode = LocalGlassMode.current
    val isFullGlass = glassMode == GlassEffectMode.FULL
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale = if (reduceMotion) {
        1f
    } else {
        val animated by animateFloatAsState(
            targetValue = if (isPressed) 0.92f else 1f,
            animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessHigh),
            label = "ai_fab_press"
        )
        animated
    }

    val prismBrush = remember {
        Brush.sweepGradient(
            listOf(
                Color(0xFF00C7BE),
                LabAmber,
                LabCoral,
                LabViolet,
                Color(0xFF00C7BE)
            )
        )
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
    ) {
        // Soft outer chromatic glow (static lightweight aura in FULL mode — zero 60Hz idle loop)
        if (isFullGlass) {
            Box(
                modifier = Modifier
                    .size(62.dp)
                    .graphicsLayer { alpha = if (isPressed) 0.14f else 0.22f }
                    .background(brush = prismBrush, shape = CircleShape)
            )
        }

        // Obsidian Cinema-Lens Orb with Prism Rim
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(56.dp)
                .then(
                    if (isFullGlass) {
                        Modifier.shadow(
                            elevation = 8.dp,
                            shape = CircleShape,
                            ambientColor = Color.Black.copy(alpha = 0.26f),
                            spotColor = Color.Black.copy(alpha = 0.34f)
                        )
                    } else Modifier
                )
                .clip(CircleShape)
                .background(
                    if (isDark) Color(0xFF1C212C) else Color(0xFF10131C)
                )
                .border(width = 2.dp, brush = prismBrush, shape = CircleShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick
                )
                .testTag("lutstudio_ai_fab")
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = if (isIndonesian) "Buka LutStudio AI" else "Open LutStudio AI",
                tint = Color.White,
                modifier = Modifier.size(23.dp)
            )
        }
    }
}

@Composable
private fun LutStudioAiChatPanel(
    state: LutStudioAiUiState,
    allLuts: List<LutItem>,
    isIndonesian: Boolean,
    reduceMotion: Boolean,
    previewEngine: LutPreviewEngine,
    lutProvider: suspend (LutItem) -> CubeLut,
    onClose: () -> Unit,
    onSendMessage: (String) -> Unit,
    onAnalyzePhoto: (Uri, String) -> Unit,
    onApplyAiGrading: (AiSuggestedGrading, Uri?) -> Unit,
    onRetryMessage: (AiChatMessage) -> Unit,
    onReset: () -> Unit,
    onOpenLut: (String) -> Unit,
    onTryInEditor: (String) -> Unit,
    onApplyExploreFilter: (query: String?, category: LutCategory?) -> Unit
) {
    val isDark = LocalIsDarkMode.current
    val inkPrimary = if (isDark) Color(0xFFF5F7FC) else LabInkPrimary
    val inkSecondary = if (isDark) Color(0xFF98A3B8) else LabInkSecondary
    val panelBg = if (isDark) Color(0xFA11141C) else Color(0xFAF8F9FC)
    val cardBg = if (isDark) Color(0xFF1A1F2A) else Color.White
    val borderColor = if (isDark) Color(0x20FFFFFF) else Color(0x140A0E17)
    val rimBrush = if (isDark) GlassRimGradientDark else GlassRimGradient
    val accent = if (isDark) LabBlueDark else LabBlue
    val userBubbleBg = if (isDark) Color(0xFF283042) else Color(0xFF121622)
    val visibleCount = remember(allLuts) { allLuts.count { !it.isHidden } }

    var inputText by remember { mutableStateOf("") }
    var lastAnalyzedPhotoUri by remember { mutableStateOf<Uri?>(null) }
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            lastAnalyzedPhotoUri = uri
            val note = inputText.trim()
            inputText = ""
            onAnalyzePhoto(uri, note)
        }
    }
    val listState = rememberLazyListState()
    val lutMap = remember(allLuts) { allLuts.associateBy { it.id } }

    LaunchedEffect(state.messages.size, state.isLoading) {
        val total = state.messages.size + if (state.isLoading) 1 else 0
        if (total > 0) {
            listState.animateScrollToItem(total - 1)
        }
    }

    val sendAction = {
        val trimmed = inputText.trim()
        if (trimmed.isNotEmpty() && !state.isLoading) {
            inputText = ""
            onSendMessage(trimmed)
        }
    }

    Surface(
        shape = RoundedCornerShape(32.dp),
        color = panelBg,
        border = BorderStroke(1.dp, rimBrush),
        shadowElevation = if (isDark || LocalGlassMode.current != GlassEffectMode.FULL) 0.dp else 10.dp,
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 480.dp)
            .heightIn(max = 680.dp)
            .testTag("lutstudio_ai_panel")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val w = size.width
                    val tealGlow = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF00C7BE).copy(alpha = if (isDark) 0.14f else 0.11f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.16f, 0f),
                        radius = w * 0.65f
                    )
                    val amberGlow = Brush.radialGradient(
                        colors = listOf(
                            LabAmber.copy(alpha = if (isDark) 0.10f else 0.08f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.88f, 0f),
                        radius = w * 0.52f
                    )
                    onDrawBehind {
                        drawRect(tealGlow)
                        drawRect(amberGlow)
                    }
                }
        ) {
            // Minimalist top handle + optical header (no loud rectangular banner!)
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(4.dp)
                            .background(
                                color = if (isDark) Color.White.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.12f),
                                shape = CircleShape
                            )
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ColoristPrismEmblem(size = 34.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "LutStudio AI",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.3).sp
                                ),
                                color = inkPrimary,
                                maxLines = 1
                            )
                            Surface(
                                shape = CircleShape,
                                color = LabEmerald.copy(alpha = if (isDark) 0.20f else 0.12f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(5.5.dp)
                                            .background(LabEmerald, CircleShape)
                                    )
                                    Text(
                                        text = "$visibleCount LUT",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = if (isDark) Color(0xFF6EF2A4) else Color(0xFF147A3D)
                                    )
                                }
                            }
                        }
                        Text(
                            text = if (isIndonesian) "Colorist & kurator preset otomatis" else "Smart colorist & preset curator",
                            style = MaterialTheme.typography.labelSmall,
                            color = inkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (state.messages.isNotEmpty()) {
                        IconButton(
                            onClick = onReset,
                            modifier = Modifier.testTag("ai_reset_button")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .background(cardBg, CircleShape)
                                    .border(1.dp, borderColor, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = if (isIndonesian) "Chat Baru" else "New Chat",
                                    tint = inkPrimary,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("ai_close_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .background(cardBg, CircleShape)
                                .border(1.dp, borderColor, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = if (isIndonesian) "Tutup LutStudio AI" else "Close LutStudio AI",
                                tint = inkPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(
                    thickness = 0.8.dp,
                    color = borderColor
                )
            }

            // Messages Stream
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (state.messages.isEmpty() && !state.isLoading) {
                    item(key = "ai_welcome_state") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Surface(
                                onClick = {
                                    photoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                shape = RoundedCornerShape(22.dp),
                                color = if (isDark) Color(0xFF182538) else Color(0xFFEBF4FF),
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .testTag("ai_analyze_photo_cta")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .background(accent.copy(alpha = 0.16f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.AddPhotoAlternate,
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (isIndonesian) "Analisis Foto Langsung" else "Analyze a Photo",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = inkPrimary
                                        )
                                        Text(
                                            text = if (isIndonesian) "AI baca cahaya & beri rekomendasi LUT + slider" else "AI reads lighting & suggests LUT + sliders",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = inkSecondary
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            AiWelcomeEmptyState(
                                catalogCount = visibleCount,
                                isIndonesian = isIndonesian,
                                isDark = isDark,
                                inkPrimary = inkPrimary,
                                inkSecondary = inkSecondary,
                                cardBg = cardBg,
                                borderColor = borderColor,
                                accent = accent,
                                onPromptClick = { onSendMessage(it) }
                            )
                        }
                    }
                } else {
                    itemsIndexed(
                        items = state.messages,
                        key = { _, msg -> msg.id },
                        contentType = { _, msg -> msg.role::class }
                    ) { index, message ->
                        val isLastMessage = index == state.messages.lastIndex
                        when (message.role) {
                            AiChatRole.User -> {
                                val timeLabel = remember(message.timestampMillis) {
                                    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestampMillis))
                                }
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.End,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .widthIn(max = 290.dp)
                                            .clip(
                                                RoundedCornerShape(
                                                    topStart = 20.dp,
                                                    topEnd = 6.dp,
                                                    bottomStart = 20.dp,
                                                    bottomEnd = 20.dp
                                                )
                                            )
                                            .background(userBubbleBg)
                                            .border(
                                                width = 0.8.dp,
                                                color = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Transparent,
                                                shape = RoundedCornerShape(
                                                    topStart = 20.dp,
                                                    topEnd = 6.dp,
                                                    bottomStart = 20.dp,
                                                    bottomEnd = 20.dp
                                                )
                                            )
                                            .padding(horizontal = 15.dp, vertical = 11.dp)
                                    ) {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            val photoBmp = message.attachedPhoto
                                            if (photoBmp != null && !photoBmp.isRecycled) {
                                                Image(
                                                    bitmap = photoBmp.asImageBitmap(),
                                                    contentDescription = if (isIndonesian) "Foto yang dianalisis" else "Photo being analyzed",
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(150.dp)
                                                        .clip(RoundedCornerShape(14.dp))
                                                )
                                            }
                                            Text(
                                                text = message.text,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    lineHeight = 20.sp
                                                ),
                                                color = Color.White
                                            )
                                        }
                                    }
                                    Text(
                                        text = timeLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = inkSecondary.copy(alpha = 0.72f),
                                        modifier = Modifier.padding(end = 4.dp)
                                    )
                                }
                            }

                            AiChatRole.Assistant -> {
                                val clipboard = LocalClipboardManager.current
                                var copied by remember(message.id) { mutableStateOf(false) }
                                LaunchedEffect(copied) {
                                    if (copied) {
                                        delay(1600L)
                                        copied = false
                                    }
                                }
                                val timeLabel = remember(message.timestampMillis) {
                                    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestampMillis))
                                }
                                val recommended = remember(message.recommendedLutIds, lutMap) {
                                    message.recommendedLutIds.mapNotNull { lutMap[it] }
                                }
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    // Clean editorial assistant header + message body
                                    Surface(
                                        shape = RoundedCornerShape(22.dp),
                                        color = cardBg,
                                        border = BorderStroke(1.dp, borderColor),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 14.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(8.dp)
                                                            .background(
                                                                Brush.linearGradient(
                                                                    listOf(Color(0xFF00C7BE), LabAmber, LabCoral)
                                                                ),
                                                                CircleShape
                                                            )
                                                    )
                                                    Text(
                                                        text = "LutStudio AI",
                                                        style = MaterialTheme.typography.labelMedium.copy(
                                                            fontWeight = FontWeight.Bold
                                                        ),
                                                        color = inkPrimary
                                                    )
                                                    Text(
                                                        text = "· $timeLabel",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                                        color = inkSecondary.copy(alpha = 0.68f)
                                                    )
                                                }
                                                IconButton(
                                                    onClick = {
                                                        val clean = message.text.replace("**", "")
                                                        clipboard.setText(AnnotatedString(clean))
                                                        copied = true
                                                    }
                                                ) {
                                                    Icon(
                                                        imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                                        contentDescription = if (isIndonesian) "Salin pesan" else "Copy message",
                                                        tint = if (copied) LabEmerald else inkSecondary.copy(alpha = 0.72f),
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                            Box(modifier = Modifier.padding(end = 8.dp)) {
                                                AiRichMessageText(
                                                    rawText = message.text,
                                                    inkPrimary = inkPrimary,
                                                    inkSecondary = inkSecondary,
                                                    accent = accent,
                                                    isDark = isDark
                                                )
                                            }
                                        }
                                    }

                                    // One-tap Apply AI Grading Recommendation card (when returned from photo analysis)
                                    message.suggestedGrading?.let { grading ->
                                        val bestLut = grading.lutId?.let { lutMap[it] }
                                        Surface(
                                            onClick = { onApplyAiGrading(grading, lastAnalyzedPhotoUri) },
                                            shape = RoundedCornerShape(18.dp),
                                            color = if (isDark) Color(0xFF152940) else Color(0xFFEAF3FF),
                                            border = BorderStroke(1.dp, accent.copy(alpha = 0.42f)),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 52.dp)
                                                .testTag("ai_apply_grading_button")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Tune,
                                                    contentDescription = null,
                                                    tint = accent,
                                                    modifier = Modifier.size(19.dp)
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = if (isIndonesian) {
                                                            "Terapkan Rekomendasi AI"
                                                        } else {
                                                            "Apply AI Recommendation"
                                                        },
                                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                        color = inkPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    val lutPart = bestLut?.name ?: if (isIndonesian) "Penyesuaian warna" else "Color grading"
                                                    Text(
                                                        text = "$lutPart · ${grading.intensity}% · EV ${"%+.2f".format(grading.exposure)}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = inkSecondary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                                    contentDescription = null,
                                                    tint = accent,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }

                                    // Full-bleed Recommended LUT Carousel
                                    if (recommended.isNotEmpty()) {
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            contentPadding = PaddingValues(end = 4.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            items(recommended, key = { it.id }) { lut ->
                                                AiRecommendedLutCard(
                                                    item = lut,
                                                    isIndonesian = isIndonesian,
                                                    isDark = isDark,
                                                    cardBg = cardBg,
                                                    borderColor = borderColor,
                                                    inkPrimary = inkPrimary,
                                                    accent = accent,
                                                    previewEngine = previewEngine,
                                                    lutProvider = { lutProvider(lut) },
                                                    onOpen = { onOpenLut(lut.id) },
                                                    onTry = { onTryInEditor(lut.id) }
                                                )
                                            }
                                        }
                                    }

                                    // Quick Jump to Explore Tab with Search Filter
                                    if (!message.searchQuery.isNullOrBlank() || message.suggestedCategory != null) {
                                        Surface(
                                            onClick = {
                                                onApplyExploreFilter(message.searchQuery, message.suggestedCategory)
                                            },
                                            shape = CircleShape,
                                            color = if (isDark) Color(0xFF1F2A3E) else Color(0xFF10141E),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("ai_explore_filter_button")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Search,
                                                    contentDescription = null,
                                                    tint = LabCyan,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                val filterLabel = message.suggestedCategory?.label(isIndonesian)
                                                    ?: message.searchQuery.orEmpty()
                                                Text(
                                                    text = if (isIndonesian) "Lihat \"$filterLabel\" di LUTs" else "Explore \"$filterLabel\" in LUTs",
                                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = Color.White,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                                    contentDescription = null,
                                                    tint = Color.White.copy(alpha = 0.8f),
                                                    modifier = Modifier.size(15.dp)
                                                )
                                            }
                                        }
                                    }

                                    // Contextual follow-up pills after the latest answer
                                    if (isLastMessage && !state.isLoading) {
                                        AiFollowUpStrip(
                                            isIndonesian = isIndonesian,
                                            isDark = isDark,
                                            cardBg = cardBg,
                                            borderColor = borderColor,
                                            inkPrimary = inkPrimary,
                                            onSelect = { prompt -> onSendMessage(prompt) }
                                        )
                                    }
                                }
                            }

                            AiChatRole.Error -> {
                                AiErrorCard(
                                    messageText = message.text,
                                    failedPrompt = message.failedPrompt,
                                    isIndonesian = isIndonesian,
                                    isDark = isDark,
                                    inkPrimary = inkPrimary,
                                    onRetry = { onRetryMessage(message) }
                                )
                            }
                        }
                    }
                }

                if (state.isLoading) {
                    item(key = "ai_loading_bubble") {
                        AiThinkingBubble(
                            isIndonesian = isIndonesian,
                            hasStreamActivity = state.hasStreamActivity,
                            reduceMotion = reduceMotion,
                            isDark = isDark,
                            cardBg = cardBg,
                            borderColor = borderColor,
                            inkPrimary = inkPrimary,
                            inkSecondary = inkSecondary
                        )
                    }
                }
            }

            // Floating Pill Composer inside the bottom safe zone
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = cardBg,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f)
                    ),
                    shadowElevation = if (isDark || LocalGlassMode.current != GlassEffectMode.FULL) 0.dp else 4.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            enabled = !state.isLoading,
                            modifier = Modifier.testTag("ai_pick_photo_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddPhotoAlternate,
                                contentDescription = if (isIndonesian) "Analisis foto" else "Analyze photo",
                                tint = if (state.isLoading) inkSecondary.copy(alpha = 0.4f) else accent,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 42.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (inputText.isEmpty()) {
                                Text(
                                    text = if (isIndonesian) "Deskripsikan mood warna…" else "Describe your color mood…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = inkSecondary.copy(alpha = 0.78f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = inputText,
                                onValueChange = { inputText = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    fontFamily = PlusJakartaSansFontFamily,
                                    fontSize = 14.5.sp,
                                    color = inkPrimary,
                                    fontWeight = FontWeight.Medium
                                ),
                                cursorBrush = SolidColor(accent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(onSend = { sendAction() }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ai_chat_input")
                            )
                        }

                        val canSend = inputText.isNotBlank() && !state.isLoading
                        val sendScale = if (reduceMotion) {
                            1f
                        } else {
                            val animated by animateFloatAsState(
                                targetValue = if (canSend) 1f else 0.92f,
                                animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
                                label = "send_btn_scale"
                            )
                            animated
                        }
                        Surface(
                            onClick = sendAction,
                            enabled = canSend,
                            shape = CircleShape,
                            color = when {
                                canSend && isDark -> Color.White
                                canSend -> Color(0xFF10141E)
                                isDark -> Color(0xFF282E3D)
                                else -> Color(0xFFE7ECF5)
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .then(
                                    if (reduceMotion) Modifier
                                    else Modifier.graphicsLayer {
                                        scaleX = sendScale
                                        scaleY = sendScale
                                    }
                                )
                                .testTag("ai_send_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowUpward,
                                    contentDescription = if (isIndonesian) "Kirim pesan" else "Send message",
                                    tint = when {
                                        canSend && isDark -> LabBlack
                                        canSend -> Color.White
                                        else -> inkSecondary.copy(alpha = 0.55f)
                                    },
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
