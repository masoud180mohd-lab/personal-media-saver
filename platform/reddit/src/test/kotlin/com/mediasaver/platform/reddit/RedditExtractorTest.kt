package com.mediasaver.platform.reddit

import com.mediasaver.core.model.AdapterStatus
import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.companionAudio
import com.mediasaver.core.model.isCarousel
import com.mediasaver.core.model.error.AppError
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class RedditExtractorTest {
    private val server = MockWebServer()
    private lateinit var extractor: RedditExtractor
    private lateinit var adapter: RedditAdapter
    private val endpoint = "/comments/ab12.json?raw_json=1"

    @Before fun setUp() {
        server.start()
        val http = server.fixtureClient("www.reddit.com", "v.redd.it")
        extractor = RedditExtractor(http)
        adapter = RedditAdapter(http, extractor)
    }

    @After fun tearDown() = server.shutdown()

    private fun post(fields: String) {
        val body = """[{"data":{"children":[{"kind":"t3","data":{"id":"ab12",$fields}}]}},{"data":{"children":[]}}]"""
        server.enqueue(MockResponse().setHeader("Set-Cookie", "fixture=discard; Path=/").setBody(body))
    }

    private fun video(audio: Boolean? = null, key: String = "secure_media"): String {
        val flag = audio?.let { ""","has_audio":$it""" }.orEmpty()
        return """"$key":{"reddit_video":{"fallback_url":"https://v.redd.it/clip/DASH_720.mp4?source=fallback",
            "height":720,"duration":14$flag}}"""
    }

    @Test fun pairsFirstAvailableAudioAndSharesCache() = runBlocking {
        post(""""title":" Coast ","author":"amina","thumbnail":"self",${video()}""")
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(MockResponse())

        val info = async { adapter.extractMediaInfo("https://old.reddit.com/comments/AB12/").getOrThrow() }
        val streams = adapter.resolveStreams(" AB12 ").getOrThrow()

        assertEquals("Coast", info.await().title)
        assertEquals("u/amina", info.await().author)
        assertEquals(14, info.await().durationSeconds)
        assertNull(info.await().thumbnailUrl)
        assertEquals(2, streams.size)
        val primary = streams.first()
        assertTrue(primary.isVideoOnly)
        assertEquals("720p", primary.quality)
        val audio = requireNotNull(primary.companionAudio(streams))
        assertEquals("https://v.redd.it/clip/DASH_audio.mp4", audio.url)
        assertEquals("audio/mp4", audio.mimeType)
        server.expectRequest("GET", endpoint)
        server.expectRequest("HEAD", "/clip/DASH_AUDIO_128.mp4")
        server.expectRequest("HEAD", "/clip/DASH_audio.mp4")
        assertEquals(3, server.requestCount)
    }

    @Test fun explicitlySilentVideoSkipsProbes() = runBlocking {
        post(video(false, "media"))
        val media = extractor.extract("ab12").getOrThrow()
        assertEquals("Reddit Post ab12", media.title)
        assertTrue(media.streams.single().isProgressive)
        assertEquals(1, server.requestCount)
    }

    @Test fun triesLowBitrateAudioLast() = runBlocking {
        post(video(true))
        repeat(2) { server.enqueue(MockResponse().setResponseCode(404)) }
        server.enqueue(MockResponse())
        val streams = extractor.extract("ab12").getOrThrow().streams
        val audio = requireNotNull(streams.first().companionAudio(streams))
        assertEquals("https://v.redd.it/clip/DASH_AUDIO_64.mp4", audio.url)
        assertEquals(64000, audio.bitrate)
        assertEquals(4, server.requestCount)
    }

    @Test fun noAudioFoundStillReturnsStandaloneVideo() = runBlocking {
        post(video(true))
        repeat(3) { server.enqueue(MockResponse().setResponseCode(404)) }
        val media = extractor.extract("ab12").getOrThrow()
        assertTrue(media.streams.single().isProgressive)
        server.expectRequest("GET", endpoint)
        for (file in listOf("DASH_AUDIO_128.mp4", "DASH_audio.mp4", "DASH_AUDIO_64.mp4")) {
            server.expectRequest("HEAD", "/clip/$file")
        }
    }

    @Test fun crosspostKeepsOuterMetadataAndUsesOriginalVideo() = runBlocking {
        post(""""title":"Shared","author":"[deleted]","preview":{"images":[{"source":{
            "url":"https://preview.redd.it/cover.jpg"}}]},"crosspost_parent_list":[{${video(true)}}]""")
        server.enqueue(MockResponse())
        val media = extractor.extract("ab12").getOrThrow()
        assertEquals("Shared", media.title)
        assertNull(media.author)
        assertEquals("https://preview.redd.it/cover.jpg", media.thumbnailUrl)
        assertTrue(media.streams.first().isVideoOnly)
        assertEquals(128000, media.streams.last().bitrate)
    }

    @Test fun preservesGalleryOrderOriginalIndicesAndMimeTypes() = runBlocking {
        post(""""is_gallery":true,"gallery_data":{"items":[{"media_id":"b"},{"media_id":"bad"},{"media_id":"a"}]},
            "media_metadata":{"a":{"m":"image/gif","s":{"gif":"https://i.redd.it/a.gif"}},
            "bad":{"s":{"u":"https://i.redd.it.evil.test/other.jpg"}},
            "b":{"m":"image/png","s":{"u":"https://preview.redd.it/b.png?a=1&amp;b=2"}}}""")
        val streams = extractor.extract("ab12").getOrThrow().streams
        assertTrue(streams.isCarousel())
        assertEquals(listOf(0, 2), streams.map { it.mediaIndex })
        assertEquals(listOf("Slide 1", "Slide 3"), streams.map { it.quality })
        assertEquals(listOf("image/png", "image/gif"), streams.map { it.mimeType })
        assertEquals("https://preview.redd.it/b.png?a=1&b=2", streams.first().url)
        assertTrue(streams.all { it.url == it.thumbnailUrl })
    }

    @Test fun acceptsDirectImagesAndPreviewFallback() = runBlocking {
        val preview = """"preview":{"images":[{"source":{"url":"https://preview.redd.it/example.webp"}}]}"""
        for (key in listOf("url_overridden_by_dest", "url")) {
            post(""""$key":"https://i.redd.it/example.jpeg",$preview""")
            val media = extractor.extract("ab12").getOrThrow()
            assertEquals("image/jpeg", media.streams.single().mimeType)
            assertEquals("Original", media.streams.single().quality)
            assertEquals("https://preview.redd.it/example.webp", media.thumbnailUrl)
        }
        post(preview)
        assertEquals("webp", extractor.extract("ab12").getOrThrow().streams.single().format)
    }

    @Test fun rejectsUnsupportedPostsAndOversizedJson() = runBlocking {
        for (fields in listOf(
            """"title":"Only text","thumbnail":"default"""",
            """"url":"https://other.test/image.gif"""",
            """"media":{"reddit_video":{"fallback_url":"https://v.redd.it/clip/live.m3u8"}}""",
            """"subreddit_type":"private","url":"https://i.redd.it/a.png""""
        )) {
            post(fields)
            assertEquals(AppError.ExtractionFailed(PlatformId.REDDIT), extractor.extract("ab12").exceptionOrNull())
        }
        for (body in listOf(
            " ".repeat(4 * 1024 * 1024 + 1),
            "[".repeat(55) + "]".repeat(55),
            "[" + "0,".repeat(100_000) + "0]"
        )) {
            server.enqueue(MockResponse().setBody(body))
            assertEquals(AppError.ExtractionFailed(PlatformId.REDDIT), extractor.extract("ab12").exceptionOrNull())
        }
    }

    @Test fun mapsHttpErrorsAndUsesHeadForHealthCheck() = runBlocking {
        for (code in listOf(404, 410, 429, 503)) {
            server.enqueue(MockResponse().setResponseCode(code))
            val error = extractor.extract("ab12").exceptionOrNull()
            if (code == 404 || code == 410) assertTrue(error is AppError.MediaNotFound)
            else assertTrue(error is AppError.NetworkError)
            server.expectRequest("GET", endpoint)
        }
        server.enqueue(MockResponse())
        assertEquals(AdapterStatus.OPERATIONAL, adapter.healthCheck())
        server.expectRequest("HEAD", "/")
    }
}
