package com.mediasaver.core.download.repository

import com.mediasaver.core.database.dao.DownloadDao
import com.mediasaver.core.database.dao.PlaylistDao
import com.mediasaver.core.database.entity.PlaylistEntryEntity
import com.mediasaver.core.database.entity.UserPlaylistEntity
import com.mediasaver.core.domain.repository.LibraryRepository
import com.mediasaver.core.model.UserPlaylist
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LibraryRepositoryImpl @Inject constructor(
    private val downloadDao: DownloadDao,
    private val playlistDao: PlaylistDao
) : LibraryRepository {

    override suspend fun setFavorite(downloadId: String, isFavorite: Boolean) {
        downloadDao.setFavorite(downloadId, isFavorite)
    }

    override fun observePlaylists(): Flow<List<UserPlaylist>> =
        playlistDao.observePlaylistsWithCount().map { rows ->
            rows.map { row ->
                UserPlaylist(
                    id = row.id,
                    name = row.name,
                    itemCount = row.itemCount,
                    createdAt = row.createdAt,
                    updatedAt = row.updatedAt
                )
            }
        }

    override fun observePlaylistDownloadIds(playlistId: String): Flow<List<String>> =
        playlistDao.observeDownloadIds(playlistId)

    override suspend fun createPlaylist(name: String): UserPlaylist {
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val entity = UserPlaylistEntity(
            id = id,
            name = name.trim(),
            createdAt = now,
            updatedAt = now
        )
        playlistDao.insertPlaylist(entity)
        return UserPlaylist(
            id = id,
            name = entity.name,
            itemCount = 0,
            createdAt = now,
            updatedAt = now
        )
    }

    override suspend fun deletePlaylist(playlistId: String) {
        playlistDao.deletePlaylist(playlistId)
    }

    override suspend fun addToPlaylist(playlistId: String, downloadId: String) {
        val position = playlistDao.nextPosition(playlistId)
        playlistDao.addEntry(
            PlaylistEntryEntity(
                playlistId = playlistId,
                downloadId = downloadId,
                position = position
            )
        )
        playlistDao.touchPlaylist(playlistId)
    }

    override suspend fun removeFromPlaylist(playlistId: String, downloadId: String) {
        playlistDao.removeEntry(playlistId, downloadId)
        playlistDao.touchPlaylist(playlistId)
    }
}
