package com.mediasaver.feature.home

import com.mediasaver.core.common.PlatformDetector
import com.mediasaver.core.model.MediaInfo
import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.PlaylistItem
import com.mediasaver.core.model.StreamInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], qualifiers = "w411dp-h915dp")
class HomeUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `default HomeUiState has empty input and unknown platform`() {
        val state = HomeUiState()
        assertEquals("", state.urlInput)
        assertEquals(PlatformId.UNKNOWN, state.detectedPlatform)
        assertFalse(state.isExtracting)
        assertNull(state.mediaInfo)
        assertTrue(state.availableStreams.isEmpty())
        assertNull(state.selectedStream)
    }

    @Test
    fun `platform detector correctly identifies supported domains for home input`() {
        assertEquals(PlatformId.YOUTUBE, PlatformDetector.detect("https://www.youtube.com/watch?v=123"))
        assertEquals(PlatformId.TIKTOK, PlatformDetector.detect("https://www.tiktok.com/@user/video/123"))
        assertEquals(PlatformId.INSTAGRAM, PlatformDetector.detect("https://www.instagram.com/p/123/"))
        assertEquals(PlatformId.WHATSAPP, PlatformDetector.detect("whatsapp://status"))
        assertEquals(PlatformId.UNKNOWN, PlatformDetector.detect("https://example.com/video"))
    }

    @Test
    fun `HomeUiState copy with media updates streams and selected stream`() {
        val stream1 = StreamInfo(url = "https://stream1", quality = "720p", format = "mp4")
        val stream2 = StreamInfo(url = "https://stream2", quality = "1080p", format = "mp4")
        val media = MediaInfo(
            id = "test_id",
            platform = PlatformId.YOUTUBE,
            title = "Test Video",
            sourceUrl = "https://youtube.com/watch?v=test"
        )

        val state = HomeUiState(
            urlInput = "https://youtube.com/watch?v=test",
            detectedPlatform = PlatformId.YOUTUBE,
            mediaInfo = media,
            availableStreams = listOf(stream1, stream2),
            selectedStream = stream1
        )

        assertEquals("Test Video", state.mediaInfo?.title)
        assertEquals(2, state.availableStreams.size)
        assertEquals("720p", state.selectedStream?.quality)
    }

    @Test
    fun `HomeScreenContent displays empty state correctly`() {
        composeTestRule.setContent {
            HomeScreenContent(
                uiState = HomeUiState(),
                snackbarHostState = SnackbarHostState(),
                onUrlChange = {},
                onProcessUrl = {},
                onPaste = {},
                onSelectStream = {},
                onStartDownload = {},
                onStartBatchDownload = {}
            )
        }

        composeTestRule.onNodeWithText("Save Media").assertIsDisplayed()
        composeTestRule.onNodeWithText("Fetch").assertIsNotEnabled()
    }

    @Test
    fun `HomeScreenContent enables fetch button when url is entered`() {
        val enteredUrl = androidx.compose.runtime.mutableStateOf("")
        composeTestRule.setContent {
            HomeScreenContent(
                uiState = HomeUiState(urlInput = enteredUrl.value),
                snackbarHostState = SnackbarHostState(),
                onUrlChange = { enteredUrl.value = it },
                onProcessUrl = {},
                onPaste = {},
                onSelectStream = {},
                onStartDownload = {},
                onStartBatchDownload = {}
            )
        }

        composeTestRule.onNode(hasSetTextAction()).performTextInput("https://www.youtube.com/watch?v=fixture")
        composeTestRule.onNodeWithText("Fetch").assertIsEnabled()
    }
    
    @Test
    fun `HomeScreenContent displays media preview when mediaInfo is present`() {
        val stream = StreamInfo(url = "https://stream1", quality = "1080p", format = "mp4")
        val media = MediaInfo(
            id = "1",
            platform = PlatformId.YOUTUBE,
            title = "Awesome Video Title",
            sourceUrl = "https://test"
        )

        composeTestRule.setContent {
            HomeScreenContent(
                uiState = HomeUiState(
                    urlInput = "https://test",
                    detectedPlatform = PlatformId.YOUTUBE,
                    mediaInfo = media,
                    availableStreams = listOf(stream),
                    selectedStream = stream
                ),
                snackbarHostState = SnackbarHostState(),
                onUrlChange = {},
                onProcessUrl = {},
                onPaste = {},
                onSelectStream = {},
                onStartDownload = {},
                onStartBatchDownload = {}
            )
        }

        composeTestRule.onNodeWithText("Awesome Video Title").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Download").performScrollTo().assertIsDisplayed().assertIsEnabled()
    }

    @Test
    fun `HomeScreenContent does not show legacy Login CTA when error mentions Login or Settings`() {
        val message = "Please check Settings or Login status later."
        composeTestRule.setContent {
            HomeScreenContent(
                uiState = HomeUiState(errorMessage = message),
                snackbarHostState = SnackbarHostState(),
                onUrlChange = {},
                onProcessUrl = {},
                onPaste = {},
                onSelectStream = {},
                onStartDownload = {},
                onStartBatchDownload = {}
            )
        }

        composeTestRule.onNodeWithText(message).assertIsDisplayed()
        composeTestRule.onNodeWithText("Open Settings / Login").assertDoesNotExist()
    }
    @Test fun `metadata without resolved streams keeps download disabled`() {
        composeTestRule.setContent {
            HomeScreenContent(uiState = HomeUiState(mediaInfo = MediaInfo("failed", PlatformId.INSTAGRAM, "Preview",
                sourceUrl = "https://instagram.com/reel/failed"), errorMessage = "No playable video"),
                snackbarHostState = SnackbarHostState(), onUrlChange = {}, onProcessUrl = {}, onPaste = {},
                onSelectStream = {}, onStartDownload = {}, onStartBatchDownload = {})
        }
        composeTestRule.onNodeWithText("No playable video").assertExists()
        composeTestRule.onNodeWithText("Download").assertIsNotEnabled()
    }

    @Test
    fun `HomeScreenContent renders playlist selection items and Download Selected button`() {
        val items = listOf(
            PlaylistItem("vid11111111", "Intro Video", "Course Author", durationSeconds = 95, url = "https://www.youtube.com/watch?v=vid11111111"),
            PlaylistItem("vid22222222", "Deep Dive", "Course Author", durationSeconds = 210, url = "https://www.youtube.com/watch?v=vid22222222")
        )
        val playlistMedia = MediaInfo(
            id = "PLui12345678",
            platform = PlatformId.YOUTUBE,
            title = "Android Architecture Series",
            sourceUrl = "https://www.youtube.com/playlist?list=PLui12345678",
            playlistItems = items
        )

        composeTestRule.setContent {
            HomeScreenContent(
                uiState = HomeUiState(
                    urlInput = playlistMedia.sourceUrl,
                    detectedPlatform = PlatformId.YOUTUBE,
                    mediaInfo = playlistMedia,
                    selectedPlaylistVideoIds = setOf("vid11111111", "vid22222222"),
                    playlistQuality = "720p"
                ),
                snackbarHostState = SnackbarHostState(),
                onUrlChange = {},
                onProcessUrl = {},
                onPaste = {},
                onSelectStream = {},
                onStartDownload = {},
                onStartBatchDownload = {}
            )
        }

        composeTestRule.onNodeWithText("2 of 2 selected").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("1. Intro Video").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("2. Deep Dive").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Download Selected (2)").performScrollTo().assertIsDisplayed().assertIsEnabled()
    }

    @Test
    fun `HomeScreenContent paginates and filters large playlists cleanly`() {
        val items = (1..60).map { index ->
            val id = "vid%08d".format(index)
            PlaylistItem(
                videoId = id,
                title = "Video $index",
                author = "Channel",
                durationSeconds = 120,
                url = "https://www.youtube.com/watch?v=$id"
            )
        }
        val playlistMedia = MediaInfo(
            id = "PLlarge123456",
            platform = PlatformId.YOUTUBE,
            title = "Large Playlist",
            sourceUrl = "https://www.youtube.com/playlist?list=PLlarge123456",
            playlistItems = items,
            totalPlaylistCount = 60
        )

        composeTestRule.setContent {
            HomeScreenContent(
                uiState = HomeUiState(
                    urlInput = playlistMedia.sourceUrl,
                    detectedPlatform = PlatformId.YOUTUBE,
                    mediaInfo = playlistMedia,
                    selectedPlaylistVideoIds = items.mapTo(linkedSetOf()) { it.videoId },
                    playlistQuality = "720p"
                ),
                snackbarHostState = SnackbarHostState(),
                onUrlChange = {},
                onProcessUrl = {},
                onPaste = {},
                onSelectStream = {},
                onStartDownload = {},
                onStartBatchDownload = {}
            )
        }

        composeTestRule.onNodeWithText("Download Selected (60)").performScrollTo().assertIsDisplayed().assertIsEnabled()
        composeTestRule.onNodeWithText("60 of 60 selected").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Showing 50 of 60 videos").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("60. Video 60").assertDoesNotExist()

        composeTestRule.onNodeWithText("Show 10 More").performScrollTo().performClick()
        composeTestRule.onNodeWithText("60. Video 60").performScrollTo().assertIsDisplayed()

        composeTestRule.onAllNodes(hasSetTextAction())[1].performScrollTo().performTextInput("59")
        composeTestRule.onNodeWithText("59. Video 59").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `HomeScreenContent displays clipboard banner and dispatches accept and dismiss`() {
        var accepted = false
        var dismissed = false
        val suggestedUrl = "https://www.youtube.com/watch?v=jNQXAC9IVRw"

        composeTestRule.setContent {
            HomeScreenContent(
                uiState = HomeUiState(
                    clipboardSuggestionUrl = suggestedUrl,
                    clipboardSuggestionPlatform = PlatformId.YOUTUBE
                ),
                snackbarHostState = SnackbarHostState(),
                onUrlChange = {},
                onProcessUrl = {},
                onPaste = {},
                onSelectStream = {},
                onStartDownload = {},
                onStartBatchDownload = {},
                onAcceptClipboardSuggestion = { accepted = true },
                onDismissClipboardSuggestion = { dismissed = true }
            )
        }

        composeTestRule.onNodeWithText("YouTube link copied").assertIsDisplayed()
        composeTestRule.onNodeWithText(suggestedUrl).assertIsDisplayed()
        composeTestRule.onNodeWithText("Paste & Fetch").performClick()
        assertTrue(accepted)

        composeTestRule.onNodeWithContentDescription("Close").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun `HomeScreenContent switches to Search mode for keywords and shows Song and Google Web chips`() {
        var songSearchClicked = false
        var webSearchClicked = false

        composeTestRule.setContent {
            HomeScreenContent(
                uiState = HomeUiState(urlInput = "Surah Al-Fatihah"),
                snackbarHostState = SnackbarHostState(),
                onUrlChange = {},
                onProcessUrl = {},
                onPaste = {},
                onSelectStream = {},
                onStartDownload = {},
                onStartBatchDownload = {},
                onSongSearch = { songSearchClicked = true },
                onWebSearch = { webSearchClicked = true }
            )
        }

        composeTestRule.onNodeWithText("Search").assertIsDisplayed().assertIsEnabled()
        composeTestRule.onNodeWithText("Song Search").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithText("Search on Google").assertIsDisplayed().performClick()
        assertTrue(songSearchClicked)
        assertTrue(webSearchClicked)
    }

    @Test
    fun `HomeScreenContent renders search results and dispatches selection`() {
        val sample = com.mediasaver.core.model.SearchResultItem(
            id = "jNQXAC9IVRw",
            platform = PlatformId.YOUTUBE,
            title = "Me at the zoo",
            author = "jawed",
            durationSeconds = 19,
            url = "https://www.youtube.com/watch?v=jNQXAC9IVRw"
        )
        var selected: com.mediasaver.core.model.SearchResultItem? = null

        composeTestRule.setContent {
            HomeScreenContent(
                uiState = HomeUiState(
                    urlInput = "zoo",
                    searchResults = listOf(sample)
                ),
                snackbarHostState = SnackbarHostState(),
                onUrlChange = {},
                onProcessUrl = {},
                onPaste = {},
                onSelectStream = {},
                onStartDownload = {},
                onStartBatchDownload = {},
                onSelectSearchResult = { selected = it }
            )
        }

        composeTestRule.onNodeWithText("Search Results").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("1 found").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Me at the zoo").performScrollTo().performClick()
        assertEquals(sample, selected)
    }

    @Test
    fun `HomeScreenContent dispatches onPlaySearchResult and onPlayPreview`() {
        val sample = com.mediasaver.core.model.SearchResultItem(
            id = "jNQXAC9IVRw",
            platform = PlatformId.YOUTUBE,
            title = "Me at the zoo",
            author = "jawed",
            durationSeconds = 19,
            url = "https://www.youtube.com/watch?v=jNQXAC9IVRw"
        )
        var playedItem: com.mediasaver.core.model.SearchResultItem? = null

        composeTestRule.setContent {
            HomeScreenContent(
                uiState = HomeUiState(
                    urlInput = "zoo",
                    searchResults = listOf(sample)
                ),
                snackbarHostState = SnackbarHostState(),
                onUrlChange = {},
                onProcessUrl = {},
                onPaste = {},
                onSelectStream = {},
                onStartDownload = {},
                onStartBatchDownload = {},
                onPlaySearchResult = { playedItem = it }
            )
        }

        composeTestRule.onNodeWithContentDescription("Watch Preview").performScrollTo().performClick()
        assertEquals(sample, playedItem)
    }

    @Test
    fun `HomeScreenContent shows Watch Preview button on playable MediaPreview`() {
        val stream = StreamInfo(url = "https://cdn.example/360.mp4", quality = "360p", format = "mp4", mimeType = "video/mp4")
        val media = MediaInfo(
            id = "1",
            platform = PlatformId.YOUTUBE,
            title = "Previewable Video",
            sourceUrl = "https://www.youtube.com/watch?v=1"
        )
        var previewClicked = false

        composeTestRule.setContent {
            HomeScreenContent(
                uiState = HomeUiState(
                    urlInput = media.sourceUrl,
                    detectedPlatform = PlatformId.YOUTUBE,
                    mediaInfo = media,
                    availableStreams = listOf(stream),
                    selectedStream = stream
                ),
                snackbarHostState = SnackbarHostState(),
                onUrlChange = {},
                onProcessUrl = {},
                onPaste = {},
                onSelectStream = {},
                onStartDownload = {},
                onStartBatchDownload = {},
                onPlayPreview = { previewClicked = true }
            )
        }

        composeTestRule.onNodeWithText("Watch Preview").performScrollTo().assertIsDisplayed().performClick()
        assertTrue(previewClicked)
    }

    @Test
    fun `HomeScreenContent displays search filters, load more, recent searches, playlist badge and continue card`() {
        val playlistItem = com.mediasaver.core.model.SearchResultItem(
            id = "PLdemo123456",
            platform = PlatformId.YOUTUBE,
            title = "Arabic Grammar Course",
            author = "Academy",
            url = "https://www.youtube.com/playlist?list=PLdemo123456",
            isPlaylist = true,
            itemCount = 14
        )
        var selectedFilter: com.mediasaver.core.model.SearchFilter? = null
        var loadMoreClicked = false

        composeTestRule.setContent {
            HomeScreenContent(
                uiState = HomeUiState(
                    urlInput = "arabic",
                    searchFilter = com.mediasaver.core.model.SearchFilter.PLAYLIST,
                    searchResults = listOf(playlistItem),
                    nextSearchPageToken = "tok_next"
                ),
                snackbarHostState = SnackbarHostState(),
                onUrlChange = {},
                onProcessUrl = {},
                onPaste = {},
                onSelectStream = {},
                onStartDownload = {},
                onStartBatchDownload = {},
                onSelectSearchFilter = { selectedFilter = it },
                onLoadMoreSearch = { loadMoreClicked = true }
            )
        }

        composeTestRule.onNodeWithText("Short <4m").performScrollTo().performClick()
        assertEquals(com.mediasaver.core.model.SearchFilter.SHORT, selectedFilter)
        composeTestRule.onNodeWithText("Playlist • 14 videos").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Watch Preview").assertDoesNotExist()
        composeTestRule.onNodeWithText("Load More").performScrollTo().performClick()
        assertTrue(loadMoreClicked)
    }

    @Test
    fun `HomeScreenContent displays recent searches and continue watching card when idle`() {
        val task = com.mediasaver.core.model.DownloadTask(
            id = "saved_1",
            url = "https://www.youtube.com/watch?v=abc",
            platform = PlatformId.YOUTUBE,
            mediaId = "abc",
            title = "Evening Lecture",
            status = com.mediasaver.core.model.DownloadStatus.COMPLETED,
            durationSeconds = 600,
            filePath = "/storage/lecture.mp4"
        )
        var resumedTask: com.mediasaver.core.model.DownloadTask? = null
        var clickedRecent: String? = null

        composeTestRule.setContent {
            HomeScreenContent(
                uiState = HomeUiState(recentSearches = listOf("Tafsir", "Swahili Nasheed")),
                snackbarHostState = SnackbarHostState(),
                onUrlChange = {},
                onProcessUrl = {},
                onPaste = {},
                onSelectStream = {},
                onStartDownload = {},
                onStartBatchDownload = {},
                onSelectRecentSearch = { clickedRecent = it },
                continueItem = task to 120_000L,
                onResumeContinue = { resumedTask = it }
            )
        }

        composeTestRule.onNodeWithText("Continue Watching").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Evening Lecture").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Resume").performScrollTo().performClick()
        assertEquals(task, resumedTask)

        composeTestRule.onNodeWithText("Recent Searches").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Tafsir").performScrollTo().performClick()
        assertEquals("Tafsir", clickedRecent)
    }
}
