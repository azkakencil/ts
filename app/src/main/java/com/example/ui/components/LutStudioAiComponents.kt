package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FaceRetouchingNatural
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.MovieFilter
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preview.LutPreviewEngine
import com.example.domain.lut.CubeLut
import com.example.domain.model.LutItem
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabViolet

internal data class AiMoodStarter(
    val title: String,
    val subtitle: String,
    val prompt: String,
    val icon: ImageVector,
    val accent: Color
)

/**
 * Optical 3-wheel colorist emblem inspired by cinema color grading scopes.
 */
@Composable
internal fun ColoristPrismEmblem(
    size: Dp = 64.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val r = w * 0.27f
        val cx = w / 2f
        val cy = h / 2f
        val spread = w * 0.14f

        // Subtle outer optical ring
        drawCircle(
            brush = Brush.sweepGradient(
                listOf(
                    Color(0xFF00C7BE),
                    Color(0xFFFF9F0A),
                    Color(0xFFFF375F),
                    Color(0xFF5E5CE6),
                    Color(0xFF00C7BE)
                )
            ),
            radius = w * 0.46f,
            center = Offset(cx, cy),
            style = Stroke(width = w * 0.028f)
        )

        // Overlapping RGB-inspired color grading wheels
        drawCircle(
            color = Color(0xFF00C7BE).copy(alpha = 0.72f),
            radius = r,
            center = Offset(cx - spread, cy + spread * 0.65f),
            blendMode = BlendMode.SrcOver
        )
        drawCircle(
            color = Color(0xFFFF9F0A).copy(alpha = 0.72f),
            radius = r,
            center = Offset(cx + spread, cy + spread * 0.65f),
            blendMode = BlendMode.SrcOver
        )
        drawCircle(
            color = Color(0xFFFF453A).copy(alpha = 0.58f),
            radius = r,
            center = Offset(cx, cy - spread * 0.85f),
            blendMode = BlendMode.SrcOver
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.88f),
            radius = w * 0.11f,
            center = Offset(cx, cy)
        )
    }
}

/**
 * Editorial colorist launchpad with 2x2 mood starter cards.
 */
@Composable
internal fun AiWelcomeEmptyState(
    catalogCount: Int,
    isIndonesian: Boolean,
    isDark: Boolean,
    inkPrimary: Color,
    inkSecondary: Color,
    cardBg: Color,
    borderColor: Color,
    accent: Color,
    onPromptClick: (String) -> Unit
) {
    val starters = remember(isIndonesian) {
        if (isIndonesian) {
            listOf(
                AiMoodStarter(
                    title = "Sinematik",
                    subtitle = "Kontras film & bayangan dalam",
                    prompt = "Carikan LUT yang cocok untuk cinematic",
                    icon = Icons.Rounded.MovieFilter,
                    accent = Color(0xFF00A8B5)
                ),
                AiMoodStarter(
                    title = "Portrait",
                    subtitle = "Tone kulit lembut & natural",
                    prompt = "LUT natural aesthetic buat portrait",
                    icon = Icons.Rounded.FaceRetouchingNatural,
                    accent = Color(0xFFE86A5E)
                ),
                AiMoodStarter(
                    title = "Malam & Neon",
                    subtitle = "Moody kontras untuk street night",
                    prompt = "Warna moody buat foto malam",
                    icon = Icons.Rounded.NightsStay,
                    accent = LabViolet
                ),
                AiMoodStarter(
                    title = "Golden Hour",
                    subtitle = "Nuansa hangat sore & travel",
                    prompt = "LUT hangat seperti golden hour",
                    icon = Icons.Rounded.WbSunny,
                    accent = LabAmber
                )
            )
        } else {
            listOf(
                AiMoodStarter(
                    title = "Cinematic",
                    subtitle = "Film contrast & deep shadows",
                    prompt = "Find LUTs that fit a cinematic look",
                    icon = Icons.Rounded.MovieFilter,
                    accent = Color(0xFF00A8B5)
                ),
                AiMoodStarter(
                    title = "Portrait",
                    subtitle = "Soft & natural skin tones",
                    prompt = "Natural aesthetic LUT for portraits",
                    icon = Icons.Rounded.FaceRetouchingNatural,
                    accent = Color(0xFFE86A5E)
                ),
                AiMoodStarter(
                    title = "Night & Neon",
                    subtitle = "Moody contrast for street night",
                    prompt = "Moody tones for night street photos",
                    icon = Icons.Rounded.NightsStay,
                    accent = LabViolet
                ),
                AiMoodStarter(
                    title = "Golden Hour",
                    subtitle = "Warm sunset & travel glow",
                    prompt = "Warm golden hour travel LUT",
                    icon = Icons.Rounded.WbSunny,
                    accent = LabAmber
                )
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ColoristPrismEmblem(size = 66.dp)
            Spacer(Modifier.height(2.dp))
            Text(
                text = if (isIndonesian) "Mau nuansa warna apa?" else "What mood are you grading?",
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp
                ),
                color = inkPrimary,
                textAlign = TextAlign.Center
            )
            Text(
                text = if (isIndonesian) {
                    "Ceritakan foto atau video Anda. Siap memilihkan dari $catalogCount LUT di koleksi."
                } else {
                    "Describe your scene or lighting. Ready to match from $catalogCount LUTs in your library."
                },
                style = MaterialTheme.typography.bodySmall.copy(
                    lineHeight = 19.sp,
                    fontSize = 13.sp
                ),
                color = inkSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 18.dp)
            )
        }

        // 2x2 mood starter grid
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MoodStarterCard(
                    starter = starters[0],
                    isDark = isDark,
                    cardBg = cardBg,
                    borderColor = borderColor,
                    inkPrimary = inkPrimary,
                    inkSecondary = inkSecondary,
                    onClick = { onPromptClick(starters[0].prompt) },
                    modifier = Modifier.weight(1f)
                )
                MoodStarterCard(
                    starter = starters[1],
                    isDark = isDark,
                    cardBg = cardBg,
                    borderColor = borderColor,
                    inkPrimary = inkPrimary,
                    inkSecondary = inkSecondary,
                    onClick = { onPromptClick(starters[1].prompt) },
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MoodStarterCard(
                    starter = starters[2],
                    isDark = isDark,
                    cardBg = cardBg,
                    borderColor = borderColor,
                    inkPrimary = inkPrimary,
                    inkSecondary = inkSecondary,
                    onClick = { onPromptClick(starters[2].prompt) },
                    modifier = Modifier.weight(1f)
                )
                MoodStarterCard(
                    starter = starters[3],
                    isDark = isDark,
                    cardBg = cardBg,
                    borderColor = borderColor,
                    inkPrimary = inkPrimary,
                    inkSecondary = inkSecondary,
                    onClick = { onPromptClick(starters[3].prompt) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Secondary discovery pill
        Surface(
            onClick = {
                onPromptClick(
                    if (isIndonesian) "Pilihkan kombinasi LUT unik yang jarang dipakai"
                    else "Surprise me with unique underrated LUT picks"
                )
            },
            shape = CircleShape,
            color = accent.copy(alpha = if (isDark) 0.14f else 0.08f),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.24f)),
            modifier = Modifier.heightIn(min = 48.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ColorLens,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (isIndonesian) "Kejutkan saya dengan warna unik" else "Surprise me with a unique grade",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = accent
                )
            }
        }
    }
}

@Composable
private fun MoodStarterCard(
    starter: AiMoodStarter,
    isDark: Boolean,
    cardBg: Color,
    borderColor: Color,
    inkPrimary: Color,
    inkSecondary: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = cardBg,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.heightIn(min = 96.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .background(
                        starter.accent.copy(alpha = if (isDark) 0.22f else 0.13f),
                        RoundedCornerShape(11.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = starter.icon,
                    contentDescription = null,
                    tint = starter.accent,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = starter.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.2).sp
                    ),
                    color = inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = starter.subtitle,
                    style = MaterialTheme.typography.labelSmall.copy(lineHeight = 14.5.sp),
                    color = inkSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Full-bleed editorial LUT recommendation card with overlaid title, intensity badge, and Editor action.
 */
@Composable
internal fun AiRecommendedLutCard(
    item: LutItem,
    isIndonesian: Boolean,
    isDark: Boolean,
    cardBg: Color,
    borderColor: Color,
    inkPrimary: Color,
    accent: Color,
    previewEngine: LutPreviewEngine,
    lutProvider: suspend () -> CubeLut,
    onOpen: () -> Unit,
    onTry: () -> Unit
) {
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(22.dp),
        color = cardBg,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .width(172.dp)
            .testTag("ai_lut_card_${item.id}")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(114.dp)
                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            ) {
                LutPreviewThumbnail(
                    item = item,
                    previewEngine = previewEngine,
                    lutProvider = lutProvider,
                    modifier = Modifier.fillMaxSize(),
                    maxWidth = 200
                )
                // Dark readability scrim along the bottom edge
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                            )
                        )
                )
                // Intensity badge at top-left
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.56f),
                    border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.28f)),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = "${item.recommendedIntensity}%",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.5.sp
                        ),
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                // Title & category anchored cleanly over bottom scrim
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.2).sp
                        ),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = item.category.label(isIndonesian),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Sleek full-width action strip (48dp touch target)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(onClick = onTry)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = if (isDark) LabCyan else accent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isIndonesian) "Coba di Editor" else "Try in Editor",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isDark) LabCyan else inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Contextual 1-tap follow-up pills rendered beneath the latest AI recommendation.
 */
@Composable
internal fun AiFollowUpStrip(
    isIndonesian: Boolean,
    isDark: Boolean,
    cardBg: Color,
    borderColor: Color,
    inkPrimary: Color,
    onSelect: (String) -> Unit
) {
    val followUps = remember(isIndonesian) {
        if (isIndonesian) {
            listOf(
                "Yang lebih hangat",
                "Rekomendasi lain",
                "Versi lebih lembut",
                "Lebih moody"
            )
        } else {
            listOf(
                "Warmer tones",
                "Other picks",
                "Softer look",
                "More moody"
            )
        }
    }
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(end = 6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        items(followUps, key = { it }) { chipText ->
            Surface(
                onClick = { onSelect(chipText) },
                shape = CircleShape,
                color = if (isDark) cardBg else Color.White.copy(alpha = 0.86f),
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = if (isDark) LabCyan else LabAmber,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = chipText,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = inkPrimary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Sleek chromatic colorist thinking bar with animated prism sweep.
 */
@Composable
internal fun AiThinkingBubble(
    isIndonesian: Boolean,
    hasStreamActivity: Boolean,
    reduceMotion: Boolean,
    isDark: Boolean,
    cardBg: Color,
    borderColor: Color,
    inkPrimary: Color,
    inkSecondary: Color
) {
    val sweep = if (!reduceMotion) {
        val transition = rememberInfiniteTransition(label = "ai_prism_sweep")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "sweep_progress"
        ).value
    } else 0.5f

    val dotPhase = if (!reduceMotion) {
        val transition = rememberInfiniteTransition(label = "ai_dot_pulse")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 3f,
            animationSpec = infiniteRepeatable(
                animation = tween(1050, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "dot_phase"
        ).value
    } else 1.5f

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cardBg,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth(0.9f)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Animated thin spectrum bar across the top edge
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
            ) {
                val offsetX = size.width * sweep
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0xFF00C7BE),
                            LabAmber,
                            LabCoral,
                            LabViolet,
                            Color.Transparent
                        ),
                        startX = offsetX - size.width * 0.7f,
                        endX = offsetX + size.width * 0.35f
                    ),
                    start = Offset(0f, size.height / 2f),
                    end = Offset(size.width, size.height / 2f),
                    strokeWidth = size.height,
                    cap = StrokeCap.Round
                )
            }
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    val dotColors = listOf(Color(0xFF00C7BE), LabAmber, LabViolet)
                    repeat(3) { idx ->
                        val active = ((dotPhase - idx + 3f) % 3f) < 1.25f
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .background(
                                    color = dotColors[idx].copy(alpha = if (active) 1f else (if (isDark) 0.28f else 0.22f)),
                                    shape = CircleShape
                                )
                        )
                    }
                }
                Text(
                    text = when {
                        hasStreamActivity && isIndonesian -> "Menyusun rekomendasi LUT…"
                        hasStreamActivity -> "Curating your LUT picks…"
                        isIndonesian -> "Menganalisis warna & katalog LUT…"
                        else -> "Analyzing mood & LUT catalog…"
                    },
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = if (hasStreamActivity) inkPrimary else inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun AiErrorCard(
    messageText: String,
    failedPrompt: String?,
    isIndonesian: Boolean,
    isDark: Boolean,
    inkPrimary: Color,
    onRetry: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = LabCoral.copy(alpha = if (isDark) 0.16f else 0.08f),
        border = BorderStroke(1.dp, LabCoral.copy(alpha = 0.30f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = LabCoral,
                    modifier = Modifier.size(19.dp)
                )
                Text(
                    text = messageText,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = inkPrimary,
                    modifier = Modifier.weight(1f)
                )
            }
            if (!failedPrompt.isNullOrBlank()) {
                Surface(
                    onClick = onRetry,
                    shape = CircleShape,
                    color = LabCoral.copy(alpha = 0.16f),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = LabCoral,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isIndonesian) "Coba Lagi" else "Try Again",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = LabCoral
                        )
                    }
                }
            }
        }
    }
}

/**
 * Renders AI message text with crisp editorial bold highlights, chromatic bullet dots,
 * and minimal vertical-accent-rail Tip callouts.
 */
@Composable
internal fun AiRichMessageText(
    rawText: String,
    inkPrimary: Color,
    inkSecondary: Color,
    accent: Color,
    isDark: Boolean
) {
    val lines = remember(rawText) {
        rawText.replace("\r\n", "\n")
            .split("\n")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        var bulletIndex = 0
        val bulletColors = listOf(Color(0xFF00C7BE), LabAmber, LabViolet, LabCoral)
        lines.forEach { line ->
            when {
                line.startsWith("- ") || line.startsWith("• ") || line.startsWith("* ") -> {
                    val content = line.substring(2).trim()
                    val dotColor = bulletColors[bulletIndex % bulletColors.size]
                    bulletIndex++
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 7.dp)
                                .size(6.dp)
                                .background(dotColor, CircleShape)
                        )
                        Text(
                            text = parseBoldMarkdown(content, inkPrimary),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 13.8.sp,
                                lineHeight = 20.5.sp
                            ),
                            color = inkSecondary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                line.startsWith("Tip:", ignoreCase = true) ||
                    line.startsWith("Tips:", ignoreCase = true) ||
                    line.startsWith("Tip Pro:", ignoreCase = true) ||
                    line.startsWith("Saran:", ignoreCase = true) -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isDark) Color.White.copy(alpha = 0.05f)
                                else Color(0xFF0A0E17).copy(alpha = 0.035f)
                            )
                            .border(
                                width = 0.6.dp,
                                color = accent.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .padding(end = 12.dp, top = 9.dp, bottom = 9.dp, start = 10.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(18.dp)
                                .background(
                                    Brush.verticalGradient(listOf(Color(0xFF00C7BE), LabAmber)),
                                    CircleShape
                                )
                        )
                        Icon(
                            imageVector = Icons.Rounded.Lightbulb,
                            contentDescription = null,
                            tint = LabAmber,
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .size(15.dp)
                        )
                        Text(
                            text = parseBoldMarkdown(line, inkPrimary),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.8.sp,
                                lineHeight = 18.5.sp
                            ),
                            color = inkPrimary.copy(alpha = 0.88f),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                else -> {
                    Text(
                        text = parseBoldMarkdown(line, inkPrimary),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 14.sp,
                            lineHeight = 20.5.sp
                        ),
                        color = inkPrimary
                    )
                }
            }
        }
    }
}

internal fun parseBoldMarkdown(text: String, boldColor: Color): AnnotatedString {
    return buildAnnotatedString {
        var idx = 0
        while (idx < text.length) {
            val startBold = text.indexOf("**", idx)
            if (startBold == -1) {
                append(text.substring(idx))
                break
            }
            if (startBold > idx) {
                append(text.substring(idx, startBold))
            }
            val endBold = text.indexOf("**", startBold + 2)
            if (endBold == -1) {
                append(text.substring(startBold))
                break
            }
            val boldContent = text.substring(startBold + 2, endBold)
            val pushStart = length
            append(boldContent)
            addStyle(
                style = SpanStyle(
                    fontWeight = FontWeight.Bold,
                    color = boldColor
                ),
                start = pushStart,
                end = length
            )
            idx = endBold + 2
        }
    }
}
