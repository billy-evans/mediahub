package local.mediahub.tv.ui

import androidx.compose.ui.input.key.Key
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import local.mediahub.tv.ui.components.DpadThrottle

/**
 * The app-wide navigation pace.
 *
 * Every screen depends on this one class for its repeat rate, so an off-by-one
 * here is not cosmetic: too tight and a held key feels like it has stopped
 * moving, too loose and the prefetch falls behind the selection.
 */
class DpadThrottleTest {

    private val interval = 160L

    @Test
    fun `the first press in a direction always passes`() {
        val throttle = DpadThrottle(interval)
        assertFalse(throttle.shouldDrop(Key.DirectionRight, 1_000L))
    }

    @Test
    fun `a repeat inside the window is dropped`() {
        val throttle = DpadThrottle(interval)
        assertFalse(throttle.shouldDrop(Key.DirectionRight, 1_000L))
        assertTrue(throttle.shouldDrop(Key.DirectionRight, 1_080L))
        assertTrue(throttle.shouldDrop(Key.DirectionRight, 1_159L))
    }

    @Test
    fun `a repeat at the window passes`() {
        val throttle = DpadThrottle(interval)
        assertFalse(throttle.shouldDrop(Key.DirectionRight, 1_000L))
        assertFalse(throttle.shouldDrop(Key.DirectionRight, 1_160L))
    }

    @Test
    fun `a dropped repeat does not extend the window`() {
        val throttle = DpadThrottle(interval)
        assertFalse(throttle.shouldDrop(Key.DirectionRight, 1_000L))
        // Repeats arriving every 40 ms (the rate a held remote produces) are
        // dropped, but the step still happens at the next 160 ms boundary —
        // this is what makes a held key move at six a second rather than the
        // OS repeat rate.
        assertTrue(throttle.shouldDrop(Key.DirectionRight, 1_040L))
        assertTrue(throttle.shouldDrop(Key.DirectionRight, 1_080L))
        assertTrue(throttle.shouldDrop(Key.DirectionRight, 1_120L))
        assertFalse(throttle.shouldDrop(Key.DirectionRight, 1_160L))
    }

    @Test
    fun `directions have independent windows`() {
        val throttle = DpadThrottle(interval)
        assertFalse(throttle.shouldDrop(Key.DirectionDown, 1_000L))
        // Down then Right is a second, deliberate move.
        assertFalse(throttle.shouldDrop(Key.DirectionRight, 1_020L))
        // But Right again on the next frame is a repeat.
        assertTrue(throttle.shouldDrop(Key.DirectionRight, 1_030L))
    }

    @Test
    fun `other keys are never throttled`() {
        val throttle = DpadThrottle(interval)
        assertFalse(throttle.shouldDrop(Key.DirectionCenter, 1_000L))
        assertFalse(throttle.shouldDrop(Key.DirectionCenter, 1_001L))
        assertFalse(throttle.shouldDrop(Key.Enter, 1_002L))
    }

    @Test
    fun `reset forgets the pace`() {
        val throttle = DpadThrottle(interval)
        assertFalse(throttle.shouldDrop(Key.DirectionRight, 1_000L))
        assertTrue(throttle.shouldDrop(Key.DirectionRight, 1_010L))
        throttle.reset()
        assertFalse(throttle.shouldDrop(Key.DirectionRight, 1_020L))
    }
}
