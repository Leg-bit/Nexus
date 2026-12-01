package com.nexus.media.data.local.database

import androidx.room.migration.Migration

/**
 * Add one Migration per schema bump (version N -> N+1) and register it here.
 * Schemas are exported to app/schemas so migrations can be verified with MigrationTestHelper.
 * Only the media index (a rebuildable cache) may be dropped; playlists/history must be migrated.
 */
object Migrations {
    val ALL: Array<Migration> = arrayOf()
}
