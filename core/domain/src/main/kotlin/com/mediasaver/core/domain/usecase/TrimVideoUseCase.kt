package com.mediasaver.core.domain.usecase

import com.mediasaver.core.domain.toolbox.MediaToolbox
import com.mediasaver.core.model.DownloadTask
import com.mediasaver.core.model.PlatformId
import javax.inject.Inject

/**
 * Trims a saved video to `[startMs, endMs]` using zero-reencoding keyframe alignment.
 */
class TrimVideoUseCase @Inject constructor(
    private val mediaToolbox: MediaToolbox
) {
    suspend operator fun invoke(
        sourcePath: String,
        title: String,
        platform: PlatformId,
        startMs: Long,
        endMs: Long,
        onProgress: (Int) -> Unit = {}
    ): Result<DownloadTask> {
        if (sourcePath.isBlank()) {
            return Result.failure(IllegalArgumentException("Source video path is missing."))
        }
        val safeStart = startMs.coerceAtLeast(0L)
        if (endMs - safeStart < MIN_TRIM_DURATION_MS) {
            return Result.failure(
                IllegalArgumentException("Clip duration must be at least 1 second.")
            )
        }
        return mediaToolbox.trimVideo(
            sourcePath = sourcePath,
            title = title,
            platform = platform,
            startMs = safeStart,
            endMs = endMs,
            onProgress = onProgress
        )
    }

    companion object {
        const val MIN_TRIM_DURATION_MS = 1_000L
    }
}
