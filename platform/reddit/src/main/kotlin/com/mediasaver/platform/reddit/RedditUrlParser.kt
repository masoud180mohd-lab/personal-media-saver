package com.mediasaver.platform.reddit

import com.mediasaver.core.network.interceptor.PlatformWebDomain
import com.mediasaver.core.network.interceptor.SsrfRedirectInterceptor
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.net.URI
import java.net.URISyntaxException
import java.util.concurrent.TimeUnit

object RedditUrlParser {
    internal val pages = setOf("reddit.com", "www.reddit.com", "old.reddit.com", "m.reddit.com")
    internal val pageScope = PlatformWebDomain("reddit.com")
    internal val videoScope = PlatformWebDomain("v.redd.it")
    private val shareScope = PlatformWebDomain("reddit.com", "redd.it")
    private val postId = Regex("[A-Za-z0-9]{4,12}")
    private val name = Regex("[A-Za-z0-9_-]+")

    internal fun id(raw: String) = raw.trim().takeIf(postId::matches)?.lowercase()

    internal fun https(raw: String): HttpUrl? {
        val s = raw.trim()
        val uri = try {
            URI(s)
        } catch (_: URISyntaxException) {
            return null
        }
        if (!uri.scheme.equals("https", true) || uri.host == null || uri.rawUserInfo != null ||
            (uri.port != -1 && uri.port != 443)
        ) return null
        return s.toHttpUrlOrNull()
    }

    fun extractPostId(url: String): String? {
        val u = https(url)?.takeIf { it.host in pages } ?: return null
        val p = u.encodedPath.trimEnd('/').split('/')
        val candidate = when {
            p.size >= 3 && p[1] == "comments" -> p[2]
            p.size >= 5 && p[1] in setOf("r", "user") &&
                name.matches(p[2]) && p[3] == "comments" -> p[4]
            else -> return null
        }
        return id(candidate.removeSuffix(".json"))
    }

    fun isShortUrl(url: String): Boolean {
        val u = https(url) ?: return false
        val p = u.encodedPath.trimEnd('/').split('/')
        return when (u.host) {
            "redd.it" -> p.size == 2 && postId.matches(p[1])
            "v.redd.it" -> p.size == 2 && name.matches(p[1])
            in pages -> p.size == 5 && p[1] == "r" && name.matches(p[2]) &&
                p[3] == "s" && name.matches(p[4])
            else -> false
        }
    }

    fun isRedditUrl(url: String) = extractPostId(url) != null || isShortUrl(url)

    fun buildCanonicalPostUrl(postId: String): String =
        "https://www.reddit.com/comments/${requireNotNull(id(postId))}/"

    fun buildJsonUrl(postId: String): String =
        buildCanonicalPostUrl(postId).removeSuffix("/") + ".json?raw_json=1"

    suspend fun resolveCanonicalUrl(url: String, client: OkHttpClient): String? {
        extractPostId(url)?.let { return buildCanonicalPostUrl(it) }
        if (!isShortUrl(url)) return null

        val http = client.redditClient()
        val head = redditRequest(url.trim(), shareScope).head().build()
        suspend fun resolve(request: Request) = http.readReddit(request) {
            it.code to extractPostId(it.request.url.toString())
        }

        val first = resolve(head)
        val last = if (first.first in setOf(400, 403, 405, 501) || first.second == null) {
            resolve(head.newBuilder().get().build())
        } else first

        return last.second?.takeIf { last.first in 200..299 }?.let(::buildCanonicalPostUrl)
    }
}

internal fun redditRequest(url: String, scope: PlatformWebDomain) = Request.Builder()
    .url(url).tag(PlatformWebDomain::class.java, scope)
    .header("Accept", "application/json")
    .header("User-Agent", "android:com.mediasaver:v1.1 (Personal Media Saver)")

internal fun OkHttpClient.redditClient(): OkHttpClient = newBuilder()
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(10, TimeUnit.SECONDS)
    .callTimeout(15, TimeUnit.SECONDS)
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
                !(u.host in RedditUrlParser.pages || u.host == "redd.it" || u.host == "v.redd.it") ||
                !u.isHttps || u.port != 443 || u.username.isNotEmpty() || u.password.isNotEmpty()
            ) throw IOException("Unapproved Reddit destination")
            hop.proceed(req)
        })
    }.build()

internal suspend fun <T> OkHttpClient.readReddit(request: Request, read: (Response) -> T): T =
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
