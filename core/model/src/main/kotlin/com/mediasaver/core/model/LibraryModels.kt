package com.mediasaver.core.model

/**
 * User-created offline playlist stored locally in Room.
 */
data class UserPlaylist(
    val id: String,
    val name: String,
    val itemCount: Int = 0,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
)

/**
 * Media-type filter applied inside the offline History library.
 */
enum class HistoryMediaTypeFilter {
    ALL,
    FAVORITES,
    VIDEO,
    AUDIO,
    IMAGE
}

/**
 * Sort order applied inside the offline History library.
 */
enum class HistorySortOrder {
    NEWEST,
    OLDEST,
    LARGEST,
    TITLE_AZ
}
