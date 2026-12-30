package com.mediasaver.core.model

/**
 * Metadata representing a single media search result item returned by a platform searcher.
 */
data class SearchResultItem(
    val id: String,
    val platform: PlatformId,
    val title: String,
    val author: String? = null,
    val thumbnailUrl: String? = null,
    val durationSeconds: Int? = null,
    val url: String,
    val isPlaylist: Boolean = false,
    val itemCount: Int? = null
)
