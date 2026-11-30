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
import androidx.compose.ui.composed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import com.nexus.media.core.theme.LocalDarkTheme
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
): Modifier = composed {
    val dark = LocalDarkTheme.current
    val ink = Color(0xFF1B2A5C)
    val s = strength.coerceIn(0.2f, 1.6f)
    // frosted fill: brighter at the top, fading toward the bottom (stronger in light mode so panels clearly stand out)
    val topA = (if (dark) 0.26f else 0.58f) * s
    val botA = (if (dark) 0.10f else 0.30f) * s
    this
        .clip(shape)
        .background(Brush.verticalGradient(listOf(tint.copy(alpha = topA.coerceAtMost(0.9f)), tint.copy(alpha = botA.coerceAtMost(0.9f)))))
        .drawBehind {
            // soft light coming from the top-left
            drawRect(
                Brush.radialGradient(
                    listOf(Color.White.copy(alpha = (if (dark) 0.22f else 0.42f) * s.coerceAtMost(1.3f)), Color.Transparent),
                    center = Offset(size.width * 0.12f, 0f), radius = size.maxDimension * 0.9f
                )
            )
            // diagonal glossy sheen
            drawRect(
                Brush.linearGradient(
                    0f to Color.White.copy(alpha = if (dark) 0.14f else 0.25f),
                    0.45f to Color.Transparent,
                    start = Offset.Zero, end = Offset(size.width, size.height)
                )
            )
            // a little depth at the bottom edge
            drawRect(
                Brush.verticalGradient(
                    0.55f to Color.Transparent,
                    1f to Color.Black.copy(alpha = if (dark) 0.20f else 0.07f)
                )
            )
        }
        .border(
            1.2.dp,
            Brush.linearGradient(
                if (dark) listOf(Color.White.copy(alpha = 0.75f), Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.38f))
                else listOf(Color.White.copy(alpha = 0.95f), ink.copy(alpha = 0.10f), Color.White.copy(alpha = 0.70f))
            ),
            shape
        )
}

/** Dark base with slowly drifting colour blobs: this is what the glass "refracts". */
@Composable
fun GlassBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val t = rememberInfiniteTransition(label = "aurora")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(18000, easing = LinearEasing), RepeatMode.Reverse), label = "p")
    val dark = LocalDarkTheme.current
    val k = if (dark) 1f else 0.85f
    Box(
        modifier.background(
            if (dark) Brush.verticalGradient(listOf(Color(0xFF0A0E26), Color(0xFF050814), Color(0xFF0C0720)))
            else Brush.verticalGradient(listOf(Color(0xFFB7C7F2), Color(0xFFD3C9F0), Color(0xFFBFD8EE)))
        ).drawBehind {
            val w = size.width
            val h = size.height
            fun blob(c: Color, x: Float, y: Float, r: Float) = drawCircle(
                Brush.radialGradient(listOf(c, Color.Transparent), Offset(x, y), r), r, Offset(x, y)
            )
            blob(Color(0xFF2E7BFF).copy(alpha = 0.6f * k), w * (0.15f + 0.25f * p), h * (0.12f + 0.08f * p), w * 0.85f)
            blob(Color(0xFFB04CFF).copy(alpha = 0.53f * k), w * (0.95f - 0.30f * p), h * (0.45f + 0.10f * p), w * 0.8f)
            blob(Color(0xFF00D4C4).copy(alpha = 0.47f * k), w * (0.20f + 0.20f * p), h * (0.90f - 0.12f * p), w * 0.75f)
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

/** Slowly drifting colour blobs in the cover's colour: gives the now-playing screen depth and life. */
@Composable
fun AuroraBackdrop(accent: Color, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "playerAurora")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Reverse), label = "p")
    Box(
        modifier.drawBehind {
            val w = size.width
            val h = size.height
            fun blob(c: Color, x: Float, y: Float, r: Float) = drawCircle(
                Brush.radialGradient(listOf(c, Color.Transparent), Offset(x, y), r), r, Offset(x, y)
            )
            blob(accent.copy(alpha = 0.60f), w * (0.15f + 0.55f * p), h * (0.14f + 0.10f * p), w * 0.95f)
            blob(accent.copy(alpha = 0.38f), w * (0.95f - 0.55f * p), h * (0.52f + 0.10f * p), w * 0.85f)
            blob(Color(0xFF7B5CFF).copy(alpha = 0.32f), w * (0.10f + 0.35f * p), h * (0.95f - 0.15f * p), w * 0.95f)
        }
    )
}

/** Bottom sheet with the same frosted-glass look as the rest of the app (replaces the old dark-blue sheet). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val top = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        tonalElevation = 0.dp,
        scrimColor = Color.Black.copy(alpha = 0.5f),
        shape = top,
        dragHandle = null
    ) {
        GlassBackground(Modifier.fillMaxWidth().clip(top)) {
            Column(Modifier.fillMaxWidth().glass(top, 0.9f)) {
                Box(
                    Modifier.padding(top = 10.dp, bottom = 6.dp).align(Alignment.CenterHorizontally)
                        .size(width = 38.dp, height = 4.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.35f))
                )
                content()
            }
        }
    }
}

/** Drop-in replacement for AlertDialog with the glass look. */
@Composable
fun GlassAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null
) {
    val shape = RoundedCornerShape(28.dp)
    Dialog(onDismissRequest = onDismissRequest) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            GlassBackground(Modifier.clip(shape)) {
                Column(Modifier.glass(shape, 1.2f).padding(24.dp)) {
                    if (title != null) {
                        ProvideTextStyle(MaterialTheme.typography.headlineSmall) { title() }
                        Spacer(Modifier.height(16.dp))
                    }
                    if (text != null) {
                        ProvideTextStyle(MaterialTheme.typography.bodyMedium) { text() }
                        Spacer(Modifier.height(20.dp))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        dismissButton?.invoke()
                        confirmButton()
                    }
                }
            }
        }
    }
}
