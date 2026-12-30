package com.mediasaver.core.domain.repository

import com.mediasaver.core.model.BackupImportSummary
import com.mediasaver.core.model.StorageOverview

/**
 * Local storage maintenance, integrity verification, and offline JSON backup contract.
 */
interface StorageMaintenanceRepository {
    suspend fun getStorageOverview(): StorageOverview
    suspend fun clearAppCache(): Long
    suspend fun cleanMissingHistoryEntries(): Int
    suspend fun exportBackupJson(): Result<String>
    suspend fun importBackupJson(rawJson: String): Result<BackupImportSummary>
}
