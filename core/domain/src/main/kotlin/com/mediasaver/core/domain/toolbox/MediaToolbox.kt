package com.mediasaver.core.domain.toolbox

import com.mediasaver.core.model.DownloadTask
import com.mediasaver.core.model.PlatformId

/**
 * On-device, zero-reencoding media tools for already-saved files.
 */
interface MediaToolbox {
    suspend fun extractAudio(
        sourcePath: String,
        title: String,
        platform: PlatformId,
        onProgress: (Int) -> Unit = {}
    ): Result<DownloadTask>

    suspend fun splitVideoForStatus(
        sourcePath: String,
        title: String,
        platform: PlatformId,
        clipDurationSeconds: Int,
        onProgress: (Int) -> Unit = {}
    ): Result<List<DownloadTask>>
}
