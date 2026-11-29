package com.mediasaver.platform.reddit

import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.StreamInfo
import com.mediasaver.core.model.error.AppError
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

data class RedditMedia(
    val title: String,
    val author: String?,
    val thumbnailUrl: String?,
    val durationSeconds: Int?,
    val streams: List<StreamInfo>
)

private typealias Obj = Map<*, *>
private fun Obj.obj(key: String) = this[key] as? Obj
private fun Obj.first(key: String) = (this[key] as? List<*>)?.firstOrNull() as? Obj
private fun Obj.text(key: String) = (this[key] as? String)?.trim()?.takeIf { it.isNotEmpty() }
private fun Obj.int(key: String) = this[key]?.toString()?.toIntOrNull()?.takeIf { it >= 0 }
private fun Obj.preview() = obj("preview")?.first("images")?.obj("source")?.text("url")
private fun failed() = AppError.ExtractionFailed(PlatformId.REDDIT)

@Singleton
class RedditExtractor @Inject constructor(private val okHttpClient: OkHttpClient) {
    private val client = okHttpClient.redditClient()
    private data class Assets(val streams: List<StreamInfo>, val duration: Int? = null)

    suspend fun extract(postId: String): Result<RedditMedia> {
        val id = RedditUrlParser.id(postId) ?: return Result.failure(failed())
        val request = redditRequest(RedditUrlParser.buildJsonUrl(id), RedditUrlParser.pageScope).build()
        return try {
            val post = client.readReddit(request) { response ->
                when (response.code) {
                    404, 410 -> throw AppError.MediaNotFound(RedditUrlParser.buildCanonicalPostUrl(id))
                    429, in 500..599 -> throw AppError.NetworkError(IOException("HTTP ${response.code}"))
                }
                if (!response.isSuccessful ||
                    RedditUrlParser.extractPostId(response.request.url.toString()) != id
                ) throw failed()

                val body = response.body ?: throw failed()
                if (body.source().request(4L * 1024 * 1024 + 1)) throw failed()
                val listing = (JsonReader(body.string()).root() as? List<*>)?.firstOrNull() as? Obj
                listing?.obj("data")?.first("children")?.obj("data") ?: throw failed()
            }
            if (post.text("id")?.equals(id, true) == false || !publicPost(post)) throw failed()

            val original = post.first("crosspost_parent_list")?.takeIf(::publicPost)
            // A crosspost can contain a preview of the original video. Resolve the
            // original attachments before offering that preview as a standalone image.
            val assets = attachments(post) ?: original?.let { attachments(it) }
                ?: listOfNotNull(post, original).firstNotNullOfOrNull {
                    image(it.preview())?.let { stream -> Assets(listOf(stream)) }
                } ?: throw failed()

            val cover = thumbnail(post) ?: original?.let(::thumbnail) ?: assets.streams.first().thumbnailUrl
            val author = post.text("author")?.takeUnless { it == "[deleted]" }
                ?.let { "u/${it.removePrefix("u/")}" }
            Result.success(
                RedditMedia(
                    post.text("title") ?: "Reddit Post $id", author, cover,
                    assets.duration, assets.streams
                )
            )
        } catch (e: AppError) {
            Result.failure(e)
        } catch (e: IOException) {
            Result.failure(AppError.NetworkError(e))
        } catch (e: IllegalArgumentException) {
            Result.failure(failed())
        }
    }

    private suspend fun attachments(post: Obj): Assets? {
        for (key in listOf("secure_media", "media")) {
            val video = post.obj(key)?.obj("reddit_video") ?: continue
            val url = mediaUrl(video.text("fallback_url"))?.takeIf {
                it.host == "v.redd.it" && it.pathSegments.size >= 2 &&
                    it.pathSegments.last().isNotEmpty() && !it.pathSegments.last().endsWith(".m3u8", true)
            } ?: continue

            val audio = if (video["has_audio"] == false) null else companion(url)
            val primary = StreamInfo(
                url = url.toString(),
                quality = video.int("height")?.let { "${it}p" } ?: "MP4",
                format = "mp4", mimeType = "video/mp4", isVideoOnly = audio != null
            )
            return Assets(listOfNotNull(primary, audio), video.int("duration"))
        }

        if (post["is_gallery"] == true) {
            val items = post.obj("gallery_data")?.get("items") as? List<*>
            val metadata = post.obj("media_metadata")
            val slides = items.orEmpty().mapIndexedNotNull { index, item ->
                val entry = metadata?.get((item as? Obj)?.text("media_id")) as? Obj
                val source = entry?.obj("s") ?: return@mapIndexedNotNull null
                image(source.text("u"), entry.text("m"), index)
                    ?: image(source.text("gif"), "image/gif", index)
            }
            if (slides.isNotEmpty()) return Assets(slides)
        }

        val single = image(post.text("url_overridden_by_dest")) ?: image(post.text("url"))
        return single?.let { Assets(listOf(it)) }
    }

    private suspend fun companion(video: HttpUrl): StreamInfo? {
        for ((name, bitrate) in AUDIO) {
            val url = video.resolve(name) ?: continue
            val request = redditRequest(url.toString(), RedditUrlParser.videoScope).head().build()
            val found = try {
                client.readReddit(request) {
                    it.code == 200 && !it.request.url.pathSegments.last().endsWith(".m3u8", true)
                }
            } catch (_: IOException) {
                false
            }
            if (found) return StreamInfo(
                url = url.toString(), quality = "Audio", format = "m4a",
                mimeType = "audio/mp4", isAudioOnly = true, bitrate = bitrate, codec = "mp4a"
            )
        }
        return null
    }

    private fun image(raw: String?, mime: String? = null, index: Int? = null): StreamInfo? {
        val url = mediaUrl(raw)?.takeIf { it.host in IMAGE_HOSTS } ?: return null
        val ext = url.pathSegments.last().substringAfterLast('.', "").lowercase()
        if (ext == "m3u8") return null
        val format = sequenceOf(
            url.queryParameter("format"), ext, mime?.substringAfter('/'), url.queryParameter("auto")
        ).mapNotNull { FORMATS[it?.lowercase()] }.firstOrNull() ?: return null

        return StreamInfo(
            url = url.toString(), quality = index?.let { "Slide ${it + 1}" } ?: "Original",
            format = format, mimeType = if (format == "jpg") "image/jpeg" else "image/$format",
            mediaIndex = index, thumbnailUrl = url.toString()
        )
    }

    private companion object {
        val IMAGE_HOSTS = setOf("i.redd.it", "preview.redd.it")
        val THUMB_HOSTS = IMAGE_HOSTS + setOf("a.thumbs.redditmedia.com", "b.thumbs.redditmedia.com")
        val FORMATS = mapOf(
            "jpg" to "jpg", "jpeg" to "jpg", "pjpg" to "jpg",
            "png" to "png", "webp" to "webp", "gif" to "gif"
        )
        val AUDIO = listOf(
            "DASH_AUDIO_128.mp4" to 128_000,
            "DASH_audio.mp4" to null,
            "DASH_AUDIO_64.mp4" to 64_000
        )

        fun publicPost(post: Obj) = post["subreddit_type"] != "private" && post["removed_by_category"] == null
        fun mediaUrl(raw: String?) = raw?.replace("&amp;", "&")?.let(RedditUrlParser::https)
        fun thumbnail(post: Obj) = sequenceOf(post.preview(), post.text("thumbnail")).mapNotNull(::mediaUrl)
            .firstOrNull { it.host in THUMB_HOSTS && !it.encodedPath.endsWith(".m3u8", true) }?.toString()
    }
}

private class JsonReader(private val input: String) {
    private var pos = 0
    private var nodes = 0

    fun root(): Any? {
        val root = value(0)
        space()
        if (pos != input.length) invalid()
        return root
    }

    private fun invalid(): Nothing = throw IllegalArgumentException("Invalid Reddit JSON")

    private fun space() {
        while (pos < input.length && input[pos] in " \t\r\n") pos++
    }

    private fun take(c: Char): Boolean {
        if (input.getOrNull(pos) != c) return false
        pos++
        return true
    }

    private fun value(depth: Int): Any? {
        if (++nodes > 100_000) invalid()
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
                    else -> append(when (val escape = input.getOrNull(pos++)) {
                        '"', '\\', '/' -> escape!!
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
                    })
                }
            }
            invalid()
        }
    }

    private companion object {
        val NUMBER = Regex("""-?(?:0|[1-9][0-9]*+)(?:\.[0-9]++)?(?:[eE][+-]?[0-9]++)?""")
    }
}
