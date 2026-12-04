package com.nexus.media.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nexus.media.di.AppContainer
import com.nexus.media.player.audio.DspProcessor

private val PRESETS: List<Pair<String, FloatArray>> = listOf(
    "Flat" to floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
    "Bass" to floatArrayOf(6f, 5f, 4f, 2f, 0f, 0f, 0f, 0f, 0f, 0f),
    "Treble" to floatArrayOf(0f, 0f, 0f, 0f, 0f, 1f, 2f, 4f, 5f, 6f),
    "Vokal" to floatArrayOf(-2f, -2f, -1f, 1f, 3f, 4f, 3f, 1f, 0f, -1f),
    "Rock" to floatArrayOf(5f, 4f, 2f, -1f, -2f, 0f, 2f, 4f, 5f, 5f),
    "Pop" to floatArrayOf(-1f, 1f, 3f, 4f, 3f, 0f, -1f, -1f, 1f, 2f),
    "Jazz" to floatArrayOf(3f, 2f, 1f, 2f, -2f, -2f, 0f, 1f, 2f, 3f),
    "Loudness" to floatArrayOf(6f, 4f, 0f, 0f, -1f, 0f, -1f, 0f, 4f, 5f)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Eq10Sheet(c: AppContainer, onDismiss: () -> Unit, embedded: Boolean = false) {
    var on by remember { mutableStateOf(c.prefs.dspOn) }
    var pre by remember { mutableFloatStateOf(c.prefs.dspPreamp) }
    val gains = remember { mutableStateListOf<Float>().also { l -> c.prefs.dspGains().forEach { l.add(it) } } }
    fun push() = c.player.setDsp(on, pre, gains.toFloatArray())
    SheetOrInline(embedded, onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Equalizer 10 band", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(onClick = { gains.indices.forEach { gains[it] = 0f }; pre = 0f; push() }) { Text("Reset") }
            }
            if (c.prefs.bitPerfect) {
                Text(
                    "Mode bit-perfect aktif: EQ tidak dijalankan. Matikan mode itu di Pengaturan.",
                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(vertical = 8.dp)
                )
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Aktifkan EQ 10 band")
                    Text("Memproses audio langsung di app (±12 dB). Level otomatis turun saat band dinaikkan agar tidak pecah.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = on, onCheckedChange = { on = it; push() })
            }
            Text("Preset", Modifier.padding(top = 12.dp, bottom = 4.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(PRESETS) { (n, g) ->
                    AssistChip(onClick = { g.forEachIndexed { i, v -> gains[i] = v }; push() }, label = { Text(n) })
                }
            }
            Text("Preamp  ${"%+.1f".format(pre)} dB", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall)
            Slider(value = pre, onValueChange = { pre = it }, onValueChangeFinished = { push() }, valueRange = -12f..6f)
            gains.indices.forEach { i ->
                val hz = DspProcessor.FREQS[i]
                val name = if (hz >= 1000) "${hz / 1000} kHz" else "$hz Hz"
                Text("$name   ${"%+.1f".format(gains[i])} dB", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall)
                Slider(value = gains[i], onValueChange = { gains[i] = it }, onValueChangeFinished = { push() }, valueRange = -12f..12f)
            }
        }
    }
}
