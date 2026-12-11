package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.example.data.local.HariThemeMode

@Immutable
data class HariGlassColors(
    val isDark: Boolean,
    val background: Color,
    val cardFill: Color,
    val cardElevated: Color,
    val navFill: Color,
    val border: Color,
    val rimTop: Color,
    val rimMid: Color,
    val rimBottom: Color,
    val sheenTop: Color,
    val sheenBottom: Color,
    val glowPrimary: Color,
    val glowSecondary: Color,
    val goldAccent: Color,
    val textPrimary: Color,
    val textSecondary: Color
)

private val DarkGlassPalette = HariGlassColors(
    isDark = true,
    background = ObsidianBg,
    cardFill = DarkGlassCardBg,
    cardElevated = CharcoalElevated,
    navFill = DarkGlassNavBg,
    border = DarkGlassBorder,
    rimTop = DarkGlassRimTop,
    rimMid = DarkGlassRimMid,
    rimBottom = DarkGlassRimBottom,
    sheenTop = DarkGlassSheenTop,
    sheenBottom = DarkGlassSheenBottom,
    glowPrimary = ElectricViolet.copy(alpha = 0.28f),
    glowSecondary = CyberBlue.copy(alpha = 0.22f),
    goldAccent = HariGold,
    textPrimary = DarkTextPrimary,
    textSecondary = DarkTextSecondary
)

private val LightGlassPalette = HariGlassColors(
    isDark = false,
    background = PearlBg,
    cardFill = LightGlassCardBg,
    cardElevated = FrostElevated,
    navFill = LightGlassNavBg,
    border = LightGlassBorder,
    rimTop = LightGlassRimTop,
    rimMid = LightGlassRimMid,
    rimBottom = LightGlassRimBottom,
    sheenTop = LightGlassSheenTop,
    sheenBottom = LightGlassSheenBottom,
    glowPrimary = LightIndigoAccent.copy(alpha = 0.18f),
    glowSecondary = LightSkyAccent.copy(alpha = 0.16f),
    goldAccent = HariGoldDeep,
    textPrimary = LightTextPrimary,
    textSecondary = LightTextSecondary
)

val LocalHariGlass = staticCompositionLocalOf { DarkGlassPalette }

private val DarkMaterialScheme = darkColorScheme(
    primary = ElectricViolet,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF2D1E5F),
    onPrimaryContainer = Color(0xFFEADDFF),
    secondary = CyberBlue,
    onSecondary = Color(0xFF041C2C),
    secondaryContainer = Color(0xFF103247),
    onSecondaryContainer = Color(0xFFCBEFFF),
    tertiary = HariGold,
    onTertiary = Color(0xFF1C1304),
    background = ObsidianBg,
    onBackground = DarkTextPrimary,
    surface = CharcoalSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = CharcoalElevated,
    onSurfaceVariant = DarkTextSecondary,
    outline = DarkGlassBorder
)

private val LightMaterialScheme = lightColorScheme(
    primary = LightIndigoAccent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE7E3FF),
    onPrimaryContainer = Color(0xFF1D1061),
    secondary = LightSkyAccent,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD7F0FF),
    onSecondaryContainer = Color(0xFF042D47),
    tertiary = HariGoldDeep,
    onTertiary = Color.White,
    background = PearlBg,
    onBackground = LightTextPrimary,
    surface = FrostSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = FrostElevated,
    onSurfaceVariant = LightTextSecondary,
    outline = LightGlassBorder
)

@Composable
fun HariTunesTheme(
    themeMode: HariThemeMode = HariThemeMode.DARK_GLASS,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        HariThemeMode.DARK_GLASS -> true
        HariThemeMode.LIGHT_GLASS -> false
        HariThemeMode.SYSTEM -> systemDark
    }

    val colorScheme = if (useDark) DarkMaterialScheme else LightMaterialScheme
    val glassColors = if (useDark) DarkGlassPalette else LightGlassPalette

    val view = LocalView.current
    if (!view.isInEditMode) {
        LaunchedEffect(useDark) {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !useDark
                controller.isAppearanceLightNavigationBars = !useDark
            }
        }
    }

    CompositionLocalProvider(LocalHariGlass provides glassColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = HariTypography,
            content = content
        )
    }
}
