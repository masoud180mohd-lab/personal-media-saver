package com.mediasaver.core.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mediasaver.core.database.entity.PlaylistEntryEntity
import com.mediasaver.core.database.entity.UserPlaylistEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MigrationTest {

    @Test
    fun `MIGRATION_1_2 preserves existing downloads and adds playlists with cascade delete`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_1_2_test.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()

        // Create version 1 schema without isFavorite, user_playlists, or playlist_entries.
        val v1Db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        v1Db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `downloads` (
                `id` TEXT NOT NULL,
                `url` TEXT NOT NULL,
                `platform` TEXT NOT NULL,
                `mediaId` TEXT NOT NULL,
                `title` TEXT,
                `description` TEXT,
                `thumbnailUrl` TEXT,
                `thumbnailLocalPath` TEXT,
                `status` TEXT NOT NULL,
                `errorType` TEXT,
                `errorMessage` TEXT,
                `selectedQuality` TEXT,
                `selectedFormat` TEXT,
                `totalBytes` INTEGER,
                `downloadedBytes` INTEGER NOT NULL,
                `filePath` TEXT,
                `tempFilePath` TEXT,
                `mimeType` TEXT,
                `fileHash` TEXT,
                `retryCount` INTEGER NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                `completedAt` INTEGER,
                `durationSeconds` INTEGER,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        v1Db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_url_platform` ON `downloads` (`url`, `platform`)")
        v1Db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_status` ON `downloads` (`status`)")
        v1Db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_createdAt` ON `downloads` (`createdAt`)")

        v1Db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `stream_options` (
                `id` TEXT NOT NULL,
                `downloadId` TEXT NOT NULL,
                `streamUrl` TEXT NOT NULL,
                `quality` TEXT,
                `format` TEXT,
                `mimeType` TEXT,
                `isVideoOnly` INTEGER NOT NULL,
                `isAudioOnly` INTEGER NOT NULL,
                `fileSize` INTEGER,
                `bitrate` INTEGER,
                `codec` TEXT,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`downloadId`) REFERENCES `downloads`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
        v1Db.execSQL("CREATE INDEX IF NOT EXISTS `index_stream_options_downloadId` ON `stream_options` (`downloadId`)")

        v1Db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `whatsapp_statuses` (
                `id` TEXT NOT NULL,
                `originalFileName` TEXT NOT NULL,
                `originalUri` TEXT NOT NULL,
                `mediaType` TEXT NOT NULL,
                `fileSize` INTEGER NOT NULL,
                `lastModified` INTEGER NOT NULL,
                `fileHash` TEXT NOT NULL,
                `isSaved` INTEGER NOT NULL,
                `savedPath` TEXT,
                `discoveredAt` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        v1Db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_whatsapp_statuses_originalUri` ON `whatsapp_statuses` (`originalUri`)")
        v1Db.execSQL("CREATE INDEX IF NOT EXISTS `index_whatsapp_statuses_fileHash` ON `whatsapp_statuses` (`fileHash`)")
        v1Db.execSQL("CREATE INDEX IF NOT EXISTS `index_whatsapp_statuses_discoveredAt` ON `whatsapp_statuses` (`discoveredAt`)")

        v1Db.execSQL(
            """
            INSERT INTO `downloads` (
                `id`, `url`, `platform`, `mediaId`, `title`, `status`,
                `downloadedBytes`, `retryCount`, `createdAt`, `updatedAt`
            ) VALUES (
                'dl_v1', 'https://youtube.com/watch?v=abc', 'YOUTUBE', 'abc',
                'Legacy Saved Video', 'COMPLETED', 1024, 0, 1000, 2000
            )
            """.trimIndent()
        )
        v1Db.version = 1
        v1Db.close()

        val migratedDb = Room.databaseBuilder(context, MediaSaverDatabase::class.java, dbName)
            .addMigrations(
                MediaSaverDatabase.MIGRATION_1_2,
                MediaSaverDatabase.MIGRATION_2_3
            )
            .allowMainThreadQueries()
            .build()

        try {
            val downloadDao = migratedDb.downloadDao()
            val playlistDao = migratedDb.playlistDao()

            // Existing v1 row is preserved with isFavorite and isPrivate defaulted to false.
            val legacy = downloadDao.getById("dl_v1")
            assertEquals("Legacy Saved Video", legacy?.title)
            assertFalse(legacy?.isFavorite ?: true)
            assertFalse(legacy?.isPrivate ?: true)

            // Updating favorite works cleanly.
            downloadDao.setFavorite("dl_v1", true, 3000L)
            assertTrue(downloadDao.getById("dl_v1")?.isFavorite == true)

            // Playlist creation, entry insertion, and ON DELETE CASCADE work.
            playlistDao.insertPlaylist(
                UserPlaylistEntity(id = "pl_1", name = "Favorites Mix", createdAt = 100L, updatedAt = 100L)
            )
            playlistDao.addEntry(
                PlaylistEntryEntity(playlistId = "pl_1", downloadId = "dl_v1", position = 0, addedAt = 100L)
            )
            assertEquals(listOf("dl_v1"), playlistDao.observeDownloadIds("pl_1").first())

            playlistDao.deletePlaylist("pl_1")
            assertTrue(playlistDao.observeDownloadIds("pl_1").first().isEmpty())
            assertEquals("Legacy Saved Video", downloadDao.getById("dl_v1")?.title)
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun `MIGRATION_2_3 isolates private vault items and protects them from clearHistory`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_2_3_test.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()

        val v2Db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        v2Db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `downloads` (
                `id` TEXT NOT NULL,
                `url` TEXT NOT NULL,
                `platform` TEXT NOT NULL,
                `mediaId` TEXT NOT NULL,
                `title` TEXT,
                `description` TEXT,
                `thumbnailUrl` TEXT,
                `thumbnailLocalPath` TEXT,
                `status` TEXT NOT NULL,
                `errorType` TEXT,
                `errorMessage` TEXT,
                `selectedQuality` TEXT,
                `selectedFormat` TEXT,
                `totalBytes` INTEGER,
                `downloadedBytes` INTEGER NOT NULL,
                `filePath` TEXT,
                `tempFilePath` TEXT,
                `mimeType` TEXT,
                `fileHash` TEXT,
                `retryCount` INTEGER NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                `completedAt` INTEGER,
                `durationSeconds` INTEGER,
                `isFavorite` INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        v2Db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_url_platform` ON `downloads` (`url`, `platform`)")
        v2Db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_status` ON `downloads` (`status`)")
        v2Db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_createdAt` ON `downloads` (`createdAt`)")
        v2Db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `stream_options` (
                `id` TEXT NOT NULL,
                `downloadId` TEXT NOT NULL,
                `streamUrl` TEXT NOT NULL,
                `quality` TEXT,
                `format` TEXT,
                `mimeType` TEXT,
                `isVideoOnly` INTEGER NOT NULL,
                `isAudioOnly` INTEGER NOT NULL,
                `fileSize` INTEGER,
                `bitrate` INTEGER,
                `codec` TEXT,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`downloadId`) REFERENCES `downloads`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
        v2Db.execSQL("CREATE INDEX IF NOT EXISTS `index_stream_options_downloadId` ON `stream_options` (`downloadId`)")
        v2Db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `whatsapp_statuses` (
                `id` TEXT NOT NULL,
                `originalFileName` TEXT NOT NULL,
                `originalUri` TEXT NOT NULL,
                `mediaType` TEXT NOT NULL,
                `fileSize` INTEGER NOT NULL,
                `lastModified` INTEGER NOT NULL,
                `fileHash` TEXT NOT NULL,
                `isSaved` INTEGER NOT NULL,
                `savedPath` TEXT,
                `discoveredAt` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        v2Db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_whatsapp_statuses_originalUri` ON `whatsapp_statuses` (`originalUri`)")
        v2Db.execSQL("CREATE INDEX IF NOT EXISTS `index_whatsapp_statuses_fileHash` ON `whatsapp_statuses` (`fileHash`)")
        v2Db.execSQL("CREATE INDEX IF NOT EXISTS `index_whatsapp_statuses_discoveredAt` ON `whatsapp_statuses` (`discoveredAt`)")
        v2Db.execSQL(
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
        v2Db.execSQL("CREATE INDEX IF NOT EXISTS `index_user_playlists_createdAt` ON `user_playlists` (`createdAt`)")
        v2Db.execSQL(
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
        v2Db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_entries_playlistId_position` ON `playlist_entries` (`playlistId`, `position`)")
        v2Db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_entries_downloadId` ON `playlist_entries` (`downloadId`)")

        v2Db.execSQL(
            """
            INSERT INTO `downloads` (
                `id`, `url`, `platform`, `mediaId`, `title`, `status`,
                `downloadedBytes`, `retryCount`, `createdAt`, `updatedAt`, `isFavorite`
            ) VALUES
            ('pub_1', 'https://soundcloud.com/a/b', 'SOUNDCLOUD', 'b', 'Public Track', 'COMPLETED', 512, 0, 1000, 2000, 0),
            ('priv_1', 'https://youtube.com/watch?v=x', 'YOUTUBE', 'x', 'Secret Clip', 'COMPLETED', 2048, 0, 1000, 2000, 1)
            """.trimIndent()
        )
        v2Db.version = 2
        v2Db.close()

        val migratedDb = Room.databaseBuilder(context, MediaSaverDatabase::class.java, dbName)
            .addMigrations(MediaSaverDatabase.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()

        try {
            val dao = migratedDb.downloadDao()
            assertFalse(dao.getById("pub_1")?.isPrivate ?: true)
            assertFalse(dao.getById("priv_1")?.isPrivate ?: true)

            dao.updatePrivacy("priv_1", true, "/data/user/0/com.mediasaver/files/vault/priv_1.mp4", 4000L)
            assertEquals(listOf("pub_1"), dao.observePublicDownloads().first().map { it.id })
            assertEquals(listOf("priv_1"), dao.observeVaultDownloads().first().map { it.id })

            dao.clearHistory()
            assertTrue(dao.observePublicDownloads().first().isEmpty())
            assertEquals(listOf("priv_1"), dao.observeVaultDownloads().first().map { it.id })
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }
}
