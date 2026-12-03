package com.nexus.media.features

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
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
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp)) {
        Text(
            title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
        )
        Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp)), content = content)
    }
}

@Composable
private fun Hairline() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f)))
}

/** One settings row: title, optional summary, optional trailing control, optional content underneath. */
@Composable
private fun Pref(
    title: String,
    summary: String? = null,
    onClick: (() -> Unit)? = null,
    danger: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
    below: @Composable (() -> Unit)? = null
) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                if (summary != null) Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (trailing != null) { Spacer(Modifier.width(12.dp)); trailing() }
        }
        below?.invoke()
    }
}

@Composable
private fun SwitchPref(title: String, summary: String, checked: Boolean, onChange: (Boolean) -> Unit) =
    Pref(title, summary, onClick = { onChange(!checked) }, trailing = { Switch(checked = checked, onCheckedChange = null) })

@Composable
private fun LinkPref(title: String, summary: String? = null, onClick: () -> Unit) =
    Pref(title, summary, onClick = onClick, trailing = {
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    })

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
    var vol by remember { mutableFloatStateOf(c.prefs.playerVolume) }
    var showEq by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var advanced by remember { mutableStateOf(false) }
    var scrobbleOpen by remember { mutableStateOf(false) }
    var keywordsOpen by remember { mutableStateOf(false) }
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

    val scrobbleOn = listOfNotNull(
        "ListenBrainz".takeIf { lbToken.isNotBlank() },
        "Last.fm".takeIf { c.prefs.lfmSession.isNotBlank() }
    )
    val ver = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "" }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        item { TopBar("Pengaturan") }

        msg?.let { m ->
            item {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().glass(RoundedCornerShape(12.dp)).clickable { msg = null }.padding(16.dp)) {
                    Text(m, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        item {
            SettingsGroup("Pustaka") {
                Pref(
                    "Pindai ulang media", if (scanning) "Memindai…" else "${music.size} lagu terindeks",
                    onClick = if (scanning) null else ({ c.repository.rescan() }),
                    trailing = { if (scanning) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }
                )
                Hairline()
                LinkPref("Tambah folder", "Pilih folder lewat SAF") { addFolder.launch(null) }
            }
        }

        item {
            SettingsGroup("Pemutaran") {
                Pref("Batas volume", "${(vol * 100).toInt()}%", below = {
                    Slider(value = vol, onValueChange = { vol = it; c.player.setVolume(it) }, valueRange = 0.05f..1f)
                })
                Hairline()
                Pref(
                    "Crossfade", if (cf < 1f) "Mati" else "${cf.toInt()} detik, fade out lalu fade in",
                    below = {
                        Slider(
                            value = cf, onValueChange = { cf = it }, valueRange = 0f..12f, steps = 11,
                            onValueChangeFinished = { c.prefs.crossfadeSec = cf.toInt() }
                        )
                    }
                )
                Hairline()
                SwitchPref("ReplayGain", "Samakan kerasnya antar lagu dari tag file, hanya menurunkan", replayGain) {
                    replayGain = it; c.prefs.replayGain = it
                }
                Hairline()
                LinkPref("Equalizer", "Preset sistem dan EQ 10 band") { showEq = true }
            }
        }

        item {
            SettingsGroup("Lirik") {
                SwitchPref("Cari lirik online", "Memakai LRCLIB saat lagu tidak punya file lirik", online) {
                    online = it; c.prefs.onlineLyrics = it
                }
                Hairline()
                Pref("Hapus cache lirik", "Lirik online diunduh ulang saat dibutuhkan", onClick = {
                    LyricsRepository.clearCache(ctx); com.nexus.media.player.audio.LyricsTranslator.clearCache(ctx); msg = "Cache lirik dihapus"
                })
            }
        }

        item {
            SettingsGroup("Filter musik") {
                Pref("Durasi minimum", "${minSec.toInt()} detik", below = {
                    Slider(
                        value = minSec, onValueChange = { minSec = it },
                        onValueChangeFinished = { c.prefs.setFilter(filter.copy(minDurationSec = minSec.toInt())) },
                        valueRange = 0f..180f, steps = 35
                    )
                })
                Hairline()
                SwitchPref("Hanya musik", "Abaikan rekaman, nada dering, dan audio non-musik", filter.onlyMusic) {
                    c.prefs.setFilter(filter.copy(onlyMusic = it))
                }
                Hairline()
                Pref(
                    "Sembunyikan berdasarkan kata", if (filter.excludeKeywords.isBlank()) "Belum diatur" else filter.excludeKeywords,
                    onClick = { keywordsOpen = !keywordsOpen },
                    trailing = { Icon(if (keywordsOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                    below = {
                        AnimatedVisibility(keywordsOpen) {
                            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    kw, { kw = it }, label = { Text("Lokasi atau judul mengandung") },
                                    supportingText = { Text("Pisahkan dengan koma, mis. dubbing,/android/") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(onClick = { c.prefs.setFilter(filter.copy(excludeKeywords = kw)) }) { Text("Terapkan") }
                            }
                        }
                    }
                )
                Hairline()
                Pref(
                    "Item disembunyikan manual", "${hiddenIds.size} item",
                    onClick = if (hiddenIds.isNotEmpty()) ({ c.prefs.clearHiddenIds() }) else null,
                    trailing = { if (hiddenIds.isNotEmpty()) Text("Tampilkan semua", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge) }
                )
            }
        }

        item {
            SettingsGroup("Scrobbling") {
                Pref(
                    "Kirim riwayat dengar", if (scrobbleOn.isEmpty()) "Mati" else "Aktif: " + scrobbleOn.joinToString(", "),
                    onClick = { scrobbleOpen = !scrobbleOpen },
                    trailing = { Icon(if (scrobbleOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                    below = {
                        AnimatedVisibility(scrobbleOpen) {
                            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("ListenBrainz", style = MaterialTheme.typography.titleSmall)
                                OutlinedTextField(lbToken, { lbToken = it; c.prefs.lbToken = it }, label = { Text("User token") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                Spacer(Modifier.height(8.dp))
                                Text("Last.fm", style = MaterialTheme.typography.titleSmall)
                                Text("Butuh API key dari last.fm/api/account/create", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                OutlinedTextField(lfmKey, { lfmKey = it; c.prefs.lfmKey = it }, label = { Text("API key") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(lfmSecret, { lfmSecret = it; c.prefs.lfmSecret = it }, label = { Text("Shared secret") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(lfmUser, { lfmUser = it }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(
                                    lfmPass, { lfmPass = it }, label = { Text("Password, tidak disimpan") }, singleLine = true,
                                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = {
                                        val u = lfmUser; val p = lfmPass; lfmPass = ""
                                        c.launchIO { msg = com.nexus.media.player.audio.Scrobbler.lastfmLogin(c.prefs, u, p) }
                                    }) { Text("Masuk Last.fm") }
                                    if (c.prefs.lfmSession.isNotBlank()) OutlinedButton(onClick = { c.prefs.lfmSession = ""; msg = "Last.fm: keluar" }) { Text("Keluar") }
                                }
                                Text(
                                    "Dikirim setelah lagu diputar 50% atau 4 menit. Lagu tanpa artis dilewati.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                )
            }
        }

        item {
            SettingsGroup("Data") {
                LinkPref("Backup", "Playlist, favorit, dan riwayat ke file JSON") { backupOut.launch("nexus-backup.json") }
                Hairline()
                LinkPref("Pulihkan dari backup", "Digabung dengan data yang ada") { backupIn.launch(arrayOf("application/json", "*/*")) }
                Hairline()
                LinkPref("Impor playlist", "Berkas M3U atau M3U8") { m3uIn.launch(arrayOf("*/*")) }
                Hairline()
                Pref("Hapus riwayat", "Daftar terakhir diputar dan jumlah putar", danger = true, onClick = { vm.clearHistory(); msg = "Riwayat dihapus" })
            }
        }

        item {
            SettingsGroup("Lanjutan") {
                Pref(
                    "Audio USB DAC dan folder", "Bit-perfect, folder kustom, folder tersembunyi",
                    onClick = { advanced = !advanced },
                    trailing = { Icon(if (advanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                )
                AnimatedVisibility(advanced) {
                    Column {
                        Hairline()
                        SwitchPref("Mode bit-perfect", "Tanpa equalizer, ReplayGain, dan volume digital. Atur volume di DAC atau sistem", bitPerfect) {
                            bitPerfect = it
                            c.prefs.bitPerfect = it
                            c.player.onBitPerfectChanged()
                        }
                        Pref(
                            dac.message,
                            "Didukung Android 14 ke atas dan DAC yang mengiklankannya. Output 24-bit aktif setelah app dibuka ulang"
                        )
                        Hairline()
                        Pref("Folder kustom", if (custom.isEmpty()) "Belum ada" else null, below = {
                            custom.toList().forEach { f ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(DocumentFile.fromTreeUri(ctx, Uri.parse(f))?.name ?: f, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    IconButton(onClick = { c.prefs.setCustom(f, false); c.repository.rescan() }) { Icon(Icons.Rounded.Delete, "Hapus") }
                                }
                            }
                        })
                        Hairline()
                        Pref("Folder tersembunyi", if (hidden.isEmpty()) "Tidak ada" else null, below = {
                            hidden.toList().forEach { path ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(path, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    IconButton(onClick = { c.prefs.setHidden(path, false) }) { Icon(Icons.Rounded.Visibility, "Tampilkan") }
                                }
                            }
                        })
                    }
                }
            }
        }

        item {
            SettingsGroup("Tentang") {
                Pref("Nexus", "Versi $ver")
            }
        }
    }
    if (showEq) EqualizerSheet(c) { showEq = false }
}
