package com.nexus.media.player

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.compose.ui.graphics.toArgb
import com.google.common.util.concurrent.ListenableFuture
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.nexus.media.data.local.database.NexusDatabase
import com.nexus.media.data.local.entities.MediaEntity
import com.nexus.media.data.local.entities.PlaybackHistoryEntity
import com.nexus.media.data.preferences.UserPreferences
import com.nexus.media.player.audio.EqualizerManager
import com.nexus.media.player.service.PlaybackService
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PlayerUiState(
    val current: MediaEntity? = null,
    val isPlaying: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val queue: List<MediaEntity> = emptyList(),
    val currentIndex: Int = -1
)

/** Single audio ExoPlayer shared by the UI and PlaybackService (MediaSession). */
@OptIn(androidx.media3.common.util.UnstableApi::class)
class PlayerManager(
    private val ctx: Context,
    private val db: NexusDatabase,
    private val prefs: UserPreferences,
    private val eq: EqualizerManager,
    private val scope: CoroutineScope,
    private val dac: com.nexus.media.player.audio.UsbDacManager
) {
    val dsp = com.nexus.media.player.audio.DspProcessor()
    val scrobbler = com.nexus.media.player.audio.Scrobbler(prefs, scope)
    @Volatile private var fadeFactor = 1f
    private var fadeInStart = 0L

    val player: ExoPlayer = ExoPlayer.Builder(ctx, (object : androidx.media3.exoplayer.DefaultRenderersFactory(ctx) {
        override fun buildAudioSink(context: android.content.Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): androidx.media3.exoplayer.audio.AudioSink =
            androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessors(arrayOf(dsp))
                .build()
    }).setEnableAudioFloatOutput(prefs.bitPerfect))
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            true // audio focus management
        )
        .setHandleAudioBecomingNoisy(true)
        .build()

    private var queueItems: List<MediaEntity> = emptyList()

    /** Supplies every visible song of the library (set by AppContainer); used so Next / Acak can reach all songs. */
    var library: (suspend () -> List<MediaEntity>)? = null
    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private val _sleepEndsAt = MutableStateFlow<Long?>(null)
    val sleepEndsAt: StateFlow<Long?> = _sleepEndsAt.asStateFlow()
    private val _sleepEndOfTrack = MutableStateFlow(false)
    val sleepEndOfTrack: StateFlow<Boolean> = _sleepEndOfTrack.asStateFlow()
    private var sleepJob: Job? = null
    private var headroom = 1f
    private var rgFactor = 1f
    private var controllerFuture: ListenableFuture<MediaController>? = null

    /** Tint for the media notification, taken from the current cover (dark enough for white text). */
    @Volatile var notifColor: Int = 0xFF1E3A8A.toInt()
    var onAccentChanged: (() -> Unit)? = null

    init {
        eq.onHeadroom = { f -> headroom = f; if (f <= 0.001f) applyVolume() else rampVolume() }
        applyVolume()
        // "Acak" is a one-shot button now (pick a random song, then it is off again), so shuffle mode never stays on.
        player.shuffleModeEnabled = false
        prefs.shuffle = false
        player.repeatMode = prefs.repeatMode
        player.addListener(object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) { publish() }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                fadeInStart = android.os.SystemClock.uptimeMillis()
                mediaItem?.mediaId?.let { id ->
                    scope.launch {
                        db.history().record(id, System.currentTimeMillis())
                    }
                }
                saveQueueState()
                updateAccent(mediaItem?.mediaId)
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) { eq.attach(audioSessionId) }

            override fun onTracksChanged(tracks: Tracks) {
                rgFactor = if (prefs.replayGain && !prefs.bitPerfect) readReplayGain(tracks) else 1f
                applyVolume()
                applyBitPerfect()
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM && _sleepEndOfTrack.value) {
                    _sleepEndOfTrack.value = false
                    player.pauseAtEndOfMediaItems = false
                }
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) { if (!isPlaying) saveQueueState() }
        })
        eq.attach(player.audioSessionId)
        applyDsp()
        scope.launch(Dispatchers.Main) { while (true) { delay(140); runCatching { housekeeping() } } }
    }

    private fun publish() {
        val idx = player.currentMediaItemIndex
        publishState(idx)
        runCatching { com.nexus.media.widget.NexusWidget.push(ctx, scope, _state.value) }
    }

    private fun publishState(idx: Int) {
        _state.value = PlayerUiState(
            current = queueItems.getOrNull(idx),
            isPlaying = player.isPlaying,
            shuffle = player.shuffleModeEnabled,
            repeat = player.repeatMode,
            queue = queueItems,
            currentIndex = idx
        )
    }

    private fun saveQueueState() {
        if (queueItems.isEmpty()) return
        prefs.lastQueue = queueItems.joinToString(",") { it.id }
        prefs.lastIndex = player.currentMediaItemIndex
        prefs.lastPosition = player.currentPosition
    }

    private fun toItem(m: MediaEntity): MediaItem = MediaItem.Builder()
        .setMediaId(m.id)
        .setUri(m.uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(m.title)
                .setArtist(m.artist)
                .setAlbumTitle(m.album)
                .setArtworkUri(m.artworkUri?.let { Uri.parse(it) })
                .build()
        )
        .build()

    private fun ensureService() {
        // if the service was stopped (notification dismissed / app swiped away) the old controller is dead: reconnect
        val f = controllerFuture
        val alive = f != null && (!f.isDone || runCatching { f.get().isConnected }.getOrDefault(false))
        if (alive) return
        f?.let { MediaController.releaseFuture(it) }
        runCatching { ctx.startService(Intent(ctx, PlaybackService::class.java)) }   // may be refused while the app is in the background; the controller bind below still starts the service
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(ctx, token).buildAsync()
    }

    /**
     * Plays [items] from [start]. With [expand] (default) every other song of the library is appended after them,
     * so Next keeps going through all songs instead of stopping at the end of a playlist / album / artist.
     * Songs by the same artists come first, the rest follow in library order (hidden folders stay hidden).
     */
    fun play(items: List<MediaEntity>, start: Int, startPosMs: Long = 0L, expand: Boolean = true) {
        if (items.isEmpty()) return
        ensureService()
        queueItems = items
        player.setMediaItems(items.map { toItem(it) }, start.coerceIn(items.indices), startPosMs)
        player.prepare()
        player.play()
        publish()
        if (expand) extendWithLibrary(items)
    }

    private fun extendWithLibrary(base: List<MediaEntity>) {
        val lib = library ?: return
        scope.launch {
            val all = runCatching { lib() }.getOrDefault(emptyList())
            if (all.isEmpty()) return@launch
            val have = base.mapTo(HashSet()) { it.id }
            val artists = base.mapTo(HashSet()) { it.artist }
            val extra = all.filter { it.mediaType == "audio" && it.id !in have }
                .sortedBy { if (it.artist in artists) 0 else 1 }
            if (extra.isEmpty()) return@launch
            withContext(Dispatchers.Main) {
                if (queueItems !== base) return@withContext   // something else was started meanwhile
                queueItems = base + extra
                player.addMediaItems(extra.map { toItem(it) })
                publish()
            }
        }
    }

    /** "Acak" on a list: start at a random song of that list (no permanent shuffle). */
    fun playShuffled(items: List<MediaEntity>) {
        if (items.isEmpty()) return
        setShuffle(false)
        play(items, items.indices.random())
    }

    /** One press = jump to a random song from the whole library and play it. Shuffle stays off afterwards. */
    fun randomSong() {
        setShuffle(false)
        ensureService()
        val curId = _state.value.current?.id
        scope.launch {
            val lib = (library?.invoke() ?: queueItems).filter { it.mediaType == "audio" }
            val pick = lib.filter { it.id != curId }.randomOrNull() ?: lib.randomOrNull() ?: return@launch
            withContext(Dispatchers.Main) {
                val qi = queueItems.indexOfFirst { it.id == pick.id }
                if (qi >= 0) jumpTo(qi) else play(lib, lib.indexOfFirst { it.id == pick.id }.coerceAtLeast(0), expand = false)
            }
        }
    }

    fun addToQueue(item: MediaEntity) {
        if (queueItems.isEmpty()) { play(listOf(item), 0, expand = false); return }
        queueItems = queueItems + item
        player.addMediaItem(toItem(item))
        publish()
    }

    fun playNext(item: MediaEntity) {
        if (queueItems.isEmpty()) { play(listOf(item), 0, expand = false); return }
        val i = player.currentMediaItemIndex + 1
        queueItems = queueItems.toMutableList().apply { add(i, item) }
        player.addMediaItem(i, toItem(item))
        publish()
    }

    fun removeAt(i: Int) {
        if (i !in queueItems.indices) return
        queueItems = queueItems.toMutableList().apply { removeAt(i) }
        player.removeMediaItem(i)
        publish()
    }

    fun moveInQueue(from: Int, to: Int) {
        if (from !in queueItems.indices || to !in queueItems.indices || from == to) return
        queueItems = queueItems.toMutableList().apply { add(to, removeAt(from)) }
        player.moveMediaItem(from, to)
        publish()
    }

    /** Remove everything except the track that is playing. */
    fun clearQueue() {
        val cur = player.currentMediaItemIndex
        if (cur !in queueItems.indices) return
        val keep = queueItems[cur]
        player.removeMediaItems(cur + 1, player.mediaItemCount)
        if (cur > 0) player.removeMediaItems(0, cur)
        queueItems = listOf(keep)
        publish()
    }

    fun jumpTo(i: Int) { player.seekTo(i, 0L); player.play() }

    fun toggle() {
        ensureService()
        when {
            player.isPlaying -> player.pause()
            // e.g. started from the widget after the app was closed: bring the last queue back first
            player.mediaItemCount == 0 -> scope.launch { restore(); withContext(Dispatchers.Main) { resume() } }
            else -> resume()
        }
    }

    /** Starts playback from any state: restarts a finished queue and re-prepares an idle player. */
    fun resume() {
        if (player.mediaItemCount == 0) return
        when (player.playbackState) {
            Player.STATE_ENDED -> player.seekTo(0, 0L)
            Player.STATE_IDLE -> player.prepare()
        }
        player.play()
    }

    private fun updateAccent(id: String?) {
        val item = queueItems.firstOrNull { it.id == id } ?: return
        scope.launch {
            val bmp = com.nexus.media.ui.ArtworkCache.load(ctx, item)
            val c = if (bmp != null) com.nexus.media.ui.dominantColor(bmp) else com.nexus.media.core.theme.ElectricBlue
            val hsv = FloatArray(3)
            android.graphics.Color.colorToHSV(c.toArgb(), hsv)
            hsv[1] = hsv[1].coerceAtLeast(0.55f)
            hsv[2] = 0.40f
            notifColor = android.graphics.Color.HSVToColor(hsv)
            withContext(Dispatchers.Main) { onAccentChanged?.invoke() }
        }
    }

    private var lastPrevAt = 0L

    /** Next song (wraps to the first one) and always starts playing, like other players. */
    fun next() {
        if (player.mediaItemCount == 0) return
        ensureService()
        if (player.hasNextMediaItem()) player.seekToNextMediaItem() else player.seekTo(0, 0L)
        player.play()
    }

    /** Past 3 s: restart the song; press again within 1.5 s (or before 3 s): go to the previous song. */
    fun previous() {
        if (player.mediaItemCount == 0) return
        ensureService()
        val now = android.os.SystemClock.uptimeMillis()
        val again = now - lastPrevAt < 1500
        lastPrevAt = now
        if ((player.currentPosition > 3000 && !again) || !player.hasPreviousMediaItem()) player.seekTo(0)
        else player.seekToPreviousMediaItem()
        player.play()
    }
    fun seekTo(ms: Long) { player.seekTo(ms) }

    private var rampJob: Job? = null
    private fun target() = if (prefs.bitPerfect) 1f else (prefs.playerVolume * headroom * rgFactor * fadeFactor).coerceIn(0f, 1f)

    /** Apply the 10-band DSP settings (disabled in bit-perfect mode so the signal stays untouched). */
    fun applyDsp() { dsp.setParams(prefs.dspOn && !prefs.bitPerfect, prefs.dspPreamp, prefs.dspGains()) }

    fun setDsp(on: Boolean, preamp: Float, gains: FloatArray) {
        prefs.dspOn = on; prefs.dspPreamp = preamp; prefs.setDspGains(gains)
        applyDsp()
    }

    /** Runs ~7x per second: fade out/in around track changes (crossfade) and scrobbling progress. */
    private fun housekeeping() {
        val st = _state.value
        val playing = player.isPlaying
        val dur = player.duration
        val pos = player.currentPosition
        scrobbler.tick(st.current, pos, playing, if (dur > 0) dur else (st.current?.duration ?: 0L))
        val cf = prefs.crossfadeSec * 1000L
        var f = 1f
        if (playing && cf > 0 && dur > cf * 2) {
            val hasNext = player.hasNextMediaItem() || player.repeatMode == Player.REPEAT_MODE_ALL
            val rem = dur - pos
            if (hasNext && rem <= cf && player.repeatMode != Player.REPEAT_MODE_ONE) f = (rem.toFloat() / cf).coerceIn(0f, 1f)
            val sinceStart = android.os.SystemClock.uptimeMillis() - fadeInStart
            if (sinceStart in 0 until cf) f = minOf(f, (sinceStart.toFloat() / cf).coerceIn(0.05f, 1f))
        }
        if (kotlin.math.abs(f - fadeFactor) > 0.02f || (f == 1f && fadeFactor != 1f)) {
            fadeFactor = f
            if (!prefs.bitPerfect) player.volume = target()
        }
    }

    /** Match the USB DAC mixer to the current track (Android 14+); older versions only get the high-quality settings. */
    /** Label/value pairs describing the audio actually being decoded. */
    fun audioInfo(): List<Pair<String, String>> {
        val f = player.audioFormat ?: return emptyList()
        fun ok(v: Int) = v != androidx.media3.common.Format.NO_VALUE && v > 0
        val enc = when (f.pcmEncoding) {
            androidx.media3.common.C.ENCODING_PCM_16BIT -> "16-bit"
            androidx.media3.common.C.ENCODING_PCM_24BIT -> "24-bit"
            androidx.media3.common.C.ENCODING_PCM_32BIT -> "32-bit"
            androidx.media3.common.C.ENCODING_PCM_FLOAT -> "32-bit float"
            else -> null
        }
        return listOfNotNull(
            f.sampleMimeType?.let { "Codec" to it.substringAfter('/') },
            if (ok(f.sampleRate)) "Sample rate" to "${f.sampleRate} Hz" else null,
            if (ok(f.channelCount)) "Kanal" to f.channelCount.toString() else null,
            if (ok(f.averageBitrate)) "Bitrate" to "${f.averageBitrate / 1000} kbps" else null,
            enc?.let { "Bit depth" to it },
            "Mode" to if (prefs.bitPerfect) "Bit-perfect" else "Standar"
        )
    }

    fun applyBitPerfect() { dac.apply(player.audioFormat?.sampleRate ?: -1) }

    /** Called when the bit-perfect switch changes: drop/restore effects, volume scaling and the DAC mixer mode. */
    fun onBitPerfectChanged() {
        applyDsp()
        eq.attach(player.audioSessionId)
        rgFactor = if (prefs.replayGain && !prefs.bitPerfect) readReplayGain(player.currentTracks) else 1f
        applyVolume()
        applyBitPerfect()
    }

    /** ReplayGain: reads REPLAYGAIN_TRACK_GAIN from the file tags; only attenuates (never boosts above full volume). */
    private fun readReplayGain(tracks: Tracks): Float {
        val re = Regex("REPLAYGAIN_TRACK_GAIN\\D*?(-?\\d+(?:\\.\\d+)?)", RegexOption.IGNORE_CASE)
        for (g in tracks.groups) {
            if (g.type != C.TRACK_TYPE_AUDIO) continue
            for (i in 0 until g.length) {
                val md = g.getTrackFormat(i).metadata ?: continue
                for (k in 0 until md.length()) {
                    val db = re.find(md.get(k).toString())?.groupValues?.get(1)?.toFloatOrNull() ?: continue
                    return Math.pow(10.0, minOf(db, 0f) / 20.0).toFloat().coerceIn(0.05f, 1f)
                }
            }
        }
        return 1f
    }

    /** Instant volume (init, user volume slider, mute). */
    private fun applyVolume() { rampJob?.cancel(); player.volume = target() }

    /** Smooth volume change (~0.3 s) so equalizer changes never cause a sudden jump. */
    private fun rampVolume() {
        rampJob?.cancel()
        rampJob = scope.launch(Dispatchers.Main) {
            val from = player.volume
            val t = target()
            for (i in 1..10) { player.volume = from + (t - from) * i / 10f; delay(30) }
            player.volume = target()
        }
    }

    fun setVolume(v: Float) { prefs.playerVolume = v; applyVolume() }

    fun setShuffle(on: Boolean) { player.shuffleModeEnabled = on; prefs.shuffle = on }

    /** Sets an exact repeat mode (used by the notification buttons, so they never depend on the previous state). */
    fun setRepeat(mode: Int) { player.repeatMode = mode; prefs.repeatMode = mode }

    fun cycleRepeat() {
        val n = when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        player.repeatMode = n
        prefs.repeatMode = n
    }

    fun startSleepTimer(minutes: Int) {
        cancelSleepTimer()
        val ms = minutes * 60_000L
        _sleepEndsAt.value = System.currentTimeMillis() + ms
        sleepJob = scope.launch {
            delay(ms)
            withContext(Dispatchers.Main) { player.pause() }
            _sleepEndsAt.value = null
        }
    }

    /** Pause when the current track finishes. */
    fun startSleepAtTrackEnd() {
        cancelSleepTimer()
        _sleepEndOfTrack.value = true
        player.pauseAtEndOfMediaItems = true
    }

    fun cancelSleepTimer() {
        sleepJob?.cancel(); _sleepEndsAt.value = null
        _sleepEndOfTrack.value = false
        player.pauseAtEndOfMediaItems = false
    }

    /** Playback restoration: reload the last queue (paused) after the app restarts. */
    suspend fun restore() {
        if (player.mediaItemCount > 0) return
        val ids = prefs.lastQueue.split(",").filter { it.isNotBlank() }
        if (ids.isEmpty()) return
        val byId = ids.chunked(500).flatMap { db.media().getMany(it) }.associateBy { it.id }
        val items = ids.mapNotNull { byId[it] }
        if (items.isEmpty()) return
        withContext(Dispatchers.Main) {
            queueItems = items
            player.setMediaItems(items.map { toItem(it) }, prefs.lastIndex.coerceIn(items.indices), prefs.lastPosition)
            player.prepare()
            publish()
        }
    }
}
