package com.mediasaver.core.domain.repository

import com.mediasaver.core.model.UserPlaylist
import kotlinx.coroutines.flow.Flow

/**
 * Local-only offline library management for favorites and custom user playlists.
 */
interface LibraryRepository {
    suspend fun setFavorite(downloadId: String, isFavorite: Boolean)
    fun observePlaylists(): Flow<List<UserPlaylist>>
    fun observePlaylistDownloadIds(playlistId: String): Flow<List<String>>
    suspend fun createPlaylist(name: String): UserPlaylist
    suspend fun deletePlaylist(playlistId: String)
    suspend fun addToPlaylist(playlistId: String, downloadId: String)
    suspend fun removeFromPlaylist(playlistId: String, downloadId: String)
}
