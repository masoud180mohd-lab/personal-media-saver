package com.mediasaver.core.domain.usecase

import com.mediasaver.core.domain.repository.LibraryRepository
import com.mediasaver.core.model.UserPlaylist
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class ToggleFavoriteUseCase @Inject constructor(
    private val libraryRepository: LibraryRepository
) {
    suspend operator fun invoke(downloadId: String, isFavorite: Boolean) {
        libraryRepository.setFavorite(downloadId, isFavorite)
    }
}

class ObservePlaylistsUseCase @Inject constructor(
    private val libraryRepository: LibraryRepository
) {
    operator fun invoke(): Flow<List<UserPlaylist>> = libraryRepository.observePlaylists()
}

class ObservePlaylistDownloadIdsUseCase @Inject constructor(
    private val libraryRepository: LibraryRepository
) {
    operator fun invoke(playlistId: String): Flow<List<String>> =
        libraryRepository.observePlaylistDownloadIds(playlistId)
}

class CreatePlaylistUseCase @Inject constructor(
    private val libraryRepository: LibraryRepository
) {
    suspend operator fun invoke(rawName: String): Result<UserPlaylist> {
        val cleaned = rawName.trim().take(MAX_PLAYLIST_NAME_LENGTH)
        if (cleaned.isEmpty()) {
            return Result.failure(IllegalArgumentException("Playlist name cannot be empty."))
        }
        return Result.success(libraryRepository.createPlaylist(cleaned))
    }

    companion object {
        const val MAX_PLAYLIST_NAME_LENGTH = 60
    }
}

class DeletePlaylistUseCase @Inject constructor(
    private val libraryRepository: LibraryRepository
) {
    suspend operator fun invoke(playlistId: String) {
        libraryRepository.deletePlaylist(playlistId)
    }
}

class AddToPlaylistUseCase @Inject constructor(
    private val libraryRepository: LibraryRepository
) {
    suspend operator fun invoke(playlistId: String, downloadId: String) {
        libraryRepository.addToPlaylist(playlistId, downloadId)
    }
}

class RemoveFromPlaylistUseCase @Inject constructor(
    private val libraryRepository: LibraryRepository
) {
    suspend operator fun invoke(playlistId: String, downloadId: String) {
        libraryRepository.removeFromPlaylist(playlistId, downloadId)
    }
}
