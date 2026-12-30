package com.mediasaver.feature.history

import com.mediasaver.core.model.DownloadTask
import com.mediasaver.core.model.HistoryMediaTypeFilter
import com.mediasaver.core.model.HistorySortOrder
import com.mediasaver.core.model.UserPlaylist

/**
 * Immutable UI state for download history & smart offline library screen.
 */
data class HistoryUiState(
    val completedItems: List<DownloadTask> = emptyList(),
    val isLoading: Boolean = false,
    val showClearAllDialog: Boolean = false,
    val itemPendingDelete: DownloadTask? = null,
    val deleteFileFromDevice: Boolean = false,
    val userMessage: String? = null,
    val playlists: List<UserPlaylist> = emptyList(),
    val activePlaylistId: String? = null,
    val activePlaylistDownloadIds: Set<String> = emptySet(),
    val mediaTypeFilter: HistoryMediaTypeFilter = HistoryMediaTypeFilter.ALL,
    val sortOrder: HistorySortOrder = HistorySortOrder.NEWEST,
    val selectedIds: Set<String> = emptySet(),
    val toolProgressLabel: String? = null,
    val toolProgressPercent: Int? = null,
    val vaultItems: List<DownloadTask> = emptyList(),
    val isVaultMode: Boolean = false,
    val isVaultUnlocked: Boolean = false
) {
    val totalItemCount: Int
        get() = completedItems.size

    val totalStorageBytes: Long
        get() = completedItems.sumOf {
            it.totalBytes?.takeIf { bytes -> bytes > 0L } ?: it.downloadedBytes.coerceAtLeast(0L)
        }

    val isSelectionMode: Boolean
        get() = selectedIds.isNotEmpty()
}
