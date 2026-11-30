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
    // On a light background a white glass would be invisible, so use a navy glass there.
    val ink = Color(0xFF1B2A5C)
    val t = if (!dark && tint == Color.White) ink else tint
    val edge = if (dark) Color.White else ink
    val e = if (dark) 1f else 0.5f
    this
        .clip(shape)
        .background(Brush.verticalGradient(listOf(t.copy(alpha = 0.18f * strength), t.copy(alpha = 0.06f * strength))))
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
            Brush.linearGradient(listOf(edge.copy(alpha = 0.55f * e), edge.copy(alpha = 0.06f * e), edge.copy(alpha = 0.28f * e))),
            shape
        )
}

/** Dark base with slowly drifting colour blobs: this is what the glass "refracts". */
@Composable
fun GlassBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val t = rememberInfiniteTransition(label = "aurora")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(18000, easing = LinearEasing), RepeatMode.Reverse), label = "p")
    val dark = LocalDarkTheme.current
    val k = if (dark) 1f else 0.4f
    Box(
        modifier.background(if (dark) Color(0xFF050814) else Color(0xFFF3F6FF)).drawBehind {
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
