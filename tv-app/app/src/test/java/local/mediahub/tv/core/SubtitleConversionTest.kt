package local.mediahub.tv.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Subtitle conversion is pure logic, so it is tested without an emulator.
 * A wrong timestamp here means subtitles drift out of sync, which is exactly
 * the failure this app exists to avoid.
 */
class SubtitleConversionTest {

    @Test
    fun `srt timestamps become webvtt`() {
        val srt = """
            1
            00:00:12,345 --> 00:00:15,678
            Hello there.

            2
            00:01:02,004 --> 00:01:04,999
            Second cue.
        """.trimIndent()

        val vtt = toWebVtt(srt)

        assertTrue(vtt.startsWith("WEBVTT"))
        assertTrue(vtt.contains("00:00:12.345 --> 00:00:15.678"))
        assertTrue(vtt.contains("00:01:02.004 --> 00:01:04.999"))
        assertTrue(vtt.contains("Hello there."))
    }

    @Test
    fun `srt with one digit hours is normalised`() {
        val srt = "1\n0:00:05,500 --> 0:00:07,000\nShort header.\n"
        val vtt = toWebVtt(srt)
        assertTrue(vtt.contains("00:00:05.500 --> 00:00:07.000"))
    }

    @Test
    fun `ass dialogue is flattened to plain text`() {
        val ass = """
            [Script Info]
            Title: Test

            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.00,0:00:03.50,Default,,0,0,0,,{\i1}Hello\Nworld{\i0}
            Dialogue: 0,0:00:04.00,0:00:06.00,Default,,0,0,0,,{\pos(10,10)}Second line
        """.trimIndent()

        val vtt = toWebVtt(ass)

        assertTrue(vtt.startsWith("WEBVTT"))
        assertTrue(vtt.contains("00:00:01.000 --> 00:00:03.500"))
        assertTrue(vtt.contains("Hello\nworld"))
        assertTrue(vtt.contains("Second line"))
        assertTrue("style tags must be gone", !vtt.contains("{\\i1}"))
        assertTrue("position tags must be gone", !vtt.contains("\\pos"))
    }

    @Test
    fun `ass drawing commands are dropped`() {
        val ass = """
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,{\p1}m 0 0 l 100 0 100 100 0 100{\p0}Caption
        """.trimIndent()

        val vtt = toWebVtt(ass)
        assertTrue(vtt.contains("Caption"))
        assertTrue(!vtt.contains("m 0 0 l"))
    }

    @Test
    fun `existing webvtt keeps its header`() {
        val input = "WEBVTT\n\n00:00:01.000 --> 00:00:02.000\nAlready vtt\n"
        val vtt = toWebVtt(input)
        assertTrue(vtt.startsWith("WEBVTT"))
        assertEquals(1, vtt.split("WEBVTT").size - 1)
        assertTrue(vtt.contains("Already vtt"))
    }

    @Test
    fun `empty input produces empty output`() {
        assertEquals("", toWebVtt(""))
        assertEquals("", toWebVtt("   \n\n  "))
    }

    @Test
    fun `byte order mark is stripped`() {
        val srt = "\uFEFF1\n00:00:01,000 --> 00:00:02,000\nHi\n"
        val vtt = toWebVtt(srt)
        assertTrue(vtt.startsWith("WEBVTT"))
        assertTrue(vtt.contains("Hi"))
    }

    /* ------------------------------------------------------ subtitle offset */

    @Test
    fun `a positive shift delays every cue`() {
        val input = "WEBVTT\n\n00:00:10.000 --> 00:00:12.500\nHello\n"
        val shifted = shiftWebVtt(input, 2_000L)
        assertTrue(shifted.contains("00:00:12.000 --> 00:00:14.500"))
        assertTrue(shifted.contains("Hello"))
        assertTrue("header must survive", shifted.startsWith("WEBVTT"))
    }

    @Test
    fun `a negative shift advances every cue`() {
        val input = "WEBVTT\n\n00:00:10.000 --> 00:00:12.500\nHello\n"
        val shifted = shiftWebVtt(input, -1_500L)
        assertTrue(shifted.contains("00:00:08.500 --> 00:00:11.000"))
    }

    @Test
    fun `a cue that would start before zero is clamped`() {
        val input = "WEBVTT\n\n00:00:00.500 --> 00:00:02.000\nOpening line\n"
        val shifted = shiftWebVtt(input, -1_000L)
        assertTrue(shifted.contains("00:00:00.000 --> 00:00:01.000"))
        assertTrue(shifted.contains("Opening line"))
    }

    @Test
    fun `a cue that ends before zero is dropped`() {
        val input = "WEBVTT\n\n00:00:00.100 --> 00:00:00.400\nToo early\n\n00:00:05.000 --> 00:00:06.000\nKept\n"
        val shifted = shiftWebVtt(input, -1_000L)
        assertTrue("the early cue is gone", !shifted.contains("Too early"))
        assertTrue("the later cue stays", shifted.contains("Kept"))
        assertTrue(shifted.contains("00:00:04.000 --> 00:00:05.000"))
    }

    @Test
    fun `cue settings after the timing are preserved`() {
        val input = "WEBVTT\n\n00:00:01.000 --> 00:00:03.000 align:middle line:90%\nCentred\n"
        val shifted = shiftWebVtt(input, 500L)
        assertTrue(shifted.contains("00:00:01.500 --> 00:00:03.500 align:middle line:90%"))
    }

    @Test
    fun `timestamps without hours are understood`() {
        val input = "WEBVTT\n\n01:30.000 --> 01:32.000\nShort form\n"
        val shifted = shiftWebVtt(input, 1_000L)
        assertTrue(shifted.contains("00:01:31.000 --> 00:01:33.000"))
    }

    @Test
    fun `a zero shift changes nothing`() {
        val input = "WEBVTT\n\n00:00:01.000 --> 00:00:02.000\nSame\n"
        assertEquals(input, shiftWebVtt(input, 0L))
    }

    @Test
    fun `caption text containing an arrow is not mistaken for timing`() {
        val input = "WEBVTT\n\n00:00:01.000 --> 00:00:02.000\nA --> B\n"
        val shifted = shiftWebVtt(input, 1_000L)
        assertTrue(shifted.contains("A --> B"))
    }

    /* --------------------------------------------------------- line limit */

    @Test
    fun `the default caption limit is two lines`() {
        val lines = listOf("one", "two", "three", "four")
        assertEquals(listOf("one", "two"), captionLines(lines, null))
        assertEquals(listOf("one", "two"), captionLines(lines, "2"))
    }

    @Test
    fun `zero means no limit`() {
        val lines = listOf("one", "two", "three", "four")
        assertEquals(lines, captionLines(lines, "0"))
    }

    @Test
    fun `a single line limit is honoured`() {
        assertEquals(listOf("one"), captionLines(listOf("one", "two"), "1"))
    }

    @Test
    fun `a short caption is left alone`() {
        assertEquals(listOf("only"), captionLines(listOf("only"), "3"))
    }

    @Test
    fun `garbage in the limit falls back to two lines`() {
        val lines = listOf("a", "b", "c")
        assertEquals(listOf("a", "b"), captionLines(lines, "nonsense"))
    }
}
