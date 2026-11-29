package com.mediasaver.feature.home

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mediasaver.core.model.MediaInfo
import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.PlaylistItem
import com.mediasaver.core.model.StreamInfo
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class ShareQuickSheetTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `ShareQuickSheetContent shows loading indicator while extracting`() {
        composeTestRule.setContent {
            ShareQuickSheetContent(
                sharedUrl = "https://www.pinterest.com/pin/123/",
                uiState = HomeUiState(
                    urlInput = "https://www.pinterest.com/pin/123/",
                    detectedPlatform = PlatformId.PINTEREST,
                    isExtracting = true
                ),
                onDismiss = {},
                onOpenInApp = {},
                onRetry = {},
                onSelectStream = {},
                onStartDownload = {},
                onStartBatchDownload = {},
                onSelectPlaylistQuality = {},
                onStartPlaylistBatchDownload = {}
            )
        }

        composeTestRule.onNodeWithText("Pinterest").assertIsDisplayed()
        composeTestRule.onNodeWithText("Quick Save").assertIsDisplayed()
        composeTestRule.onNodeWithText("Fetching media info...").assertIsDisplayed()
    }

    @Test
    fun `ShareQuickSheetContent displays extracted media and dispatches Download`() {
        var downloaded = false
        val stream = StreamInfo("https://cdn.example/pin.mp4", quality = "720p", format = "mp4")
        val media = MediaInfo(
            id = "pin_123",
            platform = PlatformId.PINTEREST,
            title = "Origami Crane",
            author = "Maker",
            durationSeconds = 57,
            sourceUrl = "https://www.pinterest.com/pin/123/"
        )

        composeTestRule.setContent {
            ShareQuickSheetContent(
                sharedUrl = media.sourceUrl,
                uiState = HomeUiState(
                    urlInput = media.sourceUrl,
                    detectedPlatform = PlatformId.PINTEREST,
                    mediaInfo = media,
                    availableStreams = listOf(stream),
                    selectedStream = stream
                ),
                onDismiss = {},
                onOpenInApp = {},
                onRetry = {},
                onSelectStream = {},
                onStartDownload = { downloaded = true },
                onStartBatchDownload = {},
                onSelectPlaylistQuality = {},
                onStartPlaylistBatchDownload = {}
            )
        }

        composeTestRule.onNodeWithText("Origami Crane").assertIsDisplayed()
        composeTestRule.onNodeWithText("Maker • 00:57").assertIsDisplayed()
        composeTestRule.onNodeWithText("Download").performScrollTo().assertIsEnabled().performClick()
        assertTrue(downloaded)
    }

    @Test
    fun `ShareQuickSheetContent shows playlist quick batch actions`() {
        var openedInApp = false
        var batchStarted = false
        val items = listOf(
            PlaylistItem("v1", "Ep 1", "Teacher", durationSeconds = 60, url = "https://youtube.com/watch?v=v1"),
            PlaylistItem("v2", "Ep 2", "Teacher", durationSeconds = 60, url = "https://youtube.com/watch?v=v2")
        )
        val playlist = MediaInfo(
            id = "PL1",
            platform = PlatformId.YOUTUBE,
            title = "Course Playlist",
            author = "Teacher",
            sourceUrl = "https://www.youtube.com/playlist?list=PL1",
            playlistItems = items
        )

        composeTestRule.setContent {
            ShareQuickSheetContent(
                sharedUrl = playlist.sourceUrl,
                uiState = HomeUiState(
                    urlInput = playlist.sourceUrl,
                    detectedPlatform = PlatformId.YOUTUBE,
                    mediaInfo = playlist,
                    selectedPlaylistVideoIds = setOf("v1", "v2"),
                    playlistQuality = "720p"
                ),
                onDismiss = {},
                onOpenInApp = { openedInApp = true },
                onRetry = {},
                onSelectStream = {},
                onStartDownload = {},
                onStartBatchDownload = {},
                onSelectPlaylistQuality = {},
                onStartPlaylistBatchDownload = { batchStarted = true }
            )
        }

        composeTestRule.onNodeWithText("Download All (2)").performScrollTo().performClick()
        assertTrue(batchStarted)

        composeTestRule.onNodeWithText("Select videos in app").performScrollTo().performClick()
        assertTrue(openedInApp)
    }

    @Test
    fun `ShareQuickSheetContent renders retryable error when extraction fails`() {
        var retried = false
        composeTestRule.setContent {
            ShareQuickSheetContent(
                sharedUrl = "https://x.com/i/status/1",
                uiState = HomeUiState(
                    detectedPlatform = PlatformId.TWITTER,
                    errorMessage = "Network connection failed."
                ),
                onDismiss = {},
                onOpenInApp = {},
                onRetry = { retried = true },
                onSelectStream = {},
                onStartDownload = {},
                onStartBatchDownload = {},
                onSelectPlaylistQuality = {},
                onStartPlaylistBatchDownload = {}
            )
        }

        composeTestRule.onNodeWithText("Network connection failed.").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Retry").performScrollTo().performClick()
        assertTrue(retried)
    }
}
