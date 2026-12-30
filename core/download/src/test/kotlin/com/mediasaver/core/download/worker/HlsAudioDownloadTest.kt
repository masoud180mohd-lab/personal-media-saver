package com.mediasaver.core.download.worker

import com.mediasaver.core.model.error.AppError
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HlsAudioDownloadTest {

    @Test
    fun `parseHlsVodSegments resolves EXT-X-MAP init segment before media segments`() {
        val baseUrl = "https://playback.media-streaming.soundcloud.cloud/abc/aac_160k/playlist.m3u8?expires=999".toHttpUrl()
        val playlist = """
            #EXTM3U
            #EXT-X-VERSION:7
            #EXT-X-TARGETDURATION:10
            #EXT-X-PLAYLIST-TYPE:VOD
            #EXT-X-MAP:URI="https://playback.media-streaming.soundcloud.cloud/abc/aac_160k/init.mp4?expires=999"
            #EXTINF:10.0,
            https://playback.media-streaming.soundcloud.cloud/abc/aac_160k/data000.m4s?expires=999
            #EXTINF:5.0,
            data001.m4s?expires=999
            #EXT-X-ENDLIST
        """.trimIndent()

        val result = DownloadWorker.parseHlsVodSegments(playlist, baseUrl)
        assertEquals(3, result.size)
        assertEquals(
            "https://playback.media-streaming.soundcloud.cloud/abc/aac_160k/init.mp4?expires=999",
            result[0]
        )
        assertEquals(
            "https://playback.media-streaming.soundcloud.cloud/abc/aac_160k/data000.m4s?expires=999",
            result[1]
        )
        assertEquals(
            "https://playback.media-streaming.soundcloud.cloud/abc/aac_160k/data001.m4s?expires=999",
            result[2]
        )
    }

    @Test
    fun `parseHlsVodSegments rejects encrypted AES-128 playlist and master playlist`() {
        val baseUrl = "https://playback.media-streaming.soundcloud.cloud/abc/playlist.m3u8".toHttpUrl()
        val encrypted = """
            #EXTM3U
            #EXT-X-KEY:METHOD=AES-128,URI="https://example.com/key"
            #EXTINF:10.0,
            data000.m4s
        """.trimIndent()
        val encError = runCatching { DownloadWorker.parseHlsVodSegments(encrypted, baseUrl) }.exceptionOrNull()
        assertTrue(encError is AppError.DownloadFailed)

        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=160000
            aac_160k/playlist.m3u8
        """.trimIndent()
        val masterError = runCatching { DownloadWorker.parseHlsVodSegments(master, baseUrl) }.exceptionOrNull()
        assertTrue(masterError is AppError.DownloadFailed)
    }

    @Test
    fun `parseHlsVodSegments allows METHOD=NONE key and rejects empty playlist`() {
        val baseUrl = "https://playback.media-streaming.soundcloud.cloud/abc/playlist.m3u8".toHttpUrl()
        val noneKey = """
            #EXTM3U
            #EXT-X-KEY:METHOD=NONE
            #EXTINF:10.0,
            data000.m4s
        """.trimIndent()
        assertEquals(
            listOf("https://playback.media-streaming.soundcloud.cloud/abc/data000.m4s"),
            DownloadWorker.parseHlsVodSegments(noneKey, baseUrl)
        )

        val empty = "#EXTM3U\n#EXT-X-ENDLIST"
        assertTrue(runCatching { DownloadWorker.parseHlsVodSegments(empty, baseUrl) }.isFailure)
    }
}
