package local.mediahub.tv.core

import org.junit.Assert.assertEquals
import org.junit.Test

class CacheFormatTest {

    @Test
    fun `formatCacheBytes handles zero, negative, bytes, KB, MB and GB`() {
        assertEquals("0 B", CacheFormat.formatCacheBytes(-42L))
        assertEquals("0 B", CacheFormat.formatCacheBytes(0L))
        assertEquals("512 B", CacheFormat.formatCacheBytes(512L))
        assertEquals("1.5 KB", CacheFormat.formatCacheBytes(1536L))
        assertEquals("12.4 MB", CacheFormat.formatCacheBytes(13_002_342L))
        assertEquals("1.50 GB", CacheFormat.formatCacheBytes(1_610_612_736L))
    }

    @Test
    fun `clearCacheButtonLabel formats crisp single-line label`() {
        assertEquals("Clear Image Cache (0 B)", CacheFormat.clearCacheButtonLabel(0L))
        assertEquals("Clear Image Cache (12.4 MB)", CacheFormat.clearCacheButtonLabel(13_002_342L))
    }
}
