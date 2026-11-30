package com.nexus.media.data.remote

import com.nexus.media.BuildConfig
import com.nexus.media.data.local.entities.MediaEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Searches the Supabase `songs` table through PostgREST (plain HTTPS, no extra library). */
class SupabaseSongs {
    val configured get() = BuildConfig.SUPABASE_URL.isNotBlank() && BuildConfig.SUPABASE_ANON_KEY.isNotBlank()

    /** Empty query returns the newest songs. */
    suspend fun search(query: String, limit: Int = 40): Result<List<MediaEntity>> = withContext(Dispatchers.IO) {
        runCatching {
            check(configured) { "Supabase belum diatur (SUPABASE_URL / SUPABASE_ANON_KEY)." }
            // strip characters that have a meaning in PostgREST filters
            val q = query.trim().replace(Regex("[,()*%_\\\\]"), " ").trim()
            val filter = if (q.isEmpty()) "" else "&or=" + enc("(title.ilike.*$q*,artist.ilike.*$q*,album.ilike.*$q*)")
            val url = "${BuildConfig.SUPABASE_URL.trimEnd('/')}/rest/v1/songs" +
                "?select=id,title,artist,album,audio_url,cover_url,duration_ms" +
                "&order=created_at.desc&limit=$limit$filter"
            val con = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000; readTimeout = 15_000
                setRequestProperty("apikey", BuildConfig.SUPABASE_ANON_KEY)
                setRequestProperty("Authorization", "Bearer ${BuildConfig.SUPABASE_ANON_KEY}")
            }
            try {
                if (con.responseCode !in 200..299) error("Server menjawab ${con.responseCode}")
                val arr = JSONArray(con.inputStream.bufferedReader().use { it.readText() })
                List(arr.length()) { i ->
                    val o = arr.getJSONObject(i)
                    MediaEntity(
                        id = "o_" + o.getString("id"),
                        uri = o.getString("audio_url"),
                        title = o.optString("title", "Tanpa judul"),
                        artist = o.optString("artist").ifBlank { "Artis tidak diketahui" },
                        album = o.optString("album"),
                        duration = o.optLong("duration_ms", 0),
                        mediaType = "audio",
                        artworkUri = o.optString("cover_url").takeIf { it.isNotBlank() && it != "null" },
                        folderPath = "online",
                        dateAdded = System.currentTimeMillis() / 1000,
                        mimeType = "audio/*"
                    )
                }
            } finally {
                con.disconnect()
            }
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}
