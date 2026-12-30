package com.mediasaver.core.model

/**
 * Filter applied when searching public media by keyword.
 */
enum class SearchFilter {
    ALL,
    SHORT,
    LONG,
    PLAYLIST
}

/**
 * Single page of keyword search results with an optional opaque continuation token.
 */
data class SearchPage(
    val items: List<SearchResultItem>,
    val nextPageToken: String? = null
)
