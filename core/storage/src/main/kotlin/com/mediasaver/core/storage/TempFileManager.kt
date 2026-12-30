package com.mediasaver.core.storage

import android.content.Context
import android.os.StatFs
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages creation, safety checks, and garbage collection of temporary files
 * in the application's private cache directory.
 */
@Singleton
class TempFileManager @Inject constructor(
    @ApplicationContext private val context: Context
) {

    private val downloadsDir: File
        get() = File(context.cacheDir, "downloads").apply {
            if (!exists()) mkdirs()
        }

    /**
     * Creates a unique temporary file for an in-progress download task.
     *
     * @param downloadId The unique task ID
     * @param suffix Optional suffix (e.g. "_video.tmp", "_audio.tmp", ".tmp")
     */
    fun createTempDownloadFile(downloadId: String, suffix: String = ".tmp"): File {
        return File(downloadsDir, "${downloadId}${suffix}")
    }

    /**
     * Deletes a temporary file safely without throwing exceptions.
     */
    fun deleteTempFile(file: File?): Boolean {
        return try {
            file?.takeIf { it.exists() }?.delete() ?: false
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Deletes all primary and adaptive track temporary files associated with [downloadId].
     */
    fun deleteAllTempFiles(downloadId: String) {
        deleteTempFile(createTempDownloadFile(downloadId))
        deleteTempFile(createTempDownloadFile(downloadId, "_vid.tmp"))
        deleteTempFile(createTempDownloadFile(downloadId, "_aud.tmp"))
    }

    /**
     * Checks if the device has sufficient internal storage space available.
     *
     * @param requiredBytes Bytes needed for download/muxing
     * @param safetyMarginBytes Additional buffer to prevent filling disk completely (default: 50 MB)
     * @return True if sufficient space is available
     */
    fun hasAvailableStorage(requiredBytes: Long, safetyMarginBytes: Long = 50 * 1024 * 1024L): Boolean {
        return getAvailableStorageBytes() >= (requiredBytes + safetyMarginBytes)
    }

    /**
     * Returns the available bytes in the cache directory.
     */
    fun getAvailableStorageBytes(): Long {
        return try {
            val stat = StatFs(context.cacheDir.path)
            stat.availableBytes
        } catch (_: Exception) {
            Long.MAX_VALUE
        }
    }

    /**
     * Scans the downloads cache directory and deletes orphaned temporary files
     * older than [maxAgeMillis] (default 24 hours).
     *
     * @return Count of deleted orphaned files
     */
    fun cleanOrphanedTempFiles(activeDownloadIds: Set<String>, maxAgeMillis: Long = 24 * 60 * 60 * 1000L): Int {
        val cutoff = System.currentTimeMillis() - maxAgeMillis
        var deletedCount = 0
        downloadsDir.listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < cutoff && activeDownloadIds.none { file.name.startsWith(it) }) {
                if (file.delete()) {
                    deletedCount++
                }
            }
        }
        return deletedCount
    }

    private val imageCacheDir: File
        get() = File(context.cacheDir, "image_cache")

    fun calculateTempCacheBytes(): Long = directorySizeBytes(downloadsDir)

    fun calculateImageCacheBytes(): Long = directorySizeBytes(imageCacheDir)

    /**
     * Deletes all temporary download files not belonging to [activeDownloadIds].
     * Returns the number of bytes reclaimed.
     */
    fun clearInactiveTempFiles(activeDownloadIds: Set<String>): Long {
        var freedBytes = 0L
        downloadsDir.listFiles()?.forEach { file ->
            if (file.isFile && activeDownloadIds.none { file.name.startsWith(it) }) {
                val len = file.length()
                if (runCatching { file.delete() }.getOrDefault(false)) {
                    freedBytes += len
                }
            }
        }
        return freedBytes
    }

    /**
     * Clears Coil's local disk image cache and returns the number of bytes reclaimed.
     */
    fun clearImageCache(): Long {
        val dir = imageCacheDir
        if (!dir.exists()) return 0L
        return deleteChildrenRecursively(dir)
    }

    private fun directorySizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        var total = 0L
        dir.walkTopDown().forEach { file ->
            if (file.isFile) {
                total += file.length()
            }
        }
        return total
    }

    private fun deleteChildrenRecursively(dir: File): Long {
        var freed = 0L
        dir.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                freed += deleteChildrenRecursively(child)
                runCatching { child.delete() }
            } else {
                val len = child.length()
                if (runCatching { child.delete() }.getOrDefault(false)) {
                    freed += len
                }
            }
        }
        return freed
    }
}
