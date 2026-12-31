package local.mediahub.mobile.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoCatalogTest {

    @Test
    fun `all demo entries have valid HTTPS MP4 streams and metadata`() {
        assertEquals(3, DemoCatalog.entries.size)
        DemoCatalog.entries.forEach { entry ->
            assertTrue(entry.streamUrl.startsWith("https://"))
            assertTrue(entry.streamUrl.endsWith(".mp4"))
            assertTrue(entry.item.resolvedTitle.isNotBlank())
            assertTrue(entry.details.overview.isNotBlank())
            assertNotNull(DemoCatalog.entryFor(entry.item.resolvedId))
        }
    }

    @Test
    fun `demo search matches titles and returns empty on blank query`() {
        assertTrue(DemoCatalog.search("   ").isEmpty())
        val sintel = DemoCatalog.search("sintel")
        assertEquals(1, sintel.size)
        assertEquals("Sintel", sintel[0].resolvedTitle)
    }
}
