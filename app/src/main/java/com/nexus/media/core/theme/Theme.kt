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

val Midnight = Color(0xFF0A1330)
val ElectricBlue = Color(0xFF2E7BFF)

/** True when the app is currently drawn with the dark palette. */
val LocalDarkTheme = staticCompositionLocalOf { true }

val NexusDarkColors = darkColorScheme(
    primary = ElectricBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF16336B),
    onPrimaryContainer = Color(0xFFD6E4FF),
    secondary = Color(0xFF6FA8FF),
    background = Color.Black,
    onBackground = Color.White,
    surface = Color(0xFF0B1226),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF131E3D),
    onSurfaceVariant = Color(0xFFA9B4D0),
    surfaceContainer = Color(0xFF1E1B2E),
    surfaceContainerHigh = Color(0xFF26233A),
    surfaceContainerHighest = Color(0xFF2E2B45),
    outline = Color(0xFF3A4A75)
)

val NexusLightColors = lightColorScheme(
    primary = Color(0xFF1F55D6),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC5D5F7),
    onPrimaryContainer = Color(0xFF0A1B45),
    secondary = Color(0xFF3A5FC0),
    background = Color(0xFFC3D0F2),
    onBackground = Color(0xFF0B1226),
    surface = Color(0xFFE4EAFA),
    onSurface = Color(0xFF0B1226),
    surfaceVariant = Color(0xFFCFD9F2),
    onSurfaceVariant = Color(0xFF3B4566),
    surfaceContainer = Color(0xFFDCE3F7),
    surfaceContainerHigh = Color(0xFFD3DCF3),
    surfaceContainerHighest = Color(0xFFC9D4EF),
    outline = Color(0xFF5E6B94)
)

/** Follows the phone's system setting (dark / light) unless [dark] is forced. */
@Composable
fun NexusTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val scheme = if (dark) NexusDarkColors else NexusLightColors
    CompositionLocalProvider(LocalDarkTheme provides dark) {
        MaterialTheme(
            colorScheme = scheme,
            shapes = Shapes(medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(24.dp))
        ) {
            Surface(color = Color.Transparent, contentColor = scheme.onBackground, content = content)
        }
    }
}

val Lime = androidx.compose.ui.graphics.Color(0xFF9CFF2E)
val CyanTile = androidx.compose.ui.graphics.Color(0xFF1FB5AE)
