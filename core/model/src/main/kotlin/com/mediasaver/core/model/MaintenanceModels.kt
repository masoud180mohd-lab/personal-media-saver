package com.mediasaver.core.model

/**
 * Health check outcome for a single registered platform adapter.
 */
data class PlatformHealthReport(
    val platformId: PlatformId,
    val platformName: String,
    val status: AdapterStatus,
    val latencyMs: Long
)

/**
 * On-device cache and library integrity readout surfaced in Settings.
 */
data class StorageOverview(
    val tempCacheBytes: Long = 0L,
    val imageCacheBytes: Long = 0L,
    val missingHistoryCount: Int = 0
) {
    val totalCacheBytes: Long
        get() = (tempCacheBytes + imageCacheBytes).coerceAtLeast(0L)
}

/**
 * Stable platform-agnostic media identity used inside offline library backups.
 */
data class BackupMediaKey(
    val url: String,
    val platform: PlatformId,
    val mediaId: String
)

/**
 * Portable playlist snapshot inside an offline backup file.
 */
data class BackupPlaylist(
    val name: String,
    val items: List<BackupMediaKey>
)

/**
 * Versioned offline JSON backup containing user settings, favorites, and custom playlists.
 * Device-specific SAF permission URIs are intentionally omitted during export.
 */
data class LibraryBackupPayload(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val exportedAtEpochMs: Long,
    val settings: AppSettings,
    val favoriteKeys: List<BackupMediaKey> = emptyList(),
    val playlists: List<BackupPlaylist> = emptyList()
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

/**
 * Summary reported after restoring an offline library backup file.
 */
data class BackupImportSummary(
    val settingsRestored: Boolean,
    val favoritesRestored: Int,
    val playlistsCreated: Int,
    val entriesLinked: Int
)
