package com.nexus.media.data.local.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Add one Migration per schema bump (version N -> N+1) and register it in ALL.
 * Schemas are exported to app/schemas so migrations can be verified with MigrationTestHelper.
 */
object Migrations {
    /** v2 -> v3: favorites table + per-track play count (smart playlists). */
    val V2_V3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE history ADD COLUMN playCount INTEGER NOT NULL DEFAULT 0")
            db.execSQL("UPDATE history SET playCount = 1")
            db.execSQL("CREATE TABLE IF NOT EXISTS favorites (mediaId TEXT NOT NULL, addedAt INTEGER NOT NULL, PRIMARY KEY(mediaId))")
        }
    }

    val ALL: Array<Migration> = arrayOf(V2_V3)
}
