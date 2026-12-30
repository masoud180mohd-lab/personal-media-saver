package com.mediasaver.core.download.toolbox

import android.media.MediaMuxer
import com.mediasaver.core.model.error.AppError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultMediaToolboxTest {

    @Test
    fun `audioContainerFor maps AAC and Opus codecs to expected containers`() {
        val aac = DefaultMediaToolbox.audioContainerFor("audio/mp4a-latm")
        assertEquals(MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4, aac.first)
        assertEquals("m4a", aac.second)
        assertEquals("audio/mp4", aac.third)

        val opus = DefaultMediaToolbox.audioContainerFor("audio/opus")
        assertEquals(MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM, opus.first)
        assertEquals("webm", opus.second)
        assertEquals("audio/webm", opus.third)

        val vorbis = DefaultMediaToolbox.audioContainerFor("AUDIO/VORBIS")
        assertEquals("webm", vorbis.second)
    }

    @Test
    fun `audioContainerFor rejects unsupported codec with MuxingFailed`() {
        val error = runCatching {
            DefaultMediaToolbox.audioContainerFor("audio/flac")
        }.exceptionOrNull()
        assertTrue(error is AppError.MuxingFailed)
    }
}
