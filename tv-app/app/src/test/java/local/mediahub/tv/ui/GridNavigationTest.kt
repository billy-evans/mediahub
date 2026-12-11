package local.mediahub.tv.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import local.mediahub.tv.ui.components.anchorRowFor

/**
 * Where a grid parks itself after a move.
 *
 * The rule is one line and this is the reason for it: the selected row is pinned
 * to the top in both directions, so the selected title — its poster, its name and
 * its details — is always whole. It used to be pinned only when moving up;
 * moving down put it at the bottom, which cut it off on any grid shorter than two
 * full rows. Search is one of those.
 */
class GridNavigationTest {

    @Test
    fun `moving down pins the entered row to the top`() {
        assertEquals(3, anchorRowFor(targetRow = 3))
    }

    @Test
    fun `moving up pins the entered row to the top`() {
        assertEquals(2, anchorRowFor(targetRow = 2))
    }

    @Test
    fun `the first row parks at the top`() {
        assertEquals(0, anchorRowFor(targetRow = 0))
    }

    @Test
    fun `a row above the first cannot scroll past the top`() {
        assertEquals(0, anchorRowFor(targetRow = -4))
    }
}
