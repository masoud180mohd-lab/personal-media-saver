package com.mediasaver.core.download.toolbox

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import com.mediasaver.core.common.FileNameSanitizer
import com.mediasaver.core.database.dao.DownloadDao
import com.mediasaver.core.database.entity.DownloadEntity
import com.mediasaver.core.domain.toolbox.MediaToolbox
import com.mediasaver.core.download.queue.DownloadQueueManager
import com.mediasaver.core.model.AudioMetadata
import com.mediasaver.core.model.DownloadStatus
import com.mediasaver.core.model.DownloadTask
import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.error.AppError
import com.mediasaver.core.storage.MediaStoreManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

/**
 * Zero-reencoding on-device media tools backed by [MediaExtractor] and [MediaMuxer].
 * Supports both `content://` MediaStore URIs and raw file paths.
 */
@Singleton
class DefaultMediaToolbox @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaStoreManager: MediaStoreManager,
    private val downloadDao: DownloadDao
) : MediaToolbox {

    override suspend fun extractAudio(
        sourcePath: String,
        title: String,
        platform: PlatformId,
        onProgress: (Int) -> Unit
    ): Result<DownloadTask> = withContext(Dispatchers.IO) {
        val tempDir = File(context.cacheDir, TEMP_DIR_NAME).apply { mkdirs() }
        val jobId = UUID.randomUUID().toString()
        var tempFile: File? = null
        try {
            val cleanTitle = title.trim().ifBlank { "audio" }
            val safeBase = FileNameSanitizer.sanitize(cleanTitle, fallback = "audio")

            val (ext, mime, durationSec) = openExtractor(sourcePath).useExtractor { extractor ->
                val audioTrackIdx = findTrackIndex(extractor, "audio/")
                    ?: throw AppError.MuxingFailed(IllegalStateException("Video has no audio track."))
                extractor.selectTrack(audioTrackIdx)
                val audioFormat = extractor.getTrackFormat(audioTrackIdx)
                val trackMime = audioFormat.getString(MediaFormat.KEY_MIME).orEmpty()
                val (container, outExt, outMime) = audioContainerFor(trackMime)

                val outFile = File(tempDir, "extract_${jobId}.$outExt")
                tempFile = outFile

                val durationUs = if (audioFormat.containsKey(MediaFormat.KEY_DURATION)) {
                    audioFormat.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(0L)
                } else {
                    0L
                }
                val initialCapacity = if (audioFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                    audioFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceIn(65_536, MAX_SAMPLE_BYTES)
                } else {
                    DEFAULT_BUFFER_BYTES
                }
                var buffer = ByteBuffer.allocateDirect(initialCapacity)
                val bufferInfo = MediaCodec.BufferInfo()

                val muxer = MediaMuxer(outFile.path, container)
                var started = false
                try {
                    val outTrack = muxer.addTrack(audioFormat)
                    muxer.start()
                    started = true
                    var lastPercent = -1
                    var firstPtsUs: Long? = null

                    while (true) {
                        coroutineContext.ensureActive()
                        val sampleTime = extractor.sampleTime
                        if (sampleTime < 0L) break

                        if (Build.VERSION.SDK_INT >= 28 && extractor.sampleSize > buffer.capacity()) {
                            require(extractor.sampleSize <= MAX_SAMPLE_BYTES) { "Oversized audio sample" }
                            buffer = ByteBuffer.allocateDirect(extractor.sampleSize.toInt())
                        }
                        buffer.clear()
                        val size = extractor.readSampleData(buffer, 0)
                        if (size <= 0) break

                        val basePts = firstPtsUs ?: sampleTime.also { firstPtsUs = it }
                        val flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                            MediaCodec.BUFFER_FLAG_KEY_FRAME
                        } else {
                            0
                        }
                        bufferInfo.set(0, size, (sampleTime - basePts).coerceAtLeast(0L), flags)
                        muxer.writeSampleData(outTrack, buffer, bufferInfo)

                        if (durationUs > 0L) {
                            val pct = ((sampleTime * 95L) / durationUs).coerceIn(0L, 95L).toInt()
                            if (pct > lastPercent) {
                                lastPercent = pct
                                onProgress(pct)
                            }
                        }
                        extractor.advance()
                    }
                    check(firstPtsUs != null) { "Audio track contained no samples." }
                    muxer.stop()
                } catch (e: Exception) {
                    if (started) runCatching { muxer.stop() }
                    throw e
                } finally {
                    muxer.release()
                }

                Triple(outExt, outMime, (durationUs / 1_000_000L).toInt().takeIf { it > 0 })
            }

            coroutineContext.ensureActive()
            val outFile = requireNotNull(tempFile)
            val savedUri = mediaStoreManager.saveAudio(
                sourceFile = outFile,
                fileName = "$safeBase.$ext",
                platform = platform,
                mimeType = mime,
                metadata = AudioMetadata(title = cleanTitle)
            ).getOrThrow()

            val fileSize = outFile.length()
            val now = System.currentTimeMillis()
            val task = DownloadTask(
                id = jobId,
                url = sourcePath,
                platform = platform,
                mediaId = "extracted_${jobId}",
                title = cleanTitle,
                status = DownloadStatus.COMPLETED,
                selectedQuality = "Audio",
                selectedFormat = ext,
                totalBytes = fileSize,
                downloadedBytes = fileSize,
                filePath = savedUri.toString(),
                mimeType = mime,
                createdAt = now,
                updatedAt = now,
                completedAt = now,
                durationSeconds = durationSec
            )
            downloadDao.insert(task.toCompletedEntity())
            onProgress(100)
            Result.success(task)
        } catch (e: CancellationException) {
            throw e
        } catch (e: AppError) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(AppError.MuxingFailed(e))
        } finally {
            tempFile?.delete()
        }
    }

    override suspend fun splitVideoForStatus(
        sourcePath: String,
        title: String,
        platform: PlatformId,
        clipDurationSeconds: Int,
        onProgress: (Int) -> Unit
    ): Result<List<DownloadTask>> = withContext(Dispatchers.IO) {
        val tempDir = File(context.cacheDir, TEMP_DIR_NAME).apply { mkdirs() }
        val activeTempFiles = mutableListOf<File>()
        val savedTasks = mutableListOf<DownloadTask>()
        val segmentDurationUs = clipDurationSeconds.coerceIn(10, 120) * 1_000_000L
        val cleanTitle = title.trim().ifBlank { "Status" }
        val safeBase = FileNameSanitizer.sanitize(cleanTitle, fallback = "status").take(48)

        val videoExtractor = openExtractor(sourcePath)
        var audioExtractor: MediaExtractor? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var currentFile: File? = null
        var currentMuxerVideoTrack = -1
        var currentMuxerAudioTrack = -1
        var currentSegmentStartUs = 0L
        var lastVideoPtsUs = 0L
        var wroteInSegment = false
        var partIndex = 1

        try {
            val videoTrackIdx = findTrackIndex(videoExtractor, "video/")
                ?: throw AppError.MuxingFailed(IllegalStateException("File has no video track."))
            videoExtractor.selectTrack(videoTrackIdx)
            val videoFormat = videoExtractor.getTrackFormat(videoTrackIdx)
            val videoMime = videoFormat.getString(MediaFormat.KEY_MIME).orEmpty()
            require(videoMime in setOf("video/avc", "video/hevc", "video/mp4v-es")) {
                "Unsupported video codec for MP4 status splitting: $videoMime"
            }

            val rotationHint = if (videoFormat.containsKey(MediaFormat.KEY_ROTATION)) {
                videoFormat.getInteger(MediaFormat.KEY_ROTATION)
            } else {
                null
            }
            val durationUs = if (videoFormat.containsKey(MediaFormat.KEY_DURATION)) {
                videoFormat.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(0L)
            } else {
                0L
            }

            val audioProbe = openExtractor(sourcePath)
            val audioTrackIdx = findTrackIndex(audioProbe, "audio/")
            val audioFormat = audioTrackIdx?.let { idx ->
                val fmt = audioProbe.getTrackFormat(idx)
                if (fmt.getString(MediaFormat.KEY_MIME) == "audio/mp4a-latm") {
                    audioProbe.selectTrack(idx)
                    fmt
                } else {
                    null
                }
            }
            if (audioFormat != null) {
                audioExtractor = audioProbe
            } else {
                audioProbe.release()
            }

            var buffer = ByteBuffer.allocateDirect(DEFAULT_BUFFER_BYTES)
            val bufferInfo = MediaCodec.BufferInfo()

            suspend fun finishCurrentSegment() {
                val activeMuxer = muxer ?: return
                val outFile = currentFile ?: return
                try {
                    if (muxerStarted && wroteInSegment) {
                        activeMuxer.stop()
                    }
                } finally {
                    runCatching { activeMuxer.release() }
                    muxer = null
                    muxerStarted = false
                }
                if (!wroteInSegment || !outFile.exists() || outFile.length() == 0L) {
                    outFile.delete()
                    currentFile = null
                    return
                }
                val partLabel = String.format(Locale.US, "%02d", partIndex)
                val partTitle = "$cleanTitle - Part $partLabel"
                val savedUri = mediaStoreManager.saveVideo(
                    sourceFile = outFile,
                    fileName = "$safeBase - Part $partLabel.mp4",
                    platform = platform,
                    mimeType = "video/mp4",
                    subfolder = STATUS_CLIPS_SUBFOLDER
                ).getOrThrow()

                val clipDurSec = ((lastVideoPtsUs - currentSegmentStartUs).coerceAtLeast(1_000_000L) / 1_000_000L).toInt()
                val clipSize = outFile.length()
                val now = System.currentTimeMillis()
                val id = UUID.randomUUID().toString()
                val task = DownloadTask(
                    id = id,
                    url = sourcePath,
                    platform = platform,
                    mediaId = "clip_${id}",
                    title = partTitle,
                    status = DownloadStatus.COMPLETED,
                    selectedQuality = "${clipDurationSeconds}s",
                    selectedFormat = "mp4",
                    totalBytes = clipSize,
                    downloadedBytes = clipSize,
                    filePath = savedUri.toString(),
                    mimeType = "video/mp4",
                    createdAt = now,
                    updatedAt = now,
                    completedAt = now,
                    durationSeconds = clipDurSec,
                    subfolder = STATUS_CLIPS_SUBFOLDER
                )
                downloadDao.insert(task.toCompletedEntity())
                savedTasks.add(task)
                outFile.delete()
                currentFile = null
                wroteInSegment = false
                partIndex++
            }

            fun startSegment(startUs: Long) {
                val clipFile = File(tempDir, "split_${UUID.randomUUID()}.mp4")
                activeTempFiles.add(clipFile)
                currentFile = clipFile
                val newMuxer = MediaMuxer(clipFile.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                if (rotationHint != null) {
                    newMuxer.setOrientationHint(rotationHint)
                }
                currentMuxerVideoTrack = newMuxer.addTrack(videoFormat)
                currentMuxerAudioTrack = if (audioFormat != null) newMuxer.addTrack(audioFormat) else -1
                newMuxer.start()
                muxer = newMuxer
                muxerStarted = true
                currentSegmentStartUs = startUs
                lastVideoPtsUs = startUs
                wroteInSegment = false
            }

            suspend fun drainAudioUpTo(limitPtsUs: Long) {
                val aExt = audioExtractor ?: return
                val activeMuxer = muxer ?: return
                if (currentMuxerAudioTrack < 0) return
                while (true) {
                    val aPts = aExt.sampleTime
                    if (aPts < 0L || aPts > limitPtsUs) break
                    coroutineContext.ensureActive()
                    if (Build.VERSION.SDK_INT >= 28 && aExt.sampleSize > buffer.capacity()) {
                        require(aExt.sampleSize <= MAX_SAMPLE_BYTES) { "Oversized audio sample" }
                        buffer = ByteBuffer.allocateDirect(aExt.sampleSize.toInt())
                    }
                    buffer.clear()
                    val aSize = aExt.readSampleData(buffer, 0)
                    if (aSize <= 0) break
                    if (aPts >= currentSegmentStartUs) {
                        bufferInfo.set(0, aSize, aPts - currentSegmentStartUs, 0)
                        activeMuxer.writeSampleData(currentMuxerAudioTrack, buffer, bufferInfo)
                    }
                    aExt.advance()
                }
            }

            var lastPercent = -1
            while (true) {
                coroutineContext.ensureActive()
                val vPts = videoExtractor.sampleTime
                if (vPts < 0L) break

                val isSync = (videoExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0
                if (muxer == null) {
                    if (!isSync) {
                        videoExtractor.advance()
                        continue
                    }
                    startSegment(vPts)
                } else if (isSync && wroteInSegment && (vPts - currentSegmentStartUs) >= segmentDurationUs) {
                    drainAudioUpTo(vPts - 1L)
                    finishCurrentSegment()
                    startSegment(vPts)
                }

                if (Build.VERSION.SDK_INT >= 28 && videoExtractor.sampleSize > buffer.capacity()) {
                    require(videoExtractor.sampleSize <= MAX_SAMPLE_BYTES) { "Oversized video sample" }
                    buffer = ByteBuffer.allocateDirect(videoExtractor.sampleSize.toInt())
                }
                buffer.clear()
                val vSize = videoExtractor.readSampleData(buffer, 0)
                if (vSize <= 0) break

                val flags = if (isSync) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                bufferInfo.set(0, vSize, (vPts - currentSegmentStartUs).coerceAtLeast(0L), flags)
                muxer?.writeSampleData(currentMuxerVideoTrack, buffer, bufferInfo)
                lastVideoPtsUs = vPts
                wroteInSegment = true

                drainAudioUpTo(vPts)

                if (durationUs > 0L) {
                    val pct = ((vPts * 95L) / durationUs).coerceIn(0L, 95L).toInt()
                    if (pct > lastPercent) {
                        lastPercent = pct
                        onProgress(pct)
                    }
                }
                videoExtractor.advance()
            }

            if (muxer != null) {
                drainAudioUpTo(Long.MAX_VALUE)
                finishCurrentSegment()
            }

            check(savedTasks.isNotEmpty()) { "No playable video segments were created." }
            onProgress(100)
            Result.success(savedTasks)
        } catch (e: CancellationException) {
            throw e
        } catch (e: AppError) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(AppError.MuxingFailed(e))
        } finally {
            muxer?.let { m ->
                if (muxerStarted) runCatching { m.stop() }
                runCatching { m.release() }
            }
            runCatching { videoExtractor.release() }
            runCatching { audioExtractor?.release() }
            activeTempFiles.forEach { runCatching { it.delete() } }
        }
    }

    private fun openExtractor(sourcePath: String): MediaExtractor {
        val extractor = MediaExtractor()
        when {
            sourcePath.startsWith("content://") ->
                extractor.setDataSource(context, Uri.parse(sourcePath), null)
            sourcePath.startsWith("file://") -> {
                val path = requireNotNull(Uri.parse(sourcePath).path) { "Invalid file URI" }
                extractor.setDataSource(path)
            }
            else -> {
                val file = File(sourcePath)
                require(file.isFile) { "Media file does not exist." }
                extractor.setDataSource(file.path)
            }
        }
        return extractor
    }

    private inline fun <T> MediaExtractor.useExtractor(block: (MediaExtractor) -> T): T {
        return try {
            block(this)
        } finally {
            runCatching { release() }
        }
    }

    private fun findTrackIndex(extractor: MediaExtractor, mimePrefix: String): Int? {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)
            if (mime?.startsWith(mimePrefix) == true) return i
        }
        return null
    }

    private fun DownloadTask.toCompletedEntity() = DownloadEntity(
        id = id,
        url = url,
        platform = platform.name,
        mediaId = mediaId,
        title = title,
        description = DownloadQueueManager.encodeTaskMeta(subfolder = subfolder),
        status = DownloadStatus.COMPLETED.name,
        selectedQuality = selectedQuality,
        selectedFormat = selectedFormat,
        totalBytes = totalBytes,
        downloadedBytes = downloadedBytes,
        filePath = filePath,
        mimeType = mimeType,
        createdAt = createdAt,
        updatedAt = updatedAt,
        completedAt = completedAt,
        durationSeconds = durationSeconds,
        isFavorite = isFavorite
    )

    companion object {
        private const val TEMP_DIR_NAME = "downloads"
        private const val STATUS_CLIPS_SUBFOLDER = "StatusClips"
        private const val DEFAULT_BUFFER_BYTES = 2 * 1024 * 1024
        private const val MAX_SAMPLE_BYTES = 32 * 1024 * 1024

        internal fun audioContainerFor(trackMime: String): Triple<Int, String, String> = when (trackMime.lowercase()) {
            "audio/mp4a-latm" -> Triple(MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4, "m4a", "audio/mp4")
            "audio/opus", "audio/vorbis" -> Triple(MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM, "webm", "audio/webm")
            else -> throw AppError.MuxingFailed(IllegalStateException("Unsupported audio codec: $trackMime"))
        }
    }
}
