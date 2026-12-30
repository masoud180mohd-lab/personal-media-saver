package com.mediasaver.feature.history.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.IOException

/**
 * Wraps an HTTP [DataSource] and issues bounded Range requests (2 MiB chunks)
 * for YouTube `c=VISIONOS` streams, which reject unbounded GET requests with HTTP 403.
 */
@OptIn(UnstableApi::class)
internal class ChunkedRangeDataSource(
    private val delegate: DataSource,
    private val chunkSize: Long = DEFAULT_CHUNK_SIZE
) : DataSource {

    private var baseSpec: DataSpec? = null
    private var nextOffset: Long = 0L
    private var totalLength: Long = C.LENGTH_UNSET.toLong()
    private var bytesReadInChunk: Long = 0L
    private var isChunkedMode: Boolean = false
    private var isChunkOpen: Boolean = false

    override fun addTransferListener(transferListener: TransferListener) {
        delegate.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        if (!shouldUseChunkedMode(dataSpec)) {
            isChunkedMode = false
            isChunkOpen = true
            return delegate.open(dataSpec)
        }

        isChunkedMode = true
        baseSpec = dataSpec
        nextOffset = dataSpec.position
        totalLength = dataSpec.uri.getQueryParameter("clen")?.toLongOrNull()?.takeIf { it > 0L }
            ?: C.LENGTH_UNSET.toLong()
        bytesReadInChunk = 0L

        if (totalLength != C.LENGTH_UNSET.toLong() && nextOffset >= totalLength) {
            isChunkOpen = false
            return 0L
        }

        openNextChunk()
        return if (totalLength != C.LENGTH_UNSET.toLong()) {
            (totalLength - dataSpec.position).coerceAtLeast(0L)
        } else {
            C.LENGTH_UNSET.toLong()
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (!isChunkedMode) {
            return delegate.read(buffer, offset, length)
        }

        while (true) {
            if (!isChunkOpen) {
                if (openNextChunk() <= 0L) {
                    return C.RESULT_END_OF_INPUT
                }
            }
            val read = delegate.read(buffer, offset, length)
            if (read != C.RESULT_END_OF_INPUT) {
                nextOffset += read
                bytesReadInChunk += read
                return read
            }

            closeDelegateQuietly()
            isChunkOpen = false

            if (bytesReadInChunk == 0L ||
                (totalLength != C.LENGTH_UNSET.toLong() && nextOffset >= totalLength)
            ) {
                return C.RESULT_END_OF_INPUT
            }

            if (openNextChunk() <= 0L) {
                return C.RESULT_END_OF_INPUT
            }
        }
    }

    override fun getUri(): Uri? = delegate.uri ?: baseSpec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = delegate.responseHeaders

    override fun close() {
        try {
            if (isChunkOpen || !isChunkedMode) {
                delegate.close()
            }
        } finally {
            isChunkOpen = false
            isChunkedMode = false
            baseSpec = null
            nextOffset = 0L
            totalLength = C.LENGTH_UNSET.toLong()
            bytesReadInChunk = 0L
        }
    }

    @Throws(IOException::class)
    private fun openNextChunk(): Long {
        val spec = baseSpec ?: return 0L
        val reqLen = if (totalLength != C.LENGTH_UNSET.toLong()) {
            minOf(chunkSize, totalLength - nextOffset)
        } else {
            chunkSize
        }
        if (reqLen <= 0L) {
            isChunkOpen = false
            return 0L
        }

        val chunkSpec = spec.buildUpon()
            .setPosition(nextOffset)
            .setLength(reqLen)
            .build()
        val openedLength = delegate.open(chunkSpec)
        isChunkOpen = true
        bytesReadInChunk = 0L

        if (totalLength == C.LENGTH_UNSET.toLong()) {
            totalLength = parseTotalFromContentRange(delegate.responseHeaders) ?: C.LENGTH_UNSET.toLong()
        }
        return openedLength
    }

    private fun closeDelegateQuietly() {
        runCatching { delegate.close() }
    }

    companion object {
        const val DEFAULT_CHUNK_SIZE = 2_097_152L // 2 MiB

        internal fun shouldUseChunkedMode(dataSpec: DataSpec): Boolean {
            if (dataSpec.length != C.LENGTH_UNSET.toLong()) return false
            val host = dataSpec.uri.host ?: return false
            if (!host.endsWith("googlevideo.com", ignoreCase = true)) return false
            val client = dataSpec.uri.getQueryParameter("c") ?: return false
            return client.equals("VISIONOS", ignoreCase = true)
        }

        internal fun parseTotalFromContentRange(headers: Map<String, List<String>>): Long? {
            val contentRange = headers.entries
                .firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
                ?.value
                ?.firstOrNull()
                ?: return null
            val totalPart = contentRange.substringAfter('/', missingDelimiterValue = "").trim()
            return totalPart.takeIf { it.isNotEmpty() && it != "*" }?.toLongOrNull()?.takeIf { it > 0L }
        }
    }
}
