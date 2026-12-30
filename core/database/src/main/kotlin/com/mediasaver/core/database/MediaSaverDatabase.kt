package com.mediasaver.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.mediasaver.core.database.converter.Converters
import com.mediasaver.core.database.dao.DownloadDao
import com.mediasaver.core.database.dao.PlaylistDao
import com.mediasaver.core.database.dao.StreamOptionDao
import com.mediasaver.core.database.dao.WhatsAppStatusDao
import com.mediasaver.core.database.entity.DownloadEntity
import com.mediasaver.core.database.entity.PlaylistEntryEntity
import com.mediasaver.core.database.entity.StreamOptionEntity
import com.mediasaver.core.database.entity.UserPlaylistEntity
import com.mediasaver.core.database.entity.WhatsAppStatusEntity

/**
 * Core Room database for Personal Media Saver.
 * Stores download states, stream options, WhatsApp status metadata, favorites, and user playlists locally.
 */
@Database(
    entities = [
        DownloadEntity::class,
        StreamOptionEntity::class,
        WhatsAppStatusEntity::class,
        UserPlaylistEntity::class,
        PlaylistEntryEntity::class
    ],
    version = 3,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class MediaSaverDatabase : RoomDatabase() {

    abstract fun downloadDao(): DownloadDao

    abstract fun streamOptionDao(): StreamOptionDao

    abstract fun whatsappStatusDao(): WhatsAppStatusDao

    abstract fun playlistDao(): PlaylistDao

    companion object {
        const val DATABASE_NAME = "media_saver.db"

        /**
         * Safe non-destructive migration from v1 to v2:
         * adds `isFavorite` on `downloads` and creates `user_playlists` & `playlist_entries`.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE downloads ADD COLUMN isFavorite INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `user_playlists` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_user_playlists_createdAt` ON `user_playlists` (`createdAt`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `playlist_entries` (
                        `playlistId` TEXT NOT NULL,
                        `downloadId` TEXT NOT NULL,
                        `position` INTEGER NOT NULL,
                        `addedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`playlistId`, `downloadId`),
                        FOREIGN KEY(`playlistId`) REFERENCES `user_playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`downloadId`) REFERENCES `downloads`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_playlist_entries_playlistId_position` ON `playlist_entries` (`playlistId`, `position`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_playlist_entries_downloadId` ON `playlist_entries` (`downloadId`)"
                )
            }
        }

        /**
         * Safe non-destructive migration from v2 to v3:
         * adds `isPrivate` on `downloads` to isolate Private Vault media from regular history.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE downloads ADD COLUMN isPrivate INTEGER NOT NULL DEFAULT 0"
                )
            }
        }
    }
}
