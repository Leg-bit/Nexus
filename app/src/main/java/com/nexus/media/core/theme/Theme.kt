package com.nexus.media.core.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Accent: amber, like the lit dial of a hi-fi amplifier. Used for selection, the playing track and the main action only. */
val Accent = Color(0xFFE8A33D)

/** True when the app is currently drawn with the dark palette. */
val LocalDarkTheme = staticCompositionLocalOf { true }

// Neutral ramp (graphite): every surface, border and text role comes from it.
val NexusDarkColors = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFF141415),
    primaryContainer = Color(0xFF2A2A2D),
    onPrimaryContainer = Color(0xFFEDEDED),
    secondary = Color(0xFFA1A1A6),
    onSecondary = Color(0xFF141415),
    background = Color(0xFF141415),
    onBackground = Color(0xFFEDEDED),
    surface = Color(0xFF19191B),
    onSurface = Color(0xFFEDEDED),
    surfaceVariant = Color(0xFF232325),
    onSurfaceVariant = Color(0xFFA1A1A6),
    surfaceContainer = Color(0xFF19191B),
    surfaceContainerHigh = Color(0xFF232325),
    surfaceContainerHighest = Color(0xFF2A2A2D),
    outline = Color(0xFF3A3A3D),
    outlineVariant = Color(0xFF2A2A2D)
)

val NexusLightColors = lightColorScheme(
    primary = Color(0xFF9A5400),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF4F4F5),
    onPrimaryContainer = Color(0xFF171717),
    secondary = Color(0xFF525252),
    onSecondary = Color.White,
    background = Color(0xFFFAFAFA),
    onBackground = Color(0xFF171717),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF171717),
    surfaceVariant = Color(0xFFF4F4F5),
    onSurfaceVariant = Color(0xFF525252),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFF4F4F5),
    surfaceContainerHighest = Color(0xFFEBEBED),
    outline = Color(0xFFD4D4D8),
    outlineVariant = Color(0xFFE4E4E7)
)

/** Follows the phone's system setting (dark / light) unless [dark] is forced. */
@Composable
fun NexusTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val scheme = if (dark) NexusDarkColors else NexusLightColors
    CompositionLocalProvider(LocalDarkTheme provides dark) {
        MaterialTheme(
            colorScheme = scheme,
            shapes = Shapes(small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(16.dp))
        ) {
            Surface(color = Color.Transparent, contentColor = scheme.onBackground, content = content)
        }
    }
}

