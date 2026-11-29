package com.mediasaver.feature.status

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mediasaver.core.model.StatusMediaType
import com.mediasaver.core.model.WhatsAppStatus
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], qualifiers = "w411dp-h915dp")
class StatusBrowserUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val sampleStatuses = listOf(
        WhatsAppStatus(
            id = "s1",
            fileName = "status_photo_1.jpg",
            uriString = "content://media/s1",
            mediaType = StatusMediaType.IMAGE,
            fileSize = 250_000L,
            lastModified = 1000L,
            isSaved = false
        ),
        WhatsAppStatus(
            id = "s2",
            fileName = "status_video_2.mp4",
            uriString = "content://media/s2",
            mediaType = StatusMediaType.VIDEO,
            fileSize = 1_500_000L,
            lastModified = 2000L,
            isSaved = false
        ),
        WhatsAppStatus(
            id = "s3",
            fileName = "status_saved_3.jpg",
            uriString = "content://media/s3",
            mediaType = StatusMediaType.IMAGE,
            fileSize = 300_000L,
            lastModified = 3000L,
            isSaved = true
        )
    )

    @Test
    fun `selection mode selects all unsaved statuses and batch saves selected items`() {
        var batchSaved: List<WhatsAppStatus> = emptyList()

        composeTestRule.setContent {
            StatusBrowserScreenContent(
                uiState = StatusUiState(
                    isPermissionGranted = true,
                    statuses = sampleStatuses
                ),
                snackbarHostState = SnackbarHostState(),
                onGrantAccess = {},
                onRefresh = {},
                onSaveStatus = {},
                onSaveStatuses = { batchSaved = it },
                onSetFilter = {}
            )
        }

        composeTestRule.onNodeWithText("Select").performClick()
        composeTestRule.onNodeWithText("Select All").performClick()
        composeTestRule.onNodeWithText("2 selected").assertIsDisplayed()

        composeTestRule.onNodeWithText("Save (2)").performClick()
        assertEquals(listOf("s1", "s2"), batchSaved.map { it.id })
    }

    @Test
    fun `tapping status opens preview dialog and dispatches single save`() {
        var savedStatus: WhatsAppStatus? = null

        composeTestRule.setContent {
            StatusBrowserScreenContent(
                uiState = StatusUiState(
                    isPermissionGranted = true,
                    statuses = sampleStatuses
                ),
                snackbarHostState = SnackbarHostState(),
                onGrantAccess = {},
                onRefresh = {},
                onSaveStatus = { savedStatus = it },
                onSaveStatuses = {},
                onSetFilter = {}
            )
        }

        composeTestRule.onNodeWithContentDescription("status_photo_1.jpg").performClick()

        composeTestRule.onNodeWithText("1 / 3").assertIsDisplayed()
        composeTestRule.onNodeWithText("Share").assertIsDisplayed()
        composeTestRule.onNodeWithText("Save").performClick()

        assertEquals("s1", savedStatus?.id)
    }

    @Test
    fun `tapping Business chip switches WhatsApp source`() {
        var businessSelected = false

        composeTestRule.setContent {
            StatusBrowserScreenContent(
                uiState = StatusUiState(
                    isPermissionGranted = false,
                    isBusinessWhatsApp = false
                ),
                snackbarHostState = SnackbarHostState(),
                onGrantAccess = {},
                onRefresh = {},
                onSaveStatus = {},
                onSetFilter = {},
                onToggleBusiness = { businessSelected = it }
            )
        }

        composeTestRule.onNodeWithText("Business").performClick()
        assertEquals(true, businessSelected)
    }

    @Test
    fun `hides Personal and Business switcher when showBusinessSwitcher is false`() {
        composeTestRule.setContent {
            StatusBrowserScreenContent(
                uiState = StatusUiState(
                    isPermissionGranted = true,
                    statuses = sampleStatuses
                ),
                snackbarHostState = SnackbarHostState(),
                showBusinessSwitcher = false,
                onGrantAccess = {},
                onRefresh = {},
                onSaveStatus = {},
                onSetFilter = {}
            )
        }

        composeTestRule.onNodeWithText("Personal").assertDoesNotExist()
        composeTestRule.onNodeWithText("Business").assertDoesNotExist()
        composeTestRule.onNodeWithText("3 statuses").assertIsDisplayed()
    }
}
