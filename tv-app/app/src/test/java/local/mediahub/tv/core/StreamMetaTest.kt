package local.mediahub.tv.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamMetaTest {

    @Test
    fun deserializesIntroAndCreditsChapters() {
        val raw = """
            {
              "hasIntroChapter": true,
              "introStartSec": 12.5,
              "introEndSec": 98.25,
              "hasCreditsChapter": true,
              "creditsStartSec": 2610.0,
              "durationSec": 2745.5,
              "videoCodec": "hevc",
              "chapters": [
                { "title": "Opening Credits", "startSec": 12.5, "endSec": 98.25 },
                { "title": "End Credits", "startSec": 2610.0, "endSec": 2745.5 }
              ]
            }
        """.trimIndent()

        val meta = MediaHubJson.decodeFromString<StreamMetaDto>(raw)

        assertTrue(meta.hasIntroChapter)
        assertEquals(12.5, meta.introStartSec ?: 0.0, 0.0001)
        assertEquals(98.25, meta.introEndSec ?: 0.0, 0.0001)
        assertTrue(meta.hasCreditsChapter)
        assertEquals(2610.0, meta.creditsStartSec ?: 0.0, 0.0001)
        assertEquals(2745.5, meta.durationSec ?: 0.0, 0.0001)
        assertEquals("hevc", meta.videoCodec)
        assertEquals(2, meta.chapters.size)
    }

    @Test
    fun deserializesMissingFieldsToSafeDefaults() {
        val meta = MediaHubJson.decodeFromString<StreamMetaDto>("{}")

        assertFalse(meta.hasIntroChapter)
        assertNull(meta.introStartSec)
        assertNull(meta.introEndSec)
        assertFalse(meta.hasCreditsChapter)
        assertNull(meta.creditsStartSec)
        assertNull(meta.durationSec)
        assertTrue(meta.chapters.isEmpty())
        assertTrue(meta.audioTracks.isEmpty())
    }

    @Test
    fun deserializesPartialAndUnknownFieldsGracefully() {
        val raw = """
            {
              "hasIntroChapter": true,
              "introStartSec": 0.0,
              "introEndSec": 45.0,
              "creditsStartSec": null,
              "unknownFutureField": "ignored"
            }
        """.trimIndent()

        val meta = MediaHubJson.decodeFromString<StreamMetaDto>(raw)

        assertTrue(meta.hasIntroChapter)
        assertEquals(0.0, meta.introStartSec ?: -1.0, 0.0001)
        assertEquals(45.0, meta.introEndSec ?: -1.0, 0.0001)
        assertFalse(meta.hasCreditsChapter)
        assertNull(meta.creditsStartSec)
        assertNull(meta.durationSec)
    }
}
