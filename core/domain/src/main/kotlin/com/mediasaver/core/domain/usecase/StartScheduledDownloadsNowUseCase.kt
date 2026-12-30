package com.mediasaver.core.domain.usecase

import com.mediasaver.core.domain.repository.DownloadRepository
import javax.inject.Inject

/**
 * Overrides an active night download schedule and immediately begins queued transfers.
 */
class StartScheduledDownloadsNowUseCase @Inject constructor(
    private val downloadRepository: DownloadRepository
) {
    suspend operator fun invoke() {
        downloadRepository.startScheduledNow()
    }
}
