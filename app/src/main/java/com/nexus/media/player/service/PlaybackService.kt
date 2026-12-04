package com.nexus.media.player.service

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import com.google.common.util.concurrent.SettableFuture
import com.nexus.media.data.local.entities.MediaEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.nexus.media.MainActivity
import com.nexus.media.R
import com.nexus.media.di.AppContainer
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@OptIn(UnstableApi::class)
@AndroidEntryPoint
class PlaybackService : MediaLibraryService() {
    @Inject lateinit var container: AppContainer
    private var session: MediaLibrarySession? = null
    private lateinit var base: Player

    // One command per TARGET state (shuffle on/off, repeat off/all/one). The button always carries the state it will set,
    // so a press never depends on guessing the current state, and each state has its own notification PendingIntent.
    private val cmdShuffleOn = SessionCommand(ACTION_SHUFFLE_ON, Bundle.EMPTY)
    private val cmdShuffleOff = SessionCommand(ACTION_SHUFFLE_OFF, Bundle.EMPTY)
    private val cmdRepeatOff = SessionCommand(ACTION_REPEAT_OFF, Bundle.EMPTY)
    private val cmdRepeatAll = SessionCommand(ACTION_REPEAT_ALL, Bundle.EMPTY)
    private val cmdRepeatOne = SessionCommand(ACTION_REPEAT_ONE, Bundle.EMPTY)

    // keep the extra notification buttons (shuffle / repeat) in sync with the player
    private val stateListener = object : Player.Listener {
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) { session?.setCustomLayout(layout()) }
        override fun onRepeatModeChanged(repeatMode: Int) { session?.setCustomLayout(layout()) }
    }

    private fun layout(): ImmutableList<CommandButton> {
        val shuffleOn = base.shuffleModeEnabled
        val rep = base.repeatMode
        val shuffle = CommandButton.Builder()
            .setDisplayName(if (shuffleOn) "Acak: aktif" else "Acak")
            .setIconResId(if (shuffleOn) R.drawable.ic_shuffle_on else R.drawable.ic_shuffle)
            .setSessionCommand(if (shuffleOn) cmdShuffleOff else cmdShuffleOn)
            .build()
        val repeat = CommandButton.Builder()
            .setDisplayName(
                when (rep) {
                    Player.REPEAT_MODE_ONE -> "Ulangi satu lagu"
                    Player.REPEAT_MODE_ALL -> "Ulangi semua"
                    else -> "Ulangi"
                }
            )
            .setIconResId(
                when (rep) {
                    Player.REPEAT_MODE_ONE -> R.drawable.ic_repeat_one
                    Player.REPEAT_MODE_ALL -> R.drawable.ic_repeat_on
                    else -> R.drawable.ic_repeat
                }
            )
            .setSessionCommand(
                when (rep) {
                    Player.REPEAT_MODE_OFF -> cmdRepeatAll     // off -> all -> one -> off
                    Player.REPEAT_MODE_ALL -> cmdRepeatOne
                    else -> cmdRepeatOff
                }
            )
            .build()
        return ImmutableList.of(shuffle, repeat)
    }

    private fun entityItem(m: MediaEntity): MediaItem = MediaItem.Builder()
        .setMediaId(m.id)
        .setUri(m.uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(m.title).setArtist(m.artist).setAlbumTitle(m.album)
                .setArtworkUri(m.artworkUri?.let { android.net.Uri.parse(it) })
                .setIsBrowsable(false).setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).build()
        ).build()

    private fun folder(id: String, title: String): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(title).setIsBrowsable(true).setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED).build()
        ).build()

    private suspend fun children(parent: String): List<MediaItem> {
        val db = container.db
        return when {
            parent == ROOT -> listOf(
                folder("recent", "Terakhir diputar"), folder("favorites", "Favorit"),
                folder("mostplayed", "Paling sering diputar"), folder("newest", "Baru ditambahkan"),
                folder("playlists", "Playlist"), folder("all", "Semua lagu")
            )
            parent == "recent" -> db.history().recentAll().first().map(::entityItem)
            parent == "favorites" -> db.favorites().observeMedia().first().map(::entityItem)
            parent == "mostplayed" -> db.history().mostPlayed().first().map(::entityItem)
            parent == "newest" -> db.media().recentlyAdded().first().map(::entityItem)
            parent == "playlists" -> db.playlists().all().map { folder("pl_${it.id}", it.name) }
            parent.startsWith("pl_") -> parent.removePrefix("pl_").toLongOrNull()
                ?.let { db.playlists().observeMedia(it).first().map(::entityItem) } ?: emptyList()
            parent == "all" -> (container.player.library?.invoke() ?: db.media().snapshot()).take(500).map(::entityItem)
            else -> emptyList()
        }
    }

    private inner class Callback : MediaLibrarySession.Callback {
        override fun onGetLibraryRoot(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: MediaLibraryService.LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(folder(ROOT, "Nexus"), params))

        override fun onGetChildren(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String,
            page: Int, pageSize: Int, params: MediaLibraryService.LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val f = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
            container.appScope.launch(Dispatchers.IO) {
                f.set(
                    runCatching { LibraryResult.ofItemList(ImmutableList.copyOf(children(parentId)), params) }
                        .getOrElse { LibraryResult.ofError(LibraryResult.RESULT_ERROR_UNKNOWN) }
                )
            }
            return f
        }

        override fun onGetItem(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String): ListenableFuture<LibraryResult<MediaItem>> {
            val f = SettableFuture.create<LibraryResult<MediaItem>>()
            container.appScope.launch(Dispatchers.IO) {
                val m = container.db.media().byIds(listOf(mediaId)).firstOrNull()
                f.set(if (m != null) LibraryResult.ofItem(entityItem(m), null) else LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE))
            }
            return f
        }

        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val cmds = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(cmdShuffleOn).add(cmdShuffleOff).add(cmdRepeatOff).add(cmdRepeatAll).add(cmdRepeatOne).build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session).setAvailableSessionCommands(cmds).build()
        }

        override fun onCustomCommand(
            session: MediaSession, controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand, args: Bundle
        ): ListenableFuture<SessionResult> {
            val pm = container.player
            when (customCommand.customAction) {
                ACTION_SHUFFLE_ON -> pm.randomSong()
                ACTION_SHUFFLE_OFF -> pm.setShuffle(false)
                ACTION_REPEAT_OFF -> pm.setRepeat(Player.REPEAT_MODE_OFF)
                ACTION_REPEAT_ALL -> pm.setRepeat(Player.REPEAT_MODE_ALL)
                ACTION_REPEAT_ONE -> pm.setRepeat(Player.REPEAT_MODE_ONE)
            }
            // refresh the buttons right away so the icon always shows the new state
            this@PlaybackService.session?.setCustomLayout(layout())
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    override fun onCreate() {
        super.onCreate()
        val pm = container.player
        base = pm.player

        // The notification/lock-screen buttons talk to this wrapper: previous/next are always available and
        // behave exactly like the in-app buttons; play also restarts a finished queue.
        val wrapper = object : ForwardingPlayer(base) {
            override fun getAvailableCommands(): Player.Commands =
                super.getAvailableCommands().buildUpon()
                    .addAll(
                        Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_PREVIOUS,
                        Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
                    ).build()

            override fun isCommandAvailable(command: Int): Boolean = getAvailableCommands().contains(command)

            private fun fromController(items: List<MediaItem>, start: Int) {
                val ids = items.map { it.mediaId }
                container.appScope.launch(Dispatchers.IO) {
                    val found = container.db.media().byIds(ids).associateBy { it.id }
                    val list = ids.mapNotNull { found[it] }
                    if (list.isNotEmpty()) withContext(Dispatchers.Main) { pm.play(list, start.coerceIn(0, list.lastIndex)) }
                }
            }
            override fun setMediaItem(mediaItem: MediaItem) = fromController(listOf(mediaItem), 0)
            override fun setMediaItem(mediaItem: MediaItem, startPositionMs: Long) = fromController(listOf(mediaItem), 0)
            override fun setMediaItem(mediaItem: MediaItem, resetPosition: Boolean) = fromController(listOf(mediaItem), 0)
            override fun setMediaItems(mediaItems: List<MediaItem>) = fromController(mediaItems, 0)
            override fun setMediaItems(mediaItems: List<MediaItem>, resetPosition: Boolean) = fromController(mediaItems, 0)
            override fun setMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long) =
                fromController(mediaItems, if (startIndex < 0) 0 else startIndex)

            override fun play() = pm.resume()
            override fun seekToNext() = pm.next()
            override fun seekToNextMediaItem() = pm.next()
            override fun seekToPrevious() = pm.previous()
            override fun seekToPreviousMediaItem() = pm.previous()
        }

        // tapping the notification opens the app
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaLibrarySession.Builder(this, wrapper, Callback())
            .setSessionActivity(open)
            .setCustomLayout(layout())
            .build()
        base.addListener(stateListener)
        // when the cover colour is known, refresh the notification so it picks up the new tint
        pm.onAccentChanged = { session?.setCustomLayout(layout()) }
        setMediaNotificationProvider(NexusNotificationProvider(this) { pm.notifColor })
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        if (::base.isInitialized) base.removeListener(stateListener)
        container.player.onAccentChanged = null
        session?.release()
        session = null
        super.onDestroy()
    }

    private companion object {
        const val ROOT = "nexus_root"
        const val ACTION_SHUFFLE_ON = "com.nexus.media.SHUFFLE_ON"
        const val ACTION_SHUFFLE_OFF = "com.nexus.media.SHUFFLE_OFF"
        const val ACTION_REPEAT_OFF = "com.nexus.media.REPEAT_OFF"
        const val ACTION_REPEAT_ALL = "com.nexus.media.REPEAT_ALL"
        const val ACTION_REPEAT_ONE = "com.nexus.media.REPEAT_ONE"
    }
}
