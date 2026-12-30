package com.mediasaver.feature.history.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class ChunkedRangeDataSourceTest {

    private class FakeRangeDataSource(
        private val payload: ByteArray,
        private val includeContentRange: Boolean = false
    ) : DataSource {
        val openedSpecs = mutableListOf<DataSpec>()
        private var currentUri: Uri? = null
        private var currentPos = 0
        private var currentEnd = 0
        private var headers: Map<String, List<String>> = emptyMap()

        override fun addTransferListener(transferListener: TransferListener) = Unit

        override fun open(dataSpec: DataSpec): Long {
            openedSpecs.add(dataSpec)
            currentUri = dataSpec.uri
            currentPos = dataSpec.position.toInt().coerceIn(0, payload.size)
            currentEnd = if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
                payload.size
            } else {
                (currentPos + dataSpec.length.toInt()).coerceAtMost(payload.size)
            }
            headers = if (includeContentRange) {
                mapOf("content-range" to listOf("bytes $currentPos-${(currentEnd - 1).coerceAtLeast(0)}/${payload.size}"))
            } else {
                emptyMap()
            }
            return (currentEnd - currentPos).toLong()
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            val remaining = currentEnd - currentPos
            if (remaining <= 0) return C.RESULT_END_OF_INPUT
            val toCopy = minOf(length, remaining)
            System.arraycopy(payload, currentPos, buffer, offset, toCopy)
            currentPos += toCopy
            return toCopy
        }

        override fun getUri(): Uri? = currentUri
        override fun getResponseHeaders(): Map<String, List<String>> = headers
        override fun close() = Unit
    }

    private fun readAll(ds: DataSource): ByteArray {
        val out = ArrayList<Byte>()
        val buf = ByteArray(4)
        while (true) {
            val n = ds.read(buf, 0, buf.size)
            if (n == C.RESULT_END_OF_INPUT) break
            for (i in 0 until n) out.add(buf[i])
        }
        return out.toByteArray()
    }

    @Test
    fun `passes through non-VISIONOS URLs unchanged`() {
        val data = "hello world!".toByteArray()
        val fake = FakeRangeDataSource(data)
        val ds = ChunkedRangeDataSource(fake, chunkSize = 4L)
        val spec = DataSpec(Uri.parse("https://rr1.sn-example.googlevideo.com/videoplayback?c=WEB&clen=12"))

        assertEquals(data.size.toLong(), ds.open(spec))
        assertArrayEquals(data, readAll(ds))
        ds.close()

        assertEquals(1, fake.openedSpecs.size)
        assertEquals(C.LENGTH_UNSET.toLong(), fake.openedSpecs.single().length)
    }

    @Test
    fun `reads VISIONOS stream in bounded chunks using clen`() {
        val data = ByteArray(10) { it.toByte() }
        val fake = FakeRangeDataSource(data)
        val ds = ChunkedRangeDataSource(fake, chunkSize = 4L)
        val spec = DataSpec(Uri.parse("https://rr1.sn-example.googlevideo.com/videoplayback?c=VISIONOS&clen=10"))

        assertEquals(10L, ds.open(spec))
        assertArrayEquals(data, readAll(ds))
        ds.close()

        assertEquals(listOf(0L to 4L, 4L to 4L, 8L to 2L), fake.openedSpecs.map { it.position to it.length })
    }

    @Test
    fun `supports seeking and discovers total length from Content-Range when clen is absent`() {
        val data = ByteArray(10) { (it + 20).toByte() }
        val fake = FakeRangeDataSource(data, includeContentRange = true)
        val ds = ChunkedRangeDataSource(fake, chunkSize = 4L)
        val spec = DataSpec.Builder()
            .setUri(Uri.parse("https://rr1.sn-example.googlevideo.com/videoplayback?c=VISIONOS"))
            .setPosition(3L)
            .build()

        assertEquals(7L, ds.open(spec))
        assertArrayEquals(data.copyOfRange(3, 10), readAll(ds))
        ds.close()

        assertEquals(listOf(3L to 4L, 7L to 3L), fake.openedSpecs.map { it.position to it.length })
    }
}
