package com.nexus.media.features

import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clip
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.nexus.media.data.local.entities.MediaEntity
import com.nexus.media.ui.*
import com.nexus.media.core.theme.Accent
import com.nexus.media.data.remote.OnlineSong
import com.nexus.media.data.remote.SupabaseSongs
import kotlinx.coroutines.launch
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.platform.LocalContext
import java.net.URLEncoder
import kotlinx.coroutines.delay

/** Online catalogue (Supabase): search songs that are not on the device and stream them. */
/** Streaming services we link out to (their audio is DRM protected, so it plays in their own apps). */
private class Service(val name: String, val color: Color, val search: String, val home: String)

private val services = listOf(
    Service("Spotify", Color(0xFF1DB954), "https://open.spotify.com/search/%s", "https://open.spotify.com"),
    Service("YouTube Music", Color(0xFFFF2D2D), "https://music.youtube.com/search?q=%s", "https://music.youtube.com"),
    Service("SoundCloud", Color(0xFFFF6A00), "https://soundcloud.com/search?q=%s", "https://soundcloud.com"),
    Service("Apple Music", Color(0xFFFA3C5A), "https://music.apple.com/search?term=%s", "https://music.apple.com"),
    Service("Deezer", Color(0xFFA238FF), "https://www.deezer.com/search/%s", "https://www.deezer.com"),
    Service("Tidal", Color(0xFF00C2D1), "https://listen.tidal.com/search?q=%s", "https://listen.tidal.com"),
    Service("YouTube", Color(0xFFFF0000), "https://www.youtube.com/results?search_query=%s", "https://www.youtube.com")
)

private fun openService(ctx: Context, s: Service, query: String) {
    val q = query.trim()
    val url = if (q.isEmpty()) s.home else s.search.format(URLEncoder.encode(q, "UTF-8").replace("+", "%20"))
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        Toast.makeText(ctx, "Tidak bisa membuka ${s.name}", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun ServiceChips(query: String) {
    val ctx = LocalContext.current
    Text(
        if (query.isBlank()) "Buka layanan musik" else "Cari \"${query.trim()}\" di:",
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
    )
    LazyRow(Modifier.nestedScroll(NoPagerChain), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(services) { s ->
            Row(
                Modifier.glass(RoundedCornerShape(50)).clickable { openService(ctx, s, query) }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(8.dp).background(s.color, CircleShape))
                Spacer(Modifier.width(8.dp))
                Text(s.name, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground)
            }
        }
    }
    Spacer(Modifier.height(8.dp))
}

private val formats = listOf<Pair<String?, String>>(null to "Semua", "flac" to "FLAC", "mp3" to "MP3", "m4a" to "M4A")

@Composable
private fun FormatChips(selected: String?, onSelect: (String?) -> Unit) {
    LazyRow(
        Modifier.nestedScroll(NoPagerChain),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(formats) { (key, label) ->
            val on = key == selected
            Text(
                label, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                color = if (on) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clip(RoundedCornerShape(50))
                    .background(if (on) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { onSelect(key) }.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun SkeletonRow() {
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "sk")
    val a by t.animateFloat(
        0.25f, 0.6f,
        androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(800), androidx.compose.animation.core.RepeatMode.Reverse
        ), label = "a"
    )
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(48.dp).background(MaterialTheme.colorScheme.onBackground.copy(alpha = a * 0.4f), RoundedCornerShape(8.dp)))
        Spacer(Modifier.width(12.dp))
        Column {
            Box(Modifier.width(160.dp).height(14.dp).background(MaterialTheme.colorScheme.onBackground.copy(alpha = a * 0.4f), RoundedCornerShape(7.dp)))
            Spacer(Modifier.height(8.dp))
            Box(Modifier.width(100.dp).height(10.dp).background(MaterialTheme.colorScheme.onBackground.copy(alpha = a * 0.3f), RoundedCornerShape(5.dp)))
        }
    }
}

/** Online catalogue (Supabase): search songs that are not on the device and stream them. */
@Composable
fun OnlineScreen(nav: NavHostController) {
    val c = LocalContainer.current
    val st by c.player.state.collectAsState()
    val scope = rememberCoroutineScope()
    var q by remember { mutableStateOf("") }
    var fmt by remember { mutableStateOf<String?>(null) }
    var items by remember { mutableStateOf<List<OnlineSong>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var endReached by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }

    LaunchedEffect(q, fmt, retry) {
        if (!c.online.configured) return@LaunchedEffect
        delay(400)   // debounce typing
        loading = true
        c.online.search(q, fmt).onSuccess {
            items = it; error = null; endReached = it.size < SupabaseSongs.PAGE
        }.onFailure { error = it.message }
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("Online")
        GlassSearchField(q, { q = it }, "Cari lagu, artis, album")
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 112.dp)) {
            item { FormatChips(fmt) { fmt = it } }
            item { ServiceChips(q) }
            when {
                !c.online.configured -> item { EmptyState("Katalog online (Supabase) belum diatur.\nLayanan di atas tetap bisa dibuka.") }
                error != null -> item { EmptyState("Gagal memuat: $error") { Button(onClick = { retry++ }) { Text("Coba lagi") } } }
                loading && items.isEmpty() -> items(6) { SkeletonRow() }
                items.isEmpty() -> item { EmptyState(if (q.isBlank()) "Belum ada lagu online." else "Tidak ada hasil untuk \"${q.trim()}\".") }
                else -> {
                    itemsIndexed(items, key = { _, m -> m.media.id }) { i, m ->
                        OnlineRow(m, playing = st.current?.id == m.media.id) { c.player.play(items.map { it.media }, i, expand = false) }
                    }
                    if (!endReached) item {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            if (loadingMore) CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                            else OutlinedButton(onClick = {
                                scope.launch {
                                    loadingMore = true
                                    c.online.search(q, fmt, items.size).onSuccess {
                                        items = items + it; endReached = it.size < SupabaseSongs.PAGE
                                    }.onFailure { error = it.message }
                                    loadingMore = false
                                }
                            }) { Text("Muat lebih banyak") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnlineRow(song: OnlineSong, playing: Boolean, onClick: () -> Unit) {
    val c = LocalContainer.current
    val ctx = LocalContext.current
    val item = song.media
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            Thumb(item, Modifier.size(48.dp), RoundedCornerShape(8.dp))
            if (playing) Box(
                Modifier.size(48.dp).background(Color(0x99000000), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) { PlayingBars(MaterialTheme.colorScheme.primary) }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium,
                color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.artist + if (item.duration > 0) " • ${fmtTime(item.duration)}" else "",
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (song.badge.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        song.badge, fontSize = 11.sp, maxLines = 1,
                        color = if (song.lossless) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.glass(RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Menu") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Putar berikutnya") }, onClick = { c.player.playNext(item); menu = false })
                DropdownMenuItem(text = { Text("Tambah ke antrian") }, onClick = { c.player.addToQueue(item); menu = false })
                DropdownMenuItem(text = { Text("Cari di Spotify") }, onClick = { openService(ctx, services[0], "${item.title} ${item.artist}"); menu = false })
                DropdownMenuItem(text = { Text("Cari di YouTube Music") }, onClick = { openService(ctx, services[1], "${item.title} ${item.artist}"); menu = false })
            }
        }
    }
}
