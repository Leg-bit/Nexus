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

/**
 * Scrobbles to ListenBrainz (token) and/or Last.fm (api key + secret + session).
 * Rule: track longer than 30 s, played 50% or 4 minutes. Failed sends are kept on disk and retried later.
 */
class Scrobbler(private val prefs: UserPreferences, private val scope: CoroutineScope) {
    private data class Track(val artist: String, val title: String, val album: String)

    private var curId: String? = null
    private var startedAt = 0L
    private var listened = 0L
    private var lastPos = 0L
    private var sent = false
    private var flushed = false

    private fun Track.of(m: MediaEntity) = Track(m.artist, m.title, if (m.album.startsWith("<")) "" else m.album)

    fun tick(m: MediaEntity?, posMs: Long, playing: Boolean, durMs: Long) {
        if (m == null || !enabled()) return
        if (!flushed) { flushed = true; scope.launch(Dispatchers.IO) { flush() } }   // retry what failed last time
        if (m.id != curId) {
            curId = m.id; startedAt = System.currentTimeMillis() / 1000
            listened = 0; lastPos = posMs; sent = false
            if (valid(m)) scope.launch(Dispatchers.IO) { nowPlaying(Track("", "", "").of(m)) }
            return
        }
        val d = posMs - lastPos
        if (playing && d in 1..2500) listened += d
        lastPos = posMs
        if (!sent && durMs > 30_000 && valid(m) && listened >= minOf(durMs / 2, 240_000L)) {
            sent = true
            val ts = startedAt
            val t = Track("", "", "").of(m)
            scope.launch(Dispatchers.IO) { submit(t, ts) }
        }
    }

    private fun enabled() = prefs.lbToken.isNotBlank() || prefs.lfmSession.isNotBlank()
    private fun valid(m: MediaEntity) = m.artist.isNotBlank() && !m.artist.startsWith("<") && m.title.isNotBlank()

    private fun nowPlaying(t: Track) {
        if (prefs.lbToken.isNotBlank()) runCatching { lb("playing_now", t, null) }
        if (prefs.lfmSession.isNotBlank()) runCatching { lfm("track.updateNowPlaying", t, null) }
    }

    private fun submit(t: Track, ts: Long) {
        var anyOk = false
        if (prefs.lbToken.isNotBlank()) {
            if (runCatching { lb("single", t, ts) }.isSuccess) anyOk = true else enqueue("lb", t, ts)
        }
        if (prefs.lfmSession.isNotBlank()) {
            if (runCatching { lfm("track.scrobble", t, ts) }.isSuccess) anyOk = true else enqueue("lfm", t, ts)
        }
        if (anyOk) flush()   // network is up: send what was waiting
    }

    // ---- offline queue (JSON in preferences) ----
    private val lock = Any()

    private fun enqueue(svc: String, t: Track, ts: Long) = synchronized(lock) {
        val arr = runCatching { JSONArray(prefs.scrobbleQueue.ifBlank { "[]" }) }.getOrDefault(JSONArray())
        arr.put(JSONObject().put("svc", svc).put("artist", t.artist).put("title", t.title).put("album", t.album).put("ts", ts))
        val keep = JSONArray()
        for (i in maxOf(0, arr.length() - 500) until arr.length()) keep.put(arr.get(i))   // cap the queue at 500
        prefs.scrobbleQueue = keep.toString()
    }

    private fun flush() {
        val items = synchronized(lock) {
            val arr = runCatching { JSONArray(prefs.scrobbleQueue.ifBlank { "[]" }) }.getOrDefault(JSONArray())
            prefs.scrobbleQueue = ""
            (0 until arr.length()).map { arr.getJSONObject(it) }
        }
        if (items.isEmpty()) return
        val now = System.currentTimeMillis() / 1000
        val failed = ArrayList<JSONObject>()
        var offline = false
        for (o in items) {
            if (now - o.optLong("ts") > 14 * 86400) continue   // too old, services refuse it
            if (offline) { failed += o; continue }
            val t = Track(o.optString("artist"), o.optString("title"), o.optString("album"))
            val ok = runCatching {
                when (o.optString("svc")) {
                    "lb" -> if (prefs.lbToken.isNotBlank()) lb("single", t, o.optLong("ts"))
                    "lfm" -> if (prefs.lfmSession.isNotBlank()) lfm("track.scrobble", t, o.optLong("ts"))
                }
                Unit
            }.isSuccess
            if (!ok) { failed += o; offline = true }
        }
        if (failed.isNotEmpty()) synchronized(lock) {
            val arr = runCatching { JSONArray(prefs.scrobbleQueue.ifBlank { "[]" }) }.getOrDefault(JSONArray())
            failed.forEach { arr.put(it) }
            prefs.scrobbleQueue = arr.toString()
        }
    }

    private fun lb(type: String, t: Track, ts: Long?) {
        val meta = JSONObject().put("artist_name", t.artist).put("track_name", t.title)
        if (t.album.isNotBlank()) meta.put("release_name", t.album)
        val item = JSONObject().put("track_metadata", meta)
        if (ts != null) item.put("listened_at", ts)
        val body = JSONObject().put("listen_type", type).put("payload", JSONArray().put(item)).toString()
        post("https://api.listenbrainz.org/1/submit-listens", body.toByteArray(), "application/json", "Token " + prefs.lbToken)
    }

    private fun lfm(method: String, t: Track, ts: Long?) {
        val p = sortedMapOf("method" to method, "artist" to t.artist, "track" to t.title, "api_key" to prefs.lfmKey, "sk" to prefs.lfmSession)
        if (t.album.isNotBlank()) p["album"] = t.album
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
