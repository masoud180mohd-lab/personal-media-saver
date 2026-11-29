package com.mediasaver.feature.history

import android.content.Context
import android.net.Uri
import androidx.compose.material3.SnackbarHostState
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mediasaver.core.model.DownloadStatus
import com.mediasaver.core.model.DownloadTask
import com.mediasaver.core.model.PlatformId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class HistoryUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `HistoryScreenContent displays empty state when no items`() {
        composeTestRule.setContent {
            HistoryScreenContent(
                uiState = HistoryUiState(completedItems = emptyList()),
                snackbarHostState = SnackbarHostState(),
                onClearAll = {},
                onOpenMedia = {},
                onShareMedia = {},
                onDeleteMedia = {},
                onConfirmDelete = {},
                onCancelDelete = {},
                onConfirmClearAll = {},
                onCancelClearAll = {}
            )
        }

        composeTestRule.onNodeWithText("No Download History").assertIsDisplayed()
    }

    @Test
    fun `HistoryScreenContent displays completed items`() {
        val task = DownloadTask(
            id = "test_id",
            url = "https://youtube.com/watch?v=1",
            platform = PlatformId.YOUTUBE,
            mediaId = "1",
            title = "Completed Video Test",
            status = DownloadStatus.COMPLETED,
            totalBytes = 1000
        )

        composeTestRule.setContent {
            HistoryScreenContent(
                uiState = HistoryUiState(completedItems = listOf(task)),
                snackbarHostState = SnackbarHostState(),
                onClearAll = {},
                onOpenMedia = {},
                onShareMedia = {},
                onDeleteMedia = {},
                onConfirmDelete = {},
                onCancelDelete = {},
                onConfirmClearAll = {},
                onCancelClearAll = {}
            )
        }

        composeTestRule.onNodeWithText("Completed Video Test").assertIsDisplayed()
        composeTestRule.onNodeWithText("YouTube •", substring = true).assertIsDisplayed()
    }

    @Test
    fun `HistoryScreenContent triggers onDeleteMedia when delete is clicked`() {
        val task = DownloadTask(
            id = "test_id",
            url = "https://youtube.com/watch?v=1",
            platform = PlatformId.YOUTUBE,
            mediaId = "1",
            title = "Video to Delete",
            status = DownloadStatus.COMPLETED
        )

        var deleteRequested = false
        composeTestRule.setContent {
            HistoryScreenContent(
                uiState = HistoryUiState(completedItems = listOf(task)),
                snackbarHostState = SnackbarHostState(),
                onClearAll = {},
                onOpenMedia = {},
                onShareMedia = {},
                onDeleteMedia = { deleteRequested = true },
                onConfirmDelete = {},
                onCancelDelete = {},
                onConfirmClearAll = {},
                onCancelClearAll = {}
            )
        }

        composeTestRule.onNodeWithContentDescription("Options").performClick()
        composeTestRule.onNodeWithText("Delete").performClick()
        assertTrue(deleteRequested)
    }

    @Test
    fun `HistoryScreenContent displays clear all dialog when requested`() {
        var clearAllConfirmed = false
        composeTestRule.setContent {
            HistoryScreenContent(
                uiState = HistoryUiState(showClearAllDialog = true),
                snackbarHostState = SnackbarHostState(),
                onClearAll = {},
                onOpenMedia = {},
                onShareMedia = {},
                onDeleteMedia = {},
                onConfirmDelete = {},
                onCancelDelete = {},
                onConfirmClearAll = { clearAllConfirmed = true },
                onCancelClearAll = {}
            )
        }

        composeTestRule.onNodeWithText("Clear all history?").assertIsDisplayed()
        composeTestRule.onNodeWithText("Clear All").performClick()
        assertTrue(clearAllConfirmed)
    }

    @Test
    fun `HistoryScreenContent displays storage usage summary for completed items`() {
        val tasks = listOf(
            DownloadTask(
                id = "t1",
                url = "https://youtube.com/watch?v=1",
                platform = PlatformId.YOUTUBE,
                mediaId = "1",
                title = "Clip One",
                status = DownloadStatus.COMPLETED,
                totalBytes = 2L * 1024L * 1024L
            ),
            DownloadTask(
                id = "t2",
                url = "https://tiktok.com/@a/video/2",
                platform = PlatformId.TIKTOK,
                mediaId = "2",
                title = "Clip Two",
                status = DownloadStatus.COMPLETED,
                downloadedBytes = 3L * 1024L * 1024L
            )
        )

        composeTestRule.setContent {
            HistoryScreenContent(
                uiState = HistoryUiState(completedItems = tasks),
                snackbarHostState = SnackbarHostState(),
                onClearAll = {},
                onOpenMedia = {},
                onShareMedia = {},
                onDeleteMedia = {},
                onConfirmDelete = {},
                onCancelDelete = {},
                onConfirmClearAll = {},
                onCancelClearAll = {}
            )
        }

        composeTestRule.onNodeWithText("Saved Storage").assertIsDisplayed()
        composeTestRule.onNodeWithText("2 files • 5.0 MB").assertIsDisplayed()
    }

    @Test
    fun `HistoryScreenContent shows delete file checkbox when pending delete has filePath`() {
        val pendingTask = DownloadTask(
            id = "del_1",
            url = "https://youtube.com/watch?v=del1",
            platform = PlatformId.YOUTUBE,
            mediaId = "del1",
            title = "Delete Candidate",
            status = DownloadStatus.COMPLETED,
            filePath = "content://media/external_primary/video/media/99"
        )
        var toggledValue: Boolean? = null

        composeTestRule.setContent {
            HistoryScreenContent(
                uiState = HistoryUiState(
                    completedItems = listOf(pendingTask),
                    itemPendingDelete = pendingTask,
                    deleteFileFromDevice = false
                ),
                snackbarHostState = SnackbarHostState(),
                onClearAll = {},
                onOpenMedia = {},
                onShareMedia = {},
                onDeleteMedia = {},
                onToggleDeleteFileFromDevice = { toggledValue = it },
                onConfirmDelete = {},
                onCancelDelete = {},
                onConfirmClearAll = {},
                onCancelClearAll = {}
            )
        }

        composeTestRule.onNodeWithText("Also delete file from device").assertIsDisplayed()
        composeTestRule.onNodeWithText("Also delete file from device").performClick()
        assertEquals(true, toggledValue)
    }

    @Test
    fun `resolveMediaMimeType infers image and audio types when mimeType is null`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val baseTask = DownloadTask(
            id = "t1",
            url = "https://www.instagram.com/p/abc/",
            platform = PlatformId.INSTAGRAM,
            mediaId = "abc#slide_1",
            status = DownloadStatus.COMPLETED
        )

        assertEquals(
            "image/webp",
            resolveMediaMimeType(
                context,
                Uri.parse("content://media/external_primary/images/media/1"),
                baseTask.copy(mimeType = "image/webp", selectedFormat = "jpg")
            )
        )
        assertEquals(
            "image/jpeg",
            resolveMediaMimeType(
                context,
                Uri.parse("content://media/external_primary/images/media/2"),
                baseTask.copy(mimeType = null, selectedFormat = "jpg")
            )
        )
        assertEquals(
            "audio/mp4",
            resolveMediaMimeType(
                context,
                Uri.parse("content://media/external_primary/audio/media/3"),
                baseTask.copy(mimeType = null, selectedFormat = "m4a")
            )
        )
        assertEquals(
            "image/*",
            resolveMediaMimeType(
                context,
                Uri.parse("content://media/external_primary/images/media/123"),
                baseTask.copy(
                    mimeType = null,
                    selectedFormat = null,
                    filePath = "content://media/external_primary/images/media/123"
                )
            )
        )
        assertEquals(
            "*/*",
            resolveMediaMimeType(
                context,
                Uri.parse("file:///tmp/unknown.bin"),
                baseTask.copy(mimeType = null, selectedFormat = "bin", filePath = "/tmp/unknown.bin")
            )
        )
    }
}
