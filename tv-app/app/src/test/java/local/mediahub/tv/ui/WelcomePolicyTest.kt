package local.mediahub.tv.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The welcome screen is a greeting, not a gate: it must appear after a long
 * absence and never at any other time. A false positive interrupts someone who
 * just stepped away; a false negative means the greeting never appears at all.
 */
class WelcomePolicyTest {

    private val now = 1_800_000_000_000L
    private val hour = 60L * 60L * 1000L

    @Test
    fun `a first run never welcomes`() {
        assertFalse(WelcomePolicy.shouldWelcome(previousOpenMs = 0L, nowMs = now))
    }

    @Test
    fun `just under the threshold does not welcome`() {
        assertFalse(WelcomePolicy.shouldWelcome(previousOpenMs = now - 5 * hour, nowMs = now))
    }

    @Test
    fun `exactly the threshold welcomes`() {
        assertTrue(WelcomePolicy.shouldWelcome(previousOpenMs = now - 6 * hour, nowMs = now))
    }

    @Test
    fun `longer than the threshold welcomes`() {
        assertTrue(WelcomePolicy.shouldWelcome(previousOpenMs = now - 7 * hour, nowMs = now))
    }

    @Test
    fun `a clock that moved backwards does not welcome`() {
        assertFalse(WelcomePolicy.shouldWelcome(previousOpenMs = now + hour, nowMs = now))
    }

    @Test
    fun `an unknown previous time has no elapsed label`() {
        assertEquals("", WelcomePolicy.timeSince(previousMs = 0L, nowMs = now))
    }

    @Test
    fun `under two minutes reads as a moment`() {
        assertEquals("It's been a moment.", WelcomePolicy.timeSince(now - 30_000L, now))
    }

    @Test
    fun `minutes are reported in minutes`() {
        assertEquals("It's been 5 minutes.", WelcomePolicy.timeSince(now - 5 * 60_000L, now))
    }

    @Test
    fun `one hour reads as an hour`() {
        assertEquals("It's been an hour.", WelcomePolicy.timeSince(now - hour, now))
    }

    @Test
    fun `several hours read as hours`() {
        assertEquals("It's been 3 hours.", WelcomePolicy.timeSince(now - 3 * hour, now))
    }

    @Test
    fun `one day reads as a day`() {
        assertEquals("It's been a day.", WelcomePolicy.timeSince(now - 25 * hour, now))
    }

    @Test
    fun `several days read as days`() {
        assertEquals("It's been 3 days.", WelcomePolicy.timeSince(now - 72 * hour, now))
    }

    @Test
    fun `a backwards clock reads as a moment rather than a negative span`() {
        assertEquals("It's been a moment.", WelcomePolicy.timeSince(now + hour, now))
    }
}
