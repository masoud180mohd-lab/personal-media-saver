package com.mediasaver.feature.home

import com.mediasaver.core.common.UrlValidator
import com.mediasaver.core.model.DownloadTask
import com.mediasaver.core.model.MediaInfo
import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.SearchFilter
import com.mediasaver.core.model.SearchResultItem
import com.mediasaver.core.model.StreamInfo
import com.mediasaver.core.model.SubtitleTrack

/**
 * One-shot request to start online streaming preview inside the shared in-app player.
 */
data class OnlinePlaybackRequest(
    val task: DownloadTask,
    val isVideo: Boolean,
    val companionAudioUrl: String? = null,
    val availableStreams: List<StreamInfo> = emptyList(),
    val activeStream: StreamInfo? = null,
    val availableSubtitles: List<SubtitleTrack> = emptyList()
)

/**
 * Immutable UI state for the Home screen.
 */
data class HomeUiState(
    val urlInput: String = "",
    val detectedPlatform: PlatformId = PlatformId.UNKNOWN,
    val isExtracting: Boolean = false,
    val isSearching: Boolean = false,
    val isLoadingMoreSearch: Boolean = false,
    val searchFilter: SearchFilter = SearchFilter.ALL,
    val nextSearchPageToken: String? = null,
    val recentSearches: List<String> = emptyList(),
    val searchResults: List<SearchResultItem> = emptyList(),
    val lastSearchQuery: String? = null,
    val loadingPlaybackItemId: String? = null,
    val pendingOnlinePlayback: OnlinePlaybackRequest? = null,
    val mediaInfo: MediaInfo? = null,
    val availableStreams: List<StreamInfo> = emptyList(),
    val selectedStream: StreamInfo? = null,
    val selectedPlaylistVideoIds: Set<String> = emptySet(),
    val playlistQuality: String = "720p",
    val organizeInPlaylistFolder: Boolean = true,
    val numberPlaylistEpisodes: Boolean = true,
    val playlistEnqueueProgress: String? = null,
    val isEnqueuing: Boolean = false,
    val downloadEnqueuedMessage: String? = null,
    val errorMessage: String? = null,
    val clipboardSuggestionUrl: String? = null,
    val clipboardSuggestionPlatform: PlatformId = PlatformId.UNKNOWN
) {
    val isKeywordQuery: Boolean
        get() {
            val trimmed = urlInput.trim()
            if (trimmed.isEmpty() || detectedPlatform != PlatformId.UNKNOWN) return false
            return !looksLikeUrl(trimmed)
        }

    val hasBackDestination: Boolean
        get() = mediaInfo != null ||
            isExtracting ||
            isSearching ||
            isLoadingMoreSearch ||
            loadingPlaybackItemId != null ||
            searchResults.isNotEmpty() ||
            lastSearchQuery != null ||
            urlInput.isNotBlank() ||
            errorMessage != null

    companion object {
        fun looksLikeUrl(input: String): Boolean {
            val trimmed = input.trim()
            if (trimmed.isEmpty()) return false
            return trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) ||
                trimmed.startsWith("whatsapp://", ignoreCase = true) ||
                UrlValidator.extractSupportedUrl(trimmed) != null
        }
    }
}
