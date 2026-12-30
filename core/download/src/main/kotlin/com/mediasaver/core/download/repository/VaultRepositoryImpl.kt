package com.mediasaver.core.download.repository

import com.mediasaver.core.database.dao.DownloadDao
import com.mediasaver.core.database.entity.DownloadEntity
import com.mediasaver.core.domain.repository.VaultRepository
import com.mediasaver.core.download.queue.DownloadQueueManager
import com.mediasaver.core.model.AudioMetadata
import com.mediasaver.core.model.DownloadStatus
import com.mediasaver.core.model.DownloadTask
import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.error.AppError
import com.mediasaver.core.storage.MediaStoreManager
import com.mediasaver.core.storage.VaultStorageManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class VaultRepositoryImpl @Inject constructor(
    private val downloadDao: DownloadDao,
    private val vaultStorageManager: VaultStorageManager,
    private val mediaStoreManager: MediaStoreManager
) : VaultRepository {

    override fun observeVaultDownloads(): Flow<List<DownloadTask>> =
        downloadDao.observeVaultDownloads().map { entities ->
            entities.map { it.toDomain() }
        }

    override suspend fun moveToVault(downloadId: String): Result<DownloadTask> {
        val entity = downloadDao.getById(downloadId)
            ?: return Result.failure(AppError.FileWriteFailed(userMessage = "Download item not found."))
        if (entity.status != DownloadStatus.COMPLETED.name) {
            return Result.failure(AppError.FileWriteFailed(userMessage = "Only completed media can be moved to the vault."))
        }
        val sourcePath = entity.filePath
            ?: return Result.failure(AppError.FileWriteFailed(userMessage = "Media file path is missing."))
        if (entity.isPrivate) {
            return Result.success(entity.toDomain())
        }

        val vaultPath = vaultStorageManager.moveToVault(
            sourcePath = sourcePath,
            downloadId = entity.id,
            mimeType = entity.mimeType,
            preferredExtension = entity.selectedFormat,
            deleteSource = false
        ).getOrElse { return Result.failure(it) }

        val now = System.currentTimeMillis()
        try {
            downloadDao.updatePrivacy(
                id = entity.id,
                isPrivate = true,
                filePath = vaultPath,
                updatedAt = now
            )
        } catch (e: Exception) {
            vaultStorageManager.deleteVaultFile(vaultPath)
            return Result.failure(AppError.FileWriteFailed(cause = e))
        }

        // Remove the public gallery copy only after the vault file and Room update both succeed.
        mediaStoreManager.deleteSavedMedia(sourcePath)
        return Result.success(entity.copy(isPrivate = true, filePath = vaultPath, updatedAt = now).toDomain())
    }

    override suspend fun restoreFromVault(downloadId: String): Result<DownloadTask> {
        val entity = downloadDao.getById(downloadId)
            ?: return Result.failure(AppError.FileWriteFailed(userMessage = "Vault item not found."))
        val vaultPath = entity.filePath
            ?: return Result.failure(AppError.FileWriteFailed(userMessage = "Vault file path is missing."))
        if (!entity.isPrivate) {
            return Result.success(entity.toDomain())
        }

        val meta = DownloadQueueManager.decodeTaskMeta(entity.description)
        val audioMetadata = if (entity.mimeType?.startsWith("audio/", ignoreCase = true) == true) {
            AudioMetadata(
                title = entity.title,
                artist = meta.artist,
                album = meta.album,
                trackNumber = meta.trackNumber
            )
        } else {
            null
        }

        val restoredUri = vaultStorageManager.copyVaultToGallery(
            vaultFilePath = vaultPath,
            title = entity.title,
            platform = PlatformId.fromString(entity.platform),
            mimeType = entity.mimeType,
            preferredExtension = entity.selectedFormat,
            subfolder = meta.subfolder,
            audioMetadata = audioMetadata
        ).getOrElse { return Result.failure(it) }

        val now = System.currentTimeMillis()
        try {
            downloadDao.updatePrivacy(
                id = entity.id,
                isPrivate = false,
                filePath = restoredUri.toString(),
                updatedAt = now
            )
        } catch (e: Exception) {
            mediaStoreManager.discard(restoredUri)
            return Result.failure(AppError.FileWriteFailed(cause = e))
        }

        // Delete the private copy only after MediaStore and Room both succeed.
        vaultStorageManager.deleteVaultFile(vaultPath)
        return Result.success(
            entity.copy(isPrivate = false, filePath = restoredUri.toString(), updatedAt = now).toDomain()
        )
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
            status = runCatching { DownloadStatus.valueOf(status) }.getOrDefault(DownloadStatus.COMPLETED),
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
