package com.nexus.media.ui

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.animateScrollBy
import com.nexus.media.player.audio.decodeLyricsBytes
import com.nexus.media.player.audio.isRtlText
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import com.nexus.media.core.theme.ElectricBlue
import com.nexus.media.data.local.entities.MediaEntity
import com.nexus.media.di.AppContainer
import com.nexus.media.player.PlayerUiState
import com.nexus.media.player.audio.LyricLine
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import com.nexus.media.player.audio.LyricsTranslator
import com.nexus.media.player.audio.TrResult
import com.nexus.media.player.audio.LyricsRepository
import com.nexus.media.player.audio.estimateTimings
import com.nexus.media.player.audio.loadSidecarLyrics
import com.nexus.media.player.audio.parseLyrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullPlayer(c: AppContainer, onClose: () -> Unit) {
    // The now-playing screen is artwork-driven, so it stays dark in both light and dark mode.
    com.nexus.media.core.theme.NexusTheme(dark = true) { FullPlayerContent(c, onClose) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FullPlayerContent(c: AppContainer, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val st by c.player.state.collectAsState()
    val sleepEnds by c.player.sleepEndsAt.collectAsState()
    val sleepEot by c.player.sleepEndOfTrack.collectAsState()
    val item = st.current
    var mode by remember { mutableStateOf(c.prefs.playerMode) }
    var sheet by remember { mutableStateOf<String?>(null) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var seeking by remember { mutableStateOf(false) }
    var seekPos by remember { mutableFloatStateOf(0f) }

    // +1 when moving forward in the queue, -1 backwards: used for the slide direction on song change
    var prevIndex by remember { mutableIntStateOf(st.currentIndex) }
    val dir = remember(st.currentIndex) { if (st.currentIndex >= prevIndex) 1 else -1 }
    SideEffect { prevIndex = st.currentIndex }

    val bmp by produceState<Bitmap?>(null, item?.uri) { value = item?.let { ArtworkCache.load(ctx, it) } }
    val target = remember(bmp) { bmp?.let { dominantColor(it) } ?: ElectricBlue }
    val accent by animateColorAsState(target, tween(700), label = "accent")

    LaunchedEffect(mode) {
        while (true) {
            if (!seeking) pos = c.player.player.currentPosition
            dur = c.player.player.duration.coerceAtLeast(0L)
            delay(if (mode == "lyrics") 50L else 300L)   // fine-grained clock only where lyrics need it
        }
    }

    // Outside Scaffold/Surface the default content colour is black -> force white so every icon is visible.
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Box(
            Modifier.fillMaxSize().background(Color(0xFF05070F))
                .pointerInput(Unit) {}
        ) {
            if (mode == "minimal") {
                // calm view: no animated aurora, just a soft tint of the artwork colour
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.30f), Color.Transparent))))
            } else AuroraBackdrop(accent, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)))))
            if (mode == "lyrics") SnowFall(accent, Modifier.fillMaxSize())
            Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "Tutup", tint = Color.White, modifier = Modifier.size(32.dp)) }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("SEDANG DIPUTAR", style = MaterialTheme.typography.labelSmall, letterSpacing = 1.5.sp, color = Color.White.copy(alpha = 0.6f))
                        val albumName = item?.album?.takeIf { it.isNotBlank() && !it.startsWith("<") }
                        if (albumName != null) Text(albumName, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White.copy(alpha = 0.85f))
                    }
                    Spacer(Modifier.width(48.dp))
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("artwork" to "Cover", "minimal" to "Minimal", "vinyl" to "Vinyl", "lyrics" to "Lirik", "compact" to "Compact", "visual" to "Visual").forEach { (k, label) ->
                        FilterChip(
                            selected = mode == k,
                            onClick = { mode = k; c.prefs.playerMode = k },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                labelColor = Color.White.copy(alpha = 0.75f),
                                selectedContainerColor = accent.copy(alpha = 0.45f),
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
                if (item == null) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("Belum ada lagu diputar", color = Color.White) }
                } else {
                    val cur: MediaEntity = item
                    AnimatedContent(
                        targetState = cur,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        transitionSpec = {
                            (fadeIn(tween(320)) + slideInHorizontally(tween(380)) { dir * it / 3 }) togetherWith
                                (fadeOut(tween(220)) + slideOutHorizontally(tween(380)) { -dir * it / 3 })
                        },
                        label = "track"
                    ) { track ->
                        BoxWithConstraints(Modifier.fillMaxSize().padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                            val s = minOf(maxWidth, maxHeight)
                            // read the constraints here: they are not reachable from inside Row's lambda
                            val halfSide = minOf((maxWidth - 14.dp) / 2, maxHeight - 64.dp).coerceAtLeast(80.dp)
                            when (mode) {
                                "vinyl" -> VinylDisc(track, st.isPlaying, accent, if (dur > 0) pos.toFloat() / dur else 0f, s)
                                "lyrics" -> {
                                    var off by remember(track.id) { mutableStateOf(c.prefs.lyricsOffset(track.id)) }
                                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                            CoverArt(track, st.isPlaying, accent, halfSide / 0.92f)
                                            Spacer(Modifier.height(14.dp))
                                            TranslateControl(c, accent)
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                TextButton(onClick = { off -= 100; c.prefs.setLyricsOffset(track.id, off) }) { Text("Tunda", color = Color.White) }
                                                Text("${"%+.1f".format(off / 1000f)}s", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
                                                TextButton(onClick = { off += 100; c.prefs.setLyricsOffset(track.id, off) }) { Text("Majukan", color = Color.White) }
                                            }
                                            if (off != 0L) TextButton(onClick = { off = 0L; c.prefs.setLyricsOffset(track.id, 0L) }) { Text("Reset sinkron", color = accent) }
                                        }
                                        LyricsView(
                                            track, pos + off, c, accent, Modifier.weight(1f).fillMaxHeight(),
                                            onSync = { t -> off = t - c.player.player.currentPosition; c.prefs.setLyricsOffset(track.id, off) }
                                        )
                                    }
                                }
                                "compact" -> CompactView(st, c, accent, Modifier.fillMaxSize())
                                "visual" -> VisualizerView(c, accent, Modifier.fillMaxSize())
                                else -> CoverArt(track, st.isPlaying, accent, s)
                            }
                        }
                    }
                    Column(
                        Modifier.fillMaxWidth().glass(RoundedCornerShape(32.dp), 0.9f)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                    if (mode != "compact") {
                        AnimatedContent(
                            targetState = cur,
                            modifier = Modifier.fillMaxWidth(),
                            transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) },
                            label = "title"
                        ) { t ->
                            val favIds by c.favoriteIds.collectAsState()
                            val isFav = t.id in favIds
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                                    Text(t.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White)
                                    Text(t.artist, color = lerp(accent, Color.White, 0.65f), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                BounceIconButton(onClick = { c.toggleFavorite(t.id) }) {
                                    Icon(if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favorit", tint = if (isFav) accent else Color.White.copy(alpha = 0.85f), modifier = Modifier.size(28.dp))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    SeekRow(pos, dur, accent, onSeek = { c.player.seekTo(it); pos = it })
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        BounceIconButton(onClick = { c.player.randomSong() }) {
                            Icon(Icons.Rounded.Shuffle, "Lagu acak", tint = Color.White.copy(alpha = 0.9f))
                        }
                        BounceIconButton(onClick = { c.player.previous() }, modifier = Modifier.size(56.dp)) {
                            Icon(Icons.Rounded.SkipPrevious, "Sebelumnya", tint = Color.White, modifier = Modifier.size(40.dp))
                        }
                        BounceFilledIconButton(
                            onClick = { c.player.toggle() },
                            containerColor = accent,
                            modifier = Modifier.size(72.dp).glowCircle(accent, 12.dp, 0.5f)
                        ) {
                            AnimatedContent(
                                targetState = st.isPlaying,
                                transitionSpec = { (scaleIn(tween(200)) + fadeIn(tween(200))) togetherWith (scaleOut(tween(150)) + fadeOut(tween(150))) },
                                label = "playPause"
                            ) { playing ->
                                Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Putar/Jeda", tint = Color.White, modifier = Modifier.size(42.dp))
                            }
                        }
                        BounceIconButton(onClick = { c.player.next() }, modifier = Modifier.size(56.dp)) {
                            Icon(Icons.Rounded.SkipNext, "Berikutnya", tint = Color.White, modifier = Modifier.size(40.dp))
                        }
                        BounceIconButton(onClick = { c.player.cycleRepeat() }) {
                            Icon(
                                if (st.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Ulangi",
                                tint = if (st.repeat != Player.REPEAT_MODE_OFF) accent else Color.White.copy(alpha = 0.8f)
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        BounceIconButton(onClick = { sheet = "queue" }) { Icon(Icons.Rounded.QueueMusic, "Antrian", tint = Color.White) }
                        BounceIconButton(onClick = { sheet = "sleep" }) {
                            Icon(Icons.Rounded.Bedtime, "Sleep timer", tint = if (sleepEnds != null || sleepEot) accent else Color.White)
                        }
                        BounceIconButton(onClick = { sheet = "info" }) { Icon(Icons.Rounded.Info, "Info audio", tint = Color.White) }
                        BounceIconButton(onClick = { sheet = "eq" }) { Icon(Icons.Rounded.Equalizer, "Equalizer", tint = Color.White) }
                    }
                    }
                                    }
            }
        }
    }

    when (sheet) {
        "queue" -> GlassSheet(onDismiss = { sheet = null }) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Antrian (${st.queue.size})", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (st.queue.size > 1) TextButton(onClick = { c.player.clearQueue() }) { Text("Kosongkan") }
            }
            val ls = rememberLazyListState(initialFirstVisibleItemIndex = st.currentIndex.coerceAtLeast(0))
            LazyColumn(Modifier.heightIn(max = 480.dp), state = ls) {
                itemsIndexed(st.queue) { i, m ->
                    Row(Modifier.fillMaxWidth().clickable { c.player.jumpTo(i) }.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(m.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (i == st.currentIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                            Text(m.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(enabled = i > 0, onClick = { c.player.moveInQueue(i, i - 1) }) { Icon(Icons.Rounded.KeyboardArrowUp, "Naik") }
                        IconButton(enabled = i < st.queue.lastIndex, onClick = { c.player.moveInQueue(i, i + 1) }) { Icon(Icons.Rounded.KeyboardArrowDown, "Turun") }
                        IconButton(onClick = { c.player.removeAt(i) }) { Icon(Icons.Rounded.Close, "Hapus") }
                    }
                }
            }
        }
        "eq" -> EqualizerSheet(c) { sheet = null }
        "info" -> GlassSheet(onDismiss = { sheet = null }) {
            val cur = st.current
            Text("Info audio", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
            val rows = listOfNotNull(
                cur?.let { "Berkas" to (it.mimeType.ifBlank { "-" }) },
                cur?.let { "Ukuran" to "%.1f MB".format(it.size / 1048576.0) },
                cur?.let { "Folder" to it.folderPath }
            ) + c.player.audioInfo()
            rows.forEach { (k, v) ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
                    Text(k, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(v, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        "sleep" -> GlassAlertDialog(
            onDismissRequest = { sheet = null },
            title = { Text("Sleep timer") },
            text = {
                Column {
                    Text("Akhir lagu ini", Modifier.fillMaxWidth().clickable { c.player.startSleepAtTrackEnd(); sheet = null }.padding(vertical = 12.dp))
                    listOf(15, 30, 45, 60, 90).forEach { m ->
                        Text("$m menit", Modifier.fillMaxWidth().clickable { c.player.startSleepTimer(m); sheet = null }.padding(vertical = 12.dp))
                    }
                }
            },
            confirmButton = {
                if (sleepEnds != null || sleepEot) TextButton(onClick = { c.player.cancelSleepTimer(); sheet = null }) { Text("Matikan timer") }
            },
            dismissButton = { TextButton(onClick = { sheet = null }) { Text("Tutup") } }
        )
    }
}

@Composable
private fun CoverArt(item: MediaEntity, playing: Boolean, accent: Color, size: Dp) {
    val scale by animateFloatAsState(if (playing) 1f else 0.9f, spring(dampingRatio = 0.6f), label = "cover")
    val shape = RoundedCornerShape(36.dp)
    val float = androidx.compose.animation.core.rememberInfiniteTransition(label = "coverFloat")
    val bob by float.animateFloat(
        -7f, 7f,
        androidx.compose.animation.core.infiniteRepeatable(
            tween(3200, easing = FastOutSlowInEasing), androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "bob"
    )
    Box(
        Modifier.size(size * 0.92f).graphicsLayer { scaleX = scale; scaleY = scale; translationY = if (playing) bob else 0f }
            .glow(accent, 32.dp, 36.dp, 1f)
            .clip(shape)
            .border(1.dp, Color.White.copy(alpha = 0.18f), shape)
    ) {
        Thumb(item, Modifier.fillMaxSize(), shape)
        // soft glossy highlight across the cover
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.18f), Color.Transparent, Color.Transparent))))
    }
}

@Composable
private fun VinylDisc(item: MediaEntity, playing: Boolean, accent: Color, progress: Float, diameter: Dp) {
    var angle by remember { mutableFloatStateOf(0f) }
    var speed by remember { mutableFloatStateOf(0f) }
    // Spins up and slows down with inertia instead of starting/stopping instantly.
    LaunchedEffect(playing) {
        var last = withFrameNanos { it }
        while (playing || speed > 0.5f) {
            val now = withFrameNanos { it }
            val dt = (now - last) / 1_000_000_000f
            last = now
            val target = if (playing) 60f else 0f
            speed += (target - speed) * (dt * 2.5f).coerceAtMost(1f)
            angle = (angle + speed * dt) % 360f
        }
        speed = 0f
    }
    val rest by animateFloatAsState(if (playing) 0f else 1f, tween(1000), label = "rest")

    Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize(0.86f).glowCircle(accent, 34.dp, 1f))

        // static drop shadow under the platter
        Canvas(Modifier.fillMaxSize(0.95f)) {
            val r = size.minDimension / 2
            drawCircle(Color.Black.copy(alpha = 0.55f), r * 1.03f, center + Offset(0f, 8.dp.toPx()))
        }
        // platter: metal rim + strobe dots (rotates with the record)
        Canvas(Modifier.fillMaxSize(0.95f).rotate(angle)) {
            val r = size.minDimension / 2
            drawCircle(
                brush = Brush.sweepGradient(
                    listOf(Color(0xFF3A3F4D), Color(0xFF9AA1B1), Color(0xFF3A3F4D), Color(0xFF9AA1B1), Color(0xFF3A3F4D)),
                    center
                ),
                radius = r, center = center
            )
            drawCircle(Color(0xFF15171E), r * 0.965f, center)
            for (k in 0 until 72) {
                val a = k * 2f * Math.PI.toFloat() / 72f
                val big = k % 6 == 0
                drawCircle(
                    Color.White.copy(alpha = if (big) 0.7f else 0.25f),
                    if (big) 1.8.dp.toPx() else 1.dp.toPx(),
                    Offset(center.x + cos(a) * r * 0.925f, center.y + sin(a) * r * 0.925f)
                )
            }
        }
        // the record
        Box(Modifier.fillMaxSize(0.86f).rotate(angle), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2
                drawCircle(Color(0xFF07070B), r, center)
                // faint colour sheen from the artwork accent
                drawCircle(
                    brush = Brush.radialGradient(listOf(Color.Transparent, accent.copy(alpha = 0.10f)), center = center, radius = r),
                    radius = r, center = center
                )
                var i = 0
                var rr = r * 0.975f
                while (rr > r * 0.37f) {
                    val a = 0.025f + ((i * 37) % 7) * 0.007f
                    drawCircle(Color.White.copy(alpha = a), rr, center, style = Stroke(0.7.dp.toPx()))
                    rr -= 2.0.dp.toPx()
                    i++
                }
                // gaps between tracks
                listOf(0.50f, 0.63f, 0.76f, 0.88f).forEach {
                    drawCircle(Color.Black.copy(alpha = 0.9f), r * it, center, style = Stroke(3.dp.toPx()))
                    drawCircle(Color.White.copy(alpha = 0.06f), r * it + 2.dp.toPx(), center, style = Stroke(0.8.dp.toPx()))
                }
                drawCircle(Color.White.copy(alpha = 0.12f), r * 0.985f, center, style = Stroke(1.dp.toPx()))
                // label
                drawCircle(accent, r * 0.36f, center)
                drawCircle(Color.Black.copy(alpha = 0.35f), r * 0.36f, center, style = Stroke(2.dp.toPx()))
                drawCircle(Color.White.copy(alpha = 0.55f), r * 0.345f, center, style = Stroke(1.dp.toPx()))
            }
            Box(Modifier.fillMaxSize(0.58f).clip(CircleShape)) { Thumb(item, Modifier.fillMaxSize(), CircleShape) }
            Box(
                Modifier.size(13.dp).clip(CircleShape)
                    .background(Brush.radialGradient(listOf(Color(0xFFEDEFF5), Color(0xFF7D8494))))
            )
        }
        // fixed light reflections (they do not rotate, like real vinyl)
        Canvas(Modifier.fillMaxSize(0.86f)) {
            val r = size.minDimension / 2
            drawCircle(
                brush = Brush.sweepGradient(
                    0f to Color.Transparent,
                    0.07f to Color.Transparent,
                    0.11f to Color.White.copy(alpha = 0.22f),
                    0.15f to Color.Transparent,
                    0.57f to Color.Transparent,
                    0.61f to Color.White.copy(alpha = 0.15f),
                    0.65f to Color.Transparent,
                    1f to Color.Transparent,
                    center = center
                ),
                radius = r, center = center
            )
            drawCircle(
                brush = Brush.radialGradient(listOf(Color.White.copy(alpha = 0.07f), Color.Transparent), center = Offset(r * 0.55f, r * 0.45f), radius = r * 0.9f),
                radius = r, center = center
            )
        }
        // tonearm: straight shaft that bends near the end (|  then an angled head). It stays still on the record while playing
        // and swings away when paused.
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val pivot = Offset(w * 0.90f, h * 0.09f)
            val shaftLen = w * 0.60f
            val headLen = w * 0.22f
            val deg = 14f - 14f * rest                         // 14 deg = on the record, 0 = parked straight down, outside
            val r1 = Math.toRadians(deg.toDouble())
            val r2 = Math.toRadians((deg + 28f).toDouble())    // the bend: the end turns towards the record centre
            val u1 = Offset(-sin(r1).toFloat(), cos(r1).toFloat())
            val u2 = Offset(-sin(r2).toFloat(), cos(r2).toFloat())
            val elbow = Offset(pivot.x + u1.x * shaftLen, pivot.y + u1.y * shaftLen)
            val tip = Offset(elbow.x + u2.x * headLen, elbow.y + u2.y * headLen)
            val lift = 1f + rest * 1.4f
            val sh = Offset(4.dp.toPx() * lift, 7.dp.toPx() * lift)

            // shadow on the record
            drawLine(Color.Black.copy(alpha = 0.30f), pivot + sh, elbow + sh, 6.dp.toPx(), StrokeCap.Round)
            drawLine(Color.Black.copy(alpha = 0.30f), elbow + sh, tip + sh, 6.dp.toPx(), StrokeCap.Round)
            // counterweight behind the pivot
            val back = Offset(pivot.x - u1.x * 40.dp.toPx(), pivot.y - u1.y * 40.dp.toPx())
            drawLine(Color(0xFF20232D), Offset(pivot.x - u1.x * 8.dp.toPx(), pivot.y - u1.y * 8.dp.toPx()), back, 22.dp.toPx(), StrokeCap.Round)
            drawLine(
                Color.White.copy(alpha = 0.16f),
                Offset(pivot.x - u1.x * 10.dp.toPx() - u1.y * 5.dp.toPx(), pivot.y - u1.y * 10.dp.toPx() + u1.x * 5.dp.toPx()),
                Offset(back.x - u1.y * 5.dp.toPx(), back.y + u1.x * 5.dp.toPx()), 3.dp.toPx(), StrokeCap.Round
            )
            // base
            drawCircle(Color.Black.copy(alpha = 0.40f), 28.dp.toPx(), pivot + Offset(3.dp.toPx(), 5.dp.toPx()))
            drawCircle(
                brush = Brush.radialGradient(listOf(Color(0xFFE9ECF3), Color(0xFF6F7686)), center = pivot, radius = 27.dp.toPx()),
                radius = 27.dp.toPx(), center = pivot
            )
            drawCircle(Color(0xFF14161D), 16.dp.toPx(), pivot)
            drawCircle(
                brush = Brush.radialGradient(listOf(Color(0xFFF4F6FA), Color(0xFF8A91A1)), center = pivot, radius = 11.dp.toPx()),
                radius = 11.dp.toPx(), center = pivot
            )
            drawCircle(Color(0xFF2B2E3A), 3.dp.toPx(), pivot)
            // straight shaft
            drawLine(
                brush = Brush.linearGradient(listOf(Color(0xFFF4F6FA), Color(0xFF8E95A6)), start = pivot, end = elbow),
                start = pivot, end = elbow, strokeWidth = 6.dp.toPx(), cap = StrokeCap.Round
            )
            drawLine(
                Color.White.copy(alpha = 0.45f),
                pivot + Offset(-1.2.dp.toPx(), -1.2.dp.toPx()), elbow + Offset(-1.2.dp.toPx(), -1.2.dp.toPx()),
                1.4.dp.toPx(), StrokeCap.Round
            )
            // angled head segment + joint
            drawLine(
                brush = Brush.linearGradient(listOf(Color(0xFFD9DDE7), Color(0xFF8E95A6)), start = elbow, end = tip),
                start = elbow, end = tip, strokeWidth = 5.dp.toPx(), cap = StrokeCap.Round
            )
            drawCircle(Color(0xFF9AA1B1), 5.dp.toPx(), elbow)
            drawCircle(Color(0xFFE9ECF3), 2.5.dp.toPx(), elbow)
            // headshell, cartridge and stylus follow the angled direction
            val shellStart = Offset(tip.x - u2.x * 6.dp.toPx(), tip.y - u2.y * 6.dp.toPx())
            val shellEnd = Offset(tip.x + u2.x * 8.dp.toPx(), tip.y + u2.y * 8.dp.toPx())
            drawLine(Color(0xFF2B2E3A), shellStart, shellEnd, 15.dp.toPx(), StrokeCap.Round)
            drawLine(accent, tip, Offset(tip.x + u2.x * 11.dp.toPx(), tip.y + u2.y * 11.dp.toPx()), 9.dp.toPx(), StrokeCap.Round)
            drawCircle(Color.White, 2.2.dp.toPx(), Offset(tip.x + u2.x * 15.dp.toPx(), tip.y + u2.y * 15.dp.toPx()))
        }
    }
}

@Composable
private fun CompactView(st: PlayerUiState, c: AppContainer, accent: Color, modifier: Modifier) {
    val item = st.current ?: return
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumb(item, Modifier.size(88.dp).glow(accent, 14.dp, 18.dp, 0.9f), RoundedCornerShape(18.dp))
            Spacer(Modifier.width(16.dp))
            Column {
                Text(item.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, color = Color.White)
                Text(item.artist, color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(18.dp))
        Text("Berikutnya", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.7f))
        val offset = st.currentIndex + 1
        val upcoming = st.queue.drop(offset)
        LazyColumn(Modifier.weight(1f)) {
            itemsIndexed(upcoming) { i, m ->
                Row(Modifier.fillMaxWidth().clickable { c.player.jumpTo(offset + i) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Thumb(m, Modifier.size(42.dp), RoundedCornerShape(10.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(m.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White)
                        Text(m.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.6f))
                    }
                }
            }
        }
    }
}

private data class LyricsUi(val loading: Boolean, val lines: List<LyricLine>, val estimated: Boolean = false, val diffSec: Double? = null)

/** Falling snow tinted with the song's accent colour (lyrics background). */
private class Flake(val x: Float, val speed: Float, val size: Float, val phase: Float, val sway: Float, val alpha: Float, val y0: Float)

@Composable
private fun SnowFall(accent: Color, modifier: Modifier = Modifier) {
    val flakes = remember {
        val r = java.util.Random(7)
        List(70) {
            Flake(
                x = r.nextFloat(), speed = 0.04f + r.nextFloat() * 0.09f, size = 1.2f + r.nextFloat() * 3.8f,
                phase = r.nextFloat() * 6.28f, sway = 0.01f + r.nextFloat() * 0.03f,
                alpha = 0.25f + r.nextFloat() * 0.6f, y0 = r.nextFloat()
            )
        }
    }
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            t += (now - last) / 1_000_000_000f
            last = now
        }
    }
    val tint = remember(accent) { lerp(accent, Color.White, 0.55f) }
    Canvas(modifier) {
        for (f in flakes) {
            val y = (f.y0 + t * f.speed) % 1f
            val x = f.x + sin(t * 0.8f + f.phase) * f.sway
            val c = Offset(x * size.width, y * size.height)
            val r = f.size.dp.toPx()
            drawCircle(tint.copy(alpha = f.alpha * 0.18f), r * 2.6f, c)   // soft halo
            drawCircle(tint.copy(alpha = f.alpha), r, c)
        }
    }
}

@Composable
private fun LyricsView(item: MediaEntity, posMs: Long, c: AppContainer, accent: Color, modifier: Modifier, onSync: (Long) -> Unit = {}) {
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
                    spring(dampingRatio = 0.55f, stiffness = 260f), label = "lineScale"
                )
                val alpha by animateFloatAsState(
                    when {
                        !synced -> 0.92f
                        active -> 1f
                        dist < 0 -> 0.30f
                        else -> 0.50f
                    },
                    tween(450), label = "lineAlpha"
                )
                val glow by animateFloatAsState(if (active) 1f else 0f, tween(700), label = "lineGlow")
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
                            fontWeight = if (k == 0) FontWeight.ExtraBold else FontWeight.Medium,
                            textAlign = TextAlign.Start,
                            style = TextStyle(shadow = if (k == 0) Shadow(accent.copy(alpha = 0.95f * glow), Offset.Zero, 30f * glow) else null)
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
                    if (!ui.estimated) {
                        val d = ui.diffSec
                        Text(
                            if (d != null && kotlin.math.abs(d) > 2) "Lirik dari versi lagu yang durasinya beda ${"%.0f".format(kotlin.math.abs(d))} dtk, jadi waktunya bisa meleset." else "",
                            style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.5f),
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        Text(
                            "Belum pas? Ketuk baris yang SEDANG dinyanyikan untuk menyinkronkan.",
                            style = MaterialTheme.typography.bodySmall, color = accent.copy(alpha = 0.9f),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    TextButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Ganti file lirik", color = accent) }
                }
            }
        }
    }
}


@Composable
private fun VisualizerView(c: AppContainer, accent: Color, modifier: Modifier) {
    // spectrum comes from the in-line DSP tap: no RECORD_AUDIO permission, also works in bit-perfect mode
    DisposableEffect(Unit) {
        c.player.dsp.spectrumOn = true
        onDispose { c.player.dsp.spectrumOn = false; c.visualizer.feed(FloatArray(com.nexus.media.player.audio.VisualizerManager.BARS)) }
    }
    val n = com.nexus.media.player.audio.VisualizerManager.BARS
    val sm = remember { FloatArray(n) }
    var frame by remember { mutableIntStateOf(0) }
    var style by remember { mutableIntStateOf(0) }   // 0 bars, 1 mirrored, 2 circular
    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { it }
            val raw = c.visualizer.bars.value
            for (i in 0 until n) sm[i] = maxOf(raw.getOrElse(i) { 0f }, sm[i] * 0.90f)
            frame++
        }
    }
    val top = remember(accent) { lerp(accent, Color.White, 0.6f) }
    Canvas(modifier.clickable { style = (style + 1) % 3 }) {
        val f = frame
        when (style) {
            0 -> {
                val gap = 4.dp.toPx()
                val bw = (size.width - gap * (n - 1)) / n
                for (i in 0 until n) {
                    val h = (sm[i].coerceIn(0f, 1f) * size.height * 0.9f).coerceAtLeast(4.dp.toPx())
                    val x = i * (bw + gap)
                    drawRoundRect(
                        brush = Brush.verticalGradient(listOf(top, accent), startY = size.height - h, endY = size.height),
                        topLeft = Offset(x, size.height - h), size = androidx.compose.ui.geometry.Size(bw, h),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(bw / 2)
                    )
                }
            }
            1 -> {
                val gap = 4.dp.toPx()
                val bw = (size.width - gap * (n - 1)) / n
                for (i in 0 until n) {
                    val h = (sm[i].coerceIn(0f, 1f) * size.height * 0.8f).coerceAtLeast(4.dp.toPx())
                    drawRoundRect(
                        color = if (i % 2 == 0) top else accent,
                        topLeft = Offset(i * (bw + gap), (size.height - h) / 2), size = androidx.compose.ui.geometry.Size(bw, h),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(bw / 2)
                    )
                }
            }
            else -> {
                val cx = size.width / 2; val cy = size.height / 2
                val r0 = minOf(cx, cy) * 0.45f
                val maxLen = minOf(cx, cy) * 0.5f
                for (i in 0 until n * 2) {
                    val v = sm[if (i < n) i else 2 * n - 1 - i].coerceIn(0f, 1f)
                    val ang = (i.toDouble() / (n * 2)) * 2 * Math.PI - Math.PI / 2
                    val len = 4.dp.toPx() + v * maxLen
                    val dx = Math.cos(ang).toFloat(); val dy = Math.sin(ang).toFloat()
                    drawLine(
                        color = if (i % 2 == 0) top else accent, strokeWidth = 4.dp.toPx(),
                        start = Offset(cx + dx * r0, cy + dy * r0), end = Offset(cx + dx * (r0 + len), cy + dy * (r0 + len)),
                        cap = androidx.compose.ui.graphics.StrokeCap.Round
                    )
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
private fun TranslateControl(c: AppContainer, accent: Color) {
    val set by c.prefs.translate.collectAsState()
    var open by remember { mutableStateOf(false) }
    FilledTonalButton(
        onClick = { open = true },
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = accent.copy(alpha = if (set.on) 0.55f else 0.25f), contentColor = Color.White),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Icon(Icons.Rounded.Translate, null, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(if (set.on) langName(set.target) else "Terjemahkan", maxLines = 1, fontSize = 12.sp)
    }
    if (open) {
        GlassAlertDialog(
            onDismissRequest = { open = false },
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
            confirmButton = { TextButton(onClick = { open = false }) { Text("Selesai") } }
        )
    }
}
