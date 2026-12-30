package com.mediasaver.core.domain.usecase

import com.mediasaver.core.domain.toolbox.MediaToolbox
import com.mediasaver.core.model.DownloadTask
import javax.inject.Inject

/**
 * Updates embedded MP4/M4A metadata tags (title, artist, album) for a saved audio item.
 */
class EditAudioTagsUseCase @Inject constructor(
    private val mediaToolbox: MediaToolbox
) {
    suspend operator fun invoke(
        downloadId: String,
        title: String,
        artist: String?,
        album: String?
    ): Result<DownloadTask> {
        val cleanTitle = title.trim().take(MAX_TITLE_LENGTH)
        if (cleanTitle.isEmpty()) {
            return Result.failure(IllegalArgumentException("Title cannot be empty."))
        }
        val cleanArtist = artist?.trim()?.take(MAX_META_LENGTH)?.takeIf { it.isNotEmpty() }
        val cleanAlbum = album?.trim()?.take(MAX_META_LENGTH)?.takeIf { it.isNotEmpty() }
        return mediaToolbox.editAudioTags(
            downloadId = downloadId,
            title = cleanTitle,
            artist = cleanArtist,
            album = cleanAlbum
        )
    }

    companion object {
        const val MAX_TITLE_LENGTH = 120
        const val MAX_META_LENGTH = 80
    }
}
