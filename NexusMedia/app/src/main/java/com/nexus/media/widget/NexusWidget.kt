package com.nexus.media.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.RemoteViews
import com.nexus.media.MainActivity
import com.nexus.media.R
import com.nexus.media.di.AppContainer
import com.nexus.media.player.PlayerUiState
import com.nexus.media.ui.ArtworkCache
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Home-screen widget: cover, title, artist and prev / play-pause / next / random buttons (glass look, follows light/dark). */
@AndroidEntryPoint
class NexusWidget : AppWidgetProvider() {
    @Inject lateinit var container: AppContainer

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)   // Hilt injects here, then onUpdate runs for update broadcasts
        when (intent.action) {
            ACT_TOGGLE -> container.player.toggle()
            ACT_NEXT -> container.player.next()
            ACT_PREV -> container.player.previous()
            ACT_RANDOM -> container.player.randomSong()
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        manager.updateAppWidget(appWidgetIds, build(context, snap))
    }

    private data class Snap(val id: String?, val title: String, val artist: String, val playing: Boolean, val art: Bitmap?)

    companion object {
        private const val ACT_TOGGLE = "com.nexus.media.widget.TOGGLE"
        private const val ACT_NEXT = "com.nexus.media.widget.NEXT"
        private const val ACT_PREV = "com.nexus.media.widget.PREV"
        private const val ACT_RANDOM = "com.nexus.media.widget.RANDOM"

        @Volatile private var snap: Snap? = null

        private fun ids(ctx: Context): IntArray =
            AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, NexusWidget::class.java))

        /** Called by PlayerManager whenever the player state changes. Cheap when no widget is placed. */
        fun push(ctx: Context, scope: CoroutineScope, s: PlayerUiState) {
            if (ids(ctx).isEmpty()) return
            val cur = s.current
            val old = snap
            if (old != null && old.id == cur?.id && old.playing == s.isPlaying) return
            val same = old != null && old.id == cur?.id
            snap = Snap(cur?.id, cur?.title ?: "Nexus", cur?.artist ?: "Ketuk untuk memutar", s.isPlaying, if (same) old?.art else null)
            refresh(ctx)
            if (cur != null && !same) {
                scope.launch {
                    val bmp = ArtworkCache.load(ctx, cur)?.let { b ->
                        val side = 256
                        if (b.width > side || b.height > side) Bitmap.createScaledBitmap(b, side, side * b.height / b.width.coerceAtLeast(1), true) else b
                    }
                    val now = snap
                    if (now != null && now.id == cur.id) {
                        snap = now.copy(art = bmp)
                        refresh(ctx)
                    }
                }
            }
        }

        private fun refresh(ctx: Context) {
            val ids = ids(ctx)
            if (ids.isEmpty()) return
            AppWidgetManager.getInstance(ctx).updateAppWidget(ids, build(ctx, snap))
        }

        private fun pending(ctx: Context, action: String, code: Int): PendingIntent = PendingIntent.getBroadcast(
            ctx, code, Intent(ctx, NexusWidget::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        private fun build(ctx: Context, s: Snap?): RemoteViews {
            val v = RemoteViews(ctx.packageName, R.layout.widget_nexus)
            v.setTextViewText(R.id.w_title, s?.title ?: "Nexus")
            v.setTextViewText(R.id.w_artist, s?.artist ?: "Ketuk untuk memutar")
            v.setImageViewResource(R.id.w_play, if (s?.playing == true) R.drawable.w_pause else R.drawable.w_play)
            val art = s?.art
            if (art != null) v.setImageViewBitmap(R.id.w_art, art) else v.setImageViewResource(R.id.w_art, R.drawable.w_note)
            v.setOnClickPendingIntent(R.id.w_play, pending(ctx, ACT_TOGGLE, 1))
            v.setOnClickPendingIntent(R.id.w_next, pending(ctx, ACT_NEXT, 2))
            v.setOnClickPendingIntent(R.id.w_prev, pending(ctx, ACT_PREV, 3))
            v.setOnClickPendingIntent(R.id.w_random, pending(ctx, ACT_RANDOM, 4))
            v.setOnClickPendingIntent(
                R.id.w_info,
                PendingIntent.getActivity(
                    ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            return v
        }
    }
}
