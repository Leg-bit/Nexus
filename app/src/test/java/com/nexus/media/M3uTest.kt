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

    @Test fun matchFindsByLabelAndStem() {
        val lib = listOf(m("a_1", "Song One", "Band"), m("a_2", "Other", "Cat"))
        val txt = "#EXTM3U\n#EXTINF:1,Band - Song One\n/old/x.mp3\n/sdcard/Music/Other.flac\n/sdcard/none.mp3\n"
        assertEquals(listOf("a_1", "a_2"), M3u.match(M3u.parseEntries(txt), lib).map { it.id })
    }

    @Test fun backupResolveChecksTitleBeforeId() {
        val a = m("a_1", "Real", "X")
        val byId = mapOf(a.id to a)
        val byKey = mapOf(com.nexus.media.data.repository.Backup.key("Wanted", "Y") to m("a_9", "Wanted", "Y"))
        val r = com.nexus.media.data.repository.Backup::resolve
        assertEquals("a_1", r(com.nexus.media.data.repository.Backup.Track("a_1", "real", "X"), byId, byKey)?.id)
        assertEquals("a_9", r(com.nexus.media.data.repository.Backup.Track("a_1", "Wanted", "Y"), byId, byKey)?.id)
    }
}

class LyricsKaraokeTest {
    @Test fun parsesEnhancedLrcWords() {
        val l = com.nexus.media.player.audio.parseLyrics("[00:01.00]<00:01.00>Hel<00:01.50>lo <00:02.00>world\n[00:05.00]Plain line").first()
        assertEquals("Hello world", l.text)
        assertEquals(listOf(1000L, 1500L, 2000L), l.words.map { it.timeMs })
    }

    @Test fun plainLineHasNoWords() {
        val l = com.nexus.media.player.audio.parseLyrics("[00:05.00]Plain line").first()
        assertTrue(l.words.isEmpty())
    }
}
