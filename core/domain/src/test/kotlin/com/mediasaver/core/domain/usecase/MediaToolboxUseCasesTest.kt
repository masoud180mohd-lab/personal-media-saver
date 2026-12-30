package com.mediasaver.core.domain.usecase

import com.mediasaver.core.domain.toolbox.MediaToolbox
import com.mediasaver.core.model.DownloadStatus
import com.mediasaver.core.model.DownloadTask
import com.mediasaver.core.model.PlatformId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaToolboxUseCasesTest {

    private var lastTrimArgs: Triple<Long, Long, String>? = null
    private var lastTagArgs: Triple<String, String?, String?>? = null

    private val fakeToolbox = object : MediaToolbox {
        override suspend fun extractAudio(
            sourcePath: String,
            title: String,
            platform: PlatformId,
            onProgress: (Int) -> Unit
        ): Result<DownloadTask> = error("unused")

        override suspend fun splitVideoForStatus(
            sourcePath: String,
            title: String,
            platform: PlatformId,
            clipDurationSeconds: Int,
            onProgress: (Int) -> Unit
        ): Result<List<DownloadTask>> = error("unused")

        override suspend fun trimVideo(
            sourcePath: String,
            title: String,
            platform: PlatformId,
            startMs: Long,
            endMs: Long,
            onProgress: (Int) -> Unit
        ): Result<DownloadTask> {
            lastTrimArgs = Triple(startMs, endMs, sourcePath)
            return Result.success(
                DownloadTask(
                    id = "trim1",
                    url = sourcePath,
                    platform = platform,
                    mediaId = "trim1",
                    title = title,
                    status = DownloadStatus.COMPLETED
                )
            )
        }

        override suspend fun editAudioTags(
            downloadId: String,
            title: String,
            artist: String?,
            album: String?
        ): Result<DownloadTask> {
            lastTagArgs = Triple(title, artist, album)
            return Result.success(
                DownloadTask(
                    id = downloadId,
                    url = "https://example.test",
                    platform = PlatformId.YOUTUBE,
                    mediaId = downloadId,
                    title = title,
                    artist = artist,
                    album = album,
                    status = DownloadStatus.COMPLETED
                )
            )
        }
    }

    @Test
    fun `TrimVideoUseCase rejects short ranges and blank paths`() = runBlocking {
        val useCase = TrimVideoUseCase(fakeToolbox)
        assertTrue(useCase("", "Clip", PlatformId.YOUTUBE, 0L, 5_000L).isFailure)
        assertTrue(useCase("content://vid/1", "Clip", PlatformId.YOUTUBE, 2_000L, 2_500L).isFailure)

        val ok = useCase("content://vid/1", "Clip", PlatformId.YOUTUBE, -500L, 4_000L)
        assertTrue(ok.isSuccess)
        assertEquals(Triple(0L, 4_000L, "content://vid/1"), lastTrimArgs)
    }

    @Test
    fun `EditAudioTagsUseCase validates title and normalizes optional fields`() = runBlocking {
        val useCase = EditAudioTagsUseCase(fakeToolbox)
        assertTrue(useCase("a1", "   ", "Artist", "Album").isFailure)

        val ok = useCase("a1", "  Darsa 01  ", "  ", "  Fiqh  ")
        assertTrue(ok.isSuccess)
        assertEquals("Darsa 01", lastTagArgs?.first)
        assertNull(lastTagArgs?.second)
        assertEquals("Fiqh", lastTagArgs?.third)
    }
}
