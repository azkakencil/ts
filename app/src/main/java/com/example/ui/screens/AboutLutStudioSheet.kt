package com.example.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.MovieFilter
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.BuildConfig
import com.example.R
import com.example.ui.components.PrimaryGradientButton
import com.example.ui.strings.LutStrings
import com.example.ui.theme.GlassRimGradient
import com.example.ui.theme.GlassRimGradientDark
import com.example.ui.theme.IosDarkGlassTint
import com.example.ui.theme.LabBlue
import com.example.ui.theme.LabBlueDark
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabInkPrimary
import com.example.ui.theme.LabInkSecondary
import com.example.ui.theme.GlassEffectMode
import com.example.ui.theme.LabViolet
import com.example.ui.theme.LocalGlassMode
import com.example.ui.theme.LocalIsDarkMode
import com.example.ui.theme.LocalReduceMotion
import com.example.ui.theme.PrimaryLabGradient

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AboutLutStudioDialog(
    isId: Boolean,
    strings: LutStrings,
    onDismiss: () -> Unit,
    onOpenLicenses: () -> Unit,
    onOpenPrivacy: () -> Unit
) {
    val isDark = LocalIsDarkMode.current
    val reduceMotion = LocalReduceMotion.current

    var visible by remember { mutableStateOf(reduceMotion) }
    LaunchedEffect(Unit) { visible = true }

    val scale by animateFloatAsState(
        targetValue = if (visible) 1f else 0.94f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "about_dialog_scale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "about_dialog_alpha"
    )

    val inkPrimary = if (isDark) Color(0xFFF5F7FC) else LabInkPrimary
    val inkSecondary = if (isDark) Color(0xFF9EA9BF) else LabInkSecondary
    val sheetBg = if (isDark) Color(0xF5141822) else Color(0xF8F7F9FD)
    val sectionBg = if (isDark) IosDarkGlassTint.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.86f)
    val dividerColor = if (isDark) Color(0x1EFFFFFF) else Color(0x120A0E17)
    val rimBrush = if (isDark) GlassRimGradientDark else GlassRimGradient
    val accent = if (isDark) LabBlueDark else LabBlue

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp)
                .widthIn(max = 460.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    this.alpha = alpha
                }
                .testTag("about_dialog_card"),
            shape = RoundedCornerShape(32.dp),
            color = sheetBg,
            border = BorderStroke(1.dp, rimBrush),
            shadowElevation = if (isDark) 0.dp else 4.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                // Hero Banner with layered aurora mesh gradient & app emblem
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawWithCache {
                            val w = size.width
                            val h = size.height
                            val base = Brush.linearGradient(
                                colors = if (isDark) {
                                    listOf(Color(0xFF0B1F45), Color(0xFF192B68), Color(0xFF281D5E))
                                } else {
                                    listOf(Color(0xFF0066E8), Color(0xFF1F87FF), Color(0xFF5E5CE6))
                                },
                                start = Offset.Zero,
                                end = Offset(w, h)
                            )
                            val glowCyan = Brush.radialGradient(
                                colors = listOf(LabCyan.copy(alpha = 0.42f), Color.Transparent),
                                center = Offset(w * 0.14f, h * 0.18f),
                                radius = w * 0.58f
                            )
                            val glowViolet = Brush.radialGradient(
                                colors = listOf(Color(0xFF9F7AEA).copy(alpha = 0.34f), Color.Transparent),
                                center = Offset(w * 0.90f, h * 0.85f),
                                radius = w * 0.62f
                            )
                            val topSheen = Brush.verticalGradient(
                                colors = listOf(Color(0x32FFFFFF), Color.Transparent),
                                startY = 0f,
                                endY = h * 0.52f
                            )
                            onDrawBehind {
                                drawRect(base)
                                drawRect(glowCyan)
                                drawRect(glowViolet)
                                drawRect(topSheen)
                            }
                        }
                        .padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 26.dp)
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .testTag("about_close_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .background(Color.White.copy(alpha = 0.18f), CircleShape)
                                .border(0.8.dp, Color.White.copy(alpha = 0.36f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = if (isId) "Tutup" else "Close",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 14.dp, end = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Halo + App Icon Squircle
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(104.dp)
                                .background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(30.dp))
                                .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(30.dp))
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_lutstudio_launcher),
                                contentDescription = strings.appName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(84.dp)
                                    .then(
                                        if (!isDark && LocalGlassMode.current == GlassEffectMode.FULL) {
                                            Modifier.shadow(
                                                elevation = 3.dp,
                                                shape = RoundedCornerShape(23.dp),
                                                ambientColor = Color.Black.copy(alpha = 0.18f),
                                                spotColor = Color.Black.copy(alpha = 0.22f)
                                            )
                                        } else Modifier
                                    )
                                    .clip(RoundedCornerShape(23.dp))
                                    .border(1.2.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(23.dp))
                            )
                        }

                        Spacer(Modifier.height(14.dp))

                        Text(
                            text = strings.appName,
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.8).sp
                            ),
                            color = Color.White
                        )

                        Spacer(Modifier.height(4.dp))

                        Text(
                            text = strings.tagline,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 0.2.sp
                            ),
                            color = Color.White.copy(alpha = 0.86f)
                        )

                        Spacer(Modifier.height(12.dp))

                        // Version Capsule Pill
                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.18f),
                            border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.38f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .background(Color(0xFF5CF2A0), CircleShape)
                                )
                                Text(
                                    text = "v${BuildConfig.VERSION_NAME} · Build ${BuildConfig.VERSION_CODE}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White
                                )
                            }
                        }
                    }
                }

                // Body Content
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = if (isId) {
                            "Pustaka koleksi LUT 3D dan laboratorium warna real-time yang dirancang khusus untuk kreator SmoothCam."
                        } else {
                            "A 3D LUT library and real-time color grading lab crafted specifically for SmoothCam creators."
                        },
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                        color = inkSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp)
                    )

                    // 3 Key Metric Pills
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AboutStatTile(
                            value = "28+",
                            label = if (isId) "LUT Orisinal" else "Original LUTs",
                            accentColor = LabBlue,
                            bgColor = sectionBg,
                            borderColor = dividerColor,
                            inkSecondary = inkSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        AboutStatTile(
                            value = "33³",
                            label = if (isId) "Grid 3D" else "3D Grid",
                            accentColor = LabViolet,
                            bgColor = sectionBg,
                            borderColor = dividerColor,
                            inkSecondary = inkSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        AboutStatTile(
                            value = "100%",
                            label = if (isId) "Lokal" else "On-Device",
                            accentColor = LabEmerald,
                            bgColor = sectionBg,
                            borderColor = dividerColor,
                            inkSecondary = inkSecondary,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Feature Highlights Card
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        color = sectionBg,
                        border = BorderStroke(1.dp, dividerColor)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            AboutFeatureRow(
                                icon = Icons.Rounded.Tune,
                                iconColor = LabBlue,
                                title = if (isId) "Lab Warna Real-Time" else "Real-Time Color Lab",
                                subtitle = if (isId) {
                                    "Pratinjau GPU, kurva, HSL & proteksi warna kulit."
                                } else {
                                    "GPU preview, curves, HSL & skin-tone protection."
                                },
                                inkPrimary = inkPrimary,
                                inkSecondary = inkSecondary
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 10.dp),
                                color = dividerColor
                            )
                            AboutFeatureRow(
                                icon = Icons.Rounded.MovieFilter,
                                iconColor = LabViolet,
                                title = if (isId) "Siap untuk SmoothCam" else "SmoothCam Ready",
                                subtitle = if (isId) {
                                    "Ekspor file .cube & HALD PNG dalam satu ketukan."
                                } else {
                                    "Export .cube & HALD PNG files in a single tap."
                                },
                                inkPrimary = inkPrimary,
                                inkSecondary = inkSecondary
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 10.dp),
                                color = dividerColor
                            )
                            AboutFeatureRow(
                                icon = Icons.Rounded.VerifiedUser,
                                iconColor = LabEmerald,
                                title = if (isId) "Privat & Tanpa Iklan" else "Private & Ad-Free",
                                subtitle = if (isId) {
                                    "Media diproses langsung di perangkat tanpa unggah."
                                } else {
                                    "Media is processed locally with zero cloud uploads."
                                },
                                inkPrimary = inkPrimary,
                                inkSecondary = inkSecondary
                            )
                        }
                    }

                    // Creator Credit Card (SmartGadget)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        color = accent.copy(alpha = if (isDark) 0.14f else 0.08f),
                        border = BorderStroke(1.dp, accent.copy(alpha = if (isDark) 0.34f else 0.22f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .background(PrimaryLabGradient, RoundedCornerShape(14.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isId) "Dibuat oleh" else "Created by",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = inkSecondary
                                )
                                Text(
                                    text = "SmartGadget",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isId) "Color Lab & SmoothCam Tools" else "Color Lab & SmoothCam Tools",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = inkSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Tech Stack Badges
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val tags = listOf("Kotlin", "Compose", "OpenGL ES 3", "Media3", "CC0 LUTs")
                        tags.forEach { tag ->
                            Surface(
                                shape = CircleShape,
                                color = sectionBg,
                                border = BorderStroke(0.8.dp, dividerColor)
                            ) {
                                Text(
                                    text = tag,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                    color = inkSecondary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    // Quick Action Buttons: Licenses & Privacy
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onOpenLicenses,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, dividerColor),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("about_licenses_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Description,
                                contentDescription = null,
                                tint = inkPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isId) "Lisensi" else "Licenses",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = onOpenPrivacy,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, dividerColor),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("about_privacy_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = inkPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isId) "Privasi" else "Privacy",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Primary Close Button
                    PrimaryGradientButton(
                        text = if (isId) "Tutup" else "Close",
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("about_done_button")
                    )

                    Text(
                        text = "© 2026 SmartGadget · ${strings.appName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = inkSecondary.copy(alpha = 0.78f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun AboutStatTile(
    value: String,
    label: String,
    accentColor: Color,
    bgColor: Color,
    borderColor: Color,
    inkSecondary: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = accentColor,
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AboutFeatureRow(
    icon: ImageVector,
    iconColor: Color,
    title: String,
    subtitle: String,
    inkPrimary: Color,
    inkSecondary: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(iconColor.copy(alpha = 0.14f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = inkSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
