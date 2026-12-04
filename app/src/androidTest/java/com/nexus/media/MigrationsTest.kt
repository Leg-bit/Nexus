package com.nexus.media

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nexus.media.data.local.database.Migrations
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Runs the hand-written migrations against an in-memory database that starts from the old tables. */
@RunWith(AndroidJUnit4::class)
class MigrationsTest {
    private lateinit var db: SupportSQLiteDatabase
    private lateinit var helper: SupportSQLiteOpenHelper

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val cfg = SupportSQLiteOpenHelper.Configuration.builder(ctx).name(null)
            .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE history (mediaId TEXT NOT NULL, playbackPosition INTEGER NOT NULL, lastPlayed INTEGER NOT NULL, PRIMARY KEY(mediaId))")
                    db.execSQL("INSERT INTO history VALUES ('a_1', 0, 100), ('a_2', 0, 200)")
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            }).build()
        helper = FrameworkSQLiteOpenHelperFactory().create(cfg)
        db = helper.writableDatabase
    }

    @After fun tearDown() = helper.close()

    private fun columns(table: String): List<String> =
        db.query("PRAGMA table_info($table)").use { c ->
            val i = c.getColumnIndexOrThrow("name")
            generateSequence { if (c.moveToNext()) c.getString(i) else null }.toList()
        }

    @Test fun v2ToV3KeepsHistoryAndAddsPlayCountAndFavorites() {
        Migrations.V2_V3.migrate(db)
        assertTrue("playCount" in columns("history"))
        assertEquals(listOf("mediaId", "addedAt"), columns("favorites"))
        db.query("SELECT COUNT(*), MIN(playCount) FROM history").use { c ->
            c.moveToFirst()
            assertEquals(2, c.getInt(0))      // no history row lost
            assertEquals(1, c.getInt(1))      // existing plays count as one
        }
    }

    @Test fun v3ToV4AddsTagOverrides() {
        Migrations.V2_V3.migrate(db)
        Migrations.V3_V4.migrate(db)
        assertEquals(listOf("mediaId", "title", "artist", "album", "genre"), columns("tag_overrides"))
    }

    @Test fun migrationsAreChainedInOrder() {
        assertEquals(listOf(2 to 3, 3 to 4), Migrations.ALL.map { it.startVersion to it.endVersion })
    }
}
