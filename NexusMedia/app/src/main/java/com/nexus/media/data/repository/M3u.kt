package com.nexus.media.data.repository

import com.nexus.media.data.local.entities.MediaEntity

/** Minimal extended-M3U writer/reader (pure Kotlin, unit-testable). */
object M3u {
    fun export(items: List<MediaEntity>): String = buildString {
        append("#EXTM3U\n")
        for (m in items) {
            val secs = if (m.duration > 0) m.duration / 1000 else -1
            val label = listOf(m.artist, m.title).filter { it.isNotBlank() }.joinToString(" - ")
            append("#EXTINF:").append(secs).append(',').append(label.replace('\n', ' ')).append('\n')
            append(m.uri).append('\n')
        }
    }

    /** Returns the entry locations (non-comment lines) of an M3U/M3U8 file. */
    fun parse(text: String): List<String> =
        text.lineSequence().map { it.trim().trimStart('\uFEFF') }.filter { it.isNotEmpty() && !it.startsWith("#") }.toList()
}
