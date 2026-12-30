package com.mediasaver.core.domain.repository

import com.mediasaver.core.model.DownloadTask
import kotlinx.coroutines.flow.Flow

/**
 * Local-only private vault for sensitive downloaded media.
 * Vault items are stored inside app-private storage excluded from public gallery indexing.
 */
interface VaultRepository {
    fun observeVaultDownloads(): Flow<List<DownloadTask>>
    suspend fun moveToVault(downloadId: String): Result<DownloadTask>
    suspend fun restoreFromVault(downloadId: String): Result<DownloadTask>
}
