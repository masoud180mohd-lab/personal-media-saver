package com.mediasaver.core.download.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mediasaver.core.database.MediaSaverDatabase
import com.mediasaver.core.database.entity.DownloadEntity
import com.mediasaver.core.storage.MediaStoreManager
import com.mediasaver.core.storage.VaultStorageManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class VaultRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var database: MediaSaverDatabase
    private lateinit var mediaStoreManager: MediaStoreManager
    private lateinit var vaultStorageManager: VaultStorageManager
    private lateinit var repository: VaultRepositoryImpl

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, MediaSaverDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        mediaStoreManager = MediaStoreManager(context)
        vaultStorageManager = VaultStorageManager(context, mediaStoreManager)
        repository = VaultRepositoryImpl(
            downloadDao = database.downloadDao(),
            vaultStorageManager = vaultStorageManager,
            mediaStoreManager = mediaStoreManager
        )
    }

    @After
    fun tearDown() {
        database.close()
        File(context.filesDir, VaultStorageManager.VAULT_DIR_NAME).deleteRecursively()
    }

    @Test
    fun `moveToVault isolates file with nomedia, removes public copy, and survives clearHistory`() = runBlocking {
        val publicFile = tempFolder.newFile("lecture_sample.mp4").apply {
            writeBytes("private-video-payload".toByteArray())
        }
        val dao = database.downloadDao()
        dao.insert(
            DownloadEntity(
                id = "vault_1",
                url = "https://www.youtube.com/watch?v=v1",
                platform = "YOUTUBE",
                mediaId = "v1",
                title = "Private Lecture",
                status = "COMPLETED",
                selectedFormat = "mp4",
                mimeType = "video/mp4",
                filePath = publicFile.absolutePath,
                downloadedBytes = publicFile.length(),
                totalBytes = publicFile.length()
            )
        )

        val moved = repository.moveToVault("vault_1").getOrThrow()
        assertTrue(moved.isPrivate)
        assertFalse(publicFile.exists())

        val vaultFile = File(requireNotNull(moved.filePath))
        assertTrue(vaultFile.isFile)
        assertEquals("private-video-payload", vaultFile.readText())
        assertTrue(File(context.filesDir, "${VaultStorageManager.VAULT_DIR_NAME}/.nomedia").exists())

        // Hidden from public history, visible in vault flow, preserved after clearHistory.
        assertTrue(dao.observePublicDownloads().first().isEmpty())
        assertEquals(listOf("vault_1"), repository.observeVaultDownloads().first().map { it.id })
        dao.clearHistory()
        assertEquals(listOf("vault_1"), repository.observeVaultDownloads().first().map { it.id })
    }

    @Test
    fun `moveToVault rejects remote un-downloaded https stream`() = runBlocking {
        val dao = database.downloadDao()
        dao.insert(
            DownloadEntity(
                id = "remote_1",
                url = "https://soundcloud.com/a/b",
                platform = "SOUNDCLOUD",
                mediaId = "b",
                title = "Stream Only",
                status = "COMPLETED",
                selectedFormat = "mp3",
                mimeType = "audio/mpeg",
                filePath = "https://cf-media.sndcdn.com/stream.mp3"
            )
        )

        val result = repository.moveToVault("remote_1")
        assertTrue(result.isFailure)
        assertFalse(dao.getById("remote_1")?.isPrivate ?: true)
    }

    @Test
    fun `deleteVaultFile refuses path traversal outside vault directory`() = runBlocking {
        val outsideFile = tempFolder.newFile("outside_secret.txt").apply {
            writeText("do-not-delete")
        }
        val deleted = vaultStorageManager.deleteVaultFile(outsideFile.absolutePath)
        assertFalse(deleted)
        assertTrue(outsideFile.exists())
    }
}
