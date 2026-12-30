package com.mediasaver.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WebVttSrtParserTest {

    @Test
    fun `parse handles WebVTT headers, tags, entities, and Arabic RTL text`() {
        val vtt = """
            WEBVTT
            Kind: captions
            Language: ar

            NOTE comment block

            00:00.500 --> 00:03.250 align:start position:10%
            <c.color><b>مرحبا بكم</b> &amp; welcome</c>

            01:02:03.400 --> 01:02:07.000
            Line 1 &lt;test&gt;
            Line 2 &quot;quoted&quot; &#39;ok&#39;&nbsp;!
        """.trimIndent()

        val cues = WebVttSrtParser.parse(vtt)
        assertEquals(2, cues.size)
        assertEquals(500L, cues[0].startMs)
        assertEquals(3_250L, cues[0].endMs)
        assertEquals("مرحبا بكم & welcome", cues[0].text)

        assertEquals(3_723_400L, cues[1].startMs)
        assertEquals(3_727_000L, cues[1].endMs)
        assertEquals("Line 1 <test>\nLine 2 \"quoted\" 'ok' !", cues[1].text)
    }

    @Test
    fun `parse handles SRT comma timestamps and ignores invalid blocks`() {
        val srt = """
            1
            00:00:01,000 --> 00:00:04,500
            Habari za asubuhi

            2
            00:00:06,000 --> 00:00:05,000
            Invalid backwards cue

            3
            00:00:10,200 --> 00:00:12,800
            Karibu sana
        """.trimIndent()

        val cues = WebVttSrtParser.parse(srt)
        assertEquals(2, cues.size)
        assertEquals("Habari za asubuhi", cues[0].text)
        assertEquals(10_200L, cues[1].startMs)
        assertEquals(12_800L, cues[1].endMs)
    }

    @Test
    fun `findActiveCue uses binary search across sorted cues`() {
        val cues = WebVttSrtParser.parse(
            """
            WEBVTT

            00:01.000 --> 00:03.000
            First

            00:05.000 --> 00:08.000
            Second

            00:10.000 --> 00:15.000
            Third
            """.trimIndent()
        )

        assertNull(WebVttSrtParser.findActiveCue(cues, -10L))
        assertNull(WebVttSrtParser.findActiveCue(cues, 999L))
        assertEquals("First", WebVttSrtParser.findActiveCue(cues, 1_000L)?.text)
        assertEquals("First", WebVttSrtParser.findActiveCue(cues, 2_999L)?.text)
        assertNull(WebVttSrtParser.findActiveCue(cues, 3_000L))
        assertNull(WebVttSrtParser.findActiveCue(cues, 4_000L))
        assertEquals("Second", WebVttSrtParser.findActiveCue(cues, 6_500L)?.text)
        assertEquals("Third", WebVttSrtParser.findActiveCue(cues, 14_999L)?.text)
        assertNull(WebVttSrtParser.findActiveCue(cues, 15_000L))
    }
}
