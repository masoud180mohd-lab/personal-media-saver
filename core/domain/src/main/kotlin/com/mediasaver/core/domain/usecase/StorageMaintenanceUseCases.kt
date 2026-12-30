package com.mediasaver.core.domain.usecase

import com.mediasaver.core.domain.repository.StorageMaintenanceRepository
import com.mediasaver.core.model.BackupImportSummary
import com.mediasaver.core.model.StorageOverview
import javax.inject.Inject

class GetStorageOverviewUseCase @Inject constructor(
    private val repository: StorageMaintenanceRepository
) {
    suspend operator fun invoke(): StorageOverview = repository.getStorageOverview()
}

class ClearAppCacheUseCase @Inject constructor(
    private val repository: StorageMaintenanceRepository
) {
    suspend operator fun invoke(): Long = repository.clearAppCache()
}

class CleanMissingHistoryUseCase @Inject constructor(
    private val repository: StorageMaintenanceRepository
) {
    suspend operator fun invoke(): Int = repository.cleanMissingHistoryEntries()
}

class ExportLibraryBackupUseCase @Inject constructor(
    private val repository: StorageMaintenanceRepository
) {
    suspend operator fun invoke(): Result<String> = repository.exportBackupJson()
}

class ImportLibraryBackupUseCase @Inject constructor(
    private val repository: StorageMaintenanceRepository
) {
    suspend operator fun invoke(rawJson: String): Result<BackupImportSummary> =
        repository.importBackupJson(rawJson)
}
