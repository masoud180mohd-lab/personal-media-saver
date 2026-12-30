package com.mediasaver.core.download.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mediasaver.core.database.MediaSaverDatabase
import com.mediasaver.core.database.entity.DownloadEntity
import com.mediasaver.core.database.entity.PlaylistEntryEntity
import com.mediasaver.core.database.entity.UserPlaylistEntity
import com.mediasaver.core.domain.repository.SettingsRepository
import com.mediasaver.core.model.AppSettings
import com.mediasaver.core.model.DownloadStatus
import com.mediasaver.core.model.ThemeMode
import com.mediasaver.core.storage.MediaStoreManager
import com.mediasaver.core.storage.TempFileManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class StorageMaintenanceRepositoryTest {

    private lateinit var context: Context
    private lateinit var db: MediaSaverDatabase
    private lateinit var tempFileManager: TempFileManager
    private lateinit var settingsFlow: MutableStateFlow<AppSettings>
    private lateinit var repository: StorageMaintenanceRepositoryImpl
    private lateinit var realMediaFile: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, MediaSaverDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tempFileManager = TempFileManager(context)
        settingsFlow = MutableStateFlow(
            AppSettings(
                preferredQuality = "1080p",
                whatsappStatusUri = "content://device/wa_tree",
                themeMode = ThemeMode.AMOLED,
                languageCode = "sw"
            )
        )
        val fakeSettingsRepo = object : SettingsRepository {
            override val settings = settingsFlow
            override suspend fun getSettings() = settingsFlow.value
            override suspend fun updatePreferredQuality(quality: String) {
                settingsFlow.value = settingsFlow.value.copy(preferredQuality = quality)
            }
            override suspend fun updateDownloadDirectoryUri(uri: String?) {
                settingsFlow.value = settingsFlow.value.copy(downloadDirectoryUri = uri)
            }
            override suspend fun updateMaxConcurrentDownloads(limit: Int) {
                settingsFlow.value = settingsFlow.value.copy(maxConcurrentDownloads = limit)
            }
            override suspend fun updateWifiOnlyDownload(wifiOnly: Boolean) {
                settingsFlow.value = settingsFlow.value.copy(wifiOnlyDownload = wifiOnly)
            }
            override suspend fun updateMaxDownloadSizeMb(maxSizeMb: Int) {
                settingsFlow.value = settingsFlow.value.copy(maxDownloadSizeMb = maxSizeMb)
            }
            override suspend fun updateWhatsAppStatusUri(uri: String?) {
                settingsFlow.value = settingsFlow.value.copy(whatsappStatusUri = uri)
            }
            override suspend fun updateWhatsAppBusinessStatusUri(uri: String?) {
                settingsFlow.value = settingsFlow.value.copy(whatsappBusinessStatusUri = uri)
            }
            override suspend fun updateSaveDownloadHistory(enabled: Boolean) {
                settingsFlow.value = settingsFlow.value.copy(saveDownloadHistory = enabled)
            }
            override suspend fun updateAutoDeleteTempFiles(enabled: Boolean) {
                settingsFlow.value = settingsFlow.value.copy(autoDeleteTempFiles = enabled)
            }
            override suspend fun updateThemeMode(themeMode: ThemeMode) {
                settingsFlow.value = settingsFlow.value.copy(themeMode = themeMode)
            }
            override suspend fun updateLanguageCode(languageCode: String) {
                settingsFlow.value = settingsFlow.value.copy(languageCode = languageCode)
            }
            override suspend fun updateNightSchedule(enabled: Boolean, startHour: Int, endHour: Int) {
                settingsFlow.value = settingsFlow.value.copy(
                    nightScheduleEnabled = enabled,
                    nightStartHour = startHour.mod(24),
                    nightEndHour = endHour.mod(24)
                )
            }
            override suspend fun resetToDefaults() {
                settingsFlow.value = AppSettings()
            }
        }
        repository = StorageMaintenanceRepositoryImpl(
            tempFileManager = tempFileManager,
            mediaStoreManager = MediaStoreManager(context),
            downloadDao = db.downloadDao(),
            playlistDao = db.playlistDao(),
            settingsRepository = fakeSettingsRepo
        )
        realMediaFile = File(context.filesDir, "existing_media.mp4").apply {
            writeBytes(ByteArray(128) { 1 })
        }
    }

    @After
    fun tearDown() {
        db.close()
        realMediaFile.delete()
        tempFileManager.clearInactiveTempFiles(emptySet())
        tempFileManager.clearImageCache()
    }

    @Test
    fun `clearAppCache removes inactive temp files while preserving active download temp`() = runTest {
        db.downloadDao().insert(
            DownloadEntity(
                id = "active_1",
                url = "https://www.youtube.com/watch?v=act",
                platform = "YOUTUBE",
                mediaId = "act",
                status = DownloadStatus.DOWNLOADING.name
            )
        )
        val activeTmp = tempFileManager.createTempDownloadFile("active_1").apply { writeBytes(ByteArray(50)) }
        val orphanTmp = tempFileManager.createTempDownloadFile("orphan_9").apply { writeBytes(ByteArray(200)) }

        val before = repository.getStorageOverview()
        assertTrue(before.tempCacheBytes >= 250L)

        val freed = repository.clearAppCache()
        assertTrue(freed >= 200L)
        assertTrue(activeTmp.exists())
        assertFalse(orphanTmp.exists())
    }

    @Test
    fun `cleanMissingHistoryEntries deletes only records whose files no longer exist`() = runTest {
        db.downloadDao().insert(
            DownloadEntity(
                id = "ok_1",
                url = "https://www.youtube.com/watch?v=ok",
                platform = "YOUTUBE",
                mediaId = "ok",
                title = "Present Video",
                status = DownloadStatus.COMPLETED.name,
                filePath = realMediaFile.path
            )
        )
        db.downloadDao().insert(
            DownloadEntity(
                id = "gone_1",
                url = "https://www.youtube.com/watch?v=gone",
                platform = "YOUTUBE",
                mediaId = "gone",
                title = "Deleted Video",
                status = DownloadStatus.COMPLETED.name,
                filePath = File(context.filesDir, "does_not_exist.mp4").path
            )
        )

        assertEquals(1, repository.getStorageOverview().missingHistoryCount)
        assertEquals(1, repository.cleanMissingHistoryEntries())
        assertEquals(0, repository.getStorageOverview().missingHistoryCount)
        assertEquals("Present Video", db.downloadDao().getById("ok_1")?.title)
    }

    @Test
    fun `export and import backup restores settings, favorites, and playlists without overwriting SAF URIs`() = runTest {
        db.downloadDao().insert(
            DownloadEntity(
                id = "fav_1",
                url = "https://www.youtube.com/watch?v=fav",
                platform = "YOUTUBE",
                mediaId = "fav",
                title = "Saved Lecture",
                status = DownloadStatus.COMPLETED.name,
                filePath = realMediaFile.path,
                isFavorite = true
            )
        )
        db.playlistDao().insertPlaylist(UserPlaylistEntity("pl_1", "Lectures", 1L, 1L))
        db.playlistDao().addEntry(PlaylistEntryEntity("pl_1", "fav_1", 0, 1L))

        val exportedJson = repository.exportBackupJson().getOrThrow()

        // Reset local library state while keeping a device-specific WhatsApp SAF URI.
        db.playlistDao().deletePlaylist("pl_1")
        db.downloadDao().setFavorite("fav_1", false, 2L)
        settingsFlow.value = AppSettings(
            preferredQuality = "360p",
            whatsappStatusUri = "content://new_device/wa_tree"
        )

        val summary = repository.importBackupJson(exportedJson).getOrThrow()
        assertTrue(summary.settingsRestored)
        assertEquals(1, summary.favoritesRestored)
        assertEquals(1, summary.playlistsCreated)
        assertEquals(1, summary.entriesLinked)

        assertEquals("1080p", settingsFlow.value.preferredQuality)
        assertEquals("sw", settingsFlow.value.languageCode)
        assertEquals("content://new_device/wa_tree", settingsFlow.value.whatsappStatusUri)
        assertTrue(db.downloadDao().getById("fav_1")?.isFavorite == true)
        assertEquals(1, db.playlistDao().observePlaylistsWithCount().first().size)
    }
}
