package com.nexus.media.player

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Sleep timer: pause after N minutes, or when the current track ends. */
@UnstableApi
class SleepTimer(private val scope: CoroutineScope, private val player: ExoPlayer) {
    private val _endsAt = MutableStateFlow<Long?>(null)
    val endsAt: StateFlow<Long?> = _endsAt.asStateFlow()
    private val _endOfTrack = MutableStateFlow(false)
    val endOfTrack: StateFlow<Boolean> = _endOfTrack.asStateFlow()
    private var job: Job? = null

    fun startIn(minutes: Int) {
        cancel()
        val ms = minutes * 60_000L
        _endsAt.value = System.currentTimeMillis() + ms
        job = scope.launch {
            delay(ms)
            withContext(Dispatchers.Main) { player.pause() }
            _endsAt.value = null
        }
    }

    /** Pause when the current track finishes. */
    fun startAtTrackEnd() {
        cancel()
        _endOfTrack.value = true
        player.pauseAtEndOfMediaItems = true
    }

    fun cancel() {
        job?.cancel(); _endsAt.value = null
        _endOfTrack.value = false
        player.pauseAtEndOfMediaItems = false
    }

    /** The player paused itself at the end of an item: the one-shot "end of track" timer is used up. */
    fun onPausedAtItemEnd() {
        if (_endOfTrack.value) {
            _endOfTrack.value = false
            player.pauseAtEndOfMediaItems = false
        }
    }
}
