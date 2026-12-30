package com.mediasaver.core.download.queue

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mediasaver.core.database.MediaSaverDatabase
import com.mediasaver.core.database.entity.DownloadEntity
import com.mediasaver.core.domain.repository.SettingsRepository
import com.mediasaver.core.download.muxing.DefaultMuxingEngine
import com.mediasaver.core.download.retry.RetryPolicy
import com.mediasaver.core.download.service.DownloadService
import com.mediasaver.core.download.worker.DownloadWorker
import com.mediasaver.core.model.AppSettings
import com.mediasaver.core.model.DownloadStatus
import com.mediasaver.core.model.DownloadTask
import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.StreamInfo
import com.mediasaver.core.model.ThemeMode
import com.mediasaver.core.storage.MediaStoreManager
import com.mediasaver.core.storage.TempFileManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class NightScheduleQueueTest {

    private lateinit var app: Application
    private lateinit var db: MediaSaverDatabase
    private lateinit var queueManager: DownloadQueueManager
    private lateinit var settingsFlow: MutableStateFlow<AppSettings>

    private val afternoonCalendarProvider: () -> Calendar = {
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 14)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        Shadows.shadowOf(app).clearStartedServices()
        db = Room.inMemoryDatabaseBuilder(app, MediaSaverDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        settingsFlow = MutableStateFlow(
            AppSettings(
                nightScheduleEnabled = true,
                nightStartHour = 0,
                nightEndHour = 6
            )
        )
        val fakeSettingsRepo = object : SettingsRepository {
            override val settings = settingsFlow
            override suspend fun getSettings(): AppSettings = settingsFlow.value
            override suspend fun updatePreferredQuality(quality: String) {}
            override suspend fun updateDownloadDirectoryUri(uri: String?) {}
            override suspend fun updateMaxConcurrentDownloads(limit: Int) {}
            override suspend fun updateWifiOnlyDownload(wifiOnly: Boolean) {}
            override suspend fun updateMaxDownloadSizeMb(maxSizeMb: Int) {}
            override suspend fun updateWhatsAppStatusUri(uri: String?) {}
            override suspend fun updateWhatsAppBusinessStatusUri(uri: String?) {}
            override suspend fun updateSaveDownloadHistory(enabled: Boolean) {}
            override suspend fun updateAutoDeleteTempFiles(enabled: Boolean) {}
            override suspend fun updateThemeMode(themeMode: ThemeMode) {}
            override suspend fun updateLanguageCode(languageCode: String) {}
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
        val tempFiles = TempFileManager(app)
        val worker = DownloadWorker(
            OkHttpClient(),
            db.downloadDao(),
            tempFiles,
            MediaStoreManager(app),
            DefaultMuxingEngine()
        )
        queueManager = DownloadQueueManager(
            context = app,
            downloadDao = db.downloadDao(),
            streamOptionDao = db.streamOptionDao(),
            downloadWorker = worker,
            tempFileManager = tempFiles,
            retryPolicy = RetryPolicy(),
            settingsRepository = fakeSettingsRepo,
            isWifiConnectedProvider = { true },
            nowCalendarProvider = afternoonCalendarProvider
        )
        queueManager.maxConcurrentDownloads = 0
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `enqueue defers task and does not start DownloadService outside night schedule window`() = runTest {
        val task = DownloadTask(
            id = "night_1",
            url = "https://www.youtube.com/watch?v=night1",
            platform = PlatformId.YOUTUBE,
            mediaId = "night1",
            title = "Night Lecture",
            status = DownloadStatus.QUEUED
        )
        val stream = StreamInfo(
            url = "https://cdn.example/video.mp4",
            quality = "720p",
            format = "mp4",
            mimeType = "video/mp4"
        )

        queueManager.enqueue(task, stream)

        assertEquals(DownloadStatus.QUEUED.name, db.downloadDao().getById("night_1")?.status)
        assertNull(Shadows.shadowOf(app).nextStartedService)
    }

    @Test
    fun `performStartupRecovery does not start DownloadService for queued task outside night window`() = runTest {
        db.downloadDao().insert(
            DownloadEntity(
                id = "night_2",
                url = "https://www.youtube.com/watch?v=night2",
                platform = "YOUTUBE",
                mediaId = "night2",
                title = "Recovered Night Task",
                status = DownloadStatus.QUEUED.name
            )
        )

        queueManager.performStartupRecovery()

        assertEquals(DownloadStatus.QUEUED.name, db.downloadDao().getById("night_2")?.status)
        assertNull(Shadows.shadowOf(app).nextStartedService)
    }

    @Test
    fun `startScheduledNow overrides night deferral and starts DownloadService`() = runTest {
        db.downloadDao().insert(
            DownloadEntity(
                id = "night_3",
                url = "https://www.youtube.com/watch?v=night3",
                platform = "YOUTUBE",
                mediaId = "night3",
                title = "Override Night Task",
                status = DownloadStatus.QUEUED.name
            )
        )

        queueManager.startScheduledNow()

        val startedIntent = Shadows.shadowOf(app).nextStartedService
        assertNotNull(startedIntent)
        assertEquals(DownloadService::class.java.name, startedIntent?.component?.className)
        // Wait on real wall-clock time for Dispatchers.IO queueScope to finish markFailed before @After closes DB.
        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline) {
            if (db.downloadDao().getById("night_3")?.status == DownloadStatus.FAILED.name) break
            Thread.sleep(25L)
        }
    }
}
