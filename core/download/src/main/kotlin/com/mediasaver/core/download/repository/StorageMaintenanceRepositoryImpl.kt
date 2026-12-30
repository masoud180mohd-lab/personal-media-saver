package com.mediasaver.core.download.repository

import com.mediasaver.core.common.LibraryBackupCodec
import com.mediasaver.core.database.dao.DownloadDao
import com.mediasaver.core.database.dao.PlaylistDao
import com.mediasaver.core.database.entity.PlaylistEntryEntity
import com.mediasaver.core.database.entity.UserPlaylistEntity
import com.mediasaver.core.domain.repository.SettingsRepository
import com.mediasaver.core.domain.repository.StorageMaintenanceRepository
import com.mediasaver.core.model.BackupImportSummary
import com.mediasaver.core.model.BackupMediaKey
import com.mediasaver.core.model.BackupPlaylist
import com.mediasaver.core.model.LibraryBackupPayload
import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.StorageOverview
import com.mediasaver.core.storage.MediaStoreManager
import com.mediasaver.core.storage.TempFileManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StorageMaintenanceRepositoryImpl @Inject constructor(
    private val tempFileManager: TempFileManager,
    private val mediaStoreManager: MediaStoreManager,
    private val downloadDao: DownloadDao,
    private val playlistDao: PlaylistDao,
    private val settingsRepository: SettingsRepository
) : StorageMaintenanceRepository {

    override suspend fun getStorageOverview(): StorageOverview = withContext(Dispatchers.IO) {
        val tempBytes = tempFileManager.calculateTempCacheBytes()
        val imageBytes = tempFileManager.calculateImageCacheBytes()
        val completed = downloadDao.getCompletedDownloadsSnapshot().filterNot { it.isPrivate }
        var missingCount = 0
        for (item in completed) {
            if (!mediaStoreManager.exists(item.filePath)) {
                missingCount++
            }
        }
        StorageOverview(
            tempCacheBytes = tempBytes,
            imageCacheBytes = imageBytes,
            missingHistoryCount = missingCount
        )
    }

    override suspend fun clearAppCache(): Long = withContext(Dispatchers.IO) {
        val activeIds = (downloadDao.findActiveDownloads() + downloadDao.findPausedDownloads())
            .mapTo(hashSetOf()) { it.id }
        val freedTemp = tempFileManager.clearInactiveTempFiles(activeIds)
        val freedImages = tempFileManager.clearImageCache()
        freedTemp + freedImages
    }

    override suspend fun cleanMissingHistoryEntries(): Int = withContext(Dispatchers.IO) {
        val completed = downloadDao.getCompletedDownloadsSnapshot().filterNot { it.isPrivate }
        var removedCount = 0
        for (item in completed) {
            if (!mediaStoreManager.exists(item.filePath)) {
                downloadDao.deleteById(item.id)
                removedCount++
            }
        }
        removedCount
    }

    override suspend fun exportBackupJson(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val settings = settingsRepository.getSettings()
            val completed = downloadDao.getCompletedDownloadsSnapshot().filterNot { it.isPrivate }
            val byId = completed.associateBy { it.id }

            val favoriteKeys = completed
                .filter { it.isFavorite }
                .map {
                    BackupMediaKey(
                        url = it.url,
                        platform = PlatformId.fromString(it.platform),
                        mediaId = it.mediaId
                    )
                }

            val playlistRows = playlistDao.observePlaylistsWithCount().first()
            val backupPlaylists = playlistRows.map { row ->
                val itemKeys = playlistDao.observeDownloadIds(row.id).first().mapNotNull { dlId ->
                    val entity = byId[dlId] ?: return@mapNotNull null
                    BackupMediaKey(
                        url = entity.url,
                        platform = PlatformId.fromString(entity.platform),
                        mediaId = entity.mediaId
                    )
                }
                BackupPlaylist(name = row.name, items = itemKeys)
            }

            val payload = LibraryBackupPayload(
                schemaVersion = LibraryBackupPayload.CURRENT_SCHEMA_VERSION,
                exportedAtEpochMs = System.currentTimeMillis(),
                settings = settings,
                favoriteKeys = favoriteKeys,
                playlists = backupPlaylists
            )
            LibraryBackupCodec.encode(payload)
        }
    }

    override suspend fun importBackupJson(rawJson: String): Result<BackupImportSummary> =
        withContext(Dispatchers.IO) {
            val payload = LibraryBackupCodec.decode(rawJson).getOrElse {
                return@withContext Result.failure(it)
            }
            runCatching {
                // Restore portable preferences only; keep device-specific SAF folder URIs intact.
                val s = payload.settings
                settingsRepository.updatePreferredQuality(s.preferredQuality)
                settingsRepository.updateMaxConcurrentDownloads(s.maxConcurrentDownloads)
                settingsRepository.updateWifiOnlyDownload(s.wifiOnlyDownload)
                settingsRepository.updateMaxDownloadSizeMb(s.maxDownloadSizeMb)
                settingsRepository.updateSaveDownloadHistory(s.saveDownloadHistory)
                settingsRepository.updateAutoDeleteTempFiles(s.autoDeleteTempFiles)
                settingsRepository.updateThemeMode(s.themeMode)
                settingsRepository.updateLanguageCode(s.languageCode)
                settingsRepository.updateNightSchedule(
                    enabled = s.nightScheduleEnabled,
                    startHour = s.nightStartHour,
                    endHour = s.nightEndHour
                )

                // Do NOT overwrite device-specific appLockEnabled during restore to avoid locking out
                // devices without biometric/PIN credentials configured.
                val completed = downloadDao.getCompletedDownloadsSnapshot().filterNot { it.isPrivate }
                val byPlatformMediaId = completed.associateBy { it.platform to it.mediaId }
                val byPlatformUrl = completed.associateBy { it.platform to it.url }

                fun findMatchId(key: BackupMediaKey): String? =
                    byPlatformMediaId[key.platform.name to key.mediaId]?.id
                        ?: byPlatformUrl[key.platform.name to key.url]?.id

                val now = System.currentTimeMillis()
                var favoritesRestored = 0
                for (favKey in payload.favoriteKeys) {
                    val matchId = findMatchId(favKey) ?: continue
                    downloadDao.setFavorite(matchId, true, now)
                    favoritesRestored++
                }

                val existingIdsByName = playlistDao.observePlaylistsWithCount().first()
                    .associate { it.name.trim().lowercase() to it.id }
                    .toMutableMap()

                var playlistsCreated = 0
                var entriesLinked = 0

                for (backupPlaylist in payload.playlists) {
                    val normName = backupPlaylist.name.trim().lowercase()
                    val playlistId = existingIdsByName[normName] ?: run {
                        val newId = UUID.randomUUID().toString()
                        playlistDao.insertPlaylist(
                            UserPlaylistEntity(
                                id = newId,
                                name = backupPlaylist.name.trim(),
                                createdAt = now,
                                updatedAt = now
                            )
                        )
                        existingIdsByName[normName] = newId
                        playlistsCreated++
                        newId
                    }

                    var pos = playlistDao.nextPosition(playlistId)
                    for (itemKey in backupPlaylist.items) {
                        val matchId = findMatchId(itemKey) ?: continue
                        playlistDao.addEntry(
                            PlaylistEntryEntity(
                                playlistId = playlistId,
                                downloadId = matchId,
                                position = pos++,
                                addedAt = now
                            )
                        )
                        entriesLinked++
                    }
                    playlistDao.touchPlaylist(playlistId, now)
                }

                BackupImportSummary(
                    settingsRestored = true,
                    favoritesRestored = favoritesRestored,
                    playlistsCreated = playlistsCreated,
                    entriesLinked = entriesLinked
                )
            }
        }
}
