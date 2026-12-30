package com.mediasaver.platform.soundcloud

import com.mediasaver.core.network.interceptor.PlatformWebDomain
import com.mediasaver.core.network.interceptor.SsrfRedirectInterceptor
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Authenticator
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.URI
import java.net.URISyntaxException
import java.util.concurrent.TimeUnit

object SoundCloudUrlParser {
    internal val pageHosts = setOf("soundcloud.com", "www.soundcloud.com", "m.soundcloud.com")
    internal val shortHost = "on.soundcloud.com"
    internal val apiHost = "api-v2.soundcloud.com"
    internal val assetHosts = setOf("a-v2.sndcdn.com", "i1.sndcdn.com", "cf-media.sndcdn.com")

    internal val pageScope = PlatformWebDomain("soundcloud.com")
    internal val cdnScope = PlatformWebDomain("soundcloud.com", "sndcdn.com", "soundcloud.cloud")

    private val segmentRegex = Regex("[A-Za-z0-9._-]{1,120}")
    private val shortTokenRegex = Regex("[A-Za-z0-9_-]{3,48}")
    private val reservedFirstSegments = setOf(
        "discover", "stream", "search", "you", "settings", "upload", "pages",
        "terms-of-use", "messages", "notifications", "people", "charts",
        "stations", "popular", "explore", "signin", "signup", "pro", "jobs",
        "press", "mobile", "apps", "imprint", "privacy"
    )

    internal fun https(raw: String): HttpUrl? {
        val trimmed = raw.trim()
        val uri = try {
            URI(trimmed)
        } catch (_: URISyntaxException) {
            return null
        }
        if (!uri.scheme.equals("https", true) || uri.host == null || uri.rawUserInfo != null ||
            (uri.port != -1 && uri.port != 443)
        ) return null
        return trimmed.toHttpUrlOrNull()
    }

    internal fun isApprovedCdnHost(host: String): Boolean {
        val lower = host.lowercase()
        return lower == "sndcdn.com" || lower.endsWith(".sndcdn.com") ||
            lower == "soundcloud.cloud" || lower.endsWith(".soundcloud.cloud")
    }

    internal fun isApprovedDestination(host: String): Boolean {
        val lower = host.lowercase()
        return lower in pageHosts || lower == shortHost || lower == apiHost || isApprovedCdnHost(lower)
    }

    fun extractTrackPath(url: String): String? {
        val u = https(url)?.takeIf { it.host.lowercase() in pageHosts } ?: return null
        val segments = u.encodedPath.trim('/').split('/').filter { it.isNotEmpty() }
        if (segments.size != 2) return null
        val user = segments[0]
        val track = segments[1]
        if (user.lowercase() in reservedFirstSegments) return null
        if (user.startsWith(".") || track.startsWith(".")) return null
        if (!segmentRegex.matches(user) || !segmentRegex.matches(track)) return null
        return "$user/$track"
    }

    fun isShortUrl(url: String): Boolean {
        val u = https(url)?.takeIf { it.host.equals(shortHost, ignoreCase = true) } ?: return false
        val segments = u.encodedPath.trim('/').split('/').filter { it.isNotEmpty() }
        return segments.size == 1 && shortTokenRegex.matches(segments[0])
    }

    fun isSoundCloudUrl(url: String): Boolean = extractTrackPath(url) != null || isShortUrl(url)

    fun buildCanonicalTrackUrl(trackPath: String): String {
        val normalized = trackPath.trim('/')
        return "https://soundcloud.com/$normalized"
    }

    suspend fun resolveCanonicalUrl(url: String, client: OkHttpClient): String? {
        extractTrackPath(url)?.let { return buildCanonicalTrackUrl(it) }
        if (!isShortUrl(url)) return null

        val http = client.soundCloudClient()
        val head = soundCloudRequest(url.trim(), pageScope).head().build()
        suspend fun resolve(request: Request) = http.readSoundCloud(request) {
            it.code to extractTrackPath(it.request.url.toString())
        }

        val first = resolve(head)
        val last = if (first.first in setOf(400, 403, 405, 501) || first.second == null) {
            resolve(head.newBuilder().get().build())
        } else {
            first
        }
        return last.second?.takeIf { last.first in 200..299 }?.let(::buildCanonicalTrackUrl)
    }
}

internal fun soundCloudRequest(url: String, scope: PlatformWebDomain, accept: String = "text/html,application/json"): Request.Builder =
    Request.Builder()
        .url(url)
        .tag(PlatformWebDomain::class.java, scope)
        .header("Accept", accept)
        .header("Accept-Language", "en-US,en;q=0.9")
        .header(
            "User-Agent",
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        )

internal fun OkHttpClient.soundCloudClient(): OkHttpClient = newBuilder()
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(12, TimeUnit.SECONDS)
    .callTimeout(20, TimeUnit.SECONDS)
    .retryOnConnectionFailure(false)
    .cookieJar(CookieJar.NO_COOKIES)
    .cache(null)
    .authenticator(Authenticator.NONE)
    .proxyAuthenticator(Authenticator.NONE)
    .followRedirects(false)
    .followSslRedirects(false)
    .apply {
        val chain = interceptors()
        val guard = chain.filterIsInstance<SsrfRedirectInterceptor>().firstOrNull()
            ?: SsrfRedirectInterceptor()
        chain.removeAll { it is SsrfRedirectInterceptor }
        chain.add(0, guard)
        chain.add(1, Interceptor { hop ->
            val req = hop.request()
            val u = req.url
            if (req.tag(PlatformWebDomain::class.java)?.accepts(u.host) != true ||
                !SoundCloudUrlParser.isApprovedDestination(u.host) ||
                !u.isHttps || u.port != 443 || u.username.isNotEmpty() || u.password.isNotEmpty()
            ) {
                throw IOException("Unapproved SoundCloud destination")
            }
            hop.proceed(req)
        })
    }.build()

internal suspend fun <T> OkHttpClient.readSoundCloud(request: Request, read: (Response) -> T): T =
    suspendCancellableCoroutine { continuation ->
        val call = newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) =
                continuation.resumeWith(Result.failure(e))

            override fun onResponse(call: Call, response: Response) {
                val value = try {
                    Result.success(response.use(read))
                } catch (e: Exception) {
                    Result.failure(e)
                }
                continuation.resumeWith(value)
            }
        })
    }
