package com.nexus.media.di

import android.app.Application
import androidx.room.Room
import com.nexus.media.data.local.database.NexusDatabase
import com.nexus.media.data.preferences.UserPreferences
import com.nexus.media.data.repository.MediaRepository
import com.nexus.media.media.scanner.MediaScanner
import com.nexus.media.player.PlayerManager
import com.nexus.media.player.audio.EqualizerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Manual dependency container (can be migrated to Hilt later). */
class AppContainer(private val app: Application) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val prefs = UserPreferences(app)
    val db: NexusDatabase = Room.databaseBuilder(app, NexusDatabase::class.java, "nexus.db").addMigrations(*com.nexus.media.data.local.database.Migrations.ALL)
        // v1 predates migrations; any later version must ship a Migration instead of wiping user data
        .fallbackToDestructiveMigrationFrom(1).build()
    val favoriteIds: StateFlow<Set<String>> =
        db.favorites().observeIds().map { it.toSet() }.stateIn(appScope, SharingStarted.Eagerly, emptySet())
    fun launchIO(block: suspend () -> Unit) { appScope.launch(kotlinx.coroutines.Dispatchers.IO) { block() } }
    fun saveTags(id: String, t: String, a: String, al: String, g: String) = launchIO {
        db.tags().upsert(com.nexus.media.data.local.entities.TagOverrideEntity(id, t, a, al, g))
        db.media().updateTags(id, t, a, al, g)
    }
    val themeMode = kotlinx.coroutines.flow.MutableStateFlow(prefs.themeMode)
    fun setThemeMode(m: String) { prefs.themeMode = m; themeMode.value = m }
    fun toggleFavorite(id: String) { appScope.launch { db.favorites().toggle(id) } }
    val scanner = MediaScanner(app)
    val repository = MediaRepository(app, db, prefs, scanner, appScope)
    val equalizer = EqualizerManager(prefs)
    val visualizer = com.nexus.media.player.audio.VisualizerManager()
    val dac = com.nexus.media.player.audio.UsbDacManager(app, prefs).also { it.start() }
    val online = com.nexus.media.data.remote.SupabaseSongs()
    val player: PlayerManager by lazy {
        PlayerManager(app, db, prefs, equalizer, appScope, dac).also { pm -> pm.library = { repository.music.first() }; pm.dsp.onBars = { b -> visualizer.feed(b) } }
    }
}
