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

    data class Entry(val location: String, val label: String)

    /** Like [parse] but keeps the #EXTINF label ("Artist - Title") of each entry. */
    fun parseEntries(text: String): List<Entry> {
        val out = ArrayList<Entry>()
        var label = ""
        for (raw in text.lineSequence()) {
            val l = raw.trim().trimStart('\uFEFF')
            when {
                l.startsWith("#EXTINF") -> label = l.substringAfter(',', "").trim()
                l.isEmpty() || l.startsWith("#") -> {}
                else -> { out += Entry(l, label); label = "" }
            }
        }
        return out
    }

    private fun norm(s: String) = s.trim().lowercase().replace(Regex("\\s+"), " ")

    /** Map playlist entries onto library tracks: by uri, then by "Artist - Title" label / file name. */
    fun match(entries: List<Entry>, media: List<MediaEntity>): List<MediaEntity> {
        val byUri = media.associateBy { it.uri }
        val byTitle = media.groupBy { norm(it.title) }
        val byFull = media.associateBy { norm(it.artist + " - " + it.title) }
        return entries.mapNotNull { e ->
            byUri[e.location] ?: run {
                val stem = e.location.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.')
                val decoded = runCatching { java.net.URLDecoder.decode(stem, "UTF-8") }.getOrDefault(stem)
                listOf(e.label, decoded).filter { it.isNotBlank() }.firstNotNullOfOrNull { c ->
                    byFull[norm(c)] ?: byTitle[norm(c)]?.firstOrNull()
                        ?: byTitle[norm(c.substringAfter(" - "))]?.firstOrNull()
                }
            }
        }.distinctBy { it.id }
    }
}
