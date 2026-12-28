package com.example.ui.theme

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.Display
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

enum class GlassEffectMode { FULL, LIGHT, OFF }

enum class PerformanceMode { AUTO, LITE, BALANCED, FULL }

val LocalGlassMode = staticCompositionLocalOf { GlassEffectMode.LIGHT }
val LocalReduceMotion = staticCompositionLocalOf { false }
val LocalIsDarkMode = staticCompositionLocalOf { false }
val LocalPerformanceMode = staticCompositionLocalOf { PerformanceMode.AUTO }

/**
 * Returns true when the active display refresh rate is <= 48 Hz (e.g. 30 Hz / 30 fps panels).
 */
fun isLowRefreshRateDisplay(context: Context): Boolean {
    return runCatching {
        val dm = context.getSystemService(DisplayManager::class.java)
        val hz = dm?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate ?: 60f
        hz in 1f..48f
    }.getOrDefault(false)
}

/**
 * Returns true on low-RAM, weak CPU, power-save, or <= 48 Hz devices.
 */
fun isConstrainedDevice(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memClass = am?.memoryClass ?: 256
    val cores = Runtime.getRuntime().availableProcessors()
    return isLowRefreshRateDisplay(context) ||
        am?.isLowRamDevice == true ||
        pm?.isPowerSaveMode == true ||
        (memClass <= 256 && cores <= 6)
}

/**
 * Single source of truth to auto-downgrade glass effects on 30Hz displays, older APIs,
 * power-save mode, low-RAM devices, or constrained CPU/memory hardware.
 */
fun resolveEffectiveGlassMode(
    context: Context,
    requested: GlassEffectMode,
    performanceMode: PerformanceMode = PerformanceMode.AUTO
): GlassEffectMode {
    when (performanceMode) {
        PerformanceMode.LITE -> return GlassEffectMode.OFF
        PerformanceMode.BALANCED -> return if (requested == GlassEffectMode.OFF) GlassEffectMode.OFF else GlassEffectMode.LIGHT
        PerformanceMode.FULL -> {
            val noNativeBlur = Build.VERSION.SDK_INT < Build.VERSION_CODES.S
            return if (noNativeBlur && requested == GlassEffectMode.FULL) GlassEffectMode.LIGHT else requested
        }
        PerformanceMode.AUTO -> Unit
    }
    if (requested == GlassEffectMode.OFF) return GlassEffectMode.OFF
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    if (am?.isLowRamDevice == true || isLowRefreshRateDisplay(context)) {
        return GlassEffectMode.OFF
    }
    if (requested == GlassEffectMode.LIGHT) return GlassEffectMode.LIGHT

    val noNativeBlur = Build.VERSION.SDK_INT < Build.VERSION_CODES.S
    return if (isConstrainedDevice(context) || noNativeBlur) {
        GlassEffectMode.LIGHT
    } else {
        GlassEffectMode.FULL
    }
}

fun resolveEffectiveReduceMotion(
    context: Context,
    requested: Boolean,
    performanceMode: PerformanceMode = PerformanceMode.AUTO
): Boolean {
    if (performanceMode == PerformanceMode.LITE) return true
    if (requested || isSystemReduceMotionEnabled(context)) return true
    if (performanceMode == PerformanceMode.FULL) return false
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    return isLowRefreshRateDisplay(context) || am?.isLowRamDevice == true
}

private fun isSystemReduceMotionEnabled(context: Context): Boolean {
    return runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) == 0f
    }.getOrDefault(false)
}

private val LutStudioLightColorScheme = lightColorScheme(
    primary = LabBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEBFF),
    onPrimaryContainer = LabInkPrimary,
    secondary = LabBlue,
    onSecondary = Color.White,
    secondaryContainer = LabBlueSoft.copy(alpha = 0.20f),
    onSecondaryContainer = LabInkPrimary,
    tertiary = LabViolet,
    onTertiary = Color.White,
    background = LabBackground,
    onBackground = LabInkPrimary,
    surface = LabSurface,
    onSurface = LabInkPrimary,
    surfaceVariant = LabSurfaceSubtle,
    onSurfaceVariant = LabInkSecondary,
    outline = LabOutline,
    outlineVariant = Color(0x120A0E17),
    error = LabCoral,
    onError = Color.White
)

private val LutStudioDarkColorScheme = darkColorScheme(
    primary = LabBlueDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF142A4A),
    onPrimaryContainer = Color(0xFFE5F1FF),
    secondary = LabBlueSoft,
    onSecondary = Color(0xFF061529),
    secondaryContainer = Color(0xFF1B2B45),
    onSecondaryContainer = Color(0xFFDCEBFF),
    tertiary = LabViolet,
    onTertiary = Color.White,
    background = IosDarkBackground,
    onBackground = Color(0xFFF5F7FC),
    surface = IosDarkSurface,
    onSurface = Color(0xFFF5F7FC),
    surfaceVariant = IosDarkSurfaceElevated,
    onSurfaceVariant = Color(0xFF9EA9BF),
    outline = Color(0x2EFFFFFF),
    outlineVariant = Color(0x18FFFFFF),
    error = LabCoral,
    onError = Color.White
)

// iOS 26 continuous squircle geometry: generous curves & full capsules
val LutStudioShapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp)
)

@Composable
fun LutStudioTheme(
    glassMode: GlassEffectMode = GlassEffectMode.LIGHT,
    reduceMotion: Boolean = false,
    darkTheme: Boolean = false,
    performanceMode: PerformanceMode = PerformanceMode.AUTO,
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    val context = LocalContext.current
    val effectiveGlassMode = remember(glassMode, performanceMode, context) {
        resolveEffectiveGlassMode(context, glassMode, performanceMode)
    }
    val effectiveReduceMotion = remember(reduceMotion, performanceMode, context) {
        resolveEffectiveReduceMotion(context, reduceMotion, performanceMode)
    }
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(
        LocalGlassMode provides effectiveGlassMode,
        LocalReduceMotion provides effectiveReduceMotion,
        LocalIsDarkMode provides darkTheme,
        LocalPerformanceMode provides performanceMode
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) LutStudioDarkColorScheme else LutStudioLightColorScheme,
            typography = LutStudioTypography,
            shapes = LutStudioShapes,
            content = content
        )
    }
}
