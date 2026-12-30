package com.mediasaver.platform.soundcloud

import com.mediasaver.core.network.interceptor.PlatformWebDomain
import kotlinx.coroutines.runBlocking
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.util.concurrent.TimeUnit

internal fun MockWebServer.scFixtureClient(vararg hosts: String): OkHttpClient =
    OkHttpClient.Builder().cookieJar(object : CookieJar {
        override fun loadForRequest(url: HttpUrl): List<Cookie> = error("Unexpected cookie read")
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = error("Unexpected cookie write")
    }).addInterceptor { chain ->
        val req = chain.request()
        check(req.url.isHttps && req.url.port == 443 && req.url.host in hosts)
        check(req.tag(PlatformWebDomain::class.java)?.accepts(req.url.host) == true)
        val local = url("/").newBuilder()
            .encodedPath(req.url.encodedPath)
            .encodedQuery(req.url.encodedQuery)
            .build()
        chain.proceed(req.newBuilder().url(local).build()).newBuilder().request(req).build()
    }.build()

internal fun MockWebServer.expectScRequest(method: String, pathPrefix: String) {
    val req = requireNotNull(takeRequest(2, TimeUnit.SECONDS)) { "Expected $method $pathPrefix" }
    assertEquals(method, req.method)
    assertTrue("Expected path starting with $pathPrefix, got ${req.path}", req.path.orEmpty().startsWith(pathPrefix))
    assertNull(req.getHeader("Cookie"))
    assertNull(req.getHeader("Authorization"))
}

class SoundCloudUrlParserTest {

    @Test
    fun `normalizes direct track URLs without network calls`() = runBlocking {
        val noNetClient = OkHttpClient.Builder().addInterceptor { error("Unexpected request") }.build()
        for (url in listOf(
            "https://soundcloud.com/artist-1/track_name",
            "https://www.soundcloud.com/artist-1/track_name/",
            "https://m.soundcloud.com/artist-1/track_name?si=sharetoken"
        )) {
            assertTrue(url, SoundCloudUrlParser.isSoundCloudUrl(url))
            assertFalse(url, SoundCloudUrlParser.isShortUrl(url))
            assertEquals("artist-1/track_name", SoundCloudUrlParser.extractTrackPath(url))
            assertEquals(
                "https://soundcloud.com/artist-1/track_name",
                SoundCloudUrlParser.resolveCanonicalUrl(url, noNetClient)
            )
        }
    }

    @Test
    fun `resolves short on_soundcloud_com links and falls back to GET on 405`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val client = server.scFixtureClient("on.soundcloud.com", "soundcloud.com")
            server.enqueue(MockResponse().setResponseCode(405))
            server.enqueue(
                MockResponse().setResponseCode(302)
                    .addHeader("Location", "https://soundcloud.com/sheikh/khutba-1")
            )
            server.enqueue(MockResponse().setResponseCode(200))

            assertTrue(SoundCloudUrlParser.isShortUrl("https://on.soundcloud.com/AbCd12"))
            val resolved = SoundCloudUrlParser.resolveCanonicalUrl("https://on.soundcloud.com/AbCd12", client)
            assertEquals("https://soundcloud.com/sheikh/khutba-1", resolved)
            server.expectScRequest("HEAD", "/AbCd12")
            server.expectScRequest("GET", "/AbCd12")
            server.expectScRequest("GET", "/sheikh/khutba-1")
        }
    }

    @Test
    fun `rejects spoofed hosts, reserved pages, credentials, and non-https URLs`() {
        for (bad in listOf(
            "",
            "http://soundcloud.com/artist/track",
            "https://soundcloud.com.evil.test/artist/track",
            "https://user@soundcloud.com/artist/track",
            "https://soundcloud.com:8443/artist/track",
            "https://soundcloud.com/discover/sets",
            "https://soundcloud.com/search/sounds",
            "https://soundcloud.com/only-one-segment",
            "https://soundcloud.com/artist/sets/album-name"
        )) {
            assertFalse(bad, SoundCloudUrlParser.isSoundCloudUrl(bad))
        }
    }

    @Test
    fun `blocks unapproved redirect destinations`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val client = server.scFixtureClient("on.soundcloud.com")
            for (target in listOf(
                "https://127.0.0.1/artist/track",
                "https://evil.example/artist/track",
                "https://user@soundcloud.com/artist/track"
            )) {
                server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", target))
                try {
                    SoundCloudUrlParser.resolveCanonicalUrl("https://on.soundcloud.com/AbCd12", client)
                    fail("Should reject $target")
                } catch (_: IOException) {
                    server.expectScRequest("HEAD", "/AbCd12")
                }
            }
        }
    }
}
