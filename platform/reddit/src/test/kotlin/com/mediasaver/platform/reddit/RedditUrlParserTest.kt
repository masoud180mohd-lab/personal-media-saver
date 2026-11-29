package com.mediasaver.platform.reddit

import com.mediasaver.core.network.interceptor.PlatformWebDomain
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.concurrent.TimeUnit

// Map approved requests to the fixture server after the production per-hop checks.
internal fun MockWebServer.fixtureClient(vararg hosts: String): OkHttpClient =
    OkHttpClient.Builder().cookieJar(object : CookieJar {
        override fun loadForRequest(url: HttpUrl): List<Cookie> = error("Unexpected cookie read")
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = error("Unexpected cookie write")
    }).addInterceptor { chain ->
        val req = chain.request()
        check(req.url.isHttps && req.url.port == 443 && req.url.host in hosts)
        check(req.tag(PlatformWebDomain::class.java)?.accepts(req.url.host) == true)
        val local = url("/").newBuilder().encodedPath(req.url.encodedPath)
            .encodedQuery(req.url.encodedQuery).build()
        chain.proceed(req.newBuilder().url(local).build()).newBuilder().request(req).build()
    }.build()

internal fun MockWebServer.expectRequest(method: String, path: String) {
    val req = requireNotNull(takeRequest(2, TimeUnit.SECONDS)) { "Expected $method $path" }
    assertEquals(method, req.method)
    assertEquals(path, req.path)
    assertEquals("application/json", req.getHeader("Accept"))
    assertFalse(req.getHeader("User-Agent").isNullOrBlank())
    assertNull(req.getHeader("Cookie"))
    assertNull(req.getHeader("Authorization"))
}

class RedditUrlParserTest {
    private val parser = RedditUrlParser

    @Test fun directPostFormsNormalizeWithoutNetwork() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { error("Unexpected request") }.build()
        for (url in listOf(
            " https://www.reddit.com/r/test/comments/AB12/a_title/ ",
            "https://old.reddit.com/r/abc/comments/ab12/#comments",
            "https://m.reddit.com/r/abc/comments/ab12",
            "https://www.reddit.com/comments/ab12/",
            "https://www.reddit.com/user/user-1/comments/ab12/title?ref=share"
        )) {
            assertTrue(url, parser.isRedditUrl(url))
            assertFalse(url, parser.isShortUrl(url))
            assertEquals("ab12", parser.extractPostId(url))
            assertEquals("https://www.reddit.com/comments/ab12/", parser.resolveCanonicalUrl(url, client))
        }
        assertEquals("https://www.reddit.com/comments/ab12.json?raw_json=1", parser.buildJsonUrl(" AB12 "))
    }

    @Test fun resolvesAllThreeShortFormsAndFallsBackToGet() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val client = server.fixtureClient("redd.it", "www.reddit.com", "v.redd.it")
            for ((url, headOnly) in listOf(
                "https://redd.it/ab12" to true,
                "https://www.reddit.com/r/test/s/Share9" to false,
                "https://v.redd.it/video77" to true
            )) {
                assertTrue(parser.isShortUrl(url))
                assertNull(parser.extractPostId(url))
                if (!headOnly) server.enqueue(MockResponse().setResponseCode(405))
                server.enqueue(
                    MockResponse().setResponseCode(302)
                        .addHeader("Location", "https://www.reddit.com/r/test/comments/ab12/title/")
                )
                server.enqueue(MockResponse())

                assertEquals(parser.buildCanonicalPostUrl("ab12"), parser.resolveCanonicalUrl(url, client))
                val path = requireNotNull(RedditUrlParser.https(url)).encodedPath
                server.expectRequest("HEAD", path)
                if (!headOnly) server.expectRequest("GET", path)
                server.expectRequest(if (headOnly) "HEAD" else "GET", "/r/test/comments/ab12/title/")
            }
        }
    }

    @Test fun rejectsSpoofedHostsCredentialsAndInvalidIds() {
        for (url in listOf(
            "", "http://redd.it/ab12", "https://redd.it/abc",
            "https://www.reddit.com/comments/abcdefghijklm", "https://redd.it.evil.test/ab12",
            "https://reddit.com.evil.test/comments/ab12", "https://user@www.reddit.com/comments/ab12",
            "https://127.0.0.1/comments/ab12", "https://m.reddit.com:8443/comments/ab12",
            "https://reddit.com/comments/ab_12", "https://v.redd.it/id/DASH_720.mp4"
        )) {
            assertFalse(url, parser.isRedditUrl(url))
        }
    }

    @Test fun validatesEveryRedirectBeforeSendingIt() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val client = server.fixtureClient("redd.it")
            for (target in listOf(
                "https://127.0.0.1/comments/ab12",
                "https://notapproved.reddit.com/comments/ab12",
                "https://user@www.reddit.com/comments/ab12",
                "https://www.reddit.com:8443/comments/ab12"
            )) {
                server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", target))
                try {
                    parser.resolveCanonicalUrl("https://redd.it/ab12", client)
                    fail("Unapproved redirect")
                } catch (_: IOException) {
                    server.expectRequest("HEAD", "/ab12")
                }
            }
            assertEquals(4, server.requestCount)
        }
    }
}
