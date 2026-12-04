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

private data class LyricsUi(val loading: Boolean, val lines: List<LyricLine>, val estimated: Boolean = false, val diffSec: Double? = null)

@Composable
internal fun LyricsView(item: MediaEntity, posMs: Long, c: AppContainer, accent: Color, modifier: Modifier, onSync: (Long) -> Unit = {}) {
    val ctx = LocalContext.current
    var uriStr by remember(item.id) { mutableStateOf(c.prefs.lyricsUri(item.id)) }
    var retry by remember(item.id) { mutableIntStateOf(0) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u: Uri? ->
        if (u != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            c.prefs.setLyricsUri(item.id, u.toString())
            uriStr = u.toString()
        }
    }
    val ui by produceState(LyricsUi(true, emptyList()), uriStr, item.id, retry) {
        val saved = uriStr
        value = LyricsUi(true, emptyList())
        var lyricDur: Double? = null
        val parsed = withContext(Dispatchers.IO) {
            // order: picked file -> <lagu>.lrc beside the audio -> online (LRCLIB)
            var raw: String? = if (saved != null) {
                runCatching { decodeLyricsBytes(ctx.contentResolver.openInputStream(Uri.parse(saved))!!.use { it.readBytes() }) }.getOrNull()
            } else null
            if (raw == null) raw = loadSidecarLyrics(ctx, Uri.parse(item.uri))
            if (raw == null && c.prefs.onlineLyrics) raw = LyricsRepository.online(ctx, item, force = retry > 0)
            lyricDur = raw?.let { Regex("\\[x-dur:([0-9.]+)\\]").find(it)?.groupValues?.get(1)?.toDoubleOrNull() }
            if (raw == null) emptyList() else parseLyrics(raw)
        }
        val plainOnly = parsed.isNotEmpty() && parsed.first().timeMs < 0
        value = LyricsUi(false, if (plainOnly) estimateTimings(parsed, item.duration) else parsed, plainOnly, lyricDur?.let { item.duration / 1000.0 - it })
    }
    val trSet by c.prefs.translate.collectAsState()
    val tr by produceState(TrResult(), ui.lines, trSet.on, trSet.target, item.id) {
        if (!trSet.on || ui.lines.isEmpty()) { value = TrResult(); return@produceState }
        value = TrResult(busy = true)
        value = LyricsTranslator.translate(ctx, item.id, ui.lines, trSet.target)
    }
    if (ui.loading) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            CircularProgressIndicator(color = accent)
            Spacer(Modifier.height(12.dp))
            Text("Mencari lirik…", color = Color.White.copy(alpha = 0.7f))
        }
    } else if (ui.lines.isEmpty()) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text("Lirik tidak ditemukan", color = Color.White, fontWeight = FontWeight.SemiBold)
            Text(
                "Lagu tanpa tag/artis jelas sering tidak ada di database lirik online.",
                color = Color.White.copy(alpha = 0.6f), textAlign = TextAlign.Center, modifier = Modifier.padding(16.dp)
            )
            Button(onClick = { retry++ }, colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White)) { Text("Cari online lagi") }
            TextButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Pilih file lirik (.lrc / .txt)", color = Color.White) }
        }
    } else {
        val lines = tr.lines ?: ui.lines
        val synced = lines.first().timeMs >= 0
        val cur = if (synced) lines.indexOfLast { it.timeMs <= posMs + 60 }.coerceAtLeast(0) else -1
        val ls = rememberLazyListState()
        var viewportH by remember { mutableIntStateOf(0) }
        val density = LocalDensity.current
        // The current line slides up to ~30% from the top; previous lines drift above and fade.
        LaunchedEffect(cur, viewportH) {
            if (cur < 0 || viewportH <= 0) return@LaunchedEffect
            val targetY = viewportH * 0.30f
            val info = ls.layoutInfo.visibleItemsInfo.firstOrNull { it.index == cur }
            if (info != null) {
                // smooth glide: the new line slides up while the previous ones drift away
                ls.animateScrollBy(info.offset - targetY, tween(650, easing = FastOutSlowInEasing))
            } else {
                ls.animateScrollToItem(cur, scrollOffset = -targetY.toInt())
            }
        }
        LazyColumn(
            modifier
                .onSizeChanged { viewportH = it.height }
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.Transparent, 0.10f to Color.Black, 0.82f to Color.Black, 1f to Color.Transparent
                        ),
                        blendMode = BlendMode.DstIn
                    )
                },
            state = ls,
            contentPadding = PaddingValues(top = 24.dp, bottom = with(density) { (viewportH * 0.7f).toDp() })
        ) {
            itemsIndexed(lines) { i, l ->
                val active = i == cur
                val dist = if (cur < 0) 0 else i - cur
                val scale by animateFloatAsState(
                    if (active || !synced) 1f else 0.80f,
                    tween(220), label = "lineScale"
                )
                val alpha by animateFloatAsState(
                    when {
                        !synced -> 0.92f
                        active -> 1f
                        dist < 0 -> 0.30f
                        else -> (0.58f - 0.10f * dist).coerceAtLeast(0.22f)
                    },
                    tween(450), label = "lineAlpha"
                )
                val parts = l.text.split("\n")
                val rtl = isRtlText(parts[0])
                Column(
                    Modifier.fillMaxWidth()
                        .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {
                            if (synced && !ui.estimated && l.timeMs >= 0) onSync(l.timeMs)
                        }
                        .padding(horizontal = 8.dp, vertical = 10.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            this.alpha = alpha
                            transformOrigin = TransformOrigin(if (rtl) 1f else 0f, 0.5f)
                        }
                ) {
                    parts.forEachIndexed { k, line ->
                        Text(
                            if (active && k == 0 && synced && !ui.estimated && tr.lines == null && l.words.isNotEmpty()) karaoke(l, line, lines.getOrNull(i + 1)?.timeMs, posMs, true) else AnnotatedString(line),
                            modifier = Modifier.fillMaxWidth(),
                            color = Color.White.copy(alpha = if (k == 0) 1f else 0.7f),
                            fontSize = if (k == 0) 21.sp else 15.sp,
                            lineHeight = if (k == 0) 27.sp else 20.sp,
                            fontWeight = if (k == 0) FontWeight.SemiBold else FontWeight.Normal,
                            textAlign = TextAlign.Start,
                            style = TextStyle(shadow = if (active && k == 0) Shadow(accent.copy(alpha = 0.55f), Offset.Zero, 22f) else null)
                        )
                    }
                }
            }
            item {
                Column {
                    if (tr.busy) {
                        Text(
                            "Menerjemahkan… (pertama kali mengunduh model bahasa)",
                            style = MaterialTheme.typography.bodySmall, color = accent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    tr.message?.let {
                        Text(
                            it, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.6f),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    if (ui.estimated) {
                        Text(
                            "Lirik tanpa timestamp: waktu sorotnya diperkirakan.",
                            style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.5f),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    TextButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Ganti file lirik", color = accent) }
                }
            }
        }
    }
}


/** Karaoke fill: per word when the file has enhanced-LRC word tags, otherwise a sweep across the line. */
private fun karaoke(l: LyricLine, text: String, nextMs: Long?, pos: Long, useWords: Boolean): AnnotatedString {
    val lit = SpanStyle(color = Color.White)
    val dim = SpanStyle(color = Color.White.copy(alpha = 0.42f))
    return buildAnnotatedString {
        if (useWords && l.words.isNotEmpty()) {
            l.words.forEachIndexed { i, w ->
                val end = l.words.getOrNull(i + 1)?.timeMs ?: (nextMs ?: (w.timeMs + 600))
                val frac = ((pos - w.timeMs).toFloat() / (end - w.timeMs).coerceAtLeast(1)).coerceIn(0f, 1f)
                val n = (w.text.length * frac).toInt()
                withStyle(lit) { append(w.text.take(n)) }
                withStyle(dim) { append(w.text.drop(n)) }
            }
        } else {
            val dur = ((nextMs ?: (l.timeMs + 4000)) - l.timeMs).coerceIn(800L, 8000L)
            val frac = ((pos - l.timeMs).toFloat() / dur).coerceIn(0f, 1f)
            val n = (text.length * frac).toInt()
            withStyle(lit) { append(text.take(n)) }
            withStyle(dim) { append(text.drop(n)) }
        }
    }
}

private fun langName(code: String): String =
    java.util.Locale(code).getDisplayLanguage(java.util.Locale.getDefault()).replaceFirstChar { it.uppercase() }

private val translateLanguages: List<String> by lazy {
    val all = com.google.mlkit.nl.translate.TranslateLanguage.getAllLanguages()
    val top = listOf("id", "en", "ja", "ko", "zh", "ar", "es", "fr", "de", "pt", "ru", "hi", "th", "vi", "ms", "tr", "it")
    top.filter { it in all } + all.filter { it !in top }.sortedBy { langName(it) }
}

/** Button under the cover in lyrics mode: choose the target language and switch translation on/off. */
@Composable
internal fun TranslateDialog(c: AppContainer, onDismiss: () -> Unit) {
    val set by c.prefs.translate.collectAsState()
    GlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Terjemahan lirik") },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Tampilkan terjemahan", Modifier.weight(1f))
                    Switch(checked = set.on, onCheckedChange = { c.prefs.setTranslate(set.copy(on = it)) })
                }
                Text("Ke bahasa:", Modifier.padding(top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.labelLarge)
                LazyColumn(Modifier.heightIn(max = 300.dp)) {
                    items(translateLanguages) { code ->
                        Row(
                            Modifier.fillMaxWidth().clickable { c.prefs.setTranslate(set.copy(on = true, target = code)) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = set.target == code, onClick = null)
                            Spacer(Modifier.width(10.dp))
                            Text(langName(code))
                        }
                    }
                }
                Text(
                    "Diterjemahkan di perangkat. Model bahasa (sekitar 30 MB per bahasa) diunduh sekali, setelah itu bisa offline.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Selesai") } }
    )
}
