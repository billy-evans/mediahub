package local.mediahub.tv.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Home shelf area parks one shelf at the top of its band, keeps the shelf
 * above it pushed off behind the billboard, and lets the shelf below peek under
 * its name. A step is a translation of that window rather than a scroll, so the
 * numbers here decide whether the focused shelf lands flush and whether the
 * shelves read as sliding past each other.
 */
class ShelfWindowTest {

    // ---- which shelves are drawn -------------------------------------------

    @Test
    fun `a middle shelf draws the one above, itself and the one below`() {
        assertEquals(listOf(0, 1, 2), ShelfWindow.slots(anchor = 1, rowCount = 3))
    }

    @Test
    fun `the first shelf has nothing above it`() {
        assertEquals(listOf(0, 1), ShelfWindow.slots(anchor = 0, rowCount = 3))
    }

    @Test
    fun `the last shelf has nothing below it`() {
        assertEquals(listOf(1, 2), ShelfWindow.slots(anchor = 2, rowCount = 3))
    }

    @Test
    fun `a single shelf list draws just that shelf`() {
        assertEquals(listOf(0), ShelfWindow.slots(anchor = 0, rowCount = 1))
    }

    @Test
    fun `an empty list draws nothing`() {
        assertTrue(ShelfWindow.slots(anchor = 0, rowCount = 0).isEmpty())
    }

    @Test
    fun `an out of range anchor is clamped`() {
        assertEquals(listOf(1, 2), ShelfWindow.slots(anchor = 99, rowCount = 3))
        assertEquals(listOf(0, 1), ShelfWindow.slots(anchor = -99, rowCount = 3))
    }

    // ---- the window that stays alive during a slide -------------------------

    @Test
    fun `at rest only the focused shelf and the peek are composed`() {
        // The shelf above is entirely off-screen, so drawing it is pure waste.
        assertEquals(listOf(1, 2), ShelfWindow.window(from = 1f, to = 1, rowCount = 5))
    }

    @Test
    fun `a step down keeps the shelf being left, the new one and its peek`() {
        assertEquals(listOf(0, 1, 2), ShelfWindow.window(from = 0f, to = 1, rowCount = 5))
    }

    @Test
    fun `a step up keeps the shelf coming down from above`() {
        // The shelf we are leaving is drawn one row down and the one we are
        // landing on comes from above, so both are on screen throughout.
        assertEquals(listOf(1, 2, 3), ShelfWindow.window(from = 2f, to = 1, rowCount = 5))
    }

    @Test
    fun `a part-way slide does not drop the shelf behind it`() {
        // Interrupted at half a row: rows either side of the boundary all have
        // to stay alive or their images and focus state restart mid-move.
        assertEquals(listOf(0, 1, 2), ShelfWindow.window(from = 0.5f, to = 1, rowCount = 5))
        assertEquals(listOf(2, 3), ShelfWindow.window(from = 2.5f, to = 2, rowCount = 5))
    }

    @Test
    fun `the window is clamped to the list`() {
        assertEquals(listOf(0, 1), ShelfWindow.window(from = 0f, to = 0, rowCount = 3))
        assertEquals(listOf(0), ShelfWindow.window(from = 0f, to = 0, rowCount = 1))
        // Nothing exists below the last shelf, so nothing peeks.
        assertEquals(listOf(4), ShelfWindow.window(from = 4f, to = 4, rowCount = 5))
    }

    @Test
    fun `an empty list has no window`() {
        assertTrue(ShelfWindow.window(from = 0f, to = 0, rowCount = 0).isEmpty())
    }

    @Test
    fun `a step never needs more than three shelves`() {
        // Steps are one shelf at a time, so the window stays small however long
        // the list is. Anything more would be drawn for nothing.
        for (anchor in 0..6) {
            for (anchorF in listOf(anchor.toFloat(), anchor + 0.5f)) {
                for (target in listOf(anchor - 1, anchor, anchor + 1)) {
                    if (target !in 0..6) continue
                    val w = ShelfWindow.window(anchorF, target, rowCount = 7)
                    assertTrue("from=$anchorF to=$target gave $w", w.size <= 3)
                }
            }
        }
    }

    // ---- the slide ---------------------------------------------------------

    @Test
    fun `at the start of a step the old shelf is parked`() {
        assertEquals(0f, ShelfWindow.blend(from = 0f, to = 1, slide = 0f), 0.0001f)
    }

    @Test
    fun `at the end of a step the new shelf is parked`() {
        assertEquals(1f, ShelfWindow.blend(from = 0f, to = 1, slide = 1f), 0.0001f)
    }

    @Test
    fun `half way through a step down the window is half a row up`() {
        assertEquals(0.5f, ShelfWindow.blend(from = 0f, to = 1, slide = 0.5f), 0.0001f)
    }

    @Test
    fun `half way through a step up the window is half a row down`() {
        assertEquals(1.5f, ShelfWindow.blend(from = 2f, to = 1, slide = 0.5f), 0.0001f)
    }

    @Test
    fun `a press during a slide continues from where the shelves reached`() {
        // Interrupted at 0.5 of the way from 0 to 1, then asked to go to 2.
        val reached = ShelfWindow.blend(from = 0f, to = 1, slide = 0.5f)
        assertEquals(0.5f, reached, 0.0001f)
        // 0.5 -> 2 at the half way point is 1.25, i.e. still travelling
        // towards the new shelf rather than jumping onto it.
        assertEquals(1.25f, ShelfWindow.blend(from = reached, to = 2, slide = 0.5f), 0.0001f)
    }

    @Test
    fun `the slide is clamped so it cannot overshoot`() {
        assertEquals(0f, ShelfWindow.blend(from = 0f, to = 1, slide = -1f), 0.0001f)
        assertEquals(1f, ShelfWindow.blend(from = 0f, to = 1, slide = 2f), 0.0001f)
    }

    // ---- where each shelf sits ---------------------------------------------

    @Test
    fun `at rest the focused shelf is flush with the top`() {
        val effective = ShelfWindow.blend(from = 1f, to = 1, slide = 1f)
        assertEquals(0f, ShelfWindow.offsetRows(1, effective), 0.0001f)
        assertEquals(-1f, ShelfWindow.offsetRows(0, effective), 0.0001f)
        assertEquals(1f, ShelfWindow.offsetRows(2, effective), 0.0001f)
    }

    @Test
    fun `mid slide the outgoing shelf is still partly on screen`() {
        val effective = ShelfWindow.blend(from = 0f, to = 1, slide = 0.5f)
        assertEquals(-0.5f, ShelfWindow.offsetRows(0, effective), 0.0001f)
        assertEquals(0.5f, ShelfWindow.offsetRows(1, effective), 0.0001f)
        assertEquals(1.5f, ShelfWindow.offsetRows(2, effective), 0.0001f)
    }

    @Test
    fun `every shelf lands flush wherever the step started`() {
        for (from in 0..4) {
            for (to in 0..4) {
                val effective = ShelfWindow.blend(from.toFloat(), to, slide = 1f)
                assertEquals(
                    "landing on $to from $from",
                    0f,
                    ShelfWindow.offsetRows(to, effective),
                    0.0001f
                )
            }
        }
    }

    @Test
    fun `the peek shelf is always exactly one row below the parked one`() {
        val effective = ShelfWindow.blend(from = 1f, to = 2, slide = 1f)
        assertEquals(1f, ShelfWindow.offsetRows(3, effective), 0.0001f)
    }
}
