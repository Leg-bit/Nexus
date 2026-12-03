package com.nexus.media.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** One-line seek bar:  0:42 ━━━━●━━━━━━ 3:15. Track and thumb are drawn from the same x range, so the dot always sits on the line. */
@Composable
fun SeekRow(pos: Long, dur: Long, accent: Color, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    var seeking by remember { mutableStateOf(false) }
    var seekFrac by remember { mutableFloatStateOf(0f) }
    val max = maxOf(dur, 1L).toFloat()
    val frac = if (seeking) seekFrac else (pos / max).coerceIn(0f, 1f)
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            fmtTime((frac * max).toLong()), Modifier.width(46.dp),
            style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f)
        )
        Box(
            Modifier.weight(1f).height(32.dp)
                .pointerInput(max) {
                    val r = 6.dp.toPx()
                    fun at(x: Float) = ((x - r) / (size.width - 2 * r)).coerceIn(0f, 1f)
                    detectTapGestures { o -> onSeek((at(o.x) * max).toLong()) }
                }
                .pointerInput(max) {
                    val r = 6.dp.toPx()
                    fun at(x: Float) = ((x - r) / (size.width - 2 * r)).coerceIn(0f, 1f)
                    detectHorizontalDragGestures(
                        onDragStart = { o -> seeking = true; seekFrac = at(o.x) },
                        onHorizontalDrag = { change, _ -> seekFrac = at(change.position.x) },
                        onDragEnd = { onSeek((seekFrac * max).toLong()); seeking = false },
                        onDragCancel = { seeking = false }
                    )
                }
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val r = 6.dp.toPx()
                val h = 4.dp.toPx()
                val left = r
                val w = size.width - 2 * r
                val cy = size.height / 2
                val x = left + w * frac
                drawRoundRect(Color.White.copy(alpha = 0.18f), Offset(left, cy - h / 2), Size(w, h), CornerRadius(h / 2))
                drawRoundRect(accent, Offset(left, cy - h / 2), Size(x - left, h), CornerRadius(h / 2))
                drawCircle(Color.White, r, Offset(x, cy))
            }
        }
        Text(
            fmtTime(dur), Modifier.width(46.dp), textAlign = TextAlign.End,
            style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f)
        )
    }
}
