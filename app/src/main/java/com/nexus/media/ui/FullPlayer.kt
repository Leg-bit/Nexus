package com.nexus.media.ui

import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.Image
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.WindowInsets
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
import com.nexus.media.core.theme.Accent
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
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val trSet by c.prefs.translate.collectAsState()
    var lyricsOn by remember { mutableStateOf(c.prefs.playerMode == "lyrics") }
    val mode = if (lyricsOn) "lyrics" else "artwork"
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
    val fallback = MaterialTheme.colorScheme.primary
    val accent by animateColorAsState(
        bmp?.let { androidx.compose.ui.graphics.lerp(dominantColor(it), Color.White, 0.25f) } ?: fallback, tween(600), label = "accent"
    )
    // tiny copy of the cover scaled up = soft colour wash without a GPU blur (cheap on low-end phones)
    val ambient = remember(bmp) { bmp?.let { Bitmap.createScaledBitmap(it, 24, 24, true).asImageBitmap() } }
    DisposableEffect(Unit) {
        c.player.dsp.spectrumOn = true
        onDispose {
            c.player.dsp.spectrumOn = false
            c.visualizer.feed(FloatArray(com.nexus.media.player.audio.DspProcessor.BARS))
        }
    }
    val drift by rememberInfiniteTransition(label = "drift").animateFloat(
        1.25f, 1.4f, infiniteRepeatable(tween(26000, easing = LinearEasing), RepeatMode.Reverse), label = "driftScale"
    )

    LaunchedEffect(mode) {
        while (true) {
            if (!seeking) pos = c.player.player.currentPosition
            dur = c.player.player.duration.coerceAtLeast(0L)
            delay(if (mode == "lyrics") 80L else 300L)   // fine-grained clock only where lyrics need it
        }
    }

    val header: @Composable () -> Unit = {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "Tutup", tint = Color.White, modifier = Modifier.size(32.dp)) }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Sedang diputar", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.6f))
                        val albumName = item?.album?.takeIf { it.isNotBlank() && !it.startsWith("<") }
                        if (albumName != null) Text(albumName, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White.copy(alpha = 0.85f))
                    }
                    Spacer(Modifier.width(48.dp))
                }
    }
    val emptyState: @Composable (Modifier) -> Unit = { mod ->
        Box(mod, contentAlignment = Alignment.Center) { Text("Belum ada lagu diputar", color = Color.White) }
    }
    val contentArea: @Composable (MediaEntity, Modifier) -> Unit = { cur, mod ->
                    AnimatedContent(
                        targetState = cur,
                        modifier = mod,
                        transitionSpec = {
                            (fadeIn(tween(320)) + slideInHorizontally(tween(380)) { dir * it / 3 }) togetherWith
                                (fadeOut(tween(220)) + slideOutHorizontally(tween(380)) { -dir * it / 3 })
                        },
                        label = "track"
                    ) { track ->
                        BoxWithConstraints(
                            Modifier.fillMaxSize().padding(vertical = 14.dp)
                                // cover view: swipe left/right = next/previous, swipe down = close (lyrics keep their own scrolling)
                                .pointerInput(lyricsOn) {
                                    if (lyricsOn) return@pointerInput
                                    var dx = 0f
                                    var dy = 0f
                                    detectDragGestures(
                                        onDragStart = { dx = 0f; dy = 0f },
                                        onDragEnd = {
                                            if (kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                                                if (dx < -120f) c.player.next() else if (dx > 120f) c.player.previous()
                                            } else if (dy > 160f) onClose()
                                        },
                                        onDrag = { change, amount -> change.consume(); dx += amount.x; dy += amount.y }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            val s = minOf(maxWidth, maxHeight)
                            // read the constraints here: they are not reachable from inside Row's lambda
                            val coverW = maxWidth * 0.42f
                            when (mode) {
                                "lyrics" -> Column(Modifier.fillMaxSize()) {
                                    // Spotify-style: a compact now-playing strip on top, lyrics get the full width below
                                    val isFav = track.id in c.favoriteIds.collectAsState().value
                                    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Thumb(track, Modifier.size(56.dp), RoundedCornerShape(8.dp))
                                        Spacer(Modifier.width(12.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(track.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White)
                                            Text(track.artist, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color(0xFFA1A1A6))
                                        }
                                        BounceIconButton(onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); c.toggleFavorite(track.id) }) {
                                            Icon(if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favorit", tint = if (isFav) accent else Color.White.copy(alpha = 0.85f))
                                        }
                                    }
                                    LyricsView(
                                        track, pos, c, accent, Modifier.weight(1f).fillMaxWidth(),
                                        onSync = { t -> c.player.seekTo(t); pos = t }   // tap a line to jump there
                                    )
                                }
                                else -> CoverArt(track, st.isPlaying, accent, s)
                            }
                        }
                    }
    }
    val controlsPanel: @Composable (MediaEntity, Modifier) -> Unit = { cur, mod ->
        Column(mod, horizontalAlignment = Alignment.CenterHorizontally) {
                    if (!lyricsOn) {
                        AnimatedContent(
                            targetState = cur,
                            modifier = Modifier.fillMaxWidth(),
                            transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) },
                            label = "title"
                        ) { t ->
                            val favIds by c.favoriteIds.collectAsState()
                            val isFav = t.id in favIds
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(t.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White)
                                    Text(t.artist, color = Color(0xFFA1A1A6), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                BounceIconButton(onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); c.toggleFavorite(t.id) }) {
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
                            containerColor = Color(0xFFEDEDED),
                            modifier = Modifier.size(72.dp)
                        ) {
                            AnimatedContent(
                                targetState = st.isPlaying,
                                transitionSpec = { (scaleIn(tween(200)) + fadeIn(tween(200))) togetherWith (scaleOut(tween(150)) + fadeOut(tween(150))) },
                                label = "playPause"
                            ) { playing ->
                                Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Putar/Jeda", tint = Color(0xFF141415), modifier = Modifier.size(40.dp))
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
                        BounceIconButton(onClick = { lyricsOn = !lyricsOn; c.prefs.playerMode = if (lyricsOn) "lyrics" else "artwork" }) {
                            Icon(Icons.Rounded.Lyrics, "Lirik", tint = if (lyricsOn) accent else Color.White)
                        }
                        if (lyricsOn) BounceIconButton(onClick = { sheet = "translate" }) {
                            Icon(Icons.Rounded.Translate, "Terjemahan", tint = if (trSet.on) accent else Color.White)
                        }
                        BounceIconButton(onClick = { sheet = "queue" }) { Icon(Icons.Rounded.QueueMusic, "Antrian", tint = Color.White) }
                        BounceIconButton(onClick = { sheet = "sleep" }) {
                            Icon(Icons.Rounded.Bedtime, "Sleep timer", tint = if (sleepEnds != null || sleepEot) accent else Color.White)
                        }
                        BounceIconButton(onClick = { sheet = "info" }) { Icon(Icons.Rounded.Info, "Info audio", tint = Color.White) }
                        BounceIconButton(onClick = { sheet = "eq" }) { Icon(Icons.Rounded.Equalizer, "Equalizer", tint = Color.White) }
                    }
                    }
    }

    // Outside Scaffold/Surface the default content colour is black -> force white so every icon is visible.
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Box(
            Modifier.fillMaxSize().background(Color(0xFF0F0F10))
                .pointerInput(Unit) {}
        ) {
            Crossfade(ambient, animationSpec = tween(700), label = "ambient") { img ->
                if (img != null) Image(
                    img, null, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = drift; scaleY = drift; alpha = 0.5f }
                )
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Black.copy(alpha = 0.80f)))))
            AmbientGlow(c, accent, st.isPlaying)
            // tablets, foldables and landscape phones: cover or lyrics on the left, controls on the right
            val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
            val page = Modifier.fillMaxSize().notchSafe().padding(horizontal = 24.dp, vertical = 12.dp)
            if (!wide) {
                Column(page, horizontalAlignment = Alignment.CenterHorizontally) {
                    header()
                    if (item == null) emptyState(Modifier.weight(1f).fillMaxWidth())
                    else {
                        contentArea(item, Modifier.weight(1f).fillMaxWidth())
                        controlsPanel(item, Modifier.fillMaxWidth().padding(vertical = 8.dp))
                    }
                }
            } else {
                Row(page) {
                    Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                        header()
                        if (item == null) emptyState(Modifier.weight(1f).fillMaxWidth())
                        else contentArea(item, Modifier.weight(1f).fillMaxWidth())
                    }
                    Spacer(Modifier.width(32.dp))
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                        if (item != null) controlsPanel(item, Modifier.fillMaxWidth())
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
        "eq" -> AudioSheet(c) { sheet = null }
        "translate" -> TranslateDialog(c) { sheet = null }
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
