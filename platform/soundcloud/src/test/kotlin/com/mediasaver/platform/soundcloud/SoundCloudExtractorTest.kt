package com.mediasaver.platform.soundcloud

import com.mediasaver.core.model.AdapterStatus
import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.error.AppError
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SoundCloudExtractorTest {
    private val server = MockWebServer()
    private lateinit var extractor: SoundCloudExtractor
    private lateinit var adapter: SoundCloudAdapter

    @Before
    fun setUp() {
        server.start()
        val http = server.scFixtureClient("soundcloud.com", "a-v2.sndcdn.com", "api-v2.soundcloud.com")
        extractor = SoundCloudExtractor(http)
        adapter = SoundCloudAdapter(http, extractor)
    }

    @After
    fun tearDown() = server.shutdown()

    private fun trackHtml(
        id: Long = 123456L,
        title: String = "Morning Nasheed",
        policy: String = "ALLOW",
        transcodingsJson: String
    ): String = """
        <html>
          <head></head>
          <body>
            <script>window.__sc_hydration = [{"hydratable":"sound","data":{"id":$id,"title":"$title","policy":"$policy","duration":185000,"artwork_url":"https://i1.sndcdn.com/artworks-abc-large.jpg","track_authorization":"authTok","user":{"username":"Qari Amina"},"media":{"transcodings":$transcodingsJson}}}];</script>
            <script crossorigin src="https://a-v2.sndcdn.com/assets/55-abc.js"></script>
          </body>
        </html>
    """.trimIndent()

    @Test
    fun `extracts progressive mp3 stream, upgrades artwork, and shares cache across adapter calls`() = runBlocking {
        val transcodings = """
            [
              {"url":"https://api-v2.soundcloud.com/media/soundcloud:tracks:123456/hls/stream/hls","preset":"aac_160k","snipped":false,"format":{"protocol":"hls","mime_type":"audio/mp4; codecs=\"mp4a.40.2\""}},
              {"url":"https://api-v2.soundcloud.com/media/soundcloud:tracks:123456/prog/stream/progressive","preset":"mp3_1_0","snipped":false,"format":{"protocol":"progressive","mime_type":"audio/mpeg"}}
            ]
        """.trimIndent()
        server.enqueue(
            MockResponse()
                .setHeader("Set-Cookie", "sc=discard; Path=/")
                .setBody(trackHtml(transcodingsJson = transcodings))
        )
        server.enqueue(
            MockResponse().setBody("""var cfg={client_id:"1234567890abcdefghijklmnop"};""")
        )
        server.enqueue(
            MockResponse().setBody("""{"url":"https://cf-media.sndcdn.com/audio.128.mp3?Expires=999"}""")
        )
        server.enqueue(
            MockResponse().setBody("""{"url":"https://playback.media-streaming.soundcloud.cloud/abc/aac_160k/playlist.m3u8?expires=999"}""")
        )

        val infoDeferred = async {
            adapter.extractMediaInfo("https://soundcloud.com/qari-amina/morning-nasheed").getOrThrow()
        }
        val info = infoDeferred.await()
        val streams = adapter.resolveStreams(info.id).getOrThrow()

        assertEquals("Morning Nasheed", info.title)
        assertEquals("Qari Amina", info.author)
        assertEquals(185, info.durationSeconds)
        assertEquals("https://i1.sndcdn.com/artworks-abc-t500x500.jpg", info.thumbnailUrl)
        assertEquals(2, streams.size)
        // Progressive MP3 is prioritized first
        assertEquals("mp3", streams.first().format)
        assertEquals("MP3 128k", streams.first().quality)
        assertEquals("https://cf-media.sndcdn.com/audio.128.mp3?Expires=999", streams.first().url)
        // HLS AAC 160k is also extracted cleanly
        assertEquals("m4a", streams.last().format)
        assertEquals("AAC 160k", streams.last().quality)
        assertEquals(160_000, streams.last().bitrate)
        assertEquals(4, server.requestCount)
    }

    @Test
    fun `extracts modern HLS-only AAC streams on soundcloud_cloud and skips abr master`() = runBlocking {
        val transcodings = """
            [
              {"url":"https://api-v2.soundcloud.com/media/soundcloud:tracks:2122276620/abr/stream/hls","preset":"abr_sq","snipped":false,"format":{"protocol":"hls","mime_type":"audio/mpegurl"}},
              {"url":"https://api-v2.soundcloud.com/media/soundcloud:tracks:2122276620/96/stream/hls","preset":"aac_96k","snipped":false,"format":{"protocol":"hls","mime_type":"audio/mp4; codecs=\"mp4a.40.2\""}},
              {"url":"https://api-v2.soundcloud.com/media/soundcloud:tracks:2122276620/160/stream/hls","preset":"aac_160k","snipped":false,"format":{"protocol":"hls","mime_type":"audio/mp4; codecs=\"mp4a.40.2\""}}
            ]
        """.trimIndent()
        server.enqueue(MockResponse().setBody(trackHtml(id = 2122276620L, title = "Honey", transcodingsJson = transcodings)))
        server.enqueue(MockResponse().setBody("""client_id="abcdef1234567890abcdef123456""""))
        server.enqueue(
            MockResponse().setBody("""{"url":"https://playback.media-streaming.soundcloud.cloud/g9/aac_160k/playlist.m3u8?expires=999"}""")
        )
        server.enqueue(
            MockResponse().setBody("""{"url":"https://playback.media-streaming.soundcloud.cloud/g9/aac_96k/playlist.m3u8?expires=999"}""")
        )

        val media = extractor.extract("xruuc/honey").getOrThrow()
        assertEquals("Honey", media.title)
        assertEquals(2, media.streams.size)
        assertEquals("AAC 160k", media.streams[0].quality)
        assertEquals("m4a", media.streams[0].format)
        assertEquals("audio/mp4", media.streams[0].mimeType)
        assertEquals(160_000, media.streams[0].bitrate)
        assertTrue(media.streams[0].url.contains("playback.media-streaming.soundcloud.cloud"))
        assertEquals("AAC 96k", media.streams[1].quality)
        assertEquals(96_000, media.streams[1].bitrate)
    }

    @Test
    fun `invalidates cached client_id and retries once on HTTP 401`() = runBlocking {
        val transcodings = """
            [
              {"url":"https://api-v2.soundcloud.com/media/soundcloud:tracks:100/160/stream/hls","preset":"aac_160k","snipped":false,"format":{"protocol":"hls","mime_type":"audio/mp4; codecs=\"mp4a.40.2\""}}
            ]
        """.trimIndent()

        // First call caches old client ID
        server.enqueue(MockResponse().setBody(trackHtml(id = 100L, transcodingsJson = transcodings)))
        server.enqueue(MockResponse().setBody("""client_id:"oldClientId1234567890abcdef""""))
        server.enqueue(MockResponse().setBody("""{"url":"https://playback.media-streaming.soundcloud.cloud/a/playlist.m3u8"}"""))
        assertTrue(extractor.extract("a/first").isSuccess)

        // Second call gets 401 with cached client ID, re-discovers fresh ID, retries and succeeds
        server.enqueue(MockResponse().setBody(trackHtml(id = 101L, transcodingsJson = transcodings)))
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setBody("""client_id:"freshClientId1234567890abcde""""))
        server.enqueue(MockResponse().setBody("""{"url":"https://playback.media-streaming.soundcloud.cloud/b/playlist.m3u8"}"""))

        val second = extractor.extract("a/second").getOrThrow()
        assertEquals("https://playback.media-streaming.soundcloud.cloud/b/playlist.m3u8", second.streams.single().url)
    }

    @Test
    fun `rejects blocked policy and tracks with only ABR master playlist`() = runBlocking {
        val abrOnly = """
            [
              {"url":"https://api-v2.soundcloud.com/media/soundcloud:tracks:123/abr/stream/hls","preset":"abr_sq","snipped":false,"format":{"protocol":"hls","mime_type":"audio/mpegurl"}}
            ]
        """.trimIndent()
        server.enqueue(MockResponse().setBody(trackHtml(policy = "BLOCK", transcodingsJson = abrOnly)))
        assertEquals(
            AppError.ExtractionFailed(PlatformId.SOUNDCLOUD),
            extractor.extract("artist/blocked").exceptionOrNull()
        )

        server.enqueue(MockResponse().setBody(trackHtml(transcodingsJson = abrOnly)))
        assertEquals(
            AppError.ExtractionFailed(PlatformId.SOUNDCLOUD),
            extractor.extract("artist/abr-only").exceptionOrNull()
        )
    }

    @Test
    fun `maps HTTP errors and runs HEAD health check`() = runBlocking {
        val emptyTrans = "[]"
        server.enqueue(MockResponse().setResponseCode(404))
        assertTrue(extractor.extract("artist/missing").exceptionOrNull() is AppError.MediaNotFound)

        server.enqueue(MockResponse().setResponseCode(429))
        assertTrue(extractor.extract("artist/rate").exceptionOrNull() is AppError.NetworkError)

        server.enqueue(MockResponse().setResponseCode(200))
        assertEquals(AdapterStatus.OPERATIONAL, adapter.healthCheck())
        server.takeRequest()
        server.takeRequest()
        server.expectScRequest("HEAD", "/")
        assertEquals("[]", emptyTrans)
    }
}
