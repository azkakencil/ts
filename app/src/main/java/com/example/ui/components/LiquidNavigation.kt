package com.example.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.GlassEffectMode
import com.example.ui.theme.GlassRimGradient
import com.example.ui.theme.GlassRimGradientDark
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabBlue
import com.example.ui.theme.LabBlueDark
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabInkPrimary
import com.example.ui.theme.LabInkSecondary
import com.example.ui.theme.LabViolet
import com.example.ui.theme.LocalGlassMode
import com.example.ui.theme.LocalIsDarkMode
import com.example.ui.theme.LocalReduceMotion

data class NavTabItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val CameraOrbDarkFill = Color(0xFF10131C)
private val CameraOrbDarkSurfaceFill = Color(0xFF1C212C)
private val CameraPrismBrush = Brush.sweepGradient(
    listOf(
        Color(0xFF00C7BE),
        LabAmber,
        LabCoral,
        LabViolet,
        Color(0xFF00C7BE)
    )
)

/**
 * Floating iOS 27 Liquid Glass bottom navigation capsule:
 * - Floats 12.dp above gesture bar with 16.dp horizontal margin and 64.dp height.
 * - Order: Home, Editor, Kamera (center), LUTs, My LUTs.
 * - Center Camera button: 68.dp obsidian cinema-lens orb with chromatic prism rim
 *   inspired by LutStudio AI, protruding 16.dp above capsule with 30.dp white camera icon,
 *   scaling to 0.94 on press with light haptic feedback.
 */
@Composable
fun FloatingGlassBottomBar(
    items: List<NavTabItem>,
    selectedRoute: String,
    onSelect: (String) -> Unit,
    onOpenCamera: () -> Unit,
    cameraContentDescription: String,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalReduceMotion.current
    val isDark = LocalIsDarkMode.current
    val glassMode = LocalGlassMode.current

    val leftItems = remember(items) { items.take(2) }
    val rightItems = remember(items) { items.drop(2).take(2) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        val isUltraCompact = maxWidth < 340.dp
        val barHorizontalPad = if (isUltraCompact) 4.dp else 6.dp
        val lensColorModifier = remember(isDark, glassMode) {
            when {
                isDark && glassMode == GlassEffectMode.FULL -> Modifier
                    .background(
                        brush = Brush.verticalGradient(listOf(Color(0x38FFFFFF), Color(0x18FFFFFF))),
                        shape = CircleShape
                    )
                    .border(
                        BorderStroke(1.dp, Brush.verticalGradient(listOf(Color(0x4DFFFFFF), Color(0x14FFFFFF)))),
                        shape = CircleShape
                    )
                isDark -> Modifier
                    .background(Color(0x28FFFFFF), CircleShape)
                    .border(BorderStroke(1.dp, Color(0x2AFFFFFF)), CircleShape)
                glassMode == GlassEffectMode.FULL -> Modifier
                    .background(
                        brush = Brush.verticalGradient(listOf(Color(0xF5FFFFFF), Color(0xCCE8F1FF))),
                        shape = CircleShape
                    )
                    .border(
                        BorderStroke(1.dp, Brush.verticalGradient(listOf(Color.White, Color(0x55B8D4FF)))),
                        shape = CircleShape
                    )
                else -> Modifier
                    .background(Color(0xEBF2F7FF), CircleShape)
                    .border(BorderStroke(1.dp, Color(0x80FFFFFF)), CircleShape)
            }
        }

        // 80.dp height = 64.dp capsule + 16.dp protrusion for the 68.dp center Camera button
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .height(80.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
                shape = CircleShape,
                alpha = if (isDark) 0.78f else 0.76f,
                elevation = 3.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .padding(horizontal = barHorizontalPad, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    leftItems.forEach { item ->
                        key(item.route) {
                            BottomBarTabButton(
                                item = item,
                                isSelected = item.route == selectedRoute,
                                isDark = isDark,
                                isUltraCompact = isUltraCompact,
                                reduceMotion = reduceMotion,
                                lensColorModifier = lensColorModifier,
                                onClick = { onSelect(item.route) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    // Center cutout spacer under protruding Camera button
                    Spacer(modifier = Modifier.width(if (isUltraCompact) 66.dp else 74.dp))

                    rightItems.forEach { item ->
                        key(item.route) {
                            BottomBarTabButton(
                                item = item,
                                isSelected = item.route == selectedRoute,
                                isDark = isDark,
                                isUltraCompact = isUltraCompact,
                                reduceMotion = reduceMotion,
                                lensColorModifier = lensColorModifier,
                                onClick = { onSelect(item.route) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            CenterCameraOrbButton(
                contentDescription = cameraContentDescription,
                reduceMotion = reduceMotion,
                onClick = onOpenCamera,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    }
}

@Composable
private fun CenterCameraOrbButton(
    contentDescription: String,
    reduceMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val isDark = LocalIsDarkMode.current
    val glassMode = LocalGlassMode.current
    val isFullGlass = glassMode == GlassEffectMode.FULL
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduceMotion) 0.94f else 1f,
        animationSpec = if (reduceMotion) snap() else spring(
            dampingRatio = 0.72f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "center_camera_scale"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(68.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
    ) {
        if (isFullGlass) {
            Box(
                modifier = Modifier
                    .requiredSize(74.dp)
                    .graphicsLayer { alpha = if (pressed) 0.12f else 0.18f }
                    .background(brush = CameraPrismBrush, shape = CircleShape)
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(68.dp)
                .then(
                    if (isFullGlass) {
                        Modifier.shadow(
                            elevation = if (pressed) 3.dp else 8.dp,
                            shape = CircleShape,
                            ambientColor = Color.Black.copy(alpha = 0.28f),
                            spotColor = Color.Black.copy(alpha = 0.36f)
                        )
                    } else Modifier
                )
                .clip(CircleShape)
                .background(if (isDark) CameraOrbDarkSurfaceFill else CameraOrbDarkFill)
                .border(
                    width = 2.2.dp,
                    brush = CameraPrismBrush,
                    shape = CircleShape
                )
                .semantics { this.contentDescription = contentDescription }
                .testTag("nav_camera")
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(bounded = true, color = Color.White),
                    role = Role.Button,
                    onClick = {
                        runCatching {
                            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        }
                        onClick()
                    }
                )
        ) {
            // Subtle inner liquid-glass specular sheen
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0x28FFFFFF), Color.Transparent)
                        )
                    )
            )
            Icon(
                imageVector = Icons.Rounded.PhotoCamera,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(30.dp)
            )
        }
    }
}

@Composable
private fun BottomBarTabButton(
    item: NavTabItem,
    isSelected: Boolean,
    isDark: Boolean,
    isUltraCompact: Boolean,
    reduceMotion: Boolean,
    lensColorModifier: Modifier,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint by animateColorAsState(
        targetValue = when {
            isSelected && isDark -> LabBlueDark
            isSelected -> LabBlue
            isDark -> Color(0xFF9EA9BF)
            else -> LabInkPrimary.copy(alpha = 0.74f)
        },
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 160),
        label = "nav_tint"
    )
    val iconScaleState = animateFloatAsState(
        targetValue = if (isSelected && !reduceMotion) 1.08f else 1f,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMedium),
        label = "nav_icon_scale"
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(54.dp)
            .padding(horizontal = 2.dp, vertical = 1.dp)
            .clip(CircleShape)
            .then(if (isSelected) lensColorModifier else Modifier)
            .testTag(item.testTag)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = tint),
                role = Role.Tab,
                onClick = onClick
            )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = if (isSelected) item.selectedIcon else item.unselectedIcon,
                contentDescription = item.label,
                tint = tint,
                modifier = Modifier
                    .size(if (isUltraCompact) 19.dp else 21.dp)
                    .graphicsLayer {
                        val s = iconScaleState.value
                        scaleX = s
                        scaleY = s
                    }
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = item.label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun AdaptiveGlassNavRail(
    items: List<NavTabItem>,
    selectedRoute: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkMode.current
    val glassMode = LocalGlassMode.current
    val selectedTint = if (isDark) LabBlueDark else LabBlue
    val unselectedTint = if (isDark) Color(0xFF9EA9BF) else LabInkSecondary
    NavigationRail(
        modifier = modifier
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .border(
                border = if (glassMode == GlassEffectMode.FULL) {
                    BorderStroke(1.dp, if (isDark) GlassRimGradientDark else GlassRimGradient)
                } else {
                    BorderStroke(1.dp, if (isDark) Color(0x22FFFFFF) else Color(0x160E1530))
                },
                shape = CircleShape
            ),
        containerColor = if (isDark) Color(0xD814171F) else Color.White.copy(alpha = if (glassMode == GlassEffectMode.OFF) 1f else 0.78f)
    ) {
        Spacer(Modifier.height(20.dp))
        items.forEach { item ->
            val selected = item.route == selectedRoute
            val isCamera = item.route == "camera"
            NavigationRailItem(
                selected = selected,
                onClick = { onSelect(item.route) },
                icon = {
                    if (isCamera) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(if (isDark) CameraOrbDarkSurfaceFill else CameraOrbDarkFill)
                                .border(width = 1.6.dp, brush = CameraPrismBrush, shape = CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhotoCamera,
                                contentDescription = item.label,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    } else {
                        Icon(
                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                            contentDescription = item.label
                        )
                    }
                },
                label = {
                    Text(
                        item.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = selectedTint,
                    selectedTextColor = if (isDark) Color(0xFFF5F7FC) else LabInkPrimary,
                    indicatorColor = if (isDark) Color(0x28FFFFFF) else Color(0xFFEAF2FF),
                    unselectedIconColor = unselectedTint,
                    unselectedTextColor = unselectedTint
                ),
                modifier = Modifier.testTag(item.testTag)
            )
        }
    }
}
