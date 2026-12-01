package com.nexus.media.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.decode.*
import coil.request.*
import com.nexus.media.core.theme.ElectricBlue
import com.nexus.media.data.local.entities.MediaEntity
import kotlin.math.abs

/** Soft glow behind a rounded rectangle (drawn outside the bounds). */
fun Modifier.glow(color: Color, radius: Dp = 18.dp, corner: Dp = 24.dp, intensity: Float = 0.6f): Modifier = drawBehind {
    val r = radius.toPx()
    val cr = corner.toPx()
    for (i in 8 downTo 1) {
        val t = i / 8f
        drawRoundRect(
            color = color.copy(alpha = (intensity * (1f - t + 0.1f) * 0.3f).coerceIn(0f, 1f)),
            topLeft = Offset(-r * t, -r * t),
            size = Size(size.width + 2 * r * t, size.height + 2 * r * t),
            cornerRadius = CornerRadius(cr + r * t)
        )
    }
}

/** Soft glow behind a circle. */
fun Modifier.glowCircle(color: Color, radius: Dp = 24.dp, intensity: Float = 0.6f): Modifier = drawBehind {
    val r = radius.toPx()
    val base = size.minDimension / 2
    for (i in 8 downTo 1) {
        val t = i / 8f
        drawCircle(
            color = color.copy(alpha = (intensity * (1f - t + 0.1f) * 0.3f).coerceIn(0f, 1f)),
            radius = base + r * t, center = center
        )
    }
}

/** Average colour of the artwork, pushed towards a vivid tone for backgrounds/glow. */
fun dominantColor(b: Bitmap): Color {
    val px = Bitmap.createScaledBitmap(b, 1, 1, true).getPixel(0, 0)
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(px, hsv)
    hsv[1] = (hsv[1] * 1.3f).coerceIn(0.45f, 1f)
    hsv[2] = hsv[2].coerceIn(0.7f, 1f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

@Composable
fun ArtPlaceholder(seed: String, modifier: Modifier = Modifier) {
    val h = (abs(seed.hashCode()) % 360).toFloat()
    Box(
        modifier.background(Brush.linearGradient(listOf(Color.hsv(h, 0.6f, 0.85f), Color.hsv((h + 55f) % 360f, 0.75f, 0.45f)))),
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Rounded.MusicNote, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.fillMaxSize(0.45f))
    }
}

/** Three bouncing bars: marks the song that is playing. */
@Composable
fun PlayingBars(color: Color, modifier: Modifier = Modifier) {
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "bars")
    val a by t.animateFloat(0.25f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(420, easing = androidx.compose.animation.core.LinearEasing), androidx.compose.animation.core.RepeatMode.Reverse), label = "a")
    val b by t.animateFloat(0.25f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(560, easing = androidx.compose.animation.core.LinearEasing), androidx.compose.animation.core.RepeatMode.Reverse), label = "b")
    val c by t.animateFloat(0.25f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(350, easing = androidx.compose.animation.core.LinearEasing), androidx.compose.animation.core.RepeatMode.Reverse), label = "c")
    Row(modifier.height(16.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
        listOf(a, b, c).forEach { f ->
            Box(Modifier.width(4.dp).fillMaxHeight(f).clip(RoundedCornerShape(2.dp)).background(color))
        }
    }
}
