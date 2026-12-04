package com.nexus.media.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.nexus.media.di.AppContainer

/** One audio panel: system equalizer presets and the 10-band DSP side by side as tabs. */
@Composable
fun AudioSheet(c: AppContainer, onDismiss: () -> Unit) {
    var tab by remember { mutableIntStateOf(if (c.prefs.dspOn) 1 else 0) }
    GlassSheet(onDismiss = onDismiss) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Preset", "10 band").forEachIndexed { i, label ->
                val on = tab == i
                Text(
                    label,
                    color = if (on) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clip(RoundedCornerShape(50))
                        .background(if (on) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { tab = i }.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        if (tab == 0) EqualizerSheet(c, onDismiss, embedded = true) else Eq10Sheet(c, onDismiss, embedded = true)
    }
}
