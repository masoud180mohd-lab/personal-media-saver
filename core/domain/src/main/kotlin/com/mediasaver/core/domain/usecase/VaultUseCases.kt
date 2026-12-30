package com.mediasaver.core.domain.usecase

import com.mediasaver.core.domain.repository.VaultRepository
import com.mediasaver.core.model.DownloadTask
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class ObserveVaultDownloadsUseCase @Inject constructor(
    private val vaultRepository: VaultRepository
) {
    operator fun invoke(): Flow<List<DownloadTask>> = vaultRepository.observeVaultDownloads()
}

class MoveToVaultUseCase @Inject constructor(
    private val vaultRepository: VaultRepository
) {
    suspend operator fun invoke(downloadId: String): Result<DownloadTask> =
        vaultRepository.moveToVault(downloadId)
}

class RestoreFromVaultUseCase @Inject constructor(
    private val vaultRepository: VaultRepository
) {
    suspend operator fun invoke(downloadId: String): Result<DownloadTask> =
        vaultRepository.restoreFromVault(downloadId)
}
