package com.mediasaver.platform.soundcloud

import com.mediasaver.core.domain.platform.PlatformAdapter
import com.mediasaver.core.model.AdapterStatus
import com.mediasaver.core.model.MediaInfo
import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.StreamInfo
import com.mediasaver.core.model.error.AppError
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SoundCloudAdapter @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val soundCloudExtractor: SoundCloudExtractor
) : PlatformAdapter {
    override val platformId = PlatformId.SOUNDCLOUD
    override val platformName = "SoundCloud"
    private val http = okHttpClient.soundCloudClient()

    private data class Cached(val timeNanos: Long, val canonicalUrl: String, val media: SoundCloudMedia)

    private val cache = LinkedHashMap<String, Cached>(24, 0.75f, true)
    private val trackIdToKey = LinkedHashMap<String, String>(24, 0.75f, true)
    private val locks = Array(24) { Mutex() }

    override fun canHandle(url: String): Boolean = SoundCloudUrlParser.isSoundCloudUrl(url)

    private suspend fun detailsByPath(trackPath: String): Result<SoundCloudMedia> {
        val key = trackPath.trim('/').lowercase()
        val canonicalUrl = SoundCloudUrlParser.buildCanonicalTrackUrl(trackPath)
        return locks[(key.hashCode() and Int.MAX_VALUE) % locks.size].withLock {
            val hit = synchronized(cache) {
                pruneExpiredLocked()
                cache[key]
            }
            if (hit != null) return@withLock Result.success(hit.media)

            soundCloudExtractor.extract(canonicalUrl).onSuccess { media ->
                synchronized(cache) {
                    val now = System.nanoTime()
                    cache[key] = Cached(now, canonicalUrl, media)
                    trackIdToKey[media.id] = key
                    trimCacheLocked()
                }
            }
        }
    }

    override suspend fun extractMediaInfo(url: String): Result<MediaInfo> {
        val canonical = try {
            SoundCloudUrlParser.resolveCanonicalUrl(url, okHttpClient)
        } catch (e: IOException) {
            return Result.failure(AppError.NetworkError(e))
        } ?: return Result.failure(AppError.ExtractionFailed(platformId))

        val trackPath = SoundCloudUrlParser.extractTrackPath(canonical)
            ?: return Result.failure(AppError.ExtractionFailed(platformId))

        return detailsByPath(trackPath).map { media ->
            MediaInfo(
                id = trackPath,
                platform = platformId,
                title = media.title,
                author = media.author,
                thumbnailUrl = media.thumbnailUrl,
                durationSeconds = media.durationSeconds,
                sourceUrl = canonical
            )
        }
    }

    override suspend fun resolveStreams(mediaId: String): Result<List<StreamInfo>> {
        val resolvedPath = synchronized(cache) {
            pruneExpiredLocked()
            trackIdToKey[mediaId]
        } ?: SoundCloudUrlParser.extractTrackPath(mediaId)
            ?: mediaId.takeIf { SoundCloudUrlParser.extractTrackPath("https://soundcloud.com/$it") != null }
            ?: return Result.failure(AppError.ExtractionFailed(platformId))

        return detailsByPath(resolvedPath).map { it.streams }
    }

    override suspend fun healthCheck(): AdapterStatus = try {
        val request = soundCloudRequest("https://soundcloud.com/", SoundCloudUrlParser.pageScope).head().build()
        http.readSoundCloud(request) { response ->
            if (response.isSuccessful) AdapterStatus.OPERATIONAL else AdapterStatus.DEGRADED
        }
    } catch (_: IOException) {
        AdapterStatus.BROKEN
    }

    private fun pruneExpiredLocked() {
        val now = System.nanoTime()
        cache.entries.removeAll { now - it.value.timeNanos >= CACHE_TTL_NANOS }
        trackIdToKey.entries.removeAll { !cache.containsKey(it.value) }
    }

    private fun trimCacheLocked() {
        while (cache.size > MAX_CACHE_ENTRIES) {
            val eldestKey = cache.keys.firstOrNull() ?: break
            cache.remove(eldestKey)
            trackIdToKey.entries.removeAll { it.value == eldestKey }
        }
    }

    private companion object {
        const val CACHE_TTL_NANOS = 30_000_000_000L
        const val MAX_CACHE_ENTRIES = 24
    }
}
