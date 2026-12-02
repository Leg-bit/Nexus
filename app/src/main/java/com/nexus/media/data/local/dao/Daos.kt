package com.nexus.media.data.local.dao

import androidx.room.*
import com.nexus.media.data.local.entities.*
import kotlinx.coroutines.flow.Flow

@Dao
abstract class MediaDao {
    @Query("SELECT * FROM media WHERE mediaType = :type ORDER BY title COLLATE NOCASE")
    abstract fun observe(type: String): Flow<List<MediaEntity>>

    @Query("SELECT * FROM media ORDER BY title COLLATE NOCASE")
    abstract fun observeAll(): Flow<List<MediaEntity>>

    @Query("SELECT * FROM media WHERE title LIKE '%' || :q || '%' ESCAPE '\\' OR artist LIKE '%' || :q || '%' ESCAPE '\\' OR album LIKE '%' || :q || '%' ESCAPE '\\' OR genre LIKE '%' || :q || '%' ESCAPE '\\' OR folderPath LIKE '%' || :q || '%' ESCAPE '\\' ORDER BY title COLLATE NOCASE LIMIT 200")
    abstract fun search(q: String): Flow<List<MediaEntity>>

    @Query("SELECT * FROM media WHERE mediaType = 'audio' ORDER BY dateAdded DESC LIMIT 50")
    abstract fun recentlyAdded(): Flow<List<MediaEntity>>

    @Query("SELECT * FROM media WHERE (title || '|' || duration) IN (SELECT title || '|' || duration FROM media GROUP BY title, duration HAVING COUNT(*) > 1) ORDER BY title COLLATE NOCASE")
    abstract fun duplicates(): Flow<List<MediaEntity>>

    @Query("SELECT * FROM media WHERE id IN (:ids)")
    abstract suspend fun getMany(ids: List<String>): List<MediaEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertAll(items: List<MediaEntity>)

    @Query("UPDATE media SET title = :t, artist = :a, album = :al, genre = :g WHERE id = :id")
    abstract suspend fun updateTags(id: String, t: String, a: String, al: String, g: String)

    @Query("SELECT * FROM media WHERE id IN (:ids)")
    abstract suspend fun byIds(ids: List<String>): List<MediaEntity>

    @Query("SELECT * FROM media")
    abstract suspend fun snapshot(): List<MediaEntity>

    @Query("DELETE FROM media")
    abstract suspend fun clear()

    @Query("SELECT id, uri, size, dateAdded, title, artist, album, duration, genre FROM media")
    abstract suspend fun signatures(): List<MediaSignature>

    @Query("DELETE FROM media WHERE id IN (:ids)")
    abstract suspend fun deleteByIds(ids: List<String>)

    /** Incremental update: insert/update only changed rows, delete vanished ones. */
    @Transaction
    open suspend fun sync(items: List<MediaEntity>) {
        val old = signatures().associateBy { it.id }
        val seen = HashSet<String>(items.size)
        val changed = items.filter { e ->
            seen += e.id
            old[e.id]?.let { !it.sameAs(e) } ?: true
        }
        val gone = old.keys.filter { it !in seen }
        gone.chunked(500).forEach { deleteByIds(it) }
        changed.chunked(500).forEach { insertAll(it) }
    }

    @Transaction
    open suspend fun replaceAll(items: List<MediaEntity>) {
        clear()
        insertAll(items)
    }
}

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY updatedAt DESC")
    fun observe(): Flow<List<PlaylistEntity>>

    @Insert
    suspend fun insert(p: PlaylistEntity): Long

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM playlist_media WHERE playlistId = :id")
    suspend fun clearRefs(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addRef(r: PlaylistMediaCrossRef)

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_media WHERE playlistId = :id")
    suspend fun nextPos(id: Long): Int

    @Query("DELETE FROM playlist_media WHERE playlistId = :pid AND mediaId = :mid")
    suspend fun removeRef(pid: Long, mid: String)

    @Query("UPDATE playlists SET updatedAt = :t WHERE id = :id")
    suspend fun touch(id: Long, t: Long)

    @Query("SELECT m.* FROM media m INNER JOIN playlist_media r ON m.id = r.mediaId WHERE r.playlistId = :id ORDER BY r.position")
    fun observeMedia(id: Long): Flow<List<MediaEntity>>

    @Query("SELECT * FROM playlists")
    suspend fun all(): List<PlaylistEntity>

    @Query("SELECT * FROM playlist_media ORDER BY playlistId, position")
    suspend fun allRefs(): List<PlaylistMediaCrossRef>
}

@Dao
abstract class HistoryDao {
    @Query("SELECT m.* FROM media m INNER JOIN history h ON m.id = h.mediaId ORDER BY h.lastPlayed DESC LIMIT 40")
    abstract fun recentAll(): Flow<List<MediaEntity>>

    @Query("SELECT m.* FROM media m INNER JOIN history h ON m.id = h.mediaId WHERE h.playCount > 0 ORDER BY h.playCount DESC, h.lastPlayed DESC LIMIT 50")
    abstract fun mostPlayed(): Flow<List<MediaEntity>>

    @Query("SELECT playbackPosition FROM history WHERE mediaId = :id")
    abstract suspend fun position(id: String): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsert(h: PlaybackHistoryEntity)

    @Query("UPDATE history SET lastPlayed = :t, playbackPosition = 0, playCount = playCount + 1 WHERE mediaId = :id")
    abstract suspend fun bump(id: String, t: Long): Int

    /** Count one play: increments an existing row (keeps playCount) or creates it. */
    @Transaction
    open suspend fun record(id: String, t: Long) {
        if (bump(id, t) == 0) upsert(PlaybackHistoryEntity(mediaId = id, playbackPosition = 0, lastPlayed = t, playCount = 1))
    }

    @Query("SELECT * FROM history")
    abstract suspend fun all(): List<PlaybackHistoryEntity>

    @Query("UPDATE history SET playCount = MAX(playCount, :c), lastPlayed = MAX(lastPlayed, :t) WHERE mediaId = :id")
    abstract suspend fun mergeCount(id: String, c: Int, t: Long): Int

    @Query("DELETE FROM history")
    abstract suspend fun clear()
}

@Dao
abstract class FavoriteDao {
    @Query("SELECT m.* FROM media m INNER JOIN favorites f ON m.id = f.mediaId ORDER BY f.addedAt DESC")
    abstract fun observeMedia(): Flow<List<MediaEntity>>

    @Query("SELECT * FROM favorites")
    abstract suspend fun all(): List<FavoriteEntity>

    @Query("SELECT mediaId FROM favorites")
    abstract fun observeIds(): Flow<List<String>>

    @Query("SELECT COUNT(*) FROM favorites WHERE mediaId = :id")
    abstract suspend fun count(id: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun add(f: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE mediaId = :id")
    abstract suspend fun remove(id: String)

    @Transaction
    open suspend fun toggle(id: String) {
        if (count(id) > 0) remove(id) else add(FavoriteEntity(id, System.currentTimeMillis()))
    }
}

@Dao
interface TagDao {
    @Query("SELECT * FROM tag_overrides")
    suspend fun all(): List<TagOverrideEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(t: TagOverrideEntity)

    @Query("DELETE FROM tag_overrides WHERE mediaId = :id")
    suspend fun remove(id: String)
}
