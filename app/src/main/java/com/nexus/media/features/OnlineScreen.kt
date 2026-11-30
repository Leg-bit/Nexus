package com.nexus.media.features

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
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
import kotlinx.coroutines.delay

/** Online catalogue (Supabase): search songs that are not on the device and stream them. */
@Composable
fun OnlineScreen(nav: NavHostController) {
    val c = LocalContainer.current
    val st by c.player.state.collectAsState()
    var q by remember { mutableStateOf("") }
    var items by remember { mutableStateOf<List<MediaEntity>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }

    LaunchedEffect(q, retry) {
        if (!c.online.configured) return@LaunchedEffect
        delay(400)   // debounce typing
        loading = true
        c.online.search(q).onSuccess { items = it; error = null }.onFailure { error = it.message }
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("Online")
        GlassSearchField(q, { q = it }, "Cari lagu online")
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp))
        when {
            !c.online.configured -> EmptyState("Supabase belum diatur.\nIsi SUPABASE_URL dan SUPABASE_ANON_KEY di local.properties, lalu build ulang.")
            error != null -> EmptyState("Gagal memuat: $error") { Button(onClick = { retry++ }) { Text("Coba lagi") } }
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                if (!loading && items.isEmpty()) item { EmptyState(if (q.isBlank()) "Belum ada lagu online." else "Tidak ada hasil.") }
                itemsIndexed(items, key = { _, m -> m.id }) { i, m ->
                    OnlineRow(m, playing = st.current?.id == m.id) { c.player.play(items, i) }
                }
            }
        }
    }
}

@Composable
private fun OnlineRow(item: MediaEntity, playing: Boolean, onClick: () -> Unit) {
    val c = LocalContainer.current
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp)
            .glass(RoundedCornerShape(18.dp), 0.6f).clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            Thumb(item, Modifier.size(52.dp))
            if (playing) Box(
                Modifier.size(52.dp).background(Color(0x99000000), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) { PlayingBars(MaterialTheme.colorScheme.primary) }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium,
                color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
            Text(
                item.artist + if (item.duration > 0) " • ${fmtTime(item.duration)}" else "",
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Menu") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Putar berikutnya") }, onClick = { c.player.playNext(item); menu = false })
                DropdownMenuItem(text = { Text("Tambah ke antrian") }, onClick = { c.player.addToQueue(item); menu = false })
            }
        }
    }
}
