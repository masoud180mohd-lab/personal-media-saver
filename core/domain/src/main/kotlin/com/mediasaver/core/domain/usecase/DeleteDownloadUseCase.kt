package com.mediasaver.core.domain.usecase

import com.mediasaver.core.domain.repository.DownloadRepository
import javax.inject.Inject

/**
 * Use case to delete a download record and its associated files.
 */
class DeleteDownloadUseCase @Inject constructor(
    private val downloadRepository: DownloadRepository
) {
    suspend operator fun invoke(downloadId: String, deleteFile: Boolean = false): Boolean {
        return downloadRepository.delete(downloadId, deleteFile)
    }
}
