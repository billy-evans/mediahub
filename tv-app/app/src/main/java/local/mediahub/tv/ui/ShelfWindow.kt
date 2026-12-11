package local.mediahub.tv.ui

import kotlin.math.max
import kotlin.math.min
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Where the shelves of the Home shelf area sit.
 *
 * The area shows one shelf parked at the top of its band, the shelf above it
 * pushed out of sight behind the billboard, and the shelf below peeking under
 * its own name. A step is a translation of this window rather than a scroll,
 * which is what lets the remote land on the incoming shelf on the first frame
 * instead of waiting for a scroll to finish — so all of the geometry lives here
 * and can be checked without a screen.
 *
 * The window is described by two numbers: the position it is sliding *from*
 * (a float, so a press during a slide continues from wherever the shelves have
 * reached) and the shelf it is sliding *to*. [blend] interpolates between them;
 * at 0 the old shelf is parked, at 1 the new one is.
 */
object ShelfWindow {

    /**
     * The shelves to draw around [anchor], in draw order: the one above, the
     * focused one, then the one peeking below. Shelves that do not exist are
     * left out, so the ends of the list stay aligned.
     */
    fun slots(anchor: Int, rowCount: Int): List<Int> {
        if (rowCount <= 0) return emptyList()
        val centre = anchor.coerceIn(0, rowCount - 1)
        return (centre - 1..centre + 1).filter { it in 0 until rowCount }
    }

    /**
     * Every shelf that can be on screen during a slide from [from] to [to].
     *
     * Deliberately only the shelves that can actually be seen: the one being
     * left, the one being landed on, and whichever of those two is the peek. A
     * wider window keeps shelves composed that never draw a pixel, and each one
     * costs a lazy row, its images and its focus state.
     */
    fun window(from: Float, to: Int, rowCount: Int): List<Int> {
        if (rowCount <= 0) return emptyList()
        val a = from.coerceIn(0f, (rowCount - 1).toFloat())
        val b = to.coerceIn(0, rowCount - 1).toFloat()
        // A shelf is worth drawing when its offset sits between one row above
        // the top of the band and just inside the bottom of it. The band is a
        // shelf and a bit tall (RowsViewport / RowBlockHeight, about 1.33), so
        // anything at offset <= -1 or >= 1.33 is entirely clipped.
        //
        // At rest that is the focused shelf and the one peeking below it; the
        // shelf above is off-screen and is simply not drawn. Mid-slide it is
        // everything between where we came from and where we are going, so no
        // shelf is dropped while it is still moving.
        val lo = floor(min(a, b)).toInt()
        val hi = ceil(max(a, b) + 0.34f).toInt()
        return (lo..hi).filter { it in 0 until rowCount }
    }

    /**
     * The shelf position the window is showing at [slide] of the way through a
     * step. 0 is the shelf we came from, 1 is the one we are landing on.
     */
    fun blend(from: Float, to: Int, slide: Float): Float =
        from + (to - from) * slide.coerceIn(0f, 1f)

    /**
     * Vertical position of [row] in the window, in rows, where 0 is the top of
     * the shelf area. Negative is above it (clipped) and 1 is the peek.
     */
    fun offsetRows(row: Int, effective: Float): Float = row - effective
}
