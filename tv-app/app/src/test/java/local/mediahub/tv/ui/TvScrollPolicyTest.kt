package local.mediahub.tv.ui

import androidx.compose.ui.input.key.Key
import org.junit.Assert.assertEquals
import org.junit.Test
import local.mediahub.tv.ui.components.GridKeyAction
import local.mediahub.tv.ui.components.GridMoveResult
import local.mediahub.tv.ui.components.computeHorizontalRowDeltaPx
import local.mediahub.tv.ui.components.computeVerticalLazyDeltaPx
import local.mediahub.tv.ui.components.computeVerticalScrollTargetPx
import local.mediahub.tv.ui.components.resolveStrictGridMove

class TvScrollPolicyTest {

    @Test
    fun `horizontal row snaps item 0 flush to start contentPadding`() {
        // Screen 1000px wide, 40px horizontal contentPadding:
        // viewportStartOffset = -40, viewportEndOffset = 960, afterContentPadding = 40
        // Item 0 drifted left to offset -28 (12px from screen edge instead of 40px).
        val delta = computeHorizontalRowDeltaPx(
            index = 0,
            totalCount = 12,
            itemOffset = -28,
            itemSize = 200,
            viewportEndOffset = 960,
            afterContentPadding = 40,
            firstVisibleIndex = 0,
            firstVisibleScrollOffset = 28
        )
        assertEquals(-28f, delta, 0.01f)
    }

    @Test
    fun `horizontal row snaps last item flush to end contentPadding`() {
        // safeEnd = 960 - 40 = 920. Last item ends at 955 (only 5px from right edge).
        val delta = computeHorizontalRowDeltaPx(
            index = 11,
            totalCount = 12,
            itemOffset = 755,
            itemSize = 200,
            viewportEndOffset = 960,
            afterContentPadding = 40,
            firstVisibleIndex = 6,
            firstVisibleScrollOffset = 100
        )
        assertEquals(35f, delta, 0.01f)
    }

    @Test
    fun `short horizontal row at scroll 0 does not pull last item backward`() {
        val delta = computeHorizontalRowDeltaPx(
            index = 2,
            totalCount = 3,
            itemOffset = 420,
            itemSize = 200,
            viewportEndOffset = 960,
            afterContentPadding = 40,
            firstVisibleIndex = 0,
            firstVisibleScrollOffset = 0
        )
        assertEquals(0f, delta, 0.01f)
    }

    @Test
    fun `horizontal middle item inside safe margins does not scroll`() {
        val delta = computeHorizontalRowDeltaPx(
            index = 4,
            totalCount = 12,
            itemOffset = 300,
            itemSize = 200,
            viewportEndOffset = 960,
            afterContentPadding = 40,
            firstVisibleIndex = 2,
            firstVisibleScrollOffset = 50
        )
        assertEquals(0f, delta, 0.01f)
    }

    @Test
    fun `vertical lazy scroll centres middle item at 42 percent of viewport`() {
        // viewportHeight = 540, viewportStart = -20, viewportEnd = 520
        // desiredCenter = -20 + 540 * 0.42 = 206.8
        // item at offset 350, height 100 -> itemCenter = 400 -> delta = 193.2
        val delta = computeVerticalLazyDeltaPx(
            itemOffset = 350,
            itemSize = 100,
            viewportStartOffset = -20,
            viewportEndOffset = 520,
            afterContentPadding = 48,
            isTopItem = false,
            isBottomItem = false
        )
        assertEquals(193.2f, delta, 0.05f)
    }

    @Test
    fun `vertical ScrollState snaps top item to 0 and bottom item to maxScroll`() {
        assertEquals(
            0,
            computeVerticalScrollTargetPx(
                currentScroll = 240,
                maxScroll = 900,
                viewportTop = 0f,
                viewportHeight = 540f,
                itemTop = 60f,
                itemHeight = 40f,
                isTopItem = true,
                isBottomItem = false
            )
        )
        assertEquals(
            900,
            computeVerticalScrollTargetPx(
                currentScroll = 400,
                maxScroll = 900,
                viewportTop = 0f,
                viewportHeight = 540f,
                itemTop = 480f,
                itemHeight = 40f,
                isTopItem = false,
                isBottomItem = true
            )
        )
    }

    @Test
    fun `strict grid blocks Left on col 0 and Right on last col without row wrapping`() {
        assertEquals(
            GridMoveResult.Action(GridKeyAction.EdgeLeft),
            resolveStrictGridMove(currentIndex = 5, itemCount = 12, columns = 5, key = Key.DirectionLeft)
        )
        assertEquals(
            GridMoveResult.Action(GridKeyAction.Stay),
            resolveStrictGridMove(currentIndex = 4, itemCount = 12, columns = 5, key = Key.DirectionRight)
        )
        assertEquals(
            GridMoveResult.Action(GridKeyAction.Stay),
            resolveStrictGridMove(currentIndex = 11, itemCount = 12, columns = 5, key = Key.DirectionRight)
        )
    }

    @Test
    fun `strict grid Down on short final row lands on last available tile`() {
        // 5 columns, 12 items -> row 1 is indices 5..9, final row 2 is indices 10..11.
        // Pressing Down from col 4 (index 9) lands on lastIndex (11), not col 0 (10).
        assertEquals(
            GridMoveResult.MoveTo(11),
            resolveStrictGridMove(currentIndex = 9, itemCount = 12, columns = 5, key = Key.DirectionDown)
        )
        assertEquals(
            GridMoveResult.Action(GridKeyAction.Stay),
            resolveStrictGridMove(currentIndex = 11, itemCount = 12, columns = 5, key = Key.DirectionDown)
        )
        assertEquals(
            GridMoveResult.Action(GridKeyAction.EdgeUp),
            resolveStrictGridMove(currentIndex = 2, itemCount = 12, columns = 5, key = Key.DirectionUp)
        )
    }
}
