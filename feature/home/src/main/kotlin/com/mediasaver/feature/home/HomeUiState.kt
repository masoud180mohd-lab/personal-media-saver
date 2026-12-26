package com.mediasaver.feature.home

import com.mediasaver.core.common.UrlValidator
import com.mediasaver.core.model.MediaInfo
import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.SearchResultItem
import com.mediasaver.core.model.StreamInfo

/**
 * Immutable UI state for the Home screen.
 */
data class HomeUiState(
    val urlInput: String = "",
    val detectedPlatform: PlatformId = PlatformId.UNKNOWN,
    val isExtracting: Boolean = false,
    val isSearching: Boolean = false,
    val searchResults: List<SearchResultItem> = emptyList(),
    val lastSearchQuery: String? = null,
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
