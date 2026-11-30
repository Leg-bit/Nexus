package com.nexus.media.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * Glass panel that works on every Android version (no RenderEffect / API 31 needed):
 * translucent gradient fill + soft specular highlight + light-catching border.
 * [tint] colours the glass, [strength] scales its opacity.
 */
fun Modifier.glass(
    shape: Shape = RoundedCornerShape(24.dp),
    strength: Float = 1f,
    tint: Color = Color.White
): Modifier = this
    .clip(shape)
    .background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.18f * strength), tint.copy(alpha = 0.06f * strength))))
    .drawBehind {
        drawRect(
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.16f * strength), Color.Transparent),
                center = Offset(size.width * 0.15f, 0f), radius = size.maxDimension * 0.8f
            )
        )
    }
    .border(
        1.dp,
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.28f))),
        shape
    )

/** Dark base with slowly drifting colour blobs: this is what the glass "refracts". */
@Composable
fun GlassBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val t = rememberInfiniteTransition(label = "aurora")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(18000, easing = LinearEasing), RepeatMode.Reverse), label = "p")
    Box(
        modifier.background(Color(0xFF050814)).drawBehind {
            val w = size.width
            val h = size.height
            fun blob(c: Color, x: Float, y: Float, r: Float) = drawCircle(
                Brush.radialGradient(listOf(c, Color.Transparent), Offset(x, y), r), r, Offset(x, y)
            )
            blob(Color(0x992E7BFF), w * (0.15f + 0.25f * p), h * (0.12f + 0.08f * p), w * 0.85f)
            blob(Color(0x88B04CFF), w * (0.95f - 0.30f * p), h * (0.45f + 0.10f * p), w * 0.8f)
            blob(Color(0x7700D4C4), w * (0.20f + 0.20f * p), h * (0.90f - 0.12f * p), w * 0.75f)
        },
        content = content
    )
}

@Composable
fun GlassSearchField(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier) {
    TextField(
        value, onChange, singleLine = true, placeholder = { Text(hint) },
        leadingIcon = { androidx.compose.material3.Icon(Icons.Rounded.Search, null) },
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent
        ),
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).glass(RoundedCornerShape(26.dp))
    )
}
