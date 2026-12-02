package com.nexus.media.player.audio

import com.nexus.media.data.local.entities.MediaEntity
import com.nexus.media.data.preferences.UserPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/** Scrobbles to ListenBrainz (token) and/or Last.fm (api key + secret + session). Rule: >30 s track, played 50% or 4 min. */
class Scrobbler(private val prefs: UserPreferences, private val scope: CoroutineScope) {
    private var curId: String? = null
    private var startedAt = 0L
    private var listened = 0L
    private var lastPos = 0L
    private var sent = false

    fun tick(m: MediaEntity?, posMs: Long, playing: Boolean, durMs: Long) {
        if (m == null || !enabled()) return
        if (m.id != curId) {
            curId = m.id; startedAt = System.currentTimeMillis() / 1000
            listened = 0; lastPos = posMs; sent = false
            if (valid(m)) scope.launch(Dispatchers.IO) { nowPlaying(m) }
            return
        }
        val d = posMs - lastPos
        if (playing && d in 1..2500) listened += d
        lastPos = posMs
        if (!sent && durMs > 30_000 && valid(m) && listened >= minOf(durMs / 2, 240_000L)) {
            sent = true
            val ts = startedAt
            scope.launch(Dispatchers.IO) { submit(m, ts) }
        }
    }

    private fun enabled() = prefs.lbToken.isNotBlank() || prefs.lfmSession.isNotBlank()
    private fun valid(m: MediaEntity) = m.artist.isNotBlank() && !m.artist.startsWith("<") && m.title.isNotBlank()

    private fun nowPlaying(m: MediaEntity) {
        if (prefs.lbToken.isNotBlank()) runCatching { lb("playing_now", m, null) }
        if (prefs.lfmSession.isNotBlank()) runCatching { lfm("track.updateNowPlaying", m, null) }
    }

    private fun submit(m: MediaEntity, ts: Long) {
        if (prefs.lbToken.isNotBlank()) retry { lb("single", m, ts) }
        if (prefs.lfmSession.isNotBlank()) retry { lfm("track.scrobble", m, ts) }
    }

    private fun retry(block: () -> Unit) {
        repeat(3) { i -> if (runCatching(block).isSuccess) return; Thread.sleep(2000L * (i + 1)) }
    }

    private fun lb(type: String, m: MediaEntity, ts: Long?) {
        val meta = JSONObject().put("artist_name", m.artist).put("track_name", m.title)
        if (m.album.isNotBlank() && !m.album.startsWith("<")) meta.put("release_name", m.album)
        val item = JSONObject().put("track_metadata", meta)
        if (ts != null) item.put("listened_at", ts)
        val body = JSONObject().put("listen_type", type).put("payload", JSONArray().put(item)).toString()
        post("https://api.listenbrainz.org/1/submit-listens", body.toByteArray(), "application/json", "Token " + prefs.lbToken)
    }

    private fun lfm(method: String, m: MediaEntity, ts: Long?) {
        val p = sortedMapOf("method" to method, "artist" to m.artist, "track" to m.title, "api_key" to prefs.lfmKey, "sk" to prefs.lfmSession)
        if (m.album.isNotBlank() && !m.album.startsWith("<")) p["album"] = m.album
        if (ts != null) p["timestamp"] = ts.toString()
        lastfmCall(p, prefs.lfmSecret)
    }

    companion object {
        private fun md5(s: String) = MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

        private fun post(url: String, body: ByteArray, type: String, auth: String? = null): String {
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                c.requestMethod = "POST"; c.connectTimeout = 10_000; c.readTimeout = 10_000; c.doOutput = true
                c.setRequestProperty("Content-Type", type)
                if (auth != null) c.setRequestProperty("Authorization", auth)
                c.outputStream.use { it.write(body) }
                if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
                return c.inputStream.bufferedReader().readText()
            } finally { c.disconnect() }
        }

        /** Signs and sends a Last.fm call; p must contain method and api_key (no api_sig / format). */
        fun lastfmCall(p: java.util.SortedMap<String, String>, secret: String): String {
            val sig = md5(p.entries.joinToString("") { it.key + it.value } + secret)
            val body = (p.entries.map { it.key to it.value } + ("api_sig" to sig) + ("format" to "json"))
                .joinToString("&") { URLEncoder.encode(it.first, "UTF-8") + "=" + URLEncoder.encode(it.second, "UTF-8") }
            val res = post("https://ws.audioscrobbler.com/2.0/", body.toByteArray(), "application/x-www-form-urlencoded")
            val j = JSONObject(res)
            if (j.has("error")) error(j.optString("message", "Last.fm error"))
            return res
        }

        /** Exchanges username+password for a session key (the password is not stored). */
        fun lastfmLogin(prefs: UserPreferences, user: String, pass: String): String = runCatching {
            val p = sortedMapOf("method" to "auth.getMobileSession", "username" to user, "password" to pass, "api_key" to prefs.lfmKey)
            val key = JSONObject(lastfmCall(p, prefs.lfmSecret)).getJSONObject("session").getString("key")
            prefs.lfmSession = key
            "Last.fm: masuk sebagai $user"
        }.getOrElse { "Last.fm gagal: ${it.message}" }
    }
}
