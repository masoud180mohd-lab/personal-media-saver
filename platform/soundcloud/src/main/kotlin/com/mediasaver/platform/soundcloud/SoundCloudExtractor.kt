package com.mediasaver.platform.soundcloud

import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.StreamInfo
import com.mediasaver.core.model.error.AppError
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

data class SoundCloudMedia(
    val id: String,
    val title: String,
    val author: String?,
    val thumbnailUrl: String?,
    val durationSeconds: Int?,
    val streams: List<StreamInfo>
)

private typealias ScObj = Map<*, *>

private fun ScObj.obj(key: String) = this[key] as? ScObj
private fun ScObj.list(key: String) = this[key] as? List<*>
private fun ScObj.text(key: String) = (this[key] as? String)?.trim()?.takeIf { it.isNotEmpty() }
private fun ScObj.long(key: String) = this[key]?.toString()?.toLongOrNull()?.takeIf { it >= 0L }

private fun failed() = AppError.ExtractionFailed(PlatformId.SOUNDCLOUD)

@Singleton
class SoundCloudExtractor @Inject constructor(
    private val okHttpClient: OkHttpClient
) {
    private val client = okHttpClient.soundCloudClient()

    suspend fun extract(trackPathOrUrl: String): Result<SoundCloudMedia> {
        val canonicalUrl = if (trackPathOrUrl.startsWith("https://", ignoreCase = true)) {
            SoundCloudUrlParser.extractTrackPath(trackPathOrUrl)
                ?.let(SoundCloudUrlParser::buildCanonicalTrackUrl)
        } else {
            SoundCloudUrlParser.buildCanonicalTrackUrl(trackPathOrUrl)
                .takeIf { SoundCloudUrlParser.extractTrackPath(it) != null }
        } ?: return Result.failure(failed())

        return try {
            val html = client.readSoundCloud(
                soundCloudRequest(canonicalUrl, SoundCloudUrlParser.pageScope, "text/html").build()
            ) { response ->
                when (response.code) {
                    404, 410 -> throw AppError.MediaNotFound(canonicalUrl)
                    429, in 500..599 -> throw AppError.NetworkError(IOException("HTTP ${response.code}"))
                }
                if (!response.isSuccessful) throw failed()
                val body = response.body ?: throw failed()
                if (body.source().request(MAX_HTML_BYTES + 1L)) throw failed()
                body.string()
            }

            val hydrationJson = extractHydrationJson(html) ?: throw failed()
            val hydration = (SoundCloudJsonReader(hydrationJson).root() as? List<*>) ?: throw failed()
            val soundEntry = hydration
                .asSequence()
                .mapNotNull { it as? ScObj }
                .firstOrNull { it.text("hydratable") == "sound" }
                ?.obj("data") ?: throw failed()

            val policy = soundEntry.text("policy")?.uppercase()
            if (policy == "BLOCK") throw failed()

            val trackId = soundEntry.text("id")
                ?: soundEntry.long("id")?.toString()
                ?: throw failed()
            val title = soundEntry.text("title") ?: "SoundCloud Track $trackId"
            val author = soundEntry.obj("user")?.text("username")
            val durationSeconds = soundEntry.long("duration")?.let { (it / 1000L).toInt().coerceAtLeast(0) }
            val thumbnailUrl = sanitizeArtworkUrl(
                soundEntry.text("artwork_url") ?: soundEntry.obj("user")?.text("avatar_url")
            )
            val trackAuth = soundEntry.text("track_authorization")

            val transcodings = soundEntry.obj("media")?.list("transcodings")
                ?.mapNotNull { it as? ScObj }
                .orEmpty()
                .filter { tc ->
                    val protocol = tc.obj("format")?.text("protocol")?.lowercase()
                    protocol == "progressive"
                }
                .sortedWith(
                    compareByDescending<ScObj> {
                        val mime = it.obj("format")?.text("mime_type")?.lowercase().orEmpty()
                        mime.startsWith("audio/mpeg")
                    }.thenByDescending {
                        val mime = it.obj("format")?.text("mime_type")?.lowercase().orEmpty()
                        mime.startsWith("audio/mp4")
                    }
                )

            if (transcodings.isEmpty()) throw failed()

            val clientId = discoverPublicClientId(html) ?: throw failed()

            val streams = mutableListOf<StreamInfo>()
            for (tc in transcodings) {
                val rawTcUrl = tc.text("url") ?: continue
                val tcHttpUrl = SoundCloudUrlParser.https(rawTcUrl)?.takeIf {
                    it.host.equals(SoundCloudUrlParser.apiHost, ignoreCase = true)
                } ?: continue

                val resolvedStreamUrl = resolveProgressiveStreamUrl(
                    transcodingUrl = tcHttpUrl.toString(),
                    clientId = clientId,
                    trackAuthorization = trackAuth
                ) ?: continue

                val rawMime = tc.obj("format")?.text("mime_type")?.substringBefore(';')?.trim()?.lowercase()
                val (format, mimeType, label) = mapAudioFormat(rawMime, resolvedStreamUrl)
                streams.add(
                    StreamInfo(
                        url = resolvedStreamUrl,
                        quality = label,
                        format = format,
                        mimeType = mimeType,
                        isVideoOnly = false,
                        isAudioOnly = true,
                        bitrate = if (format == "mp3") 128_000 else null,
                        thumbnailUrl = thumbnailUrl
                    )
                )
            }

            if (streams.isEmpty()) throw failed()

            Result.success(
                SoundCloudMedia(
                    id = trackId,
                    title = title,
                    author = author,
                    thumbnailUrl = thumbnailUrl,
                    durationSeconds = durationSeconds,
                    streams = streams
                )
            )
        } catch (e: AppError) {
            Result.failure(e)
        } catch (e: IOException) {
            Result.failure(AppError.NetworkError(e))
        } catch (_: IllegalArgumentException) {
            Result.failure(failed())
        }
    }

    private suspend fun discoverPublicClientId(html: String): String? {
        INLINE_CLIENT_ID_REGEX.find(html)?.groupValues?.getOrNull(1)?.let { return it }

        val scriptUrls = SCRIPT_ASSET_REGEX.findAll(html)
            .mapNotNull { match ->
                SoundCloudUrlParser.https(match.groupValues[1])?.takeIf {
                    it.host.equals("a-v2.sndcdn.com", ignoreCase = true)
                }?.toString()
            }
            .distinct()
            .toList()
            .asReversed()
            .take(MAX_ASSET_SCRIPTS)

        for (scriptUrl in scriptUrls) {
            val found = try {
                client.readSoundCloud(
                    soundCloudRequest(scriptUrl, SoundCloudUrlParser.cdnScope, "application/javascript,*/*").build()
                ) { response ->
                    if (!response.isSuccessful) return@readSoundCloud null
                    val body = response.body ?: return@readSoundCloud null
                    if (body.source().request(MAX_SCRIPT_BYTES + 1L)) return@readSoundCloud null
                    val js = body.string()
                    SCRIPT_CLIENT_ID_REGEX.find(js)?.groupValues?.getOrNull(1)
                        ?: INLINE_CLIENT_ID_REGEX.find(js)?.groupValues?.getOrNull(1)
                }
            } catch (_: IOException) {
                null
            }
            if (!found.isNullOrBlank()) return found
        }
        return null
    }

    private suspend fun resolveProgressiveStreamUrl(
        transcodingUrl: String,
        clientId: String,
        trackAuthorization: String?
    ): String? {
        val builtUrl = transcodingUrl.toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("client_id", clientId)
            ?.apply {
                if (!trackAuthorization.isNullOrBlank()) {
                    addQueryParameter("track_authorization", trackAuthorization)
                }
            }
            ?.build()
            ?: return null

        return try {
            client.readSoundCloud(
                soundCloudRequest(builtUrl.toString(), SoundCloudUrlParser.pageScope, "application/json").build()
            ) { response ->
                when (response.code) {
                    429, in 500..599 -> throw AppError.NetworkError(IOException("HTTP ${response.code}"))
                }
                if (!response.isSuccessful) return@readSoundCloud null
                val body = response.body ?: return@readSoundCloud null
                if (body.source().request(MAX_API_JSON_BYTES + 1L)) return@readSoundCloud null
                val obj = SoundCloudJsonReader(body.string()).root() as? ScObj ?: return@readSoundCloud null
                val rawMediaUrl = obj.text("url") ?: return@readSoundCloud null
                SoundCloudUrlParser.https(rawMediaUrl)?.takeIf {
                    SoundCloudUrlParser.isApprovedCdnHost(it.host) &&
                        !it.encodedPath.endsWith(".m3u8", ignoreCase = true)
                }?.toString()
            }
        } catch (e: AppError) {
            throw e
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun mapAudioFormat(rawMime: String?, url: String): Triple<String, String, String> {
        val cleanPath = url.substringBefore('?').lowercase()
        return when {
            rawMime == "audio/mpeg" || cleanPath.endsWith(".mp3") ->
                Triple("mp3", "audio/mpeg", "MP3 Audio")
            rawMime == "audio/mp4" || rawMime == "audio/aac" || cleanPath.endsWith(".m4a") ->
                Triple("m4a", "audio/mp4", "AAC Audio")
            rawMime == "audio/ogg" || cleanPath.endsWith(".ogg") || cleanPath.endsWith(".opus") ->
                Triple("ogg", "audio/ogg", "OGG Audio")
            else -> Triple("mp3", "audio/mpeg", "Audio")
        }
    }

    private fun sanitizeArtworkUrl(raw: String?): String? {
        val upgraded = raw?.trim()?.replace("-large.", "-t500x500.") ?: return null
        return SoundCloudUrlParser.https(upgraded)
            ?.takeIf { SoundCloudUrlParser.isApprovedCdnHost(it.host) }
            ?.toString()
    }

    companion object {
        private const val MAX_HTML_BYTES = 4L * 1024L * 1024L
        private const val MAX_SCRIPT_BYTES = 4L * 1024L * 1024L
        private const val MAX_API_JSON_BYTES = 1L * 1024L * 1024L
        private const val MAX_ASSET_SCRIPTS = 5

        private val SCRIPT_ASSET_REGEX = Regex(
            """<script[^>]+src=["'](https://a-v2\.sndcdn\.com/assets/[^"']+\.js)["']""",
            RegexOption.IGNORE_CASE
        )
        private val SCRIPT_CLIENT_ID_REGEX = Regex("""client_id\s*:\s*["']([A-Za-z0-9]{20,64})["']""")
        private val INLINE_CLIENT_ID_REGEX = Regex("""client_id=([A-Za-z0-9]{20,64})""")

        internal fun extractHydrationJson(html: String): String? {
            val marker = "window.__sc_hydration"
            val markerIdx = html.indexOf(marker)
            if (markerIdx < 0) return null
            val start = html.indexOf('[', startIndex = markerIdx)
            if (start < 0) return null

            var depth = 0
            var inString = false
            var escaped = false
            for (i in start until html.length) {
                val ch = html[i]
                if (inString) {
                    if (escaped) {
                        escaped = false
                    } else if (ch == '\\') {
                        escaped = true
                    } else if (ch == '"') {
                        inString = false
                    }
                } else {
                    when (ch) {
                        '"' -> inString = true
                        '[' -> depth++
                        ']' -> {
                            depth--
                            if (depth == 0) {
                                return html.substring(start, i + 1)
                            }
                        }
                    }
                }
            }
            return null
        }
    }
}

private class SoundCloudJsonReader(private val input: String) {
    private var pos = 0
    private var nodes = 0

    fun root(): Any? {
        val result = value(0)
        space()
        if (pos != input.length) invalid()
        return result
    }

    private fun invalid(): Nothing = throw IllegalArgumentException("Invalid SoundCloud JSON")

    private fun space() {
        while (pos < input.length && input[pos] in " \t\r\n") pos++
    }

    private fun take(c: Char): Boolean {
        if (input.getOrNull(pos) != c) return false
        pos++
        return true
    }

    private fun value(depth: Int): Any? {
        if (++nodes > 120_000) invalid()
        space()
        return when (input.getOrNull(pos)) {
            '{' -> {
                if (depth >= 48) invalid()
                pos++
                val map = mutableMapOf<String, Any?>()
                space()
                if (take('}')) return map
                do {
                    space()
                    val key = string()
                    space()
                    if (!take(':') || map.containsKey(key)) invalid()
                    map[key] = value(depth + 1)
                    space()
                } while (take(','))
                if (!take('}')) invalid()
                map
            }
            '[' -> {
                if (depth >= 48) invalid()
                pos++
                val list = mutableListOf<Any?>()
                space()
                if (take(']')) return list
                do {
                    list.add(value(depth + 1))
                    space()
                } while (take(','))
                if (!take(']')) invalid()
                list
            }
            '"' -> string()
            't' -> literal("true", true)
            'f' -> literal("false", false)
            'n' -> literal("null", null)
            else -> {
                val number = NUMBER.matchAt(input, pos) ?: invalid()
                pos = number.range.last + 1
                number.value.toLongOrNull() ?: number.value.toDoubleOrNull() ?: invalid()
            }
        }
    }

    private fun literal(word: String, result: Boolean?): Boolean? {
        if (!input.startsWith(word, pos)) invalid()
        pos += word.length
        return result
    }

    private fun string(): String {
        if (!take('"')) invalid()
        return buildString {
            while (pos < input.length) {
                val c = input[pos++]
                when {
                    c == '"' -> return@buildString
                    c < ' ' -> invalid()
                    c != '\\' -> append(c)
                    else -> append(
                        when (val escape = input.getOrNull(pos++)) {
                            '"', '\\', '/' -> escape
                            'b' -> '\b'
                            'f' -> '\u000c'
                            'n' -> '\n'
                            'r' -> '\r'
                            't' -> '\t'
                            'u' -> {
                                var unit = 0
                                repeat(4) {
                                    val digit = input.getOrNull(pos++)?.digitToIntOrNull(16) ?: invalid()
                                    unit = unit * 16 + digit
                                }
                                unit.toChar()
                            }
                            else -> invalid()
                        }
                    )
                }
            }
            invalid()
        }
    }

    private companion object {
        val NUMBER = Regex("""-?(?:0|[1-9][0-9]*+)(?:\.[0-9]++)?(?:[eE][+-]?[0-9]++)?""")
    }
}
