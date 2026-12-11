package local.mediahub.tv.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Resume behaviour is what makes "Resume 42:10" trustworthy on a TV. These
 * cases are the ones that actually bite:
 *  - a stale point from the web app that lies beyond the end of the file,
 *  - a point so early that resuming is just noise,
 *  - a file whose duration is not known yet.
 */
class ResumePolicyTest {

    @Test
    fun `no saved progress starts at zero`() {
        assertEquals(0L, ResumePolicy.startPositionMs(0L, 5_400_000L))
    }

    @Test
    fun `a point inside the first few seconds is ignored`() {
        assertEquals(0L, ResumePolicy.startPositionMs(4_000L, 5_400_000L))
    }

    @Test
    fun `a sensible point is resumed`() {
        assertEquals(1_320_000L, ResumePolicy.startPositionMs(1_320_000L, 5_400_000L))
    }

    @Test
    fun `an unknown duration does not block a resume`() {
        assertEquals(1_320_000L, ResumePolicy.startPositionMs(1_320_000L, 0L))
    }

    @Test
    fun `a stale point beyond the end restarts instead of finishing instantly`() {
        // 3:13:30 saved for a 97 minute film, as the web app once recorded.
        assertEquals(0L, ResumePolicy.startPositionMs(11_610_000L, 5_820_000L))
    }

    @Test
    fun `a point exactly at the end restarts`() {
        assertEquals(0L, ResumePolicy.startPositionMs(5_400_000L, 5_400_000L))
    }

    @Test
    fun `a point just before the end guard restarts`() {
        assertEquals(0L, ResumePolicy.startPositionMs(5_396_000L, 5_400_000L))
    }

    @Test
    fun `a point before the end guard is still resumed`() {
        assertEquals(5_394_000L, ResumePolicy.startPositionMs(5_394_000L, 5_400_000L))
    }

    // The detail screen's Play button asks this before it promises a resume.
    // It must give the same answer as startPositionMs, or the button lies.

    @Test
    fun `canResume agrees with a real resume`() {
        assertEquals(true, ResumePolicy.canResume(1_320_000L, 5_400_000L))
    }

    @Test
    fun `canResume is false for a stale point past the end`() {
        // The exact case that used to show "Resume 3:13:30" for a 97 min film
        // and then restart the viewer at 0:00.
        assertEquals(false, ResumePolicy.canResume(11_610_000L, 5_820_000L))
    }

    @Test
    fun `canResume is false when there is no progress`() {
        assertEquals(false, ResumePolicy.canResume(0L, 5_400_000L))
    }

    @Test
    fun `canResume is true while the duration is still unknown`() {
        assertEquals(true, ResumePolicy.canResume(1_320_000L, 0L))
    }
}