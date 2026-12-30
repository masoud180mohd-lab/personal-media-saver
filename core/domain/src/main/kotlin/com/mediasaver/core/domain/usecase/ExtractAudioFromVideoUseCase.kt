package com.mediasaver.core.domain.usecase

import com.mediasaver.core.domain.toolbox.MediaToolbox
import com.mediasaver.core.model.DownloadTask
import com.mediasaver.core.model.PlatformId
import javax.inject.Inject

class ExtractAudioFromVideoUseCase @Inject constructor(
    private val mediaToolbox: MediaToolbox
) {
    suspend operator fun invoke(
        sourcePath: String,
        title: String,
        platform: PlatformId,
        onProgress: (Int) -> Unit = {}
    ): Result<DownloadTask> = mediaToolbox.extractAudio(sourcePath, title, platform, onProgress)
}
