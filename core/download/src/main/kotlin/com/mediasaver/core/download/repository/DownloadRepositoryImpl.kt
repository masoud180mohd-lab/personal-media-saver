package com.mediasaver.core.download.repository

import com.mediasaver.core.database.dao.DownloadDao
import com.mediasaver.core.database.entity.DownloadEntity
import com.mediasaver.core.download.queue.DownloadQueueManager
import com.mediasaver.core.download.worker.DownloadWorker
import com.mediasaver.core.domain.repository.DownloadRepository
import com.mediasaver.core.model.DownloadProgressInfo
import com.mediasaver.core.model.DownloadStatus
import com.mediasaver.core.model.DownloadTask
import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.StreamInfo
import com.mediasaver.core.storage.MediaStoreManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DownloadRepositoryImpl private constructor(
    private val downloadQueueManager: DownloadQueueManager,
    private val downloadDao: DownloadDao,
    private val downloadWorker: DownloadWorker,
    private val mediaStoreManager: MediaStoreManager?,
    @Suppress("UNUSED_PARAMETER") marker: Unit
) : DownloadRepository {

    @Inject
    constructor(
        downloadQueueManager: DownloadQueueManager,
        downloadDao: DownloadDao,
        downloadWorker: DownloadWorker,
        mediaStoreManager: MediaStoreManager
    ) : this(
        downloadQueueManager = downloadQueueManager,
        downloadDao = downloadDao,
        downloadWorker = downloadWorker,
        mediaStoreManager = mediaStoreManager,
        marker = Unit
    )

    constructor(
        downloadQueueManager: DownloadQueueManager,
        downloadDao: DownloadDao,
        downloadWorker: DownloadWorker
    ) : this(
        downloadQueueManager = downloadQueueManager,
        downloadDao = downloadDao,
        downloadWorker = downloadWorker,
        mediaStoreManager = null,
        marker = Unit
    )

    override fun getActiveDownloads(): Flow<List<DownloadTask>> {
        return downloadQueueManager.activeTasksFlow
    }

    override fun getAllDownloads(): Flow<List<DownloadTask>> {
        return downloadQueueManager.allTasksFlow
    }

    override fun getCompletedDownloads(): Flow<List<DownloadTask>> {
        return downloadDao.observePublicDownloads().map { entities ->
            entities.filter { it.status == DownloadStatus.COMPLETED.name }
                .map { it.toDomain() }
        }
    }

    override suspend fun enqueue(
        task: DownloadTask,
        videoStream: StreamInfo,
        audioStream: StreamInfo?
    ) {
        downloadQueueManager.enqueue(task, videoStream, audioStream)
    }

    override suspend fun pause(downloadId: String) {
        downloadQueueManager.pause(downloadId)
    }

    override suspend fun resume(downloadId: String) {
        downloadQueueManager.resume(downloadId)
    }

    override suspend fun pauseAll() {
        downloadQueueManager.pauseAll()
    }

    override suspend fun resumeAll() {
        downloadQueueManager.resumeAll()
    }

    override suspend fun cancel(downloadId: String) {
        downloadQueueManager.cancel(downloadId)
    }

    override suspend fun cancelAll() {
        downloadQueueManager.cancelAll()
    }

    override suspend fun retry(downloadId: String) {
        downloadQueueManager.retry(downloadId)
    }

    override suspend fun retryAllFailed() {
        downloadQueueManager.retryAllFailed()
    }

    override suspend fun startScheduledNow() {
        downloadQueueManager.startScheduledNow()
    }

    override suspend fun delete(downloadId: String) {
        downloadQueueManager.delete(downloadId)
    }

    override suspend fun delete(downloadId: String, deleteFile: Boolean): Boolean {
        val filePath = if (deleteFile) downloadDao.getById(downloadId)?.filePath else null
        downloadQueueManager.delete(downloadId)
        if (!deleteFile || filePath.isNullOrBlank()) return false
        return mediaStoreManager?.deleteSavedMedia(filePath) ?: false
    }

    override suspend fun clearHistory() {
        downloadDao.clearHistory()
    }

    override fun observeProgress(): Flow<DownloadProgressInfo> {
        return downloadWorker.progressFlow.map { workerProgress ->
            DownloadProgressInfo(
                downloadId = workerProgress.downloadId,
                bytesDownloaded = workerProgress.bytesDownloaded,
                totalBytes = workerProgress.totalBytes,
                progressPercent = workerProgress.progressPercent,
                speedBytesPerSec = workerProgress.speedBytesPerSec,
                etaSeconds = workerProgress.etaSeconds,
                isComplete = workerProgress.isComplete
            )
        }
    }

    private fun DownloadEntity.toDomain(): DownloadTask {
        val meta = DownloadQueueManager.decodeTaskMeta(description)
        return DownloadTask(
            id = id,
            url = url,
            platform = PlatformId.fromString(platform),
            mediaId = mediaId,
            title = title,
            thumbnailUrl = thumbnailUrl,
            status = runCatching { DownloadStatus.valueOf(status) }.getOrDefault(DownloadStatus.QUEUED),
            selectedQuality = selectedQuality,
            selectedFormat = selectedFormat,
            totalBytes = totalBytes,
            downloadedBytes = downloadedBytes,
            filePath = filePath,
            tempFilePath = tempFilePath,
            mimeType = mimeType,
            fileHash = fileHash,
            retryCount = retryCount,
            createdAt = createdAt,
            updatedAt = updatedAt,
            completedAt = completedAt,
            durationSeconds = durationSeconds,
            errorMessage = errorMessage,
            subfolder = meta.subfolder,
            artist = meta.artist,
            album = meta.album,
            trackNumber = meta.trackNumber,
            totalTracks = meta.totalTracks,
            isFavorite = isFavorite,
            isPrivate = isPrivate
        )
    }
}
