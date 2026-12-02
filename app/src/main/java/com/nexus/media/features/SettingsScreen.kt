package com.nexus.media.features

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.nexus.media.player.audio.LyricsRepository
import com.nexus.media.ui.*

@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
        Box(Modifier.glass(RoundedCornerShape(24.dp))) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
        }
    }
}

@Composable
private fun SwitchRow(label: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label)
            Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun SettingsScreen(vm: LibraryViewModel) {
    val ctx = LocalContext.current
    val c = LocalContainer.current
    val scanning by c.repository.isScanning.collectAsState()
    val music by vm.music.collectAsState()
    val hidden by c.prefs.hiddenFolders.collectAsState()
    val hiddenIds by c.prefs.hiddenIds.collectAsState()
    val custom by c.prefs.customFolders.collectAsState()
    val filter by c.prefs.filter.collectAsState()
    var minSec by remember(filter.minDurationSec) { mutableFloatStateOf(filter.minDurationSec.toFloat()) }
    var kw by remember(filter.excludeKeywords) { mutableStateOf(filter.excludeKeywords) }
    var online by remember { mutableStateOf(c.prefs.onlineLyrics) }
    var replayGain by remember { mutableStateOf(c.prefs.replayGain) }
    var bitPerfect by remember { mutableStateOf(c.prefs.bitPerfect) }
    val dac by c.dac.status.collectAsState()
    var mode by remember { mutableStateOf(c.prefs.playerMode) }
    var vol by remember { mutableFloatStateOf(c.prefs.playerVolume) }
    var showEq by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var advanced by remember { mutableStateOf(false) }
    var cf by remember { mutableFloatStateOf(c.prefs.crossfadeSec.toFloat()) }
    var lbToken by remember { mutableStateOf(c.prefs.lbToken) }
    var lfmKey by remember { mutableStateOf(c.prefs.lfmKey) }
    var lfmSecret by remember { mutableStateOf(c.prefs.lfmSecret) }
    var lfmUser by remember { mutableStateOf("") }
    var lfmPass by remember { mutableStateOf("") }
    val backupOut = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { u: Uri? ->
        if (u != null) c.launchIO {
            msg = runCatching {
                val t = com.nexus.media.data.repository.Backup.export(c.db)
                ctx.contentResolver.openOutputStream(u)!!.use { it.write(t.toByteArray()) }
                "Backup disimpan"
            }.getOrElse { "Gagal: ${it.message}" }
        }
    }
    val backupIn = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u: Uri? ->
        if (u != null) c.launchIO {
            msg = runCatching {
                val t = ctx.contentResolver.openInputStream(u)!!.use { String(it.readBytes()) }
                com.nexus.media.data.repository.Backup.restore(c.db, t)
            }.getOrElse { "Gagal memulihkan: ${it.message}" }
        }
    }
    val m3uIn = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u: Uri? ->
        if (u != null) c.launchIO {
            msg = runCatching {
                val t = ctx.contentResolver.openInputStream(u)!!.use { String(it.readBytes()) }
                val n = DocumentFile.fromSingleUri(ctx, u)?.name?.substringBeforeLast('.') ?: "Playlist M3U"
                com.nexus.media.data.repository.Backup.importM3u(c.db, n, t)
            }.getOrElse { "Gagal impor: ${it.message}" }
        }
    }
    val addFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u: Uri? ->
        if (u != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            c.prefs.setCustom(u.toString(), true)
            c.repository.rescan()
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { TopBar("Pengaturan") }

        item {
            Group("Pustaka") {
                Text("${music.size} lagu terindeks")
                Button(onClick = { c.repository.rescan() }, enabled = !scanning) { Text(if (scanning) "Memindai…" else "Scan ulang media") }
                OutlinedButton(onClick = { addFolder.launch(null) }) { Text("Tambah folder (SAF)") }
            }
        }

        item {
            Group("Filter musik") {
                Text("Durasi minimum lagu: ${minSec.toInt()} detik")
                Slider(
                    value = minSec, onValueChange = { minSec = it },
                    onValueChangeFinished = { c.prefs.setFilter(filter.copy(minDurationSec = minSec.toInt())) },
                    valueRange = 0f..180f, steps = 35
                )
                SwitchRow("Hanya musik", "Abaikan rekaman, nada dering, dan audio yang bukan musik", filter.onlyMusic) {
                    c.prefs.setFilter(filter.copy(onlyMusic = it))
                }
                OutlinedTextField(
                    kw, { kw = it }, label = { Text("Sembunyikan jika lokasi/judul mengandung") },
                    supportingText = { Text("Pisahkan dengan koma, mis. elevenlabs,dubbing,/android/") },
                    modifier = Modifier.fillMaxWidth()
                )
                Button(onClick = { c.prefs.setFilter(filter.copy(excludeKeywords = kw)) }) { Text("Terapkan kata kunci") }
                Text("${hiddenIds.size} item disembunyikan manual", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (hiddenIds.isNotEmpty()) TextButton(onClick = { c.prefs.clearHiddenIds() }) { Text("Tampilkan semua item tersembunyi") }
            }
        }

        item {
            Group("Pemutar") {
                Text("Batas volume pemutar: ${(vol * 100).toInt()}%")
                Slider(
                    value = vol, onValueChange = { vol = it; c.player.setVolume(it) },
                    valueRange = 0.05f..1f
                )
                Text("Mode pemutar default")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("artwork" to "Cover", "vinyl" to "Vinyl", "lyrics" to "Lirik", "compact" to "Compact", "visual" to "Visual").forEach { (k, label) ->
                        FilterChip(selected = mode == k, onClick = { mode = k; c.prefs.playerMode = k }, label = { Text(label) })
                    }
                }
                Text(if (cf < 1f) "Crossfade: mati" else "Crossfade: ${cf.toInt()} detik (fade out lalu fade in)")
                Slider(
                    value = cf, onValueChange = { cf = it }, valueRange = 0f..12f, steps = 11,
                    onValueChangeFinished = { c.prefs.crossfadeSec = cf.toInt() }
                )
                Text("Gapless sudah otomatis untuk MP3 (LAME/Xing), AAC, FLAC dan OGG yang punya info gapless.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SwitchRow("ReplayGain", "Samakan kerasnya antar lagu memakai tag ReplayGain di file (hanya menurunkan, tidak menaikkan)", replayGain) {
                    replayGain = it; c.prefs.replayGain = it
                }
                SwitchRow("Cari lirik online", "Memakai LRCLIB saat lagu tidak punya file lirik", online) {
                    online = it; c.prefs.onlineLyrics = it
                }
                OutlinedButton(onClick = { showEq = true }) { Text("Buka equalizer") }
            }
        }

        item {
            Group("Lanjutan") {
                SwitchRow("Tampilkan pengaturan lanjutan", "Bit-perfect / USB DAC, folder kustom, dan folder tersembunyi", advanced) { advanced = it }
            }
        }

        if (advanced) item {
            Group("Audio USB DAC") {
                SwitchRow("Mode bit-perfect", "Tanpa equalizer, bass, ReplayGain, dan volume digital (atur volume di DAC/sistem)", bitPerfect) {
                    bitPerfect = it
                    c.prefs.bitPerfect = it
                    c.player.onBitPerfectChanged()
                }
                Text(
                    dac.message, style = MaterialTheme.typography.bodySmall,
                    color = if (dac.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Bit-perfect lewat sistem hanya didukung Android 14 ke atas dan DAC yang mengiklankannya. Output 24-bit (float) aktif setelah app dibuka ulang.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (advanced) item {
            Group("Folder kustom") {
                if (custom.isEmpty()) Text("Belum ada.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                custom.toList().forEach { s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(DocumentFile.fromTreeUri(ctx, Uri.parse(s))?.name ?: s, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { c.prefs.setCustom(s, false); c.repository.rescan() }) { Icon(Icons.Rounded.Delete, "Hapus") }
                    }
                }
            }
        }

        if (advanced) item {
            Group("Folder tersembunyi") {
                if (hidden.isEmpty()) Text("Tidak ada.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                hidden.toList().forEach { p ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { c.prefs.setHidden(p, false) }) { Icon(Icons.Rounded.Visibility, "Tampilkan") }
                    }
                }
            }
        }

        item {
            Group("Scrobbling") {
                Text("ListenBrainz", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(lbToken, { lbToken = it; c.prefs.lbToken = it }, label = { Text("User token") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Last.fm (butuh API key dari last.fm/api/account/create)", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(lfmKey, { lfmKey = it; c.prefs.lfmKey = it }, label = { Text("API key") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(lfmSecret, { lfmSecret = it; c.prefs.lfmSecret = it }, label = { Text("Shared secret") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(lfmUser, { lfmUser = it }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(lfmPass, { lfmPass = it }, label = { Text("Password (tidak disimpan)") }, singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        val u = lfmUser; val p = lfmPass; lfmPass = ""
                        c.launchIO { msg = com.nexus.media.player.audio.Scrobbler.lastfmLogin(c.prefs, u, p) }
                    }) { Text("Masuk Last.fm") }
                    if (c.prefs.lfmSession.isNotBlank()) OutlinedButton(onClick = { c.prefs.lfmSession = ""; msg = "Last.fm: keluar" }) { Text("Keluar") }
                }
                Text("Scrobble dikirim setelah lagu diputar 50% (atau 4 menit). Lagu dengan artis kosong/unknown dilewati.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        item {
            Group("Data") {
                OutlinedButton(onClick = { backupOut.launch("nexus-backup.json") }) { Text("Backup playlist, favorit & riwayat") }
                OutlinedButton(onClick = { backupIn.launch(arrayOf("application/json", "*/*")) }) { Text("Pulihkan dari backup") }
                OutlinedButton(onClick = { m3uIn.launch(arrayOf("*/*")) }) { Text("Impor playlist M3U/M3U8") }
                OutlinedButton(onClick = { vm.clearHistory(); msg = "Riwayat dihapus" }) { Text("Hapus riwayat") }
                OutlinedButton(onClick = { LyricsRepository.clearCache(ctx); com.nexus.media.player.audio.LyricsTranslator.clearCache(ctx); msg = "Cache lirik dihapus" }) { Text("Hapus cache lirik") }
                msg?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                val ver = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "" }
                Text("Nexus v$ver", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (showEq) EqualizerSheet(c) { showEq = false }
}
