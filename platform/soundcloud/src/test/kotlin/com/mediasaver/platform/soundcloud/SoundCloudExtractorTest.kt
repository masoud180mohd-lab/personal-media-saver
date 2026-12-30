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
        includeProgressive: Boolean = true
    ): String {
        val transcodings = if (includeProgressive) {
            """
            [
              {"url":"https://api-v2.soundcloud.com/media/soundcloud:tracks:$id/hls/stream/hls","format":{"protocol":"hls","mime_type":"audio/mpeg"}},
              {"url":"https://api-v2.soundcloud.com/media/soundcloud:tracks:$id/prog/stream/progressive","format":{"protocol":"progressive","mime_type":"audio/mpeg"}}
            ]
            """.trimIndent()
        } else {
            """
            [
              {"url":"https://api-v2.soundcloud.com/media/soundcloud:tracks:$id/hls/stream/hls","format":{"protocol":"hls","mime_type":"audio/mpeg"}}
            ]
            """.trimIndent()
        }
        return """
            <html>
              <head></head>
              <body>
                <script>window.__sc_hydration = [{"hydratable":"sound","data":{"id":$id,"title":"$title","policy":"$policy","duration":185000,"artwork_url":"https://i1.sndcdn.com/artworks-abc-large.jpg","track_authorization":"authTok","user":{"username":"Qari Amina"},"media":{"transcodings":$transcodings}}}];</script>
                <script crossorigin src="https://a-v2.sndcdn.com/assets/50-abc.js"></script>
              </body>
            </html>
        """.trimIndent()
    }

    @Test
    fun `extracts progressive mp3 stream, upgrades artwork, and shares cache across adapter calls`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setHeader("Set-Cookie", "sc=discard; Path=/")
                .setBody(trackHtml())
        )
        server.enqueue(
            MockResponse().setBody("""var cfg={client_id:"1234567890abcdefghijklmnop"};""")
        )
        server.enqueue(
            MockResponse().setBody("""{"url":"https://cf-media.sndcdn.com/audio.128.mp3?Expires=999"}""")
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
        assertEquals(1, streams.size)
        assertTrue(streams.single().isAudioOnly)
        assertEquals("mp3", streams.single().format)
        assertEquals("audio/mpeg", streams.single().mimeType)
        assertEquals("https://cf-media.sndcdn.com/audio.128.mp3?Expires=999", streams.single().url)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `rejects blocked policy and tracks with only HLS transcodings`() = runBlocking {
        server.enqueue(MockResponse().setBody(trackHtml(policy = "BLOCK")))
        assertEquals(
            AppError.ExtractionFailed(PlatformId.SOUNDCLOUD),
            extractor.extract("artist/blocked").exceptionOrNull()
        )

        server.enqueue(MockResponse().setBody(trackHtml(includeProgressive = false)))
        assertEquals(
            AppError.ExtractionFailed(PlatformId.SOUNDCLOUD),
            extractor.extract("artist/hls-only").exceptionOrNull()
        )
    }

    @Test
    fun `maps HTTP errors and runs HEAD health check`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404))
        assertTrue(extractor.extract("artist/missing").exceptionOrNull() is AppError.MediaNotFound)

        server.enqueue(MockResponse().setResponseCode(429))
        assertTrue(extractor.extract("artist/rate").exceptionOrNull() is AppError.NetworkError)

        server.enqueue(MockResponse().setResponseCode(200))
        assertEquals(AdapterStatus.OPERATIONAL, adapter.healthCheck())
        server.takeRequest()
        server.takeRequest()
        server.expectScRequest("HEAD", "/")
    }
}
