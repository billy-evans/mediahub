package local.mediahub.watchtower.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class FormattersTest {

    @Test
    fun `bytes scale through the units`() {
        assertEquals("0 B", Fmt.bytes(0))
        assertEquals("512 B", Fmt.bytes(512))
        assertEquals("1 KB", Fmt.bytes(1024))
        assertEquals("1.00 MB", Fmt.bytes(1024L * 1024))
        assertEquals("1.50 GB", Fmt.bytes((1.5 * 1024 * 1024 * 1024).toLong()))
        assertEquals("—", Fmt.bytes(null))
    }

    @Test
    fun `speed appends per second`() {
        assertEquals("0 B/s", Fmt.speed(0))
        assertEquals("0 B/s", Fmt.speed(null))
        assertEquals("1 KB/s", Fmt.speed(1024))
    }

    @Test
    fun `compact counts`() {
        assertEquals("999", Fmt.compact(999))
        assertEquals("1.0k", Fmt.compact(1_000))
        assertEquals("12.5k", Fmt.compact(12_500))
        assertEquals("1.5M", Fmt.compact(1_500_000))
        assertEquals("2.0B", Fmt.compact(2_000_000_000))
        assertEquals("—", Fmt.compact(null))
    }

    @Test
    fun `percent and usd`() {
        assertEquals("99.6%", Fmt.pct(99.64))
        assertEquals("—", Fmt.pct(null))
        assertEquals("$12.34", Fmt.usd(12.34))
        assertEquals("—", Fmt.usd(null))
    }

    @Test
    fun `duration formats`() {
        assertEquals("12s", Fmt.duration(12))
        assertEquals("4m 20s", Fmt.duration(260))
        assertEquals("2h 5m", Fmt.duration(7500))
        assertEquals("3d 4h", Fmt.duration(3 * 86400 + 4 * 3600))
        assertEquals("—", Fmt.duration(null))
    }

    @Test
    fun `eta handles complete and unknown`() {
        assertEquals("Complete", Fmt.eta(0))
        assertEquals("—", Fmt.eta(-1))
        assertEquals("—", Fmt.eta(null))
        assertEquals("4m 20s", Fmt.eta(260))
    }

    @Test
    fun `ago buckets`() {
        val now = 1_700_000_000_000L
        assertEquals("just now", Fmt.ago(now - 2_000, now))
        assertEquals("30s ago", Fmt.ago(now - 30_000, now))
        assertEquals("7m ago", Fmt.ago(now - 7 * 60_000, now))
        assertEquals("3h ago", Fmt.ago(now - 3 * 3_600_000, now))
        assertEquals("2d ago", Fmt.ago(now - 2 * 86_400_000, now))
        assertEquals("never", Fmt.ago(null, now))
    }

    @Test
    fun `title case replaces underscores`() {
        assertEquals("Waiting For Human", Fmt.titleCase("waiting_for_human"))
        assertEquals("—", Fmt.titleCase(null))
    }

    @Test
    fun `agoFromSec converts seconds`() {
        val now = 1_700_000_000_000L
        assertEquals("5m ago", Fmt.agoFromSec(300, now))
        assertEquals("—", Fmt.agoFromSec(null, now))
    }
}
