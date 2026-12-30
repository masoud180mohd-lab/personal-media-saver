package com.mediasaver.platform.youtube

import com.mediasaver.core.domain.search.MediaSearcher
import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.SearchResultItem
import com.mediasaver.core.model.error.AppError
import com.mediasaver.platform.youtube.downloader.NewPipeDownloader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * In-app YouTube keyword searcher backed by NewPipe Extractor.
 * Returns only non-live public videos with canonical HTTPS URLs.
 */
@Singleton
class YouTubeMediaSearcher @Inject constructor(
    private val newPipeDownloader: NewPipeDownloader
) : MediaSearcher {

    private fun ensureInitialized() {
        synchronized(NewPipe::class.java) {
            val currentDownloader = runCatching { NewPipe.getDownloader() }.getOrNull()
            if (currentDownloader == null) {
                NewPipe.init(newPipeDownloader, Localization.DEFAULT, ContentCountry.DEFAULT)
            }
        }
    }

    override suspend fun search(query: String, limit: Int): Result<List<SearchResultItem>> =
        withContext(Dispatchers.IO) {
            val clampedLimit = limit.coerceIn(1, 30)
            try {
                ensureInitialized()
                val extractor = ServiceList.YouTube.getSearchExtractor(query, listOf("videos"), "")
                extractor.fetchPage()
                val searchInfo = SearchInfo.getInfo(extractor)
                val streamItems = searchInfo.relatedItems
                    .orEmpty()
                    .filterIsInstance<StreamInfoItem>()
                Result.success(mapSearchItems(streamItems, clampedLimit))
            } catch (e: CancellationException) {
                throw e
            } catch (e: SocketTimeoutException) {
                Result.failure(AppError.DownloadTimeout("https://www.youtube.com/results"))
            } catch (e: UnknownHostException) {
                Result.failure(AppError.NetworkError(cause = e))
            } catch (e: IOException) {
                Result.failure(AppError.NetworkError(cause = e))
            } catch (e: ExtractionException) {
                Result.failure(AppError.ExtractionFailed(platform = PlatformId.YOUTUBE, cause = e))
            } catch (e: Throwable) {
                Result.failure(AppError.Unknown(cause = e))
            }
        }

    internal fun mapSearchItems(items: List<StreamInfoItem>, limit: Int): List<SearchResultItem> {
        val clampedLimit = limit.coerceIn(1, 30)
        val seenIds = LinkedHashSet<String>()
        val results = ArrayList<SearchResultItem>(minOf(items.size, clampedLimit))

        for (item in items) {
            if (results.size >= clampedLimit) break
            if (item.streamType == StreamType.LIVE_STREAM ||
                item.streamType == StreamType.AUDIO_LIVE_STREAM ||
                item.duration <= 0L
            ) {
                continue
            }
            val videoId = YouTubeUrlParser.extractVideoId(item.url.orEmpty()) ?: continue
            if (!seenIds.add(videoId)) continue

            val canonicalUrl = YouTubeUrlParser.buildCanonicalWatchUrl(videoId)
            val thumbnailUrl = "https://i.ytimg.com/vi/$videoId/mqdefault.jpg"
                .ifBlank {
                    item.thumbnails
                        ?.maxByOrNull { it.width }
                        ?.url
                        ?.takeIf { it.startsWith("https://", ignoreCase = true) }
                        ?: "https://img.youtube.com/vi/$videoId/hqdefault.jpg"
                }
            val title = item.name?.trim()?.takeIf { it.isNotEmpty() } ?: "YouTube Video ($videoId)"
            val author = item.uploaderName?.trim()?.takeIf { it.isNotEmpty() }

            results.add(
                SearchResultItem(
                    id = videoId,
                    platform = PlatformId.YOUTUBE,
                    title = title,
                    author = author,
                    thumbnailUrl = thumbnailUrl,
                    durationSeconds = item.duration.toInt(),
                    url = canonicalUrl
                )
            )
        }
        return results
    }
}
