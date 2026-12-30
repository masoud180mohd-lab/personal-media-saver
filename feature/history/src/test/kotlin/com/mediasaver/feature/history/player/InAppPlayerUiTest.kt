package com.mediasaver.feature.history.player

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mediasaver.core.model.AudioEqPreset
import com.mediasaver.core.model.DownloadStatus
import com.mediasaver.core.model.DownloadTask
import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.PlaybackState
import com.mediasaver.core.model.StreamInfo
import com.mediasaver.core.model.SubtitleTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], qualifiers = "w411dp-h915dp")
class InAppPlayerUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val sampleTask = DownloadTask(
        id = "audio_1",
        url = "https://www.youtube.com/watch?v=abc",
        platform = PlatformId.YOUTUBE,
        mediaId = "abc",
        title = "001 - Nah-wu Lesson",
        artist = "Sheikh Ahmad",
        album = "Arabic Series",
        status = DownloadStatus.COMPLETED
    )

    @Test
    fun `MiniAudioPlayerBar displays title artist speed and dispatches actions`() {
        var expanded = false
        var toggled = false
        var closed = false

        val state = PlaybackState(
            currentItem = sampleTask,
            queue = listOf(sampleTask),
            isVideo = false,
            isPlaying = true,
            positionMs = 65_000L,
            durationMs = 300_000L,
            playbackSpeed = 1.5f
        )

        composeTestRule.setContent {
            MiniAudioPlayerBar(
                state = state,
                onExpand = { expanded = true },
                onTogglePlayPause = { toggled = true },
                onClose = { closed = true }
            )
        }

        composeTestRule.onNodeWithText("001 - Nah-wu Lesson").assertIsDisplayed()
        composeTestRule.onNodeWithText("Sheikh Ahmad • 01:05 / 05:00 • 1.5x").assertIsDisplayed()

        composeTestRule.onNodeWithContentDescription("Pause").performClick()
        assertTrue(toggled)

        composeTestRule.onNodeWithContentDescription("Close").performClick()
        assertTrue(closed)

        composeTestRule.onNodeWithText("001 - Nah-wu Lesson").performClick()
        assertTrue(expanded)
    }

    @Test
    fun `FullAudioPlayerSheet displays metadata controls and updates speed`() {
        var selectedSpeed = 1.0f
        var rewound = false
        var forwarded = false
        var nextClicked = false
        var openedExternal = false

        val secondTask = sampleTask.copy(id = "audio_2", title = "002 - Sarf")
        val state = PlaybackState(
            currentItem = sampleTask,
            queue = listOf(sampleTask, secondTask),
            isVideo = false,
            isPlaying = false,
            positionMs = 65_000L,
            durationMs = 300_000L,
            playbackSpeed = 1.0f
        )

        composeTestRule.setContent {
            FullAudioPlayerContent(
                state = state,
                onTogglePlayPause = {},
                onSeekTo = {},
                onRewind10 = { rewound = true },
                onForward10 = { forwarded = true },
                onPrevious = {},
                onNext = { nextClicked = true },
                onSelectSpeed = { selectedSpeed = it },
                onOpenExternal = { openedExternal = true }
            )
        }

        composeTestRule.onNodeWithText("001 - Nah-wu Lesson").assertIsDisplayed()
        composeTestRule.onNodeWithText("Sheikh Ahmad • Arabic Series").assertIsDisplayed()
        composeTestRule.onNodeWithText("01:05").assertIsDisplayed()
        composeTestRule.onNodeWithText("05:00").assertIsDisplayed()

        listOf("0.75x", "1x", "1.25x", "1.5x", "1.75x", "2x").forEach { speedLabel ->
            composeTestRule.onNodeWithText(speedLabel).performScrollTo().assertIsDisplayed()
        }

        composeTestRule.onNodeWithText("1.5x").performScrollTo().performClick()
        assertEquals(1.5f, selectedSpeed, 0.001f)

        composeTestRule.onNodeWithContentDescription("Rewind 10 seconds").performScrollTo().performClick()
        assertTrue(rewound)

        composeTestRule.onNodeWithContentDescription("Forward 10 seconds").performScrollTo().performClick()
        assertTrue(forwarded)

        composeTestRule.onNodeWithContentDescription("Next").performScrollTo().performClick()
        assertTrue(nextClicked)

        composeTestRule.onNodeWithText("Open in another app").performScrollTo().performClick()
        assertTrue(openedExternal)
    }

    @Test
    fun `InAppVideoPlayerDialog renders all six speed options clearly and dispatches 2x selection`() {
        var selectedSpeed = 1.0f
        val state = PlaybackState(
            currentItem = sampleTask.copy(id = "video_1", title = "Sample Video"),
            queue = listOf(sampleTask),
            isVideo = true,
            isPlaying = true,
            positionMs = 10_000L,
            durationMs = 90_000L,
            playbackSpeed = 1.0f
        )

        composeTestRule.setContent {
            InAppVideoPlayerDialog(
                state = state,
                aspectRatio = 16f / 9f,
                onAttachSurface = {},
                onTogglePlayPause = {},
                onSeekTo = {},
                onRewind10 = {},
                onForward10 = {},
                onSelectSpeed = { selectedSpeed = it },
                onOpenExternal = {},
                onClose = {}
            )
        }

        listOf("0.75x", "1x", "1.25x", "1.5x", "1.75x", "2x").forEach { speedLabel ->
            composeTestRule.onNodeWithText(speedLabel).assertIsDisplayed()
        }

        composeTestRule.onNodeWithText("2x").performClick()
        assertEquals(2.0f, selectedSpeed, 0.001f)
    }

    @Test
    fun `InAppVideoPlayerDialog toggles fullscreen and zoom fit-fill controls`() {
        val state = PlaybackState(
            currentItem = sampleTask.copy(id = "video_2", title = "Fullscreen Sample"),
            queue = listOf(sampleTask),
            isVideo = true,
            isPlaying = false,
            positionMs = 15_000L,
            durationMs = 120_000L,
            playbackSpeed = 1.0f
        )

        composeTestRule.setContent {
            InAppVideoPlayerDialog(
                state = state,
                aspectRatio = 16f / 9f,
                onAttachSurface = {},
                onTogglePlayPause = {},
                onSeekTo = {},
                onRewind10 = {},
                onForward10 = {},
                onSelectSpeed = {},
                onOpenExternal = {},
                onClose = {}
            )
        }

        composeTestRule.onNodeWithContentDescription("Fullscreen").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithContentDescription("Exit fullscreen").assertIsDisplayed()

        composeTestRule.onNodeWithContentDescription("Fill screen").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithContentDescription("Fit screen").assertIsDisplayed()
    }

    @Test
    fun `InAppVideoPlayerDialog supports pro controls, quality picker, sleep timer, and screen lock`() {
        val stream720 = StreamInfo(url = "https://cdn.example/720.mp4", quality = "720p", format = "mp4", mimeType = "video/mp4")
        val stream360 = StreamInfo(url = "https://cdn.example/360.mp4", quality = "360p", format = "mp4", mimeType = "video/mp4")
        val audioStream = StreamInfo(url = "https://cdn.example/audio.m4a", quality = "128 kbps", format = "m4a", mimeType = "audio/mp4", isAudioOnly = true, bitrate = 128_000)

        var pipClicked = false
        var backgroundClicked = false
        var downloadClicked = false
        var selectedQuality: StreamInfo? = null
        var sleepMinutes: Int? = null

        val state = PlaybackState(
            currentItem = sampleTask.copy(
                id = "online_1",
                title = "Pro Stream Video",
                filePath = stream720.url,
                selectedQuality = "720p"
            ),
            queue = listOf(sampleTask),
            isVideo = true,
            isPlaying = false,
            positionMs = 10_000L,
            durationMs = 120_000L,
            playbackSpeed = 1.0f,
            availableStreams = listOf(stream720, stream360, audioStream),
            activeStream = stream720
        )

        composeTestRule.setContent {
            InAppVideoPlayerDialog(
                state = state,
                aspectRatio = 16f / 9f,
                onAttachSurface = {},
                onTogglePlayPause = {},
                onSeekTo = {},
                onRewind10 = {},
                onForward10 = {},
                onSelectSpeed = {},
                onOpenExternal = {},
                onClose = {},
                onEnterPip = { pipClicked = true },
                onSwitchToBackgroundAudio = { backgroundClicked = true },
                onSelectQuality = { selectedQuality = it },
                onDownloadCurrent = { downloadClicked = true },
                onSetSleepTimerMinutes = { sleepMinutes = it },
                onSetSleepAtEndOfMedia = {},
                onCancelSleepTimer = {}
            )
        }

        // Pro action chips in top HUD
        composeTestRule.onNodeWithText("Download").performClick()
        assertTrue(downloadClicked)

        composeTestRule.onNodeWithText("Background").performClick()
        assertTrue(backgroundClicked)

        composeTestRule.onNodeWithText("PiP").performClick()
        assertTrue(pipClicked)

        // Sleep timer dialog
        composeTestRule.onNodeWithText("Sleep Timer").performClick()
        composeTestRule.onNodeWithText("30 minutes").assertIsDisplayed().performClick()
        assertEquals(30, sleepMinutes)

        // Quality picker dialog
        composeTestRule.onNodeWithContentDescription("Quality").performClick()
        composeTestRule.onNodeWithText("360p").assertIsDisplayed().performClick()
        assertEquals(stream360, selectedQuality)

        // Lock & Unlock
        composeTestRule.onNodeWithContentDescription("Lock screen").performClick()
        composeTestRule.onNodeWithText("Unlock").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithContentDescription("Fullscreen").assertIsDisplayed()
    }

    @Test
    fun `InAppVideoPlayerDialog supports CC subtitle picker and renders caption overlay`() {
        val arabicSub = SubtitleTrack(
            languageCode = "ar",
            languageName = "Arabic",
            url = "https://cdn.example/ar.vtt",
            format = "vtt",
            isAutoGenerated = true
        )
        val englishSub = SubtitleTrack(
            languageCode = "en",
            languageName = "English",
            url = "https://cdn.example/en.vtt",
            format = "vtt",
            isAutoGenerated = false
        )
        var selectedSubtitle: SubtitleTrack? = null
        var subtitleChanged = false

        val state = PlaybackState(
            currentItem = sampleTask.copy(id = "sub_1", title = "Lecture with Subtitles"),
            queue = listOf(sampleTask),
            isVideo = true,
            isPlaying = false,
            positionMs = 12_000L,
            durationMs = 180_000L,
            availableSubtitles = listOf(englishSub, arabicSub),
            activeSubtitleTrack = englishSub,
            activeSubtitleText = "Welcome to the lecture"
        )

        composeTestRule.setContent {
            InAppVideoPlayerDialog(
                state = state,
                aspectRatio = 16f / 9f,
                onAttachSurface = {},
                onTogglePlayPause = {},
                onSeekTo = {},
                onRewind10 = {},
                onForward10 = {},
                onSelectSpeed = {},
                onOpenExternal = {},
                onClose = {},
                onSelectSubtitle = {
                    selectedSubtitle = it
                    subtitleChanged = true
                }
            )
        }

        composeTestRule.onNodeWithText("Welcome to the lecture").assertIsDisplayed()
        composeTestRule.onNodeWithText("CC").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithText("Subtitles").assertIsDisplayed()
        composeTestRule.onNodeWithText("Arabic (Auto)").assertIsDisplayed().performClick()
        assertTrue(subtitleChanged)
        assertEquals(arabicSub, selectedSubtitle)
    }

    @Test
    fun `InAppVideoPlayerDialog exposes local subtitle loader and save subtitles actions for offline video`() {
        val localSub = SubtitleTrack(
            languageCode = "local",
            languageName = "Swahili",
            url = "content://subs/sw.srt",
            format = "srt"
        )
        var loadCalled = false
        var exportCalled = false

        val state = PlaybackState(
            currentItem = sampleTask.copy(
                id = "offline_v1",
                title = "Offline Lecture",
                filePath = "content://media/external_primary/video/media/99"
            ),
            queue = listOf(sampleTask),
            isVideo = true,
            isPlaying = false,
            positionMs = 5_000L,
            durationMs = 120_000L,
            availableSubtitles = listOf(localSub),
            activeSubtitleTrack = localSub
        )

        composeTestRule.setContent {
            InAppVideoPlayerDialog(
                state = state,
                aspectRatio = 16f / 9f,
                onAttachSurface = {},
                onTogglePlayPause = {},
                onSeekTo = {},
                onRewind10 = {},
                onForward10 = {},
                onSelectSpeed = {},
                onOpenExternal = {},
                onClose = {},
                onSelectSubtitle = {},
                onLoadLocalSubtitle = { loadCalled = true },
                onExportActiveSubtitle = { exportCalled = true }
            )
        }

        composeTestRule.onNodeWithText("CC").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithText("Load subtitle file (.srt / .vtt)").assertIsDisplayed().performClick()
        assertTrue(loadCalled)

        composeTestRule.onNodeWithText("CC").performClick()
        composeTestRule.onNodeWithText("Save subtitles").assertIsDisplayed().performClick()
        assertTrue(exportCalled)
    }

    @Test
    fun `FullAudioPlayerContent exposes A-B loop, equalizer picker, and queue jump sheet`() {
        val secondTask = sampleTask.copy(id = "audio_2", title = "002 - Sarf Lesson")
        var loopClicked = false
        var selectedEq: AudioEqPreset? = null
        var jumpedId: String? = null

        val state = PlaybackState(
            currentItem = sampleTask,
            queue = listOf(sampleTask, secondTask),
            isVideo = false,
            isPlaying = false,
            positionMs = 15_000L,
            durationMs = 180_000L,
            loopStartMs = 10_000L,
            loopEndMs = 25_000L,
            eqPreset = AudioEqPreset.FLAT
        )

        composeTestRule.setContent {
            FullAudioPlayerContent(
                state = state,
                onTogglePlayPause = {},
                onSeekTo = {},
                onRewind10 = {},
                onForward10 = {},
                onPrevious = {},
                onNext = {},
                onSelectSpeed = {},
                onOpenExternal = {},
                onCycleAbLoop = { loopClicked = true },
                onSelectEqPreset = { selectedEq = it },
                onPlayFromQueue = { jumpedId = it }
            )
        }

        composeTestRule.onNodeWithText("00:10→00:25").performScrollTo().performClick()
        assertTrue(loopClicked)

        composeTestRule.onNodeWithText("EQ").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Lecture / Voice").assertIsDisplayed().performClick()
        assertEquals(AudioEqPreset.VOICE_CLARITY, selectedEq)

        composeTestRule.onNodeWithText("Queue (2)").performScrollTo().performClick()
        composeTestRule.onNodeWithText("002 - Sarf Lesson").assertIsDisplayed().performClick()
        assertEquals("audio_2", jumpedId)
    }

    @Test
    fun `nextAbLoopState sets A, swaps when B is before A, handles tiny span, and clears`() {
        assertEquals(12_000L to null, InAppPlaybackController.nextAbLoopState(null, null, 12_000L, 60_000L))
        assertEquals(12_000L to 30_000L, InAppPlaybackController.nextAbLoopState(12_000L, null, 30_000L, 60_000L))
        assertEquals(5_000L to 12_000L, InAppPlaybackController.nextAbLoopState(12_000L, null, 5_000L, 60_000L))
        assertEquals(12_000L to 13_000L, InAppPlaybackController.nextAbLoopState(12_000L, null, 12_100L, 60_000L))
        assertEquals(null to null, InAppPlaybackController.nextAbLoopState(12_000L, 30_000L, 20_000L, 60_000L))
    }
}
