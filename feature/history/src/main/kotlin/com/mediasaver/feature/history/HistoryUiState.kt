package com.mediasaver.feature.history

import com.mediasaver.core.model.DownloadTask

/**
 * Immutable UI state for download history screen.
 */
data class HistoryUiState(
    val completedItems: List<DownloadTask> = emptyList(),
    val isLoading: Boolean = false,
    val showClearAllDialog: Boolean = false,
    val itemPendingDelete: DownloadTask? = null,
    val deleteFileFromDevice: Boolean = false,
    val userMessage: String? = null
) {
    val totalItemCount: Int
        get() = completedItems.size

    val totalStorageBytes: Long
        get() = completedItems.sumOf {
            it.totalBytes?.takeIf { bytes -> bytes > 0L } ?: it.downloadedBytes.coerceAtLeast(0L)
        }
}
