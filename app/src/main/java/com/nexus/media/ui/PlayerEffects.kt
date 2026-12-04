package com.nexus.media.ui

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.nexus.media.core.theme.Accent
import com.nexus.media.data.local.entities.MediaEntity
import com.nexus.media.di.AppContainer
import com.nexus.media.player.PlayerUiState
import com.nexus.media.player.audio.LyricLine
import com.nexus.media.player.audio.LyricsRepository
import com.nexus.media.player.audio.LyricsTranslator
import com.nexus.media.player.audio.TrResult
import com.nexus.media.player.audio.decodeLyricsBytes
import com.nexus.media.player.audio.estimateTimings
import com.nexus.media.player.audio.isRtlText
import com.nexus.media.player.audio.loadSidecarLyrics
import com.nexus.media.player.audio.parseLyrics
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun CoverArt(item: MediaEntity, playing: Boolean, accent: Color, size: Dp) {
    val scale by animateFloatAsState(if (playing) 1f else 0.94f, tween(240), label = "cover")
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier.size(size * 0.92f).graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
    ) {
        Thumb(item, Modifier.fillMaxSize(), shape)
    }
}

/** Soft light behind the player: two slow blobs in the cover colour, plus a glow at the bottom that swells with the bass. */
@Composable
internal fun AmbientGlow(c: AppContainer, accent: Color, playing: Boolean) {
    val bars = c.visualizer.bars.collectAsState()
    var bass by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing) {
        while (true) {
            withFrameNanos { it }
            val b = bars.value
            var e = 0f
            for (i in 0 until 6) e += b.getOrElse(i) { 0f }
            e /= 6f
            bass = if (playing) maxOf(e, bass * 0.90f) else bass * 0.90f
        }
    }
    val t by rememberInfiniteTransition(label = "blobs").animateFloat(
        0f, 1f, infiniteRepeatable(tween(18000, easing = LinearEasing), RepeatMode.Reverse), label = "blobT"
    )
    val light = remember(accent) { lerp(accent, Color.White, 0.3f) }
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val c1 = Offset(w * (0.15f + 0.35f * t), h * (0.15f + 0.15f * t))
        drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.20f), Color.Transparent), c1, w * 0.7f), w * 0.7f, c1)
        val c2 = Offset(w * (0.9f - 0.4f * t), h * (0.6f - 0.15f * t))
        drawCircle(Brush.radialGradient(listOf(light.copy(alpha = 0.12f), Color.Transparent), c2, w * 0.6f), w * 0.6f, c2)
        val level = bass
        val r = w * (0.55f + 0.45f * level)
        val c3 = Offset(w / 2f, h * 0.97f)
        drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.10f + 0.40f * level), Color.Transparent), c3, r), r, c3)
    }
}
