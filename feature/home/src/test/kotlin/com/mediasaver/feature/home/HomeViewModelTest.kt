package com.mediasaver.feature.home

import com.mediasaver.core.domain.platform.PlatformAdapter
import com.mediasaver.core.domain.platform.PlatformResolver
import com.mediasaver.core.domain.repository.DownloadRepository
import com.mediasaver.core.domain.repository.SettingsRepository
import com.mediasaver.core.domain.usecase.*
import com.mediasaver.core.model.*
import com.mediasaver.core.model.error.AppError
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf
import android.os.Looper

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class HomeViewModelTest {
    private val url = "https://youtube.com/watch?v=sample"
    private var queued: Pair<StreamInfo, StreamInfo?>? = null
    private val queuedTasks = mutableListOf<DownloadTask>()
    private val duplicateQualities = mutableSetOf<String>()
    private val downloads = object : DownloadRepository {
        override fun getActiveDownloads() = emptyFlow<List<DownloadTask>>()
        override fun getAllDownloads() = getActiveDownloads()
        override fun getCompletedDownloads() = getActiveDownloads()
        override fun observeProgress() = emptyFlow<DownloadProgressInfo>()
        override suspend fun enqueue(task: DownloadTask, videoStream: StreamInfo, audioStream: StreamInfo?) {
            if (videoStream.quality in duplicateQualities) throw AppError.DuplicateDownload()
            queued = videoStream to audioStream
            queuedTasks.add(task)
        }
        override suspend fun pause(downloadId: String) {}
        override suspend fun resume(downloadId: String) {}
        override suspend fun pauseAll() {}
        override suspend fun resumeAll() {}
        override suspend fun cancel(downloadId: String) {}
        override suspend fun cancelAll() {}
        override suspend fun retry(downloadId: String) {}
        override suspend fun retryAllFailed() {}
        override suspend fun delete(downloadId: String) {}
        override suspend fun clearHistory() {}
    }
    private var currentSettings = AppSettings()
    private val settingsFlow = kotlinx.coroutines.flow.MutableStateFlow(currentSettings)
    private val settings = object : SettingsRepository {
        override val settings = settingsFlow
        override suspend fun getSettings() = currentSettings
        override suspend fun updatePreferredQuality(quality: String) {
            currentSettings = currentSettings.copy(preferredQuality = quality)
            settingsFlow.value = currentSettings
        }
        override suspend fun updateDownloadDirectoryUri(uri: String?) {}
        override suspend fun updateMaxConcurrentDownloads(limit: Int) {}
        override suspend fun updateWifiOnlyDownload(wifiOnly: Boolean) {
            currentSettings = currentSettings.copy(wifiOnlyDownload = wifiOnly)
            settingsFlow.value = currentSettings
        }
        override suspend fun updateMaxDownloadSizeMb(maxSizeMb: Int) {}
        override suspend fun updateWhatsAppStatusUri(uri: String?) {}
        override suspend fun updateWhatsAppBusinessStatusUri(uri: String?) {}
        override suspend fun updateSaveDownloadHistory(enabled: Boolean) {}
        override suspend fun updateAutoDeleteTempFiles(enabled: Boolean) {}
        override suspend fun updateThemeMode(themeMode: ThemeMode) {}
        override suspend fun updateLanguageCode(languageCode: String) {}
        override suspend fun resetToDefaults() {}
    }

    private fun load(result: Result<List<StreamInfo>>): HomeViewModel {
        val adapter = object : PlatformAdapter {
            override val platformId = PlatformId.YOUTUBE
            override val platformName = "YouTube"
            override fun canHandle(url: String) = true
            override suspend fun extractMediaInfo(url: String) = Result.success(MediaInfo("sample", platformId, "title", sourceUrl = url))
            override suspend fun resolveStreams(mediaId: String) = result
            override suspend fun healthCheck() = AdapterStatus.OPERATIONAL
        }
        val resolver = PlatformResolver(listOf(adapter))
        val vm = HomeViewModel(ProcessUrlUseCase(resolver), ResolveStreamsUseCase(resolver),
            EnqueueDownloadUseCase(downloads), GetSettingsUseCase(settings))
        vm.onUrlChange(url)
        vm.processUrl()
        shadowOf(Looper.getMainLooper()).idle()
        return vm
    }

    @Test fun `failed and empty resolution preserve metadata and cannot enqueue`() {
        for (result in listOf(Result.failure(IllegalStateException("Unavailable")), Result.success(emptyList<StreamInfo>()))) {
            val vm = load(result)
            val state = vm.uiState.value
            assertNotNull(state.mediaInfo)
            assertNull(state.selectedStream)
            assertTrue(state.availableStreams.isEmpty())
            assertFalse(state.errorMessage.isNullOrBlank())
            vm.startDownload()
            assertNull(queued)
        }
    }

    @Test fun `adaptive downloads choose the highest compatible audio track`() {
        val aac = StreamInfo("aac", format = "m4a", codec = "mp4a.40.2", isAudioOnly = true, bitrate = 128)
        val opus = StreamInfo("opus", format = "webm", codec = "opus", isAudioOnly = true, bitrate = 256)
        for ((format, expected) in listOf("mp4" to aac, "webm" to opus)) {
            val video = StreamInfo("video", format = format, isVideoOnly = true)
            val vm = load(Result.success(listOf(video, opus, aac.copy(bitrate = 64), aac)))
            vm.startDownload(video)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(video to expected, queued)
            assertNotNull(vm.uiState.value.downloadEnqueuedMessage)
        }
    }

    @Test fun `startBatchDownload skips already saved slides and warns when all are duplicates`() {
        val slides = listOf(
            StreamInfo("https://cdn.example/s1.jpg", quality = "Slide 1", format = "jpg", mimeType = "image/jpeg", mediaIndex = 0),
            StreamInfo("https://cdn.example/s2.jpg", quality = "Slide 2", format = "jpg", mimeType = "image/jpeg", mediaIndex = 1),
            StreamInfo("https://cdn.example/s3.mp4", quality = "Slide 3", format = "mp4", mimeType = "video/mp4", mediaIndex = 2)
        )
        queuedTasks.clear()
        duplicateQualities.clear()
        duplicateQualities.add("Slide 1")

        val vm = load(Result.success(slides))
        vm.startBatchDownload(slides)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(listOf("Slide 2", "Slide 3"), queuedTasks.map { it.selectedQuality })
        assertEquals(listOf("image/jpeg", "video/mp4"), queuedTasks.map { it.mimeType })
        assertEquals("Queued 2 items (1 already saved)", vm.uiState.value.downloadEnqueuedMessage)
        assertNull(vm.uiState.value.errorMessage)

        duplicateQualities.addAll(listOf("Slide 2", "Slide 3"))
        vm.clearEnqueuedMessage()
        vm.startBatchDownload(slides)
        shadowOf(Looper.getMainLooper()).idle()

        assertNull(vm.uiState.value.downloadEnqueuedMessage)
        assertEquals("All slides are already queued or saved.", vm.uiState.value.errorMessage)
    }

    @Test fun `selectPreferredStream matches prefix 1080p60 MP4 prefers progressive 720p and falls back within limit`() = kotlinx.coroutines.runBlocking {
        val updateUseCase = UpdateSettingsUseCase(settings)
        updateUseCase.updateWifiOnlyDownload(true)
        assertTrue(currentSettings.wifiOnlyDownload)

        val progressive360 = StreamInfo("https://example/360.mp4", quality = "360p", format = "mp4", isVideoOnly = false)
        val progressive720 = StreamInfo("https://example/720.mp4", quality = "720p", format = "mp4", isVideoOnly = false)
        val adaptive720 = StreamInfo("https://example/720v.mp4", quality = "720p", format = "mp4", isVideoOnly = true)
        val adaptive1080Webm = StreamInfo("https://example/1080.webm", quality = "1080p60", format = "webm", isVideoOnly = true)
        val adaptive1080Mp4 = StreamInfo("https://example/1080.mp4", quality = "1080p60", format = "mp4", isVideoOnly = true)
        val audio = StreamInfo("https://example/audio.m4a", quality = "128 kbps", format = "m4a", isAudioOnly = true)

        updateUseCase.updatePreferredQuality("1080p")
        val vm1080 = load(Result.success(listOf(audio, progressive360, adaptive1080Webm, adaptive1080Mp4, progressive720)))
        assertEquals(adaptive1080Mp4, vm1080.uiState.value.selectedStream)

        updateUseCase.updatePreferredQuality("720p")
        val vm720 = load(Result.success(listOf(audio, progressive360, adaptive720, progressive720, adaptive1080Mp4)))
        assertEquals(progressive720, vm720.uiState.value.selectedStream)

        // When exact/prefix match for 480p is absent, pick highest resolution <= 480p (360p)
        val fallback480 = vm720.selectPreferredStream(listOf(audio, adaptive1080Mp4, progressive360, progressive720), "480p")
        assertEquals(progressive360, fallback480)
    }

    @Test fun `playlist extraction selects all videos toggles selection and enqueues batch with quality`() = kotlinx.coroutines.runBlocking {
        queuedTasks.clear()
        duplicateQualities.clear()
        UpdateSettingsUseCase(settings).updatePreferredQuality("720p")

        val playlistItems = listOf(
            PlaylistItem("vid11111111", "First Episode", "Channel A", durationSeconds = 120, url = "https://www.youtube.com/watch?v=vid11111111"),
            PlaylistItem("vid22222222", "Second Episode", "Channel A", durationSeconds = 240, url = "https://www.youtube.com/watch?v=vid22222222"),
            PlaylistItem("vid33333333", "Third Episode", "Channel A", durationSeconds = 300, url = "https://www.youtube.com/watch?v=vid33333333")
        )
        val playlistMedia = MediaInfo(
            id = "PLtestplaylist123",
            platform = PlatformId.YOUTUBE,
            title = "Kotlin Course Playlist",
            thumbnailUrl = "https://img.youtube.com/vi/vid11111111/hqdefault.jpg",
            sourceUrl = "https://www.youtube.com/playlist?list=PLtestplaylist123",
            playlistItems = playlistItems
        )

        val resolvedVideoIds = mutableListOf<String>()
        val adapter = object : PlatformAdapter {
            override val platformId = PlatformId.YOUTUBE
            override val platformName = "YouTube"
            override fun canHandle(url: String) = true
            override suspend fun extractMediaInfo(url: String) = Result.success(playlistMedia)
            override suspend fun resolveStreams(mediaId: String): Result<List<StreamInfo>> {
                resolvedVideoIds.add(mediaId)
                return Result.success(
                    listOf(
                        StreamInfo("https://cdn.example/$mediaId-720.mp4", quality = "720p", format = "mp4", isVideoOnly = false),
                        StreamInfo("https://cdn.example/$mediaId-1080.mp4", quality = "1080p60", format = "mp4", isVideoOnly = true),
                        StreamInfo("https://cdn.example/$mediaId-audio.m4a", quality = "128 kbps", format = "m4a", codec = "mp4a.40.2", isAudioOnly = true, bitrate = 128)
                    )
                )
            }
            override suspend fun healthCheck() = AdapterStatus.OPERATIONAL
        }

        val resolver = PlatformResolver(listOf(adapter))
        val vm = HomeViewModel(
            ProcessUrlUseCase(resolver),
            ResolveStreamsUseCase(resolver),
            EnqueueDownloadUseCase(downloads),
            GetSettingsUseCase(settings)
        )

        vm.onUrlChange(playlistMedia.sourceUrl)
        vm.processUrl()
        shadowOf(Looper.getMainLooper()).idle()

        val initialState = vm.uiState.value
        assertTrue(initialState.mediaInfo?.isPlaylist == true)
        assertEquals(setOf("vid11111111", "vid22222222", "vid33333333"), initialState.selectedPlaylistVideoIds)
        assertEquals("720p", initialState.playlistQuality)

        // Uncheck second item and switch batch quality to 1080p
        vm.onTogglePlaylistVideo("vid22222222")
        assertEquals(setOf("vid11111111", "vid33333333"), vm.uiState.value.selectedPlaylistVideoIds)
        vm.onSelectPlaylistQuality("1080p")
        assertEquals("1080p", vm.uiState.value.playlistQuality)

        vm.startPlaylistBatchDownload()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(listOf("vid11111111", "vid33333333"), resolvedVideoIds)
        assertEquals(listOf("vid11111111", "vid33333333"), queuedTasks.map { it.mediaId })
        assertEquals(listOf("1080p60", "1080p60"), queuedTasks.map { it.selectedQuality })
        assertEquals("Queued 2 playlist downloads", vm.uiState.value.downloadEnqueuedMessage)

        // Select All / Clear All helpers
        vm.onSelectAllPlaylistVideos(false)
        assertTrue(vm.uiState.value.selectedPlaylistVideoIds.isEmpty())
        vm.onSelectAllPlaylistVideos(true)
        assertEquals(3, vm.uiState.value.selectedPlaylistVideoIds.size)
    }

    @Test fun `playlist Audio quality prefers m4a over higher-bitrate webm and falls back to webm when alone`() = kotlinx.coroutines.runBlocking {
        queuedTasks.clear()
        duplicateQualities.clear()
        UpdateSettingsUseCase(settings).updatePreferredQuality("720p")

        val playlistMedia = MediaInfo(
            id = "PLaudioPref123",
            platform = PlatformId.YOUTUBE,
            title = "Audio Preference Test",
            sourceUrl = "https://www.youtube.com/playlist?list=PLaudioPref123",
            playlistItems = listOf(
                PlaylistItem("vidM4aPrefer", "Has M4A And WebM", "Channel A", url = "https://www.youtube.com/watch?v=vidM4aPrefer"),
                PlaylistItem("vidWebmOnly1", "WebM Only", "Channel A", url = "https://www.youtube.com/watch?v=vidWebmOnly1")
            )
        )

        val m4aStream = StreamInfo("https://cdn.example/audio.m4a", quality = "128 kbps", format = "m4a", mimeType = "audio/mp4", codec = "mp4a.40.2", isAudioOnly = true, bitrate = 128)
        val webmAudio = StreamInfo("https://cdn.example/audio.webm", quality = "160 kbps", format = "webm", mimeType = "audio/webm", codec = "opus", isAudioOnly = true, bitrate = 160)

        val adapter = object : PlatformAdapter {
            override val platformId = PlatformId.YOUTUBE
            override val platformName = "YouTube"
            override fun canHandle(url: String) = true
            override suspend fun extractMediaInfo(url: String) = Result.success(playlistMedia)
            override suspend fun resolveStreams(mediaId: String) = when (mediaId) {
                "vidM4aPrefer" -> Result.success(listOf(webmAudio, m4aStream))
                else -> Result.success(listOf(webmAudio))
            }
            override suspend fun healthCheck() = AdapterStatus.OPERATIONAL
        }

        val resolver = PlatformResolver(listOf(adapter))
        val vm = HomeViewModel(
            ProcessUrlUseCase(resolver),
            ResolveStreamsUseCase(resolver),
            EnqueueDownloadUseCase(downloads),
            GetSettingsUseCase(settings)
        )

        vm.onUrlChange(playlistMedia.sourceUrl)
        vm.processUrl()
        shadowOf(Looper.getMainLooper()).idle()

        vm.onSelectPlaylistQuality("Audio")
        vm.startPlaylistBatchDownload()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(listOf("vidM4aPrefer", "vidWebmOnly1"), queuedTasks.map { it.mediaId })
        assertEquals(listOf("m4a", "webm"), queuedTasks.map { it.selectedFormat })
        assertEquals(listOf("audio/mp4", "audio/webm"), queuedTasks.map { it.mimeType })
    }

    @Test fun `playlist downloads organize into playlist subfolder and number episodes without double numbering`() = kotlinx.coroutines.runBlocking {
        queuedTasks.clear()
        duplicateQualities.clear()
        UpdateSettingsUseCase(settings).updatePreferredQuality("720p")

        val playlistItems = (1..100).map { num ->
            val title = when (num) {
                1 -> "001 - Intro Lesson"
                12 -> "Unnumbered Topic"
                15 -> "15. Already Dotted"
                else -> "Video $num"
            }
            PlaylistItem(
                videoId = "vid_${num.toString().padStart(3, '0')}",
                title = title,
                author = "Teacher",
                url = "https://www.youtube.com/watch?v=vid_${num.toString().padStart(3, '0')}"
            )
        }
        val playlistMedia = MediaInfo(
            id = "PLfolderTest",
            platform = PlatformId.YOUTUBE,
            title = "Lugha (Nah-wu): Full/Series",
            sourceUrl = "https://www.youtube.com/playlist?list=PLfolderTest",
            playlistItems = playlistItems,
            totalPlaylistCount = 100
        )

        val audioStream = StreamInfo("https://cdn.example/audio.m4a", quality = "128 kbps", format = "m4a", mimeType = "audio/mp4", isAudioOnly = true, bitrate = 128)
        val adapter = object : PlatformAdapter {
            override val platformId = PlatformId.YOUTUBE
            override val platformName = "YouTube"
            override fun canHandle(url: String) = true
            override suspend fun extractMediaInfo(url: String) = Result.success(playlistMedia)
            override suspend fun resolveStreams(mediaId: String) = Result.success(listOf(audioStream))
            override suspend fun healthCheck() = AdapterStatus.OPERATIONAL
        }

        val resolver = PlatformResolver(listOf(adapter))
        val vm = HomeViewModel(
            ProcessUrlUseCase(resolver),
            ResolveStreamsUseCase(resolver),
            EnqueueDownloadUseCase(downloads),
            GetSettingsUseCase(settings)
        )

        vm.onUrlChange(playlistMedia.sourceUrl)
        vm.processUrl()
        shadowOf(Looper.getMainLooper()).idle()

        vm.onSelectAllPlaylistVideos(false)
        vm.onTogglePlaylistVideo("vid_001")
        vm.onTogglePlaylistVideo("vid_012")
        vm.onTogglePlaylistVideo("vid_015")
        vm.onSelectPlaylistQuality("Audio")
        vm.startPlaylistBatchDownload()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(
            listOf("001 - Intro Lesson", "012 - Unnumbered Topic", "15. Already Dotted"),
            queuedTasks.map { it.title }
        )
        assertEquals(
            listOf("Lugha (Nah-wu)_ Full_Series", "Lugha (Nah-wu)_ Full_Series", "Lugha (Nah-wu)_ Full_Series"),
            queuedTasks.map { it.subfolder }
        )
        assertEquals(listOf("Teacher", "Teacher", "Teacher"), queuedTasks.map { it.artist })
        assertEquals(
            listOf("Lugha (Nah-wu): Full/Series", "Lugha (Nah-wu): Full/Series", "Lugha (Nah-wu): Full/Series"),
            queuedTasks.map { it.album }
        )
        assertEquals(listOf(1, 12, 15), queuedTasks.map { it.trackNumber })
        assertEquals(listOf(100, 100, 100), queuedTasks.map { it.totalTracks })

        // Turning off both toggles preserves raw titles and clears subfolder
        queuedTasks.clear()
        vm.onSelectAllPlaylistVideos(false)
        vm.onTogglePlaylistVideo("vid_012")
        vm.onToggleOrganizeInPlaylistFolder(false)
        vm.onToggleNumberPlaylistEpisodes(false)
        vm.startPlaylistBatchDownload()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(listOf("Unnumbered Topic"), queuedTasks.map { it.title })
        assertEquals(listOf(null), queuedTasks.map { it.subfolder })
    }

    @Test fun `clipboard detection surfaces supported link supports dismiss and fetches on accept`() {
        val adapter = object : PlatformAdapter {
            override val platformId = PlatformId.YOUTUBE
            override val platformName = "YouTube"
            override fun canHandle(url: String) = true
            override suspend fun extractMediaInfo(url: String) = Result.success(
                MediaInfo("jNQXAC9IVRw", PlatformId.YOUTUBE, "Me at the zoo", sourceUrl = url)
            )
            override suspend fun resolveStreams(mediaId: String) = Result.success(
                listOf(StreamInfo("https://cdn.example/video.mp4", quality = "720p", format = "mp4"))
            )
            override suspend fun healthCheck() = AdapterStatus.OPERATIONAL
        }
        val resolver = PlatformResolver(listOf(adapter))
        val vm = HomeViewModel(
            ProcessUrlUseCase(resolver),
            ResolveStreamsUseCase(resolver),
            EnqueueDownloadUseCase(downloads),
            GetSettingsUseCase(settings)
        )

        // Ignores unsupported URL
        vm.onClipboardTextDetected("https://example.com/article")
        assertNull(vm.uiState.value.clipboardSuggestionUrl)

        // Detects wrapped supported link
        vm.onClipboardTextDetected("Watch this: https://youtube.com/watch?v=jNQXAC9IVRw!")
        assertEquals("https://youtube.com/watch?v=jNQXAC9IVRw", vm.uiState.value.clipboardSuggestionUrl)
        assertEquals(PlatformId.YOUTUBE, vm.uiState.value.clipboardSuggestionPlatform)

        // Dismiss hides suggestion and stays dismissed for same link
        vm.dismissClipboardSuggestion()
        assertNull(vm.uiState.value.clipboardSuggestionUrl)
        vm.onClipboardTextDetected("https://youtube.com/watch?v=jNQXAC9IVRw")
        assertNull(vm.uiState.value.clipboardSuggestionUrl)

        // New supported link appears cleanly and accept populates URL + fetches
        vm.onClipboardTextDetected("https://youtube.com/watch?v=another12345")
        assertEquals("https://youtube.com/watch?v=another12345", vm.uiState.value.clipboardSuggestionUrl)
        vm.acceptClipboardSuggestion()
        shadowOf(Looper.getMainLooper()).idle()

        assertNull(vm.uiState.value.clipboardSuggestionUrl)
        assertEquals("https://youtube.com/watch?v=another12345", vm.uiState.value.urlInput)
        assertEquals("Me at the zoo", vm.uiState.value.mediaInfo?.title)
    }

    @Test
    fun `submitInput routes keywords to search and URLs to extraction, selecting result opens preview`() {
        val sampleResult = SearchResultItem(
            id = "jNQXAC9IVRw",
            platform = PlatformId.YOUTUBE,
            title = "Me at the zoo",
            author = "jawed",
            durationSeconds = 19,
            url = "https://www.youtube.com/watch?v=jNQXAC9IVRw"
        )
        var searchedQuery: String? = null
        var extractedUrl: String? = null
        val adapter = object : PlatformAdapter {
            override val platformId = PlatformId.YOUTUBE
            override val platformName = "YouTube"
            override fun canHandle(url: String) = url.contains("youtube.com")
            override suspend fun extractMediaInfo(url: String): Result<MediaInfo> {
                extractedUrl = url
                return Result.success(MediaInfo("jNQXAC9IVRw", PlatformId.YOUTUBE, "Me at the zoo", sourceUrl = url))
            }
            override suspend fun resolveStreams(mediaId: String) = Result.success(
                listOf(StreamInfo("https://cdn.example/video.mp4", quality = "720p", format = "mp4"))
            )
            override suspend fun healthCheck() = AdapterStatus.OPERATIONAL
        }
        val searcher = object : com.mediasaver.core.domain.search.MediaSearcher {
            override suspend fun search(query: String, limit: Int): Result<List<SearchResultItem>> {
                searchedQuery = query
                return Result.success(listOf(sampleResult))
            }
        }
        val resolver = PlatformResolver(listOf(adapter))
        val vm = HomeViewModel(
            processUrlUseCase = ProcessUrlUseCase(resolver),
            resolveStreamsUseCase = ResolveStreamsUseCase(resolver),
            enqueueDownloadUseCase = EnqueueDownloadUseCase(downloads),
            getSettingsUseCase = GetSettingsUseCase(settings),
            searchMediaUseCase = SearchMediaUseCase(searcher)
        )

        vm.onUrlChange("Surah Al-Fatihah")
        assertTrue(vm.uiState.value.isKeywordQuery)
        vm.submitInput()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("Surah Al-Fatihah", searchedQuery)
        assertNull(extractedUrl)
        assertEquals(listOf(sampleResult), vm.uiState.value.searchResults)

        vm.onSelectSearchResult(sampleResult)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(sampleResult.url, extractedUrl)
        assertEquals(sampleResult.url, vm.uiState.value.urlInput)
        assertTrue(vm.uiState.value.searchResults.isEmpty())
        assertEquals("Me at the zoo", vm.uiState.value.mediaInfo?.title)

        // Direct URL skips search and goes straight to extraction
        searchedQuery = null
        extractedUrl = null
        vm.onUrlChange("https://www.youtube.com/watch?v=direct12345")
        assertFalse(vm.uiState.value.isKeywordQuery)
        vm.submitInput()
        shadowOf(Looper.getMainLooper()).idle()

        assertNull(searchedQuery)
        assertEquals("https://www.youtube.com/watch?v=direct12345", extractedUrl)
    }

    @Test
    fun `selectPreviewStream pairs adaptive video with companion audio, supports audio, and rejects images or http`() {
        val dash360 = StreamInfo("https://cdn.example/360.mp4", quality = "360p", format = "mp4", mimeType = "video/mp4", isVideoOnly = true)
        val dash720 = StreamInfo("https://cdn.example/720.mp4", quality = "720p", format = "mp4", mimeType = "video/mp4", isVideoOnly = true)
        val dash1080 = StreamInfo("https://cdn.example/1080.mp4", quality = "1080p", format = "mp4", mimeType = "video/mp4", isVideoOnly = true)
        val prog360 = StreamInfo("https://cdn.example/prog360.mp4", quality = "360p", format = "mp4", mimeType = "video/mp4")
        val prog720 = StreamInfo("https://cdn.example/prog720.mp4", quality = "720p", format = "mp4", mimeType = "video/mp4")
        val audio128 = StreamInfo("https://cdn.example/audio.m4a", quality = "Audio", format = "m4a", mimeType = "audio/mp4", isAudioOnly = true, bitrate = 128_000)
        val httpVideo = StreamInfo("http://cdn.example/insecure.mp4", quality = "720p", format = "mp4", mimeType = "video/mp4")
        val imageSlide = StreamInfo("https://cdn.example/photo.jpg", quality = "Original", format = "jpg", mimeType = "image/jpeg")

        // Selected adaptive 1080p video pairs directly with compatible audio
        assertEquals(
            HomeViewModel.PreviewStreamPlan(dash1080, audio128, isVideo = true),
            HomeViewModel.selectPreviewStream(dash1080, listOf(dash1080, prog360, prog720, audio128))
        )
        // With no selection and only adaptive streams, prefers <= 720p MP4 paired with audio
        assertEquals(
            HomeViewModel.PreviewStreamPlan(dash720, audio128, isVideo = true),
            HomeViewModel.selectPreviewStream(null, listOf(dash360, dash720, dash1080, audio128))
        )
        // Adaptive video without any audio falls back to null when nothing else is playable
        assertNull(HomeViewModel.selectPreviewStream(dash1080, listOf(dash1080)))
        // Selected audio stays audio-only
        assertEquals(
            HomeViewModel.PreviewStreamPlan(audio128, null, isVideo = false),
            HomeViewModel.selectPreviewStream(audio128, listOf(prog720, audio128))
        )
        assertNull(HomeViewModel.selectPreviewStream(imageSlide, listOf(imageSlide)))
        assertNull(HomeViewModel.selectPreviewStream(httpVideo, listOf(httpVideo)))
    }

    @Test
    fun `playSearchResult emits adaptive video plan with companionAudioUrl when progressive streams are absent`() {
        val dash360 = StreamInfo("https://cdn.example/dash360.mp4", quality = "360p", format = "mp4", mimeType = "video/mp4", codec = "avc1.4d401e", isVideoOnly = true)
        val dash1080 = StreamInfo("https://cdn.example/dash1080.mp4", quality = "1080p", format = "mp4", mimeType = "video/mp4", codec = "avc1.640028", isVideoOnly = true)
        val audio128 = StreamInfo("https://cdn.example/audio128.m4a", quality = "128 kbps", format = "m4a", mimeType = "audio/mp4", codec = "mp4a.40.2", isAudioOnly = true, bitrate = 128_000)
        val sampleResult = SearchResultItem(
            id = "jNQXAC9IVRw",
            platform = PlatformId.YOUTUBE,
            title = "Me at the zoo",
            author = "jawed",
            thumbnailUrl = "https://i.ytimg.com/vi/jNQXAC9IVRw/mqdefault.jpg",
            durationSeconds = 19,
            url = "https://www.youtube.com/watch?v=jNQXAC9IVRw"
        )
        val adapter = object : PlatformAdapter {
            override val platformId = PlatformId.YOUTUBE
            override val platformName = "YouTube"
            override fun canHandle(url: String) = true
            override suspend fun extractMediaInfo(url: String) = Result.success(
                MediaInfo("jNQXAC9IVRw", PlatformId.YOUTUBE, "Me at the zoo", durationSeconds = 19, sourceUrl = url)
            )
            override suspend fun resolveStreams(mediaId: String) = Result.success(listOf(dash360, dash1080, audio128))
            override suspend fun healthCheck() = AdapterStatus.OPERATIONAL
        }
        val resolver = PlatformResolver(listOf(adapter))
        val vm = HomeViewModel(
            processUrlUseCase = ProcessUrlUseCase(resolver),
            resolveStreamsUseCase = ResolveStreamsUseCase(resolver),
            enqueueDownloadUseCase = EnqueueDownloadUseCase(downloads),
            getSettingsUseCase = GetSettingsUseCase(settings)
        )

        vm.playSearchResult(sampleResult)
        shadowOf(Looper.getMainLooper()).idle()

        val req = vm.uiState.value.pendingOnlinePlayback
        assertNotNull(req)
        assertTrue(req!!.isVideo)
        assertEquals(dash360.url, req.task.filePath)
        assertEquals(audio128.url, req.companionAudioUrl)
        assertEquals(dash360, req.activeStream)
        assertEquals(listOf(dash360, dash1080, audio128), req.availableStreams)
    }

    @Test
    fun `playCurrentMediaPreview and playSearchResult emit online playback request without clearing results`() {
        val progStream = StreamInfo("https://cdn.example/prog360.mp4", quality = "360p", format = "mp4", mimeType = "video/mp4")
        val sampleResult = SearchResultItem(
            id = "jNQXAC9IVRw",
            platform = PlatformId.YOUTUBE,
            title = "Me at the zoo",
            author = "jawed",
            thumbnailUrl = "https://i.ytimg.com/vi/jNQXAC9IVRw/mqdefault.jpg",
            durationSeconds = 19,
            url = "https://www.youtube.com/watch?v=jNQXAC9IVRw"
        )
        val adapter = object : PlatformAdapter {
            override val platformId = PlatformId.YOUTUBE
            override val platformName = "YouTube"
            override fun canHandle(url: String) = true
            override suspend fun extractMediaInfo(url: String) = Result.success(
                MediaInfo("jNQXAC9IVRw", PlatformId.YOUTUBE, "Me at the zoo", durationSeconds = 19, sourceUrl = url)
            )
            override suspend fun resolveStreams(mediaId: String) = Result.success(listOf(progStream))
            override suspend fun healthCheck() = AdapterStatus.OPERATIONAL
        }
        val searcher = object : com.mediasaver.core.domain.search.MediaSearcher {
            override suspend fun search(query: String, limit: Int) = Result.success(listOf(sampleResult))
        }
        val resolver = PlatformResolver(listOf(adapter))
        val vm = HomeViewModel(
            processUrlUseCase = ProcessUrlUseCase(resolver),
            resolveStreamsUseCase = ResolveStreamsUseCase(resolver),
            enqueueDownloadUseCase = EnqueueDownloadUseCase(downloads),
            getSettingsUseCase = GetSettingsUseCase(settings),
            searchMediaUseCase = SearchMediaUseCase(searcher)
        )

        vm.searchMedia("zoo")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf(sampleResult), vm.uiState.value.searchResults)

        vm.playSearchResult(sampleResult)
        shadowOf(Looper.getMainLooper()).idle()

        val req = vm.uiState.value.pendingOnlinePlayback
        assertNotNull(req)
        assertTrue(req!!.isVideo)
        assertEquals(progStream.url, req.task.filePath)
        assertEquals(listOf(sampleResult), vm.uiState.value.searchResults)
        assertNull(vm.uiState.value.loadingPlaybackItemId)

        vm.consumePendingOnlinePlayback()
        assertNull(vm.uiState.value.pendingOnlinePlayback)

        vm.processUrl(sampleResult.url)
        shadowOf(Looper.getMainLooper()).idle()
        vm.playCurrentMediaPreview()
        assertEquals(progStream.url, vm.uiState.value.pendingOnlinePlayback?.task?.filePath)
    }

    @Test
    fun `search filters, pagination deduplication, and recent search history work end to end`() {
        val historyFlow = kotlinx.coroutines.flow.MutableStateFlow<List<String>>(emptyList())
        val fakeHistory = object : com.mediasaver.core.domain.repository.SearchHistoryRepository {
            override val recentQueries = historyFlow
            override suspend fun recordQuery(query: String) {
                historyFlow.value = (listOf(query) + historyFlow.value.filterNot { it == query }).take(12)
            }
            override suspend fun removeQuery(query: String) {
                historyFlow.value = historyFlow.value.filterNot { it == query }
            }
            override suspend fun clearHistory() {
                historyFlow.value = emptyList()
            }
        }
        val item1 = SearchResultItem("vid1", PlatformId.YOUTUBE, "One", "A", durationSeconds = 120, url = "https://www.youtube.com/watch?v=vid1")
        val item2 = SearchResultItem("vid2", PlatformId.YOUTUBE, "Two", "B", durationSeconds = 180, url = "https://www.youtube.com/watch?v=vid2")
        val recordedCalls = mutableListOf<Triple<String, SearchFilter, String?>>()

        val searcher = object : com.mediasaver.core.domain.search.MediaSearcher {
            override suspend fun search(query: String, limit: Int) = Result.success(emptyList<SearchResultItem>())
            override suspend fun searchPage(
                query: String,
                filter: SearchFilter,
                pageToken: String?,
                limit: Int
            ): Result<SearchPage> {
                recordedCalls.add(Triple(query, filter, pageToken))
                return if (pageToken == null) {
                    Result.success(SearchPage(listOf(item1), nextPageToken = "tok_page_2"))
                } else {
                    Result.success(SearchPage(listOf(item1, item2), nextPageToken = null))
                }
            }
        }
        val adapter = object : PlatformAdapter {
            override val platformId = PlatformId.YOUTUBE
            override val platformName = "YouTube"
            override fun canHandle(url: String) = true
            override suspend fun extractMediaInfo(url: String) = Result.failure<MediaInfo>(IllegalStateException())
            override suspend fun resolveStreams(mediaId: String) = Result.success(emptyList<StreamInfo>())
            override suspend fun healthCheck() = AdapterStatus.OPERATIONAL
        }
        val resolver = PlatformResolver(listOf(adapter))
        val vm = HomeViewModel(
            processUrlUseCase = ProcessUrlUseCase(resolver),
            resolveStreamsUseCase = ResolveStreamsUseCase(resolver),
            enqueueDownloadUseCase = EnqueueDownloadUseCase(downloads),
            getSettingsUseCase = GetSettingsUseCase(settings),
            searchMediaUseCase = SearchMediaUseCase(searcher),
            searchHistoryRepository = fakeHistory
        )

        vm.searchMedia("nasheed")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf("nasheed"), vm.uiState.value.recentSearches)
        assertEquals(listOf(item1), vm.uiState.value.searchResults)
        assertEquals("tok_page_2", vm.uiState.value.nextSearchPageToken)

        vm.loadMoreSearchResults()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf(item1, item2), vm.uiState.value.searchResults)
        assertNull(vm.uiState.value.nextSearchPageToken)

        vm.onSelectSearchFilter(SearchFilter.SHORT)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(SearchFilter.SHORT, vm.uiState.value.searchFilter)
        assertEquals(Triple("nasheed", SearchFilter.SHORT, null), recordedCalls.last())

        vm.onRemoveRecentSearch("nasheed")
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(vm.uiState.value.recentSearches.isEmpty())

        vm.searchMedia("darsa")
        shadowOf(Looper.getMainLooper()).idle()
        vm.onClearRecentSearches()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(vm.uiState.value.recentSearches.isEmpty())
    }

    @Test
    fun `handleBackNavigation restores search results from preview, then clears to clean Home`() {
        val sampleResult = SearchResultItem(
            id = "bk1",
            platform = PlatformId.YOUTUBE,
            title = "Back Test Lecture",
            author = "Teacher",
            durationSeconds = 300,
            url = "https://www.youtube.com/watch?v=bk1"
        )
        val sampleMedia = MediaInfo(
            id = "bk1",
            platform = PlatformId.YOUTUBE,
            title = "Back Test Lecture",
            author = "Teacher",
            sourceUrl = sampleResult.url
        )
        val adapter = object : PlatformAdapter {
            override val platformId = PlatformId.YOUTUBE
            override val platformName = "YouTube"
            override fun canHandle(url: String) = true
            override suspend fun extractMediaInfo(url: String) = Result.success(sampleMedia)
            override suspend fun resolveStreams(mediaId: String) = Result.success(
                listOf(StreamInfo(url = "https://cdn.example/bk1.mp4", quality = "720p", format = "mp4"))
            )
            override suspend fun healthCheck() = AdapterStatus.OPERATIONAL
        }
        val searcher = object : com.mediasaver.core.domain.search.MediaSearcher {
            override suspend fun search(query: String, limit: Int) = Result.success(listOf(sampleResult))
            override suspend fun searchPage(
                query: String,
                filter: SearchFilter,
                pageToken: String?,
                limit: Int
            ) = Result.success(SearchPage(listOf(sampleResult), nextPageToken = "next_tok"))
        }
        val resolver = PlatformResolver(listOf(adapter))
        val vm = HomeViewModel(
            processUrlUseCase = ProcessUrlUseCase(resolver),
            resolveStreamsUseCase = ResolveStreamsUseCase(resolver),
            enqueueDownloadUseCase = EnqueueDownloadUseCase(downloads),
            getSettingsUseCase = GetSettingsUseCase(settings),
            searchMediaUseCase = SearchMediaUseCase(searcher)
        )

        // Clean Home does not consume Back
        assertFalse(vm.uiState.value.hasBackDestination)
        assertFalse(vm.handleBackNavigation())

        // Search -> select result -> preview loaded
        vm.searchMedia("quran")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf(sampleResult), vm.uiState.value.searchResults)

        vm.onSelectSearchResult(sampleResult)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("bk1", vm.uiState.value.mediaInfo?.id)
        assertTrue(vm.uiState.value.searchResults.isEmpty())

        // First Back restores search results and query
        assertTrue(vm.handleBackNavigation())
        assertNull(vm.uiState.value.mediaInfo)
        assertEquals("quran", vm.uiState.value.lastSearchQuery)
        assertEquals("quran", vm.uiState.value.urlInput)
        assertEquals("next_tok", vm.uiState.value.nextSearchPageToken)
        assertEquals(listOf(sampleResult), vm.uiState.value.searchResults)

        // Second Back returns to clean Home
        assertTrue(vm.handleBackNavigation())
        assertFalse(vm.uiState.value.hasBackDestination)
        assertTrue(vm.uiState.value.searchResults.isEmpty())
        assertEquals("", vm.uiState.value.urlInput)

        // Third Back yields to double-back exit guard
        assertFalse(vm.handleBackNavigation())
    }
}
