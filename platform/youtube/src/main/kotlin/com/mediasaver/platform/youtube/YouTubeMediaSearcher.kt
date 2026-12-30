package com.mediasaver.platform.youtube

import com.mediasaver.core.domain.search.MediaSearcher
import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.SearchFilter
import com.mediasaver.core.model.SearchPage
import com.mediasaver.core.model.SearchResultItem
import com.mediasaver.core.model.error.AppError
import com.mediasaver.platform.youtube.downloader.NewPipeDownloader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * In-app YouTube keyword searcher backed by NewPipe Extractor.
 * Supports duration/playlist filters, opaque continuation pagination, and canonical HTTPS URLs.
 */
@Singleton
class YouTubeMediaSearcher @Inject constructor(
    private val newPipeDownloader: NewPipeDownloader
) : MediaSearcher {

    private data class ContinuationCursor(
        val query: String,
        val filter: SearchFilter,
        val nextPage: Page
    )

    private val cursorCache = object : LinkedHashMap<String, ContinuationCursor>(
        MAX_CURSOR_CACHE_SIZE,
        0.75f,
        true
    ) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ContinuationCursor>?): Boolean =
            size > MAX_CURSOR_CACHE_SIZE
    }

    private fun ensureInitialized() {
        synchronized(NewPipe::class.java) {
            val currentDownloader = runCatching { NewPipe.getDownloader() }.getOrNull()
            if (currentDownloader == null) {
                NewPipe.init(newPipeDownloader, Localization.DEFAULT, ContentCountry.DEFAULT)
            }
        }
    }

    override suspend fun search(query: String, limit: Int): Result<List<SearchResultItem>> =
        searchPage(query = query, filter = SearchFilter.ALL, pageToken = null, limit = limit)
            .map { it.items }

    override suspend fun searchPage(
        query: String,
        filter: SearchFilter,
        pageToken: String?,
        limit: Int
    ): Result<SearchPage> = withContext(Dispatchers.IO) {
        val clampedLimit = limit.coerceIn(1, 30)
        try {
            ensureInitialized()
            val contentFilters = contentFiltersFor(filter)
            val extractor = ServiceList.YouTube.getSearchExtractor(query, contentFilters, "")

            val collected = LinkedHashMap<String, SearchResultItem>()
            var nextPage: Page?

            if (pageToken == null) {
                extractor.fetchPage()
                val searchInfo = SearchInfo.getInfo(extractor)
                appendMappedItems(
                    target = collected,
                    rawItems = searchInfo.relatedItems.orEmpty(),
                    filter = filter,
                    limit = clampedLimit
                )
                nextPage = searchInfo.nextPage
            } else {
                val cursor = synchronized(cursorCache) { cursorCache[pageToken] }
                if (cursor == null || cursor.filter != filter || !cursor.query.equals(query, ignoreCase = true)) {
                    return@withContext Result.success(SearchPage(emptyList(), null))
                }
                val pageInfo = extractor.getPage(cursor.nextPage)
                appendMappedItems(
                    target = collected,
                    rawItems = pageInfo.items.orEmpty(),
                    filter = filter,
                    limit = clampedLimit
                )
                nextPage = pageInfo.nextPage
            }

            // For duration filters (SHORT/LONG), walk up to 2 extra continuation pages when few items matched.
            if (filter == SearchFilter.SHORT || filter == SearchFilter.LONG) {
                val targetMinCount = minOf(clampedLimit, 8)
                var extraPages = 0
                while (collected.size < targetMinCount && nextPage != null && extraPages < MAX_AUTO_FOLLOW_PAGES) {
                    val current = nextPage
                    val more = extractor.getPage(current)
                    val before = collected.size
                    appendMappedItems(
                        target = collected,
                        rawItems = more.items.orEmpty(),
                        filter = filter,
                        limit = clampedLimit
                    )
                    extraPages++
                    val following = more.nextPage
                    if (following == null || following == current || (more.items.isNullOrEmpty() && collected.size == before)) {
                        nextPage = null
                        break
                    }
                    nextPage = following
                }
            }

            val nextToken = nextPage?.let { page ->
                UUID.randomUUID().toString().also { token ->
                    synchronized(cursorCache) {
                        cursorCache[token] = ContinuationCursor(query, filter, page)
                    }
                }
            }
            Result.success(SearchPage(items = collected.values.toList(), nextPageToken = nextToken))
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

    internal fun appendMappedItems(
        target: LinkedHashMap<String, SearchResultItem>,
        rawItems: List<InfoItem>,
        filter: SearchFilter,
        limit: Int
    ) {
        val clampedLimit = limit.coerceIn(1, 30)
        val mapped = if (filter == SearchFilter.PLAYLIST) {
            mapPlaylistItems(rawItems.filterIsInstance<PlaylistInfoItem>(), clampedLimit)
        } else {
            filterByDuration(
                mapSearchItems(rawItems.filterIsInstance<StreamInfoItem>(), Int.MAX_VALUE),
                filter
            )
        }
        for (item in mapped) {
            if (target.size >= clampedLimit) break
            target.putIfAbsent(item.id, item)
        }
    }

    internal fun mapSearchItems(items: List<StreamInfoItem>, limit: Int): List<SearchResultItem> {
        val effectiveLimit = limit.coerceAtLeast(1)
        val seenIds = LinkedHashSet<String>()
        val results = ArrayList<SearchResultItem>(minOf(items.size, effectiveLimit))

        for (item in items) {
            if (results.size >= effectiveLimit) break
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

    internal fun mapPlaylistItems(items: List<PlaylistInfoItem>, limit: Int): List<SearchResultItem> {
        val effectiveLimit = limit.coerceAtLeast(1)
        val seenIds = LinkedHashSet<String>()
        val results = ArrayList<SearchResultItem>(minOf(items.size, effectiveLimit))

        for (item in items) {
            if (results.size >= effectiveLimit) break
            val playlistId = YouTubeUrlParser.extractPlaylistId(item.url.orEmpty()) ?: continue
            if (!seenIds.add(playlistId)) continue

            val canonicalUrl = YouTubeUrlParser.buildCanonicalPlaylistUrl(playlistId)
            val thumbnailUrl = item.thumbnails
                ?.sortedBy { it.width }
                ?.firstOrNull { it.width >= 320 && it.url.startsWith("https://", ignoreCase = true) }
                ?.url
                ?: item.thumbnails
                    ?.maxByOrNull { it.width }
                    ?.url
                    ?.takeIf { it.startsWith("https://", ignoreCase = true) }
            val title = item.name?.trim()?.takeIf { it.isNotEmpty() } ?: "YouTube Playlist ($playlistId)"
            val author = item.uploaderName?.trim()?.takeIf { it.isNotEmpty() }
            val count = item.streamCount.takeIf { it > 0L }?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt()

            results.add(
                SearchResultItem(
                    id = playlistId,
                    platform = PlatformId.YOUTUBE,
                    title = title,
                    author = author,
                    thumbnailUrl = thumbnailUrl,
                    durationSeconds = null,
                    url = canonicalUrl,
                    isPlaylist = true,
                    itemCount = count
                )
            )
        }
        return results
    }

    companion object {
        const val SHORT_MAX_SECONDS = 240
        const val LONG_MIN_SECONDS = 1200
        private const val MAX_CURSOR_CACHE_SIZE = 16
        private const val MAX_AUTO_FOLLOW_PAGES = 2

        internal fun contentFiltersFor(filter: SearchFilter): List<String> = when (filter) {
            SearchFilter.PLAYLIST -> listOf("playlists")
            SearchFilter.ALL, SearchFilter.SHORT, SearchFilter.LONG -> listOf("videos")
        }

        internal fun filterByDuration(
            items: List<SearchResultItem>,
            filter: SearchFilter
        ): List<SearchResultItem> = when (filter) {
            SearchFilter.ALL, SearchFilter.PLAYLIST -> items
            SearchFilter.SHORT -> items.filter { (it.durationSeconds ?: 0) in 1..SHORT_MAX_SECONDS }
            SearchFilter.LONG -> items.filter { (it.durationSeconds ?: 0) >= LONG_MIN_SECONDS }
        }
    }
}
