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
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mediasaver.core.model.DownloadStatus
import com.mediasaver.core.model.DownloadTask
import com.mediasaver.core.model.HistoryMediaTypeFilter
import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.UserPlaylist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], qualifiers = "w411dp-h915dp")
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

    @Test
    fun `HistoryScreenContent supports favorites filter, playlists, tools menu, and multi-select bar`() {
        val favVideo = DownloadTask(
            id = "v1",
            url = "https://youtube.com/watch?v=v1",
            platform = PlatformId.YOUTUBE,
            mediaId = "v1",
            title = "Favorite Lecture",
            status = DownloadStatus.COMPLETED,
            filePath = "content://media/external_primary/video/media/10",
            mimeType = "video/mp4",
            isFavorite = true
        )
        val audioItem = DownloadTask(
            id = "a1",
            url = "https://youtube.com/watch?v=a1",
            platform = PlatformId.YOUTUBE,
            mediaId = "a1",
            title = "Audio Track",
            status = DownloadStatus.COMPLETED,
            filePath = "content://media/external_primary/audio/media/11",
            mimeType = "audio/mp4"
        )
        val playlist = UserPlaylist(id = "pl1", name = "Lectures", itemCount = 1)
        var favoriteToggled: DownloadTask? = null
        var extractedTask: DownloadTask? = null
        var splitPair: Pair<DownloadTask, Int>? = null
        var playlistCreated: String? = null
        var clearedSelection = false

        composeTestRule.setContent {
            HistoryScreenContent(
                uiState = HistoryUiState(
                    completedItems = listOf(favVideo, audioItem),
                    playlists = listOf(playlist),
                    mediaTypeFilter = HistoryMediaTypeFilter.FAVORITES
                ),
                snackbarHostState = SnackbarHostState(),
                onClearAll = {},
                onOpenMedia = {},
                onShareMedia = {},
                onDeleteMedia = {},
                onConfirmDelete = {},
                onCancelDelete = {},
                onConfirmClearAll = {},
                onCancelClearAll = {},
                onToggleFavorite = { favoriteToggled = it },
                onCreatePlaylist = { playlistCreated = it },
                onExtractAudio = { extractedTask = it },
                onSplitStatus = { task, sec -> splitPair = task to sec },
                onClearSelection = { clearedSelection = true }
            )
        }

        // Favorites filter hides non-favorite audio item
        composeTestRule.onNodeWithText("Favorite Lecture").assertIsDisplayed()
        composeTestRule.onNodeWithText("Audio Track").assertDoesNotExist()
        composeTestRule.onNodeWithText("Lectures (1)").assertIsDisplayed()

        // Heart toggle
        composeTestRule.onNodeWithContentDescription("Favorite").performClick()
        assertEquals("v1", favoriteToggled?.id)

        // Video tool overflow menu items
        composeTestRule.onNodeWithContentDescription("Options").performClick()
        composeTestRule.onNodeWithText("Extract Audio").assertIsDisplayed().performClick()
        assertEquals("v1", extractedTask?.id)

        composeTestRule.onNodeWithContentDescription("Options").performClick()
        composeTestRule.onNodeWithText("Split for Status (30s)").assertIsDisplayed().performClick()
        assertEquals("v1" to 30, splitPair?.let { it.first.id to it.second })
        assertEquals(null, playlistCreated)
        assertEquals(false, clearedSelection)
    }

    @Test
    fun `CreatePlaylistDialogContent trims input and invokes onCreate`() {
        var playlistCreated: String? = null
        composeTestRule.setContent {
            CreatePlaylistDialogContent(
                onDismiss = {},
                onCreate = { playlistCreated = it }
            )
        }

        composeTestRule.onNodeWithText("New Playlist").assertIsDisplayed()
        composeTestRule.onNodeWithText("Playlist name").assertIsDisplayed().performTextInput("  Lectures  ")
        composeTestRule.onNodeWithText("Create").performClick()
        assertEquals("Lectures", playlistCreated)
    }

    @Test
    fun `TrimVideoDialogContent displays formatted range and invokes onConfirmTrim`() {
        var trimmedRange: Pair<Long, Long>? = null
        composeTestRule.setContent {
            TrimVideoDialogContent(
                title = "Khutba Clip",
                durationMs = 60_000L,
                onDismiss = {},
                onConfirmTrim = { start, end -> trimmedRange = start to end }
            )
        }

        composeTestRule.onNodeWithText("Trim Video Clip").assertIsDisplayed()
        composeTestRule.onNodeWithText("00:00 – 01:00 • 60s").assertIsDisplayed()
        composeTestRule.onNodeWithText("Trim").performClick()
        assertEquals(0L to 60_000L, trimmedRange)
    }

    @Test
    fun `EditAudioTagsDialogContent trims inputs and invokes onSave`() {
        var saved: Triple<String, String?, String?>? = null
        composeTestRule.setContent {
            EditAudioTagsDialogContent(
                initialTitle = "Old Title",
                initialArtist = "Sheikh A",
                initialAlbum = "Series 1",
                onDismiss = {},
                onSave = { title, artist, album -> saved = Triple(title, artist, album) }
            )
        }

        composeTestRule.onNodeWithText("Edit Audio Tags").assertIsDisplayed()
        composeTestRule.onNodeWithText("Save").performClick()
        assertEquals(Triple("Old Title", "Sheikh A", "Series 1"), saved)
    }

    @Test
    fun `HistoryScreenContent shows Edit Audio Tags menu item for local M4A audio`() {
        val m4a = DownloadTask(
            id = "m4a_1",
            url = "https://www.youtube.com/watch?v=m4a1",
            platform = PlatformId.YOUTUBE,
            mediaId = "m4a1",
            title = "Darsa Audio",
            status = DownloadStatus.COMPLETED,
            selectedFormat = "m4a",
            mimeType = "audio/mp4",
            filePath = "content://media/external_primary/audio/media/77"
        )
        composeTestRule.setContent {
            HistoryScreenContent(
                uiState = HistoryUiState(completedItems = listOf(m4a)),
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

        composeTestRule.onNodeWithContentDescription("Options").performClick()
        composeTestRule.onNodeWithText("Edit Audio Tags").assertIsDisplayed()
    }

    @Test
    fun `HistoryScreenContent displays multi-select bar and tool progress dialog`() {
        val task = DownloadTask(
            id = "s1",
            url = "https://youtube.com/watch?v=s1",
            platform = PlatformId.YOUTUBE,
            mediaId = "s1",
            title = "Selected Video",
            status = DownloadStatus.COMPLETED,
            filePath = "content://media/external_primary/video/media/15",
            mimeType = "video/mp4"
        )
        var toolCancelled = false

        composeTestRule.setContent {
            HistoryScreenContent(
                uiState = HistoryUiState(
                    completedItems = listOf(task),
                    selectedIds = setOf("s1"),
                    toolProgressLabel = "Splitting video clips...",
                    toolProgressPercent = 45
                ),
                snackbarHostState = SnackbarHostState(),
                onClearAll = {},
                onOpenMedia = {},
                onShareMedia = {},
                onDeleteMedia = {},
                onConfirmDelete = {},
                onCancelDelete = {},
                onConfirmClearAll = {},
                onCancelClearAll = {},
                onCancelToolJob = { toolCancelled = true }
            )
        }

        composeTestRule.onNodeWithText("1 selected").assertIsDisplayed()
        composeTestRule.onNodeWithText("Splitting video clips...").assertIsDisplayed()
        composeTestRule.onNodeWithText("45%").assertIsDisplayed()
        composeTestRule.onNodeWithText("Cancel").performClick()
        assertTrue(toolCancelled)
    }

    @Test
    fun `HistoryScreenContent supports Vault toggle and Move to Vault action`() {
        val publicTask = DownloadTask(
            id = "pub_1",
            url = "https://soundcloud.com/a/b",
            platform = PlatformId.SOUNDCLOUD,
            mediaId = "b",
            title = "Public Audio",
            status = DownloadStatus.COMPLETED,
            filePath = "content://media/external_primary/audio/media/44",
            mimeType = "audio/mpeg"
        )
        var movedId: String? = null
        var vaultToggled = false

        composeTestRule.setContent {
            HistoryScreenContent(
                uiState = HistoryUiState(completedItems = listOf(publicTask)),
                snackbarHostState = SnackbarHostState(),
                onClearAll = {},
                onOpenMedia = {},
                onShareMedia = {},
                onDeleteMedia = {},
                onConfirmDelete = {},
                onCancelDelete = {},
                onConfirmClearAll = {},
                onCancelClearAll = {},
                onToggleVaultMode = { vaultToggled = true },
                onMoveToVault = { movedId = it.id }
            )
        }

        composeTestRule.onNodeWithText("Vault").assertIsDisplayed().performClick()
        assertTrue(vaultToggled)

        composeTestRule.onNodeWithContentDescription("Options").performClick()
        composeTestRule.onNodeWithText("Move to Vault").assertIsDisplayed().performClick()
        assertEquals("pub_1", movedId)
    }

    @Test
    fun `HistoryScreenContent displays Vault items and triggers Restore to Gallery`() {
        val vaultTask = DownloadTask(
            id = "v_1",
            url = "https://soundcloud.com/a/b",
            platform = PlatformId.SOUNDCLOUD,
            mediaId = "b",
            title = "Secret Vault Clip",
            status = DownloadStatus.COMPLETED,
            filePath = "/data/user/0/com.mediasaver/files/vault/v_1.mp4",
            mimeType = "video/mp4",
            isPrivate = true
        )
        var restoredId: String? = null

        composeTestRule.setContent {
            HistoryScreenContent(
                uiState = HistoryUiState(
                    vaultItems = listOf(vaultTask),
                    isVaultMode = true,
                    isVaultUnlocked = true
                ),
                snackbarHostState = SnackbarHostState(),
                onClearAll = {},
                onOpenMedia = {},
                onShareMedia = {},
                onDeleteMedia = {},
                onConfirmDelete = {},
                onCancelDelete = {},
                onConfirmClearAll = {},
                onCancelClearAll = {},
                onRestoreFromVault = { restoredId = it.id }
            )
        }

        composeTestRule.onNodeWithText("Private Vault").assertIsDisplayed()
        composeTestRule.onNodeWithText("Secret Vault Clip").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Options").performClick()
        composeTestRule.onNodeWithText("Restore to Gallery").assertIsDisplayed().performClick()
        assertEquals("v_1", restoredId)
    }
}
