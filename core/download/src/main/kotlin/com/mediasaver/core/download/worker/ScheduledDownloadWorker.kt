package com.mediasaver.core.download.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.mediasaver.core.download.queue.DownloadQueueManager
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException

/**
 * WorkManager worker invoked when the configured night download schedule window opens.
 */
class ScheduledDownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface ScheduledQueueEntryPoint {
        fun downloadQueueManager(): DownloadQueueManager
    }

    override suspend fun doWork(): Result {
        return try {
            val queueManager = EntryPointAccessors
                .fromApplication(applicationContext, ScheduledQueueEntryPoint::class.java)
                .downloadQueueManager()
            queueManager.onScheduledWindowTriggered()
            queueManager.awaitScheduledBatch()
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "night_scheduled_downloads"
    }
}
