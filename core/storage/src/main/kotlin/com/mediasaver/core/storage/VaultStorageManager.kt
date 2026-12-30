package com.mediasaver.core.storage

import android.content.Context
import android.net.Uri
import com.mediasaver.core.common.FileNameSanitizer
import com.mediasaver.core.common.SecurityUtils
import com.mediasaver.core.model.AudioMetadata
import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.error.AppError
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages app-private storage (`filesDir/vault/`) for Private Vault media items.
 * Ensures a `.nomedia` marker is present so Android Gallery apps do not index private files,
 * and validates canonical paths to defend against path traversal.
 */
@Singleton
class VaultStorageManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaStoreManager: MediaStoreManager
) {
    private val vaultDir: File by lazy {
        File(context.filesDir, VAULT_DIR_NAME).apply {
            if (!exists()) mkdirs()
            val noMedia = File(this, ".nomedia")
            if (!noMedia.exists()) {
                runCatching { noMedia.createNewFile() }
            }
        }
    }

    private fun ensureVaultDir(): File {
        if (!vaultDir.exists()) vaultDir.mkdirs()
        val noMedia = File(vaultDir, ".nomedia")
        if (!noMedia.exists()) {
            runCatching { noMedia.createNewFile() }
        }
        return vaultDir
    }

    /**
     * Copies a saved local/MediaStore media item into `filesDir/vault/` atomically and verifies the
     * copied size. Set [deleteSource] to `false` when the caller wants to commit a database update
     * before removing the public copy via [MediaStoreManager.deleteSavedMedia].
     */
    suspend fun moveToVault(
        sourcePath: String,
        downloadId: String,
        mimeType: String?,
        preferredExtension: String?,
        deleteSource: Boolean = true
    ): Result<String> = withContext(Dispatchers.IO) {
        val raw = sourcePath.trim()
        if (raw.isEmpty() || raw.startsWith("https://", ignoreCase = true) || raw.startsWith("http://", ignoreCase = true)) {
            return@withContext Result.failure(
                AppError.FileWriteFailed(userMessage = "Cannot move an un-downloaded stream to the vault.")
            )
        }

        val dir = ensureVaultDir()
        val dirCanonical = runCatching { dir.canonicalPath }.getOrElse {
            return@withContext Result.failure(AppError.FileWriteFailed(cause = it))
        }

        // If the file is already inside the vault, return its normalized path without duplicating or deleting.
        if (!raw.startsWith("content://")) {
            val candidateFile = if (raw.startsWith("file://")) {
                Uri.parse(raw).path?.let(::File)
            } else {
                File(raw)
            }
            val candidateCanonical = candidateFile?.let { runCatching { it.canonicalPath }.getOrNull() }
            if (candidateFile != null && candidateCanonical != null &&
                candidateCanonical.startsWith("$dirCanonical${File.separator}") &&
                candidateFile.isFile
            ) {
                return@withContext Result.success(candidateCanonical)
            }
        }

        val safeId = FileNameSanitizer.sanitize(downloadId, fallback = "item")
        val ext = resolveExtension(raw, mimeType, preferredExtension)
        val partFile = File(dir, "$safeId.$ext.part")
        val targetFile = File(dir, "$safeId.$ext")

        val copyResult = runCatching {
            val input = openSourceInputStream(raw)
                ?: throw AppError.FileWriteFailed(userMessage = "Source media file could not be opened.")
            var bytesCopied = 0L
            input.use { src ->
                partFile.outputStream().use { dst ->
                    bytesCopied = src.copyTo(dst)
                    dst.fd.sync()
                }
            }
            if (bytesCopied <= 0L) {
                partFile.delete()
                throw AppError.FileWriteFailed(userMessage = "Source media file is empty.")
            }
            if (targetFile.exists()) targetFile.delete()
            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }
            targetFile.canonicalPath
        }

        val vaultPath = copyResult.getOrElse { err ->
            partFile.delete()
            return@withContext Result.failure(
                if (err is AppError) err else AppError.FileWriteFailed(cause = err)
            )
        }

        // Public copy removal is best-effort; private copy is already safely written and synced.
        if (deleteSource) {
            mediaStoreManager.deleteSavedMedia(raw)
        }
        Result.success(vaultPath)
    }

    /**
     * Publishes a file currently residing in `filesDir/vault/` back to the public MediaStore.
     * Does NOT delete the vault copy so the caller can commit the Room update first.
     */
    suspend fun copyVaultToGallery(
        vaultFilePath: String,
        title: String?,
        platform: PlatformId,
        mimeType: String?,
        preferredExtension: String?,
        subfolder: String? = null,
        audioMetadata: AudioMetadata? = null
    ): Result<Uri> = withContext(Dispatchers.IO) {
        val vaultFile = resolveOwnedVaultFile(vaultFilePath)
            ?: return@withContext Result.failure(
                AppError.FileWriteFailed(userMessage = "Vault media file not found.")
            )

        val effectiveMime = resolveMimeType(mimeType, vaultFile.extension)
        val ext = SecurityUtils.normalizeExtension(
            preferredExtension?.takeIf { it.isNotBlank() } ?: vaultFile.extension,
            defaultExtension = defaultExtensionForMime(effectiveMime)
        )
        val fileName = FileNameSanitizer.buildFileName(
            title = title,
            platform = platform,
            extension = ext,
            id = vaultFile.nameWithoutExtension
        )

        when {
            effectiveMime.startsWith("image/") -> mediaStoreManager.saveImage(
                sourceFile = vaultFile,
                fileName = fileName,
                platform = platform,
                mimeType = effectiveMime,
                subfolder = subfolder
            )
            effectiveMime.startsWith("audio/") -> mediaStoreManager.saveAudio(
                sourceFile = vaultFile,
                fileName = fileName,
                platform = platform,
                mimeType = effectiveMime,
                subfolder = subfolder,
                metadata = audioMetadata
            )
            else -> mediaStoreManager.saveVideo(
                sourceFile = vaultFile,
                fileName = fileName,
                platform = platform,
                mimeType = effectiveMime,
                subfolder = subfolder
            )
        }
    }

    /** Deletes an owned vault file after confirming it sits strictly inside `filesDir/vault/`. */
    suspend fun deleteVaultFile(vaultFilePath: String): Boolean = withContext(Dispatchers.IO) {
        val vaultFile = resolveOwnedVaultFile(vaultFilePath) ?: return@withContext false
        runCatching { vaultFile.exists() && vaultFile.delete() }.getOrDefault(false)
    }

    private fun resolveOwnedVaultFile(path: String): File? {
        val dirCanonical = runCatching { ensureVaultDir().canonicalPath }.getOrNull() ?: return null
        val file = File(path.trim())
        val fileCanonical = runCatching { file.canonicalPath }.getOrNull() ?: return null
        if (!fileCanonical.startsWith("$dirCanonical${File.separator}")) return null
        return file.takeIf { it.isFile }
    }

    private fun openSourceInputStream(raw: String): InputStream? = runCatching {
        when {
            raw.startsWith("content://") -> context.contentResolver.openInputStream(Uri.parse(raw))
            raw.startsWith("file://") -> Uri.parse(raw).path?.let { FileInputStream(File(it)) }
            else -> FileInputStream(File(raw))
        }
    }.getOrNull()

    private fun resolveExtension(rawPath: String, mimeType: String?, preferredExtension: String?): String {
        val pref = preferredExtension?.trim()?.trimStart('.')?.lowercase()
        if (SecurityUtils.isValidExtension(pref)) return pref!!
        val pathExt = rawPath.substringBefore('?').substringAfterLast('.', "").lowercase()
        if (SecurityUtils.isValidExtension(pathExt)) return pathExt
        return defaultExtensionForMime(mimeType)
    }

    private fun resolveMimeType(mimeType: String?, ext: String): String {
        val cleaned = mimeType?.substringBefore(';')?.trim()?.lowercase()
        if (!cleaned.isNullOrBlank() && cleaned != "application/octet-stream") return cleaned
        return when (ext.lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "ogg" -> "audio/ogg"
            "webm" -> "video/webm"
            else -> "video/mp4"
        }
    }

    private fun defaultExtensionForMime(mimeType: String?): String {
        val cleaned = mimeType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        return when {
            cleaned == "image/png" -> "png"
            cleaned == "image/webp" -> "webp"
            cleaned == "image/gif" -> "gif"
            cleaned.startsWith("image/") -> "jpg"
            cleaned == "audio/mpeg" -> "mp3"
            cleaned == "audio/aac" -> "aac"
            cleaned == "audio/ogg" -> "ogg"
            cleaned.startsWith("audio/") -> "m4a"
            cleaned == "video/webm" -> "webm"
            else -> "mp4"
        }
    }

    companion object {
        const val VAULT_DIR_NAME = "vault"
    }
}
