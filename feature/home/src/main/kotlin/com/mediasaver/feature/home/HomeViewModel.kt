package com.mediasaver.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediasaver.core.common.FileNameSanitizer
import com.mediasaver.core.common.PlatformDetector
import com.mediasaver.core.common.UrlValidator
import com.mediasaver.core.domain.repository.SearchHistoryRepository
import com.mediasaver.core.domain.search.MediaSearcher
import com.mediasaver.core.domain.usecase.EnqueueDownloadUseCase
import com.mediasaver.core.domain.usecase.GetSettingsUseCase
import com.mediasaver.core.domain.usecase.ProcessUrlUseCase
import com.mediasaver.core.domain.usecase.ResolveStreamsUseCase
import com.mediasaver.core.domain.usecase.SearchMediaUseCase
import com.mediasaver.core.model.DownloadStatus
import com.mediasaver.core.model.DownloadTask
import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.SearchFilter
import com.mediasaver.core.model.SearchResultItem
import com.mediasaver.core.model.companionAudio
import com.mediasaver.core.model.StreamInfo
import com.mediasaver.core.model.error.AppError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

private object NoOpSearchHistoryRepository : SearchHistoryRepository {
    override val recentQueries: Flow<List<String>> = emptyFlow()
    override suspend fun recordQuery(query: String) {}
    override suspend fun removeQuery(query: String) {}
    override suspend fun clearHistory() {}
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val processUrlUseCase: ProcessUrlUseCase,
    private val resolveStreamsUseCase: ResolveStreamsUseCase,
    private val enqueueDownloadUseCase: EnqueueDownloadUseCase,
    private val getSettingsUseCase: GetSettingsUseCase,
    private val searchMediaUseCase: SearchMediaUseCase,
    private val searchHistoryRepository: SearchHistoryRepository
) : ViewModel() {

    constructor(
        processUrlUseCase: ProcessUrlUseCase,
        resolveStreamsUseCase: ResolveStreamsUseCase,
        enqueueDownloadUseCase: EnqueueDownloadUseCase,
        getSettingsUseCase: GetSettingsUseCase,
        searchMediaUseCase: SearchMediaUseCase
    ) : this(
        processUrlUseCase = processUrlUseCase,
        resolveStreamsUseCase = resolveStreamsUseCase,
        enqueueDownloadUseCase = enqueueDownloadUseCase,
        getSettingsUseCase = getSettingsUseCase,
        searchMediaUseCase = searchMediaUseCase,
        searchHistoryRepository = NoOpSearchHistoryRepository
    )

    constructor(
        processUrlUseCase: ProcessUrlUseCase,
        resolveStreamsUseCase: ResolveStreamsUseCase,
        enqueueDownloadUseCase: EnqueueDownloadUseCase,
        getSettingsUseCase: GetSettingsUseCase
    ) : this(
        processUrlUseCase = processUrlUseCase,
        resolveStreamsUseCase = resolveStreamsUseCase,
        enqueueDownloadUseCase = enqueueDownloadUseCase,
        getSettingsUseCase = getSettingsUseCase,
        searchMediaUseCase = SearchMediaUseCase(
            object : MediaSearcher {
                override suspend fun search(query: String, limit: Int): Result<List<SearchResultItem>> =
                    Result.success(emptyList())
            }
        ),
        searchHistoryRepository = NoOpSearchHistoryRepository
    )

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private data class SavedSearchSnapshot(
        val query: String,
        val results: List<SearchResultItem>,
        val nextPageToken: String?,
        val filter: SearchFilter
    )

    private var extraction: Job? = null
    private var searchJob: Job? = null
    private var loadMoreJob: Job? = null
    private var previewJob: Job? = null
    private var dismissedClipboardUrl: String? = null
    private var savedSearchSnapshot: SavedSearchSnapshot? = null

    init {
        viewModelScope.launch {
            searchHistoryRepository.recentQueries.collect { entries ->
                _uiState.update { it.copy(recentSearches = entries) }
            }
        }
    }

    fun onUrlChange(newUrl: String) {
        if (newUrl == _uiState.value.urlInput) return
        extraction?.cancel()
        searchJob?.cancel()
        loadMoreJob?.cancel()
        val detected = PlatformDetector.detect(newUrl)
        val trimmedNew = newUrl.trim()
        val shouldClearResults = trimmedNew.isEmpty() || detected != PlatformId.UNKNOWN || HomeUiState.looksLikeUrl(trimmedNew)
        if (trimmedNew.isEmpty()) {
            savedSearchSnapshot = null
        }
        _uiState.update {
            val matchedSuggestion = trimmedNew.isNotEmpty() && trimmedNew == it.clipboardSuggestionUrl
            if (matchedSuggestion) {
                dismissedClipboardUrl = trimmedNew
            }
            it.copy(
                urlInput = newUrl,
                mediaInfo = null,
                selectedStream = null,
                availableStreams = emptyList(),
                selectedPlaylistVideoIds = emptySet(),
                playlistEnqueueProgress = null,
                isExtracting = false,
                isSearching = false,
                isLoadingMoreSearch = false,
                nextSearchPageToken = if (shouldClearResults) null else it.nextSearchPageToken,
                searchResults = if (shouldClearResults) emptyList() else it.searchResults,
                lastSearchQuery = if (shouldClearResults) null else it.lastSearchQuery,
                detectedPlatform = detected,
                errorMessage = null,
                clipboardSuggestionUrl = if (matchedSuggestion) null else it.clipboardSuggestionUrl,
                clipboardSuggestionPlatform = if (matchedSuggestion) PlatformId.UNKNOWN else it.clipboardSuggestionPlatform
            )
        }
    }

    fun submitInput(rawInput: String? = null) {
        val target = (rawInput ?: _uiState.value.urlInput).trim()
        if (target.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Please enter a media link or search keywords.") }
            return
        }
        val detected = PlatformDetector.detect(target)
        if (detected != PlatformId.UNKNOWN || HomeUiState.looksLikeUrl(target)) {
            processUrl(target)
        } else {
            searchMedia(target)
        }
    }

    fun searchMedia(query: String, filter: SearchFilter = _uiState.value.searchFilter) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Please enter a search query.") }
            return
        }
        extraction?.cancel()
        searchJob?.cancel()
        loadMoreJob?.cancel()
        savedSearchSnapshot = null
        searchJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    urlInput = trimmed,
                    detectedPlatform = PlatformId.UNKNOWN,
                    isExtracting = false,
                    isSearching = true,
                    isLoadingMoreSearch = false,
                    searchFilter = filter,
                    nextSearchPageToken = null,
                    errorMessage = null,
                    mediaInfo = null,
                    availableStreams = emptyList(),
                    selectedStream = null,
                    selectedPlaylistVideoIds = emptySet(),
                    playlistEnqueueProgress = null,
                    searchResults = emptyList(),
                    lastSearchQuery = trimmed
                )
            }
            searchHistoryRepository.recordQuery(trimmed)
            val result = searchMediaUseCase.searchPage(
                rawQuery = trimmed,
                filter = filter,
                pageToken = null
            )
            result.onSuccess { page ->
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        searchResults = page.items,
                        nextSearchPageToken = page.nextPageToken,
                        errorMessage = if (page.items.isEmpty()) "No matching videos or songs found." else null
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        searchResults = emptyList(),
                        nextSearchPageToken = null,
                        errorMessage = error.localizedMessage ?: "Search failed. Check your connection and try again."
                    )
                }
            }
        }
    }

    fun onSelectSearchFilter(filter: SearchFilter) {
        val activeQuery = _uiState.value.lastSearchQuery
        if (_uiState.value.searchFilter == filter) return
        _uiState.update { it.copy(searchFilter = filter) }
        if (!activeQuery.isNullOrBlank()) {
            searchMedia(activeQuery, filter)
        }
    }

    fun loadMoreSearchResults() {
        val state = _uiState.value
        val query = state.lastSearchQuery ?: return
        val token = state.nextSearchPageToken ?: return
        if (state.isLoadingMoreSearch || state.isSearching) return

        loadMoreJob?.cancel()
        loadMoreJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMoreSearch = true, errorMessage = null) }
            val result = searchMediaUseCase.searchPage(
                rawQuery = query,
                filter = state.searchFilter,
                pageToken = token
            )
            result.onSuccess { page ->
                _uiState.update { current ->
                    val merged = (current.searchResults + page.items).distinctBy { it.id }
                    current.copy(
                        isLoadingMoreSearch = false,
                        searchResults = merged,
                        nextSearchPageToken = page.nextPageToken
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isLoadingMoreSearch = false,
                        errorMessage = error.localizedMessage ?: "Search failed. Check your connection and try again."
                    )
                }
            }
        }
    }

    fun onRemoveRecentSearch(query: String) {
        viewModelScope.launch { searchHistoryRepository.removeQuery(query) }
    }

    fun onClearRecentSearches() {
        viewModelScope.launch { searchHistoryRepository.clearHistory() }
    }

    fun onSelectSearchResult(item: SearchResultItem) {
        val current = _uiState.value
        if (current.searchResults.isNotEmpty()) {
            savedSearchSnapshot = SavedSearchSnapshot(
                query = current.lastSearchQuery ?: current.urlInput,
                results = current.searchResults,
                nextPageToken = current.nextSearchPageToken,
                filter = current.searchFilter
            )
        }
        searchJob?.cancel()
        loadMoreJob?.cancel()
        previewJob?.cancel()
        _uiState.update {
            it.copy(
                urlInput = item.url,
                detectedPlatform = item.platform,
                isSearching = false,
                isLoadingMoreSearch = false,
                nextSearchPageToken = null,
                loadingPlaybackItemId = null,
                searchResults = emptyList(),
                lastSearchQuery = null,
                errorMessage = null
            )
        }
        processUrl(item.url)
    }

    fun playCurrentMediaPreview() {
        val state = _uiState.value
        val media = state.mediaInfo ?: return
        val plan = selectPreviewStream(state.selectedStream, state.availableStreams)
        if (plan == null) {
            _uiState.update { it.copy(errorMessage = "Online preview is not available for this item.") }
            return
        }
        val stream = plan.primary
        val task = DownloadTask(
            id = "preview_${media.id}_${stream.quality ?: stream.format ?: "stream"}",
            url = media.sourceUrl,
            platform = media.platform,
            mediaId = media.id,
            title = media.title,
            thumbnailUrl = stream.thumbnailUrl ?: media.thumbnailUrl,
            status = DownloadStatus.COMPLETED,
            selectedQuality = stream.quality,
            selectedFormat = stream.format,
            filePath = stream.url,
            mimeType = stream.mimeType,
            durationSeconds = media.durationSeconds,
            artist = media.author?.takeIf { it.isNotBlank() }
        )
        _uiState.update {
            it.copy(
                pendingOnlinePlayback = OnlinePlaybackRequest(
                    task = task,
                    isVideo = plan.isVideo,
                    companionAudioUrl = plan.companionAudio?.url,
                    availableStreams = state.availableStreams,
                    activeStream = stream,
                    availableSubtitles = media.subtitles
                ),
                errorMessage = null
            )
        }
    }

    fun playSearchResult(item: SearchResultItem) {
        if (item.isPlaylist) {
            onSelectSearchResult(item)
            return
        }
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            _uiState.update { it.copy(loadingPlaybackItemId = item.id, errorMessage = null) }
            val result = resolveStreamsUseCase(item.id, item.url)
            result.onSuccess { streams ->
                val plan = selectPreviewStream(null, streams)
                if (plan == null) {
                    _uiState.update {
                        it.copy(
                            loadingPlaybackItemId = null,
                            errorMessage = "Online preview is not available for this item."
                        )
                    }
                    return@onSuccess
                }
                val stream = plan.primary
                val task = DownloadTask(
                    id = "preview_${item.id}_${stream.quality ?: stream.format ?: "stream"}",
                    url = item.url,
                    platform = item.platform,
                    mediaId = item.id,
                    title = item.title,
                    thumbnailUrl = item.thumbnailUrl ?: stream.thumbnailUrl,
                    status = DownloadStatus.COMPLETED,
                    selectedQuality = stream.quality,
                    selectedFormat = stream.format,
                    filePath = stream.url,
                    mimeType = stream.mimeType,
                    durationSeconds = item.durationSeconds,
                    artist = item.author?.takeIf { it.isNotBlank() }
                )
                _uiState.update {
                    it.copy(
                        loadingPlaybackItemId = null,
                        pendingOnlinePlayback = OnlinePlaybackRequest(
                            task = task,
                            isVideo = plan.isVideo,
                            companionAudioUrl = plan.companionAudio?.url,
                            availableStreams = streams,
                            activeStream = stream
                        ),
                        errorMessage = null
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        loadingPlaybackItemId = null,
                        errorMessage = error.localizedMessage ?: "Online preview is not available for this item."
                    )
                }
            }
        }
    }

    fun consumePendingOnlinePlayback() {
        _uiState.update { it.copy(pendingOnlinePlayback = null) }
    }

    data class PreviewStreamPlan(
        val primary: StreamInfo,
        val companionAudio: StreamInfo? = null,
        val isVideo: Boolean
    )

    companion object {
        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif")
        private val AUDIO_EXTENSIONS = setOf("m4a", "mp3", "aac", "ogg")
        private val RESOLUTION_REGEX = Regex("(\\d{3,4})p", RegexOption.IGNORE_CASE)

        internal fun selectPreviewStream(
            selected: StreamInfo?,
            available: List<StreamInfo>
        ): PreviewStreamPlan? {
            fun isHttps(s: StreamInfo) = s.url.startsWith("https://", ignoreCase = true)
            fun isImage(s: StreamInfo): Boolean {
                val mime = s.mimeType?.lowercase().orEmpty()
                val fmt = s.format?.lowercase().orEmpty()
                return mime.startsWith("image/") || fmt in IMAGE_EXTENSIONS
            }
            fun isAudio(s: StreamInfo): Boolean {
                val mime = s.mimeType?.lowercase().orEmpty()
                val fmt = s.format?.lowercase().orEmpty()
                return s.isAudioOnly || mime.startsWith("audio/") || fmt in AUDIO_EXTENSIONS
            }
            fun isProgressiveVideo(s: StreamInfo): Boolean =
                isHttps(s) && s.isProgressive && !isImage(s) && !isAudio(s)
            fun isMp4(s: StreamInfo): Boolean =
                s.format.equals("mp4", ignoreCase = true) || s.mimeType?.contains("mp4", ignoreCase = true) == true
            fun heightScore(s: StreamInfo): Int =
                RESOLUTION_REGEX.find(s.quality.orEmpty())?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0

            val bestHttpsAudio = available
                .filter { isHttps(it) && isAudio(it) }
                .maxByOrNull { it.bitrate ?: 0 }

            fun pairAdaptiveVideo(video: StreamInfo): PreviewStreamPlan? {
                if (!isHttps(video) || !video.isVideoOnly || isImage(video) || isAudio(video)) return null
                val audio = video.companionAudio(available)?.takeIf(::isHttps) ?: bestHttpsAudio ?: return null
                return PreviewStreamPlan(primary = video, companionAudio = audio, isVideo = true)
            }

            if (selected != null && isHttps(selected) && !isImage(selected)) {
                if (isProgressiveVideo(selected)) return PreviewStreamPlan(selected, null, isVideo = true)
                if (selected.isVideoOnly) {
                    pairAdaptiveVideo(selected)?.let { return it }
                }
                if (isAudio(selected)) return PreviewStreamPlan(selected, null, isVideo = false)
            }

            val bestProgressive = available
                .filter(::isProgressiveVideo)
                .maxWithOrNull(
                    compareBy<StreamInfo>(
                        { isMp4(it) },
                        { heightScore(it) in 1..720 },
                        { if (heightScore(it) <= 720) heightScore(it) else -heightScore(it) },
                        { it.bitrate ?: 0 }
                    )
                )
            if (bestProgressive != null) return PreviewStreamPlan(bestProgressive, null, isVideo = true)

            val bestAdaptivePlan = available
                .mapNotNull(::pairAdaptiveVideo)
                .maxWithOrNull(
                    compareBy<PreviewStreamPlan>(
                        { isMp4(it.primary) },
                        { heightScore(it.primary) in 1..720 },
                        { val h = heightScore(it.primary); if (h <= 720) h else -h },
                        { it.primary.bitrate ?: 0 }
                    )
                )
            if (bestAdaptivePlan != null) return bestAdaptivePlan

            if (bestHttpsAudio != null) return PreviewStreamPlan(bestHttpsAudio, null, isVideo = false)

            return null
        }
    }

    fun onClipboardTextDetected(rawText: String?) {
        val validated = UrlValidator.extractSupportedUrl(rawText)
        val state = _uiState.value
        if (validated == null ||
            validated.normalizedUrl == state.urlInput.trim() ||
            validated.normalizedUrl == dismissedClipboardUrl
        ) {
            if (state.clipboardSuggestionUrl != null) {
                _uiState.update {
                    it.copy(
                        clipboardSuggestionUrl = null,
                        clipboardSuggestionPlatform = PlatformId.UNKNOWN
                    )
                }
            }
            return
        }
        if (state.clipboardSuggestionUrl != validated.normalizedUrl ||
            state.clipboardSuggestionPlatform != validated.platform
        ) {
            _uiState.update {
                it.copy(
                    clipboardSuggestionUrl = validated.normalizedUrl,
                    clipboardSuggestionPlatform = validated.platform
                )
            }
        }
    }

    fun acceptClipboardSuggestion() {
        val url = _uiState.value.clipboardSuggestionUrl ?: return
        dismissedClipboardUrl = url
        _uiState.update {
            it.copy(
                clipboardSuggestionUrl = null,
                clipboardSuggestionPlatform = PlatformId.UNKNOWN
            )
        }
        onUrlChange(url)
        processUrl(url)
    }

    fun dismissClipboardSuggestion() {
        val current = _uiState.value.clipboardSuggestionUrl
        if (current != null) {
            dismissedClipboardUrl = current
        }
        _uiState.update {
            it.copy(
                clipboardSuggestionUrl = null,
                clipboardSuggestionPlatform = PlatformId.UNKNOWN
            )
        }
    }

    fun processUrl(urlToProcess: String? = null) {
        val targetUrl = (urlToProcess ?: _uiState.value.urlInput).trim()
        if (targetUrl.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Please enter a valid media URL.") }
            return
        }

        extraction?.cancel()
        extraction = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isExtracting = true,
                    errorMessage = null,
                    mediaInfo = null,
                    availableStreams = emptyList(),
                    selectedStream = null,
                    selectedPlaylistVideoIds = emptySet(),
                    playlistEnqueueProgress = null
                )
            }

            val result = processUrlUseCase(targetUrl)
            result.onSuccess { info ->
                val settings = getSettingsUseCase().firstOrNull()
                val preferredQuality = settings?.preferredQuality ?: "720p"

                if (info.isPlaylist) {
                    _uiState.update {
                        it.copy(
                            isExtracting = false,
                            mediaInfo = info,
                            availableStreams = emptyList(),
                            selectedStream = null,
                            selectedPlaylistVideoIds = info.playlistItems.mapTo(linkedSetOf()) { item -> item.videoId },
                            playlistQuality = preferredQuality,
                            detectedPlatform = info.platform
                        )
                    }
                    return@launch
                }

                // Resolve stream options
                val streamsResult = resolveStreamsUseCase(info.id, targetUrl)
                val streams = streamsResult.getOrNull().orEmpty()
                if (streams.isEmpty()) {
                    _uiState.update { it.copy(isExtracting = false, mediaInfo = info, selectedStream = null,
                        availableStreams = emptyList(), errorMessage = streamsResult.exceptionOrNull()?.localizedMessage
                            ?: "No downloadable streams are available.") }
                    return@launch
                }

                val chosenStream = selectPreferredStream(streams, preferredQuality)

                _uiState.update {
                    it.copy(
                        isExtracting = false,
                        mediaInfo = info,
                        availableStreams = streams,
                        selectedStream = chosenStream,
                        detectedPlatform = info.platform
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isExtracting = false,
                        errorMessage = error.localizedMessage ?: "Failed to extract media information."
                    )
                }
            }
        }
    }

    fun onSelectStream(stream: StreamInfo) {
        _uiState.update { it.copy(selectedStream = stream) }
    }

    fun startDownload(streamToDownload: StreamInfo? = null) {
        val selected = streamToDownload ?: _uiState.value.selectedStream ?: return
        startBatchDownload(listOf(selected))
    }

    fun startBatchDownload(streams: List<StreamInfo>) {
        val state = _uiState.value
        val media = state.mediaInfo ?: return
        if (state.isEnqueuing || streams.isEmpty() || !state.availableStreams.containsAll(streams)) return
        _uiState.update { it.copy(isEnqueuing = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                var enqueuedCount = 0
                var skippedDuplicates = 0
                var firstError: Exception? = null
                for (requested in streams) {
                    try {
                        val audio = if (requested.isVideoOnly) requested.companionAudio(state.availableStreams) else null
                        val primary = if (requested.isVideoOnly && audio == null)
                            state.availableStreams.firstOrNull { it.isProgressive } ?: error("No compatible audio stream is available.")
                            else requested
                        val task = DownloadTask(id = UUID.randomUUID().toString(), url = media.sourceUrl,
                            platform = media.platform, mediaId = media.id, title = media.title, thumbnailUrl = primary.thumbnailUrl ?: media.thumbnailUrl,
                            status = DownloadStatus.QUEUED, selectedQuality = primary.quality, selectedFormat = primary.format,
                            mimeType = primary.mimeType, totalBytes = primary.fileSize, durationSeconds = media.durationSeconds,
                            artist = media.author?.takeIf { it.isNotBlank() })
                        enqueueDownloadUseCase(task, primary, audio)
                        enqueuedCount++
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: AppError.DuplicateDownload) {
                        skippedDuplicates++
                    } catch (e: Exception) {
                        if (streams.size == 1) throw e
                        if (firstError == null) firstError = e
                    }
                }
                when {
                    enqueuedCount > 0 -> {
                        val msg = when {
                            skippedDuplicates > 0 -> "Queued $enqueuedCount items ($skippedDuplicates already saved)"
                            enqueuedCount > 1 -> "Queued $enqueuedCount downloads"
                            else -> "Download queued"
                        }
                        _uiState.update { it.copy(isEnqueuing = false, downloadEnqueuedMessage = msg, errorMessage = null) }
                    }
                    skippedDuplicates > 0 -> {
                        val msg = if (streams.size > 1) "All slides are already queued or saved." else "This item is already queued or saved."
                        _uiState.update { it.copy(isEnqueuing = false, errorMessage = msg) }
                    }
                    else -> {
                        _uiState.update { it.copy(isEnqueuing = false, errorMessage = firstError?.localizedMessage ?: "Failed to queue download.") }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isEnqueuing = false, errorMessage = e.localizedMessage ?: "Failed to queue download.") }
            }
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun clearEnqueuedMessage() {
        _uiState.update { it.copy(downloadEnqueuedMessage = null) }
    }

    fun clearPreview() {
        _uiState.update {
            it.copy(
                mediaInfo = null,
                availableStreams = emptyList(),
                selectedStream = null,
                selectedPlaylistVideoIds = emptySet(),
                playlistEnqueueProgress = null
            )
        }
    }

    /**
     * Handles the Android Back button/gesture on Home:
     * preview/extraction -> restores prior search results (or clean Home),
     * search results / query / error -> clean Home,
     * clean Home -> returns `false` so the app shell can show the double-back exit guard.
     */
    fun handleBackNavigation(): Boolean {
        val s = _uiState.value
        if (s.mediaInfo != null || s.isExtracting || s.loadingPlaybackItemId != null) {
            extraction?.cancel()
            previewJob?.cancel()
            val snapshot = savedSearchSnapshot
            savedSearchSnapshot = null
            if (snapshot != null) {
                _uiState.update {
                    it.copy(
                        urlInput = snapshot.query,
                        detectedPlatform = PlatformId.UNKNOWN,
                        searchResults = snapshot.results,
                        lastSearchQuery = snapshot.query,
                        nextSearchPageToken = snapshot.nextPageToken,
                        searchFilter = snapshot.filter,
                        mediaInfo = null,
                        availableStreams = emptyList(),
                        selectedStream = null,
                        selectedPlaylistVideoIds = emptySet(),
                        playlistEnqueueProgress = null,
                        isExtracting = false,
                        loadingPlaybackItemId = null,
                        errorMessage = null
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        urlInput = "",
                        detectedPlatform = PlatformId.UNKNOWN,
                        mediaInfo = null,
                        availableStreams = emptyList(),
                        selectedStream = null,
                        selectedPlaylistVideoIds = emptySet(),
                        playlistEnqueueProgress = null,
                        isExtracting = false,
                        loadingPlaybackItemId = null,
                        errorMessage = null
                    )
                }
            }
            return true
        }

        if (s.hasBackDestination) {
            searchJob?.cancel()
            loadMoreJob?.cancel()
            extraction?.cancel()
            previewJob?.cancel()
            savedSearchSnapshot = null
            _uiState.update {
                it.copy(
                    urlInput = "",
                    detectedPlatform = PlatformId.UNKNOWN,
                    isExtracting = false,
                    isSearching = false,
                    isLoadingMoreSearch = false,
                    searchResults = emptyList(),
                    lastSearchQuery = null,
                    nextSearchPageToken = null,
                    loadingPlaybackItemId = null,
                    mediaInfo = null,
                    availableStreams = emptyList(),
                    selectedStream = null,
                    selectedPlaylistVideoIds = emptySet(),
                    playlistEnqueueProgress = null,
                    errorMessage = null
                )
            }
            return true
        }

        return false
    }

    fun onTogglePlaylistVideo(videoId: String) {
        _uiState.update { state ->
            val current = state.selectedPlaylistVideoIds.toMutableSet()
            if (!current.add(videoId)) {
                current.remove(videoId)
            }
            state.copy(selectedPlaylistVideoIds = current)
        }
    }

    fun onSelectAllPlaylistVideos(selectAll: Boolean) {
        _uiState.update { state ->
            val allIds = if (selectAll) {
                state.mediaInfo?.playlistItems.orEmpty().mapTo(linkedSetOf()) { it.videoId }
            } else {
                emptySet()
            }
            state.copy(selectedPlaylistVideoIds = allIds)
        }
    }

    fun onSelectPlaylistQuality(quality: String) {
        _uiState.update { it.copy(playlistQuality = quality) }
    }

    fun onToggleOrganizeInPlaylistFolder(enabled: Boolean) {
        _uiState.update { it.copy(organizeInPlaylistFolder = enabled) }
    }

    fun onToggleNumberPlaylistEpisodes(enabled: Boolean) {
        _uiState.update { it.copy(numberPlaylistEpisodes = enabled) }
    }

    fun startPlaylistBatchDownload() {
        val state = _uiState.value
        val media = state.mediaInfo ?: return
        if (!media.isPlaylist || state.isEnqueuing) return
        val totalPlaylistItems = media.playlistItems.size
        val selectedItems = media.playlistItems
            .mapIndexed { idx, item -> (idx + 1) to item }
            .filter { (_, item) -> item.videoId in state.selectedPlaylistVideoIds }
        if (selectedItems.isEmpty()) return

        val targetQuality = state.playlistQuality
        val playlistSubfolder = if (state.organizeInPlaylistFolder) sanitizePlaylistFolderName(media.title) else null
        val numberEpisodes = state.numberPlaylistEpisodes
        _uiState.update {
            it.copy(
                isEnqueuing = true,
                playlistEnqueueProgress = "0/${selectedItems.size}",
                errorMessage = null
            )
        }

        viewModelScope.launch {
            try {
                var enqueuedCount = 0
                var skippedDuplicates = 0
                var firstError: Exception? = null

                for ((index, entry) in selectedItems.withIndex()) {
                    val (episodeNumber, item) = entry
                    _uiState.update {
                        it.copy(playlistEnqueueProgress = "${index + 1}/${selectedItems.size}")
                    }
                    try {
                        val streamsResult = resolveStreamsUseCase(item.videoId, item.url)
                        val streams = streamsResult.getOrElse { err ->
                            throw (err as? Exception ?: Exception(err.localizedMessage ?: "Stream resolution failed"))
                        }
                        if (streams.isEmpty()) {
                            throw IllegalStateException("No downloadable streams for ${item.title}")
                        }

                        val chosen = if (targetQuality.equals("Audio", ignoreCase = true)) {
                            selectPreferredAudioStream(streams)
                        } else {
                            selectPreferredStream(streams, targetQuality)
                        } ?: throw IllegalStateException("No matching stream for ${item.title}")

                        val audio = if (chosen.isVideoOnly) chosen.companionAudio(streams) else null
                        val primary = if (chosen.isVideoOnly && audio == null) {
                            streams.firstOrNull { it.isProgressive }
                                ?: throw IllegalStateException("No compatible audio stream for ${item.title}")
                        } else {
                            chosen
                        }

                        val resolvedTitle = if (numberEpisodes) {
                            formatPlaylistEpisodeTitle(episodeNumber, totalPlaylistItems, item.title)
                        } else {
                            item.title
                        }
                        val task = DownloadTask(
                            id = UUID.randomUUID().toString(),
                            url = item.url,
                            platform = media.platform,
                            mediaId = item.videoId,
                            title = resolvedTitle,
                            thumbnailUrl = primary.thumbnailUrl ?: item.thumbnailUrl ?: media.thumbnailUrl,
                            status = DownloadStatus.QUEUED,
                            selectedQuality = primary.quality,
                            selectedFormat = primary.format,
                            mimeType = primary.mimeType,
                            totalBytes = primary.fileSize,
                            durationSeconds = item.durationSeconds,
                            subfolder = playlistSubfolder,
                            artist = (item.author ?: media.author)?.takeIf { it.isNotBlank() },
                            album = media.title?.takeIf { it.isNotBlank() },
                            trackNumber = episodeNumber,
                            totalTracks = totalPlaylistItems
                        )
                        enqueueDownloadUseCase(task, primary, audio)
                        enqueuedCount++
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: AppError.DuplicateDownload) {
                        skippedDuplicates++
                    } catch (e: Exception) {
                        if (selectedItems.size == 1) throw e
                        if (firstError == null) firstError = e
                    }
                }

                when {
                    enqueuedCount > 0 -> {
                        val msg = when {
                            skippedDuplicates > 0 -> "Queued $enqueuedCount videos ($skippedDuplicates already saved)"
                            enqueuedCount > 1 -> "Queued $enqueuedCount playlist downloads"
                            else -> "Download queued"
                        }
                        _uiState.update {
                            it.copy(
                                isEnqueuing = false,
                                playlistEnqueueProgress = null,
                                downloadEnqueuedMessage = msg,
                                errorMessage = null
                            )
                        }
                    }
                    skippedDuplicates > 0 -> {
                        val msg = if (selectedItems.size > 1) {
                            "All selected videos are already queued or saved."
                        } else {
                            "This item is already queued or saved."
                        }
                        _uiState.update {
                            it.copy(isEnqueuing = false, playlistEnqueueProgress = null, errorMessage = msg)
                        }
                    }
                    else -> {
                        _uiState.update {
                            it.copy(
                                isEnqueuing = false,
                                playlistEnqueueProgress = null,
                                errorMessage = firstError?.localizedMessage ?: "Failed to queue playlist downloads."
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isEnqueuing = false,
                        playlistEnqueueProgress = null,
                        errorMessage = e.localizedMessage ?: "Failed to queue playlist downloads."
                    )
                }
            }
        }
    }

    internal fun selectPreferredStream(
        streams: List<StreamInfo>,
        preferredQuality: String
    ): StreamInfo? {
        if (streams.isEmpty()) return null
        val mediaStreams = streams.filter { !it.isAudioOnly }
        if (mediaStreams.isEmpty()) return streams.firstOrNull()

        val comparator = compareBy<StreamInfo> { !it.isVideoOnly }
            .thenBy { it.format.equals("mp4", ignoreCase = true) }

        val exactMatches = mediaStreams.filter { it.quality.equals(preferredQuality, ignoreCase = true) }
        if (exactMatches.isNotEmpty()) {
            return exactMatches.maxWithOrNull(comparator)
        }

        val prefixMatches = mediaStreams.filter {
            it.quality?.startsWith(preferredQuality, ignoreCase = true) == true
        }
        if (prefixMatches.isNotEmpty()) {
            return prefixMatches.maxWithOrNull(comparator)
        }

        val targetHeight = preferredQuality.takeWhile { it.isDigit() }.toIntOrNull()
        if (targetHeight != null) {
            val withHeights = mediaStreams.mapNotNull { stream ->
                val height = stream.quality?.takeWhile { it.isDigit() }?.toIntOrNull()
                if (height != null) stream to height else null
            }
            val withinLimit = withHeights
                .filter { it.second <= targetHeight }
                .maxWithOrNull(
                    compareBy<Pair<StreamInfo, Int>> { it.second }
                        .thenBy(comparator) { it.first }
                )?.first
            if (withinLimit != null) return withinLimit
        }

        return mediaStreams.firstOrNull()
    }

    internal fun selectPreferredAudioStream(streams: List<StreamInfo>): StreamInfo? {
        val audioStreams = streams.filter { it.isAudioOnly }
        if (audioStreams.isEmpty()) return streams.firstOrNull()
        val compatible = audioStreams.filter { stream ->
            val fmt = stream.format?.lowercase()
            val mime = stream.mimeType?.lowercase()
            fmt in setOf("m4a", "mp3", "aac", "ogg") ||
                mime in setOf("audio/mp4", "audio/m4a", "audio/mpeg", "audio/aac", "audio/ogg")
        }
        return (compatible.ifEmpty { audioStreams }).maxByOrNull { it.bitrate ?: 0 }
    }

    internal fun sanitizePlaylistFolderName(rawTitle: String?): String? {
        return FileNameSanitizer.sanitize(rawTitle, fallback = "")
            .take(60)
            .trimEnd('.', '_', '-', ' ')
            .ifBlank { null }
    }

    internal fun formatPlaylistEpisodeTitle(
        episodeNumber: Int,
        totalCount: Int,
        rawTitle: String
    ): String {
        val padWidth = maxOf(2, totalCount.coerceAtLeast(1).toString().length)
        val prefix = episodeNumber.toString().padStart(padWidth, '0')
        val trimmed = rawTitle.trim().ifBlank { "Episode $prefix" }
        val alreadyNumbered = Regex("^0*$episodeNumber\\s*[-._)]\\s+").containsMatchIn(trimmed)
        return if (alreadyNumbered) trimmed else "$prefix - $trimmed"
    }
}
