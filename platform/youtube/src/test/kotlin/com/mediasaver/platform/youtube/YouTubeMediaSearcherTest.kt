package com.mediasaver.platform.youtube

import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.SearchFilter
import com.mediasaver.core.model.SearchResultItem
import com.mediasaver.platform.youtube.downloader.NewPipeDownloader
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType

class YouTubeMediaSearcherTest {

    private val searcher = YouTubeMediaSearcher(NewPipeDownloader(OkHttpClient()))

    private fun sampleItem(id: String, durationSeconds: Int) = SearchResultItem(
        id = id,
        platform = PlatformId.YOUTUBE,
        title = "Video $id",
        author = "Channel",
        durationSeconds = durationSeconds,
        url = "https://www.youtube.com/watch?v=$id"
    )

    @Test
    fun `contentFiltersFor maps playlist filter separately from video filters`() {
        assertEquals(listOf("videos"), YouTubeMediaSearcher.contentFiltersFor(SearchFilter.ALL))
        assertEquals(listOf("videos"), YouTubeMediaSearcher.contentFiltersFor(SearchFilter.SHORT))
        assertEquals(listOf("videos"), YouTubeMediaSearcher.contentFiltersFor(SearchFilter.LONG))
        assertEquals(listOf("playlists"), YouTubeMediaSearcher.contentFiltersFor(SearchFilter.PLAYLIST))
    }

    @Test
    fun `filterByDuration enforces short under 4m and long over 20m boundaries`() {
        val items = listOf(
            sampleItem("s1", 60),
            sampleItem("s2", 240),
            sampleItem("m1", 241),
            sampleItem("m2", 1199),
            sampleItem("l1", 1200),
            sampleItem("l2", 3600)
        )

        assertEquals(listOf("s1", "s2"), YouTubeMediaSearcher.filterByDuration(items, SearchFilter.SHORT).map { it.id })
        assertEquals(listOf("l1", "l2"), YouTubeMediaSearcher.filterByDuration(items, SearchFilter.LONG).map { it.id })
        assertEquals(6, YouTubeMediaSearcher.filterByDuration(items, SearchFilter.ALL).size)
    }

    @Test
    fun `mapSearchItems skips live streams and duplicates`() {
        val live = StreamInfoItem(0, "https://www.youtube.com/watch?v=live1234567", "Live", StreamType.LIVE_STREAM)
        val valid1 = StreamInfoItem(0, "https://www.youtube.com/watch?v=jNQXAC9IVRw", "Me at the zoo", StreamType.VIDEO_STREAM).apply {
            duration = 19L
            uploaderName = "jawed"
        }
        val dup = StreamInfoItem(0, "https://www.youtube.com/watch?v=jNQXAC9IVRw", "Me at the zoo dup", StreamType.VIDEO_STREAM).apply {
            duration = 19L
        }

        val mapped = searcher.mapSearchItems(listOf(live, valid1, dup), limit = 10)
        assertEquals(1, mapped.size)
        assertEquals("jNQXAC9IVRw", mapped.single().id)
        assertEquals("https://i.ytimg.com/vi/jNQXAC9IVRw/mqdefault.jpg", mapped.single().thumbnailUrl)
        assertEquals(19, mapped.single().durationSeconds)
    }

    @Test
    fun `mapPlaylistItems maps valid playlists with canonical URL and count`() {
        val playlist = PlaylistInfoItem(
            0,
            "https://www.youtube.com/playlist?list=PLtest1234567890",
            "Kotlin Course"
        ).apply {
            uploaderName = "Instructor"
            streamCount = 24L
            thumbnails = listOf(Image("https://i.ytimg.com/vi/abc/hqdefault.jpg", 360, 480, Image.ResolutionLevel.MEDIUM))
        }
        val invalid = PlaylistInfoItem(0, "https://example.com/not-a-playlist", "Bad")

        val mapped = searcher.mapPlaylistItems(listOf(playlist, invalid), limit = 10)
        assertEquals(1, mapped.size)
        assertTrue(mapped.single().isPlaylist)
        assertEquals(24, mapped.single().itemCount)
        assertEquals("https://www.youtube.com/playlist?list=PLtest1234567890", mapped.single().url)
    }
}
