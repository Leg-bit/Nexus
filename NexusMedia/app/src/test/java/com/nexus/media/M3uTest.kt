package com.nexus.media

import com.nexus.media.data.local.entities.MediaEntity
import com.nexus.media.data.local.entities.MediaSignature
import com.nexus.media.data.repository.M3u
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uTest {
    private fun m(id: String, title: String, artist: String = "A", dur: Long = 61_000) =
        MediaEntity(id, "content://x/$id", title, artist, "B", dur, "audio", null, "/Music", 0)

    @Test fun exportWritesHeaderInfAndUri() {
        val out = M3u.export(listOf(m("a_1", "Song")))
        assertEquals("#EXTM3U\n#EXTINF:61,A - Song\ncontent://x/a_1\n", out)
    }

    @Test fun parseSkipsCommentsAndBlankLines() {
        val txt = "\uFEFF#EXTM3U\n#EXTINF:1,x\n\n/sdcard/a.mp3\r\n  /sdcard/b.mp3 \n"
        assertEquals(listOf("/sdcard/a.mp3", "/sdcard/b.mp3"), M3u.parse(txt))
    }

    @Test fun roundTripKeepsLocations() {
        val items = listOf(m("a_1", "One"), m("a_2", "Two"))
        assertEquals(items.map { it.uri }, M3u.parse(M3u.export(items)))
    }

    @Test fun signatureDetectsChange() {
        val e = m("a_1", "One").copy(size = 10)
        val sig = MediaSignature(e.id, e.uri, e.size, e.dateAdded, e.title, e.artist, e.album, e.duration, e.genre)
        assertTrue(sig.sameAs(e))
        assertFalse(sig.sameAs(e.copy(size = 11)))
        assertFalse(sig.sameAs(e.copy(title = "Other")))
    }
}
