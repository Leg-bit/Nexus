package com.nexus.media

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nexus.media.data.local.database.NexusDatabase
import com.nexus.media.data.local.entities.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MediaDaoTest {
    private lateinit var db: NexusDatabase

    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), NexusDatabase::class.java).build()
    }

    @After fun tearDown() = db.close()

    private fun m(id: String, title: String, dur: Long = 1000L, type: String = "audio") =
        MediaEntity(id, "content://x/$id", title, "A", "B", dur, type, null, "/Music", 0)

    @Test fun searchFindsTitle() = runBlocking<Unit> {
        db.media().replaceAll(listOf(m("a_1", "Hello"), m("a_2", "World")))
        assertEquals(listOf("a_1"), db.media().search("hell").first().map { it.id })
    }

    @Test fun detectsDuplicates() = runBlocking<Unit> {
        db.media().replaceAll(listOf(m("a_1", "Same", 5000), m("a_2", "Same", 5000), m("a_3", "Other", 5000)))
        assertEquals(2, db.media().duplicates().first().size)
    }

    @Test fun playlistKeepsOrder() = runBlocking<Unit> {
        db.media().replaceAll(listOf(m("a_1", "One"), m("a_2", "Two")))
        val pid = db.playlists().insert(PlaylistEntity(name = "p", createdAt = 0, updatedAt = 0))
        db.playlists().addRef(PlaylistMediaCrossRef(pid, "a_2", 0))
        db.playlists().addRef(PlaylistMediaCrossRef(pid, "a_1", 1))
        assertEquals(listOf("a_2", "a_1"), db.playlists().observeMedia(pid).first().map { it.id })
    }

    @Test fun syncUpdatesChangedAndRemovesGone() = runBlocking<Unit> {
        db.media().sync(listOf(m("a_1", "One"), m("a_2", "Two")))
        db.media().sync(listOf(m("a_1", "One Renamed"), m("a_3", "Three")))
        val ids = db.media().observeAll().first().associate { it.id to it.title }
        assertEquals(mapOf("a_1" to "One Renamed", "a_3" to "Three"), ids)
    }

    @Test fun favoriteToggleAddsAndRemoves() = runBlocking<Unit> {
        db.media().replaceAll(listOf(m("a_1", "One")))
        db.favorites().toggle("a_1")
        assertEquals(listOf("a_1"), db.favorites().observeMedia().first().map { it.id })
        db.favorites().toggle("a_1")
        assertEquals(0, db.favorites().observeMedia().first().size)
    }

    @Test fun playCountAccumulatesForMostPlayed() = runBlocking<Unit> {
        db.media().replaceAll(listOf(m("a_1", "One"), m("a_2", "Two")))
        db.history().record("a_1", 1); db.history().record("a_2", 2); db.history().record("a_2", 3)
        assertEquals(listOf("a_2", "a_1"), db.history().mostPlayed().first().map { it.id })
    }

    @Test fun searchMatchesFolder() = runBlocking<Unit> {
        db.media().replaceAll(listOf(m("a_1", "One")))
        assertEquals(1, db.media().search("Music").first().size)
    }
}
