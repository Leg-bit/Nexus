package com.nexus.media.data.remote

import com.nexus.media.BuildConfig
import com.nexus.media.data.local.entities.MediaEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** A song from the Supabase catalogue plus its audio-quality info. */
data class OnlineSong(
    val media: MediaEntity,
    val format: String,
    val bitDepth: Int,
    val sampleRate: Int,
    val bitrate: Int
) {
    /** e.g. "FLAC 24-bit / 96 kHz", "MP3 320k", or "" when unknown. */
    val badge: String
        get() {
            if (format.isBlank()) return ""
            val sb = StringBuilder(format.uppercase())
            if (bitDepth > 0) sb.append(" ${bitDepth}-bit")
            if (sampleRate > 0) {
                val k = if (sampleRate % 1000 == 0) "${sampleRate / 1000}" else "%.1f".format(java.util.Locale.ROOT, sampleRate / 1000.0)
                sb.append(if (bitDepth > 0) " / $k kHz" else " $k kHz")
            }
            if (bitDepth == 0 && sampleRate == 0 && bitrate > 0) sb.append(" ${bitrate}k")
            return sb.toString()
        }
    val lossless get() = format.lowercase() in setOf("flac", "alac", "wav")
}

/** Talks to the Supabase `search_songs` function through PostgREST (plain HTTPS, no extra library). */
class SupabaseSongs {
    val configured get() = BuildConfig.SUPABASE_URL.isNotBlank() && BuildConfig.SUPABASE_ANON_KEY.isNotBlank()

    /**
     * Server-side ranked search (typo tolerant). Empty [query] returns the most played / newest songs.
     * [format] filters by file format ("flac", "mp3", "m4a") or null for all. Use [offset] to page.
     */
    suspend fun search(query: String, format: String? = null, offset: Int = 0, limit: Int = PAGE): Result<List<OnlineSong>> =
        withContext(Dispatchers.IO) {
            runCatching {
                check(configured) { "Supabase belum diatur (SUPABASE_URL / SUPABASE_ANON_KEY)." }
                val body = JSONObject()
                    .put("q", query.trim().replace(Regex("[%_\\\\]"), " "))
                    .put("fmt", format ?: JSONObject.NULL)
                    .put("lim", limit)
                    .put("off", offset)
                val con = (URL("${BuildConfig.SUPABASE_URL.trimEnd('/')}/rest/v1/rpc/search_songs").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("apikey", BuildConfig.SUPABASE_ANON_KEY)
                    setRequestProperty("Authorization", "Bearer ${BuildConfig.SUPABASE_ANON_KEY}")
                }
                try {
                    con.outputStream.use { it.write(body.toString().toByteArray()) }
                    if (con.responseCode !in 200..299) error("Server menjawab ${con.responseCode}")
                    val arr = JSONArray(con.inputStream.bufferedReader().use { it.readText() })
                    List(arr.length()) { parse(arr.getJSONObject(it)) }
                } finally {
                    con.disconnect()
                }
            }
        }

    private fun JSONObject.str(k: String): String = if (isNull(k)) "" else optString(k, "")

    private fun parse(o: JSONObject): OnlineSong {
        val fmt = o.str("format").lowercase()
        val media = MediaEntity(
            id = "o_" + o.getString("id"),
            uri = o.getString("audio_url"),
            title = o.str("title").ifBlank { "Tanpa judul" },
            artist = o.str("artist").ifBlank { "Artis tidak diketahui" },
            album = o.str("album"),
            duration = o.optLong("duration_ms", 0),
            mediaType = "audio",
            artworkUri = o.str("cover_url").takeIf { it.isNotBlank() },
            folderPath = "online",
            dateAdded = System.currentTimeMillis() / 1000,
            mimeType = if (fmt.isBlank()) "audio/*" else "audio/$fmt",
            genre = o.str("genre")
        )
        return OnlineSong(media, fmt, o.optInt("bit_depth", 0), o.optInt("sample_rate", 0), o.optInt("bitrate_kbps", 0))
    }

    companion object { const val PAGE = 30 }
}
