package com.mediasaver.core.domain.usecase

import com.mediasaver.core.domain.toolbox.MediaToolbox
import com.mediasaver.core.model.DownloadTask
import com.mediasaver.core.model.PlatformId
import javax.inject.Inject

class SplitVideoForStatusUseCase @Inject constructor(
    private val mediaToolbox: MediaToolbox
) {
    suspend operator fun invoke(
        sourcePath: String,
        title: String,
        platform: PlatformId,
        clipDurationSeconds: Int = DEFAULT_CLIP_DURATION_SECONDS,
        onProgress: (Int) -> Unit = {}
    ): Result<List<DownloadTask>> =
        mediaToolbox.splitVideoForStatus(
            sourcePath = sourcePath,
            title = title,
            platform = platform,
            clipDurationSeconds = clipDurationSeconds.coerceIn(10, 120),
            onProgress = onProgress
        )

    companion object {
        const val DEFAULT_CLIP_DURATION_SECONDS = 30
    }
}
