package com.nexus.media.data.repository

import com.nexus.media.data.local.database.NexusDatabase
import com.nexus.media.data.local.entities.FavoriteEntity
import com.nexus.media.data.local.entities.MediaEntity
import com.nexus.media.data.local.entities.PlaybackHistoryEntity
import com.nexus.media.data.local.entities.PlaylistEntity
import com.nexus.media.data.local.entities.PlaylistMediaCrossRef
import org.json.JSONArray
import org.json.JSONObject

/** JSON backup of playlists, favorites and play counts. Tracks are matched on restore by id, then title+artist. */
object Backup {
    data class Track(val id: String, val title: String, val artist: String)

    fun key(title: String, artist: String) = title.trim().lowercase() + "|" + artist.trim().lowercase()

    /** MediaStore ids differ between devices, so an id only counts when the title agrees. */
    fun resolve(t: Track, byId: Map<String, MediaEntity>, byKey: Map<String, MediaEntity>): MediaEntity? =
        byId[t.id]?.takeIf { it.title.equals(t.title, ignoreCase = true) } ?: byKey[key(t.title, t.artist)]

    private fun track(m: MediaEntity?, id: String) = JSONObject()
        .put("id", id).put("title", m?.title ?: "").put("artist", m?.artist ?: "")

    private fun readTrack(o: JSONObject) = Track(o.optString("id"), o.optString("title"), o.optString("artist"))

    suspend fun export(db: NexusDatabase): String {
        val media = db.media().snapshot().associateBy { it.id }
        val refs = db.playlists().allRefs().groupBy { it.playlistId }
        val root = JSONObject().put("app", "Nexus").put("version", 1)
        root.put("playlists", JSONArray().also { arr ->
            db.playlists().all().forEach { p ->
                arr.put(JSONObject().put("name", p.name).put("tracks", JSONArray().also { t ->
                    refs[p.id].orEmpty().forEach { r -> t.put(track(media[r.mediaId], r.mediaId)) }
                }))
            }
        })
        root.put("favorites", JSONArray().also { arr ->
            db.favorites().all().forEach { f -> arr.put(track(media[f.mediaId], f.mediaId).put("addedAt", f.addedAt)) }
        })
        root.put("history", JSONArray().also { arr ->
            db.history().all().filter { it.playCount > 0 }.forEach { h ->
                arr.put(track(media[h.mediaId], h.mediaId).put("playCount", h.playCount).put("lastPlayed", h.lastPlayed))
            }
        })
        return root.toString(2)
    }

    /** Merges the backup into the current data (nothing is deleted). Returns a summary for the UI. */
    suspend fun restore(db: NexusDatabase, text: String): String {
        val root = JSONObject(text)
        val media = db.media().snapshot()
        val byId = media.associateBy { it.id }
        val byKey = HashMap<String, MediaEntity>().also { m -> media.forEach { m.putIfAbsent(key(it.title, it.artist), it) } }
        val now = System.currentTimeMillis()
        var pl = 0; var tracks = 0; var missing = 0

        val existing = db.playlists().all().associateBy { it.name }
        val plArr = root.optJSONArray("playlists") ?: JSONArray()
        for (i in 0 until plArr.length()) {
            val o = plArr.getJSONObject(i)
            val name = o.optString("name").ifBlank { "Playlist" }
            val id = existing[name]?.id ?: db.playlists().insert(PlaylistEntity(name = name, createdAt = now, updatedAt = now))
            val t = o.optJSONArray("tracks") ?: JSONArray()
            val have = db.playlists().allRefs().filter { it.playlistId == id }.map { it.mediaId }.toHashSet()
            for (j in 0 until t.length()) {
                val m = resolve(readTrack(t.getJSONObject(j)), byId, byKey)
                if (m == null) { missing++; continue }
                if (m.id in have) continue
                db.playlists().addRef(PlaylistMediaCrossRef(id, m.id, db.playlists().nextPos(id)))
                have += m.id; tracks++
            }
            db.playlists().touch(id, now); pl++
        }
        val fav = root.optJSONArray("favorites") ?: JSONArray()
        for (i in 0 until fav.length()) {
            val o = fav.getJSONObject(i)
            val m = resolve(readTrack(o), byId, byKey) ?: continue
            db.favorites().add(FavoriteEntity(m.id, o.optLong("addedAt", now)))
        }
        val hist = root.optJSONArray("history") ?: JSONArray()
        for (i in 0 until hist.length()) {
            val o = hist.getJSONObject(i)
            val m = resolve(readTrack(o), byId, byKey) ?: continue
            val c = o.optInt("playCount", 1); val t = o.optLong("lastPlayed", now)
            if (db.history().mergeCount(m.id, c, t) == 0)
                db.history().upsert(PlaybackHistoryEntity(mediaId = m.id, playbackPosition = 0, lastPlayed = t, playCount = c))
        }
        return "Dipulihkan: $pl playlist, $tracks lagu baru, ${fav.length()} favorit" + if (missing > 0) " ($missing lagu tidak ditemukan)" else ""
    }

    /** Import an M3U/M3U8 file as a new playlist. */
    suspend fun importM3u(db: NexusDatabase, name: String, text: String): String {
        val entries = M3u.parseEntries(text)
        val found = M3u.match(entries, db.media().snapshot())
        if (found.isEmpty()) return "Tidak ada lagu yang cocok dengan pustaka (${entries.size} entri)"
        val now = System.currentTimeMillis()
        val id = db.playlists().insert(PlaylistEntity(name = name.ifBlank { "Playlist M3U" }, createdAt = now, updatedAt = now))
        found.forEachIndexed { i, m -> db.playlists().addRef(PlaylistMediaCrossRef(id, m.id, i)) }
        return "Playlist dibuat: ${found.size} dari ${entries.size} lagu cocok"
    }
}
