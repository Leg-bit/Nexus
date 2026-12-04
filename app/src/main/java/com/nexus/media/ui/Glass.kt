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

/** Flat surface with a hairline border. The name is kept for the existing call sites; strength and tint are ignored. */
fun Modifier.glass(
    shape: Shape = RoundedCornerShape(16.dp),
    strength: Float = 1f,
    tint: Color = Color.White
): Modifier = composed {
    val dark = LocalDarkTheme.current
    val surface = if (dark) Color(0xFF19191B) else Color.White
    val hairline = (if (dark) Color(0xFFEDEDED) else Color(0xFF171717)).copy(alpha = 0.08f)
    this.clip(shape).background(surface).border(1.dp, hairline, shape)
}

/** Frosted bar: translucent surface, soft top highlight and a hairline edge, so content scrolling behind stays visible. */
fun Modifier.frosted(shape: Shape): Modifier = composed {
    val dark = LocalDarkTheme.current
    val base = if (dark) Color(0xFF232325) else Color.White
    val edge = (if (dark) Color.White else Color.Black).copy(alpha = if (dark) 0.16f else 0.10f)
    val sheen = Color.White.copy(alpha = if (dark) 0.10f else 0.55f)
    this.clip(shape)
        .background(base.copy(alpha = 0.70f))
        .background(Brush.verticalGradient(listOf(sheen, Color.Transparent)))
        .border(1.dp, edge, shape)
}

/** Page background: one flat neutral from the theme. */
@Composable
fun GlassBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.background(MaterialTheme.colorScheme.background), content = content)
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
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).glass(RoundedCornerShape(12.dp))
    )
}

/** Bottom sheet on the card surface. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val top = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = if (LocalDarkTheme.current) Color(0xFF19191B) else Color.White,
        contentColor = MaterialTheme.colorScheme.onBackground,
        tonalElevation = 0.dp,
        scrimColor = Color.Black.copy(alpha = 0.5f),
        shape = top,
        dragHandle = null
    ) {
        Column(Modifier.fillMaxWidth()) {
            Box(
                Modifier.padding(top = 12.dp, bottom = 8.dp).align(Alignment.CenterHorizontally)
                    .size(width = 32.dp, height = 4.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.24f))
            )
            content()
        }
    }
}

/** AlertDialog on the card surface. */
@Composable
fun GlassAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null
) {
    val shape = RoundedCornerShape(20.dp)
    Dialog(onDismissRequest = onDismissRequest) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            Column(Modifier.glass(shape).padding(24.dp)) {
                if (title != null) {
                    ProvideTextStyle(MaterialTheme.typography.titleLarge) { title() }
                    Spacer(Modifier.height(16.dp))
                }
                if (text != null) {
                    ProvideTextStyle(MaterialTheme.typography.bodyMedium) { text() }
                    Spacer(Modifier.height(24.dp))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    dismissButton?.invoke()
                    confirmButton()
                }
            }
        }
    }
}

/** A bottom sheet, or just a column when the content is shown inside another sheet. */
@Composable
fun SheetOrInline(embedded: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    if (embedded) Column(Modifier.fillMaxWidth(), content = content) else GlassSheet(onDismiss, content)
}
