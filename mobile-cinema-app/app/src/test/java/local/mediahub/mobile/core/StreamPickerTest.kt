package local.mediahub.mobile.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreamPickerTest {

    @Test
    fun `pickBest prioritizes local, then best flag, then resolution, then size`() {
        val remote4k = StreamDto(infoHash = "h-4k", quality = "2160p", sizeGb = 12.0, best = true, isLocal = false)
        val local1080 = StreamDto(infoHash = "h-local", quality = "1080p", sizeGb = 4.0, best = false, isLocal = true)
        val remote720 = StreamDto(infoHash = "h-720", quality = "720p", sizeGb = 2.0, best = false, isLocal = false)

        assertEquals("h-local", StreamPicker.pickBest(listOf(remote720, remote4k, local1080))?.infoHash)
        assertEquals("h-4k", StreamPicker.pickBest(listOf(remote720, remote4k))?.infoHash)
    }

    @Test
    fun `pickBest ignores streams with blank infoHash and blank directUrl`() {
        val empty = StreamDto(infoHash = "", directUrl = "", quality = "2160p", isLocal = true)
        val direct = StreamDto(infoHash = "", directUrl = "https://example.com/demo.mp4", quality = "1080p")

        assertNull(StreamPicker.pickBest(listOf(empty)))
        assertEquals("https://example.com/demo.mp4", StreamPicker.pickBest(listOf(empty, direct))?.directUrl)
    }
}
