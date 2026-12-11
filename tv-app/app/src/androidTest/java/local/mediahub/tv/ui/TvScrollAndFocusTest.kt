package local.mediahub.tv.ui

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.rememberTvLazyRowController
import local.mediahub.tv.ui.components.rememberTvVerticalScrollController
import local.mediahub.tv.ui.components.strictRowEdges
import local.mediahub.tv.ui.components.tvLazyRowItem
import local.mediahub.tv.ui.components.tvVerticalScrollItem
import local.mediahub.tv.ui.components.tvVerticalScrollViewport

/**
 * Instrumented Compose UI proofs for:
 * 1. Horizontal LazyRow exact start/end alignment after scrolling item 0 off-screen.
 * 2. Off-screen row focus restoration (scroll past item 0 -> Up to tab bar -> Down -> no crash, exact item focused).
 * 3. TV-centred vertical scrolling and return-to-top alignment.
 * 4. Strict directional D-pad boundaries (edge presses never jump rows/columns).
 */
class TvScrollAndFocusTest {

    @get:Rule
    val rule = createComposeRule()

    private fun press(tag: String, keyCode: Int) {
        rule.onNodeWithTag(tag).performKeyPress(
            KeyEvent(AndroidKeyEvent(AndroidKeyEvent.ACTION_DOWN, keyCode))
        )
        rule.onNodeWithTag(tag).performKeyPress(
            KeyEvent(AndroidKeyEvent(AndroidKeyEvent.ACTION_UP, keyCode))
        )
        rule.waitForIdle()
    }

    @Test
    fun offScreenHorizontalRowFocusRestoresWithoutCrashAndAlignsEdges() {
        lateinit var listState: LazyListState
        var focusedItem by mutableIntStateOf(-1)
        val total = 14

        rule.setContent {
            val tabFocus = remember { FocusRequester() }
            listState = remember { LazyListState() }
            val controller = rememberTvLazyRowController(listState)
            val scope = rememberCoroutineScope()

            Column(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                // Top tab bar above the LazyRow
                Box(
                    modifier = Modifier
                        .size(160.dp, 48.dp)
                        .testTag("tab-bar")
                        .focusRequester(tabFocus)
                        .blockDpadEdges(left = true, right = true, up = true)
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionDown) {
                                controller.focusRemembered(scope, total)
                                true
                            } else {
                                false
                            }
                        }
                        .focusable()
                ) {
                    Text("Cast & Crew")
                }

                // Horizontal LazyRow with 40dp start & end contentPadding
                LazyRow(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 40.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp) {
                                runCatching { tabFocus.requestFocus() }
                                true
                            } else {
                                false
                            }
                        }
                ) {
                    itemsIndexed((0 until total).toList()) { index, _ ->
                        Box(
                            modifier = Modifier
                                .size(140.dp, 140.dp)
                                .testTag("item-$index")
                                .tvLazyRowItem(
                                    controller = controller,
                                    index = index,
                                    totalCount = total,
                                    blockDown = true,
                                    onFocused = { focusedItem = index }
                                )
                                .focusable()
                        ) {
                            Text("Item $index")
                        }
                    }
                }
            }

            LaunchedEffect(Unit) {
                controller.focusRemembered(scope, total, overrideIndex = 0)
            }
        }

        rule.waitForIdle()
        rule.onNodeWithTag("item-0").assertIsFocused()

        // Walk right past item 0 until item 0 is recycled completely off-screen (e.g. index 10)
        for (i in 0 until 10) {
            press("item-$i", AndroidKeyEvent.KEYCODE_DPAD_RIGHT)
        }
        rule.mainClock.advanceTimeBy(400)
        rule.waitForIdle()
        assertEquals(10, focusedItem)
        assertTrue(
            "Expected item 0 to be scrolled off-screen, firstVisible=${listState.firstVisibleItemIndex}",
            listState.firstVisibleItemIndex > 0
        )

        // Move Up to tab bar, then Down back into the scrolled row:
        // Previously crashed with IllegalStateException (detached index-0 requester)!
        press("item-10", AndroidKeyEvent.KEYCODE_DPAD_UP)
        rule.onNodeWithTag("tab-bar").assertIsFocused()

        press("tab-bar", AndroidKeyEvent.KEYCODE_DPAD_DOWN)
        rule.mainClock.advanceTimeBy(300)
        rule.waitForIdle()
        rule.onNodeWithTag("item-10").assertIsFocused()

        // Continue all the way to the very end (index 13) and verify strict Right stop + exact end alignment
        for (i in 10 until 13) {
            press("item-$i", AndroidKeyEvent.KEYCODE_DPAD_RIGHT)
        }
        rule.mainClock.advanceTimeBy(400)
        rule.waitForIdle()
        rule.onNodeWithTag("item-13").assertIsFocused()
        // Pressing Right at the end stays strictly on item-13
        press("item-13", AndroidKeyEvent.KEYCODE_DPAD_RIGHT)
        rule.onNodeWithTag("item-13").assertIsFocused()

        val endLayout = listState.layoutInfo
        val lastInfo = endLayout.visibleItemsInfo.first { it.index == 13 }
        val safeEnd = endLayout.viewportEndOffset - endLayout.afterContentPadding
        assertTrue(
            "Last item right edge (${lastInfo.offset + lastInfo.size}) should align with safeEnd ($safeEnd)",
            kotlin.math.abs((lastInfo.offset + lastInfo.size) - safeEnd) <= 4
        )

        // Walk all the way back left to item 0 and verify exact start alignment (scroll offset == 0!)
        for (i in 13 downTo 1) {
            press("item-$i", AndroidKeyEvent.KEYCODE_DPAD_LEFT)
        }
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
        rule.onNodeWithTag("item-0").assertIsFocused()
        // Pressing Left at start stays strictly on item-0
        press("item-0", AndroidKeyEvent.KEYCODE_DPAD_LEFT)
        rule.onNodeWithTag("item-0").assertIsFocused()

        assertEquals(0, listState.firstVisibleItemIndex)
        assertEquals(0, listState.firstVisibleItemScrollOffset)
    }

    @Test
    fun verticalScrollCentresFocusedItemAndEnforcesStrictRowEdges() {
        lateinit var scrollState: ScrollState

        rule.setContent {
            scrollState = rememberScrollState()
            val controller = rememberTvVerticalScrollController(scrollState)
            val firstFocus = remember { FocusRequester() }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .tvVerticalScrollViewport(controller)
                    .verticalScroll(scrollState)
                    .padding(32.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                repeat(12) { rowIdx ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        repeat(3) { colIdx ->
                            var focused by remember { mutableStateOf(false) }
                            Box(
                                modifier = Modifier
                                    .width(120.dp)
                                    .height(64.dp)
                                    .testTag("cell-$rowIdx-$colIdx")
                                    .tvVerticalScrollItem(
                                        controller = controller,
                                        isTopItem = rowIdx == 0,
                                        isBottomItem = rowIdx == 11
                                    )
                                    .strictRowEdges(
                                        index = colIdx,
                                        count = 3,
                                        blockUp = rowIdx == 0,
                                        blockDown = rowIdx == 11
                                    )
                                    .then(if (rowIdx == 0 && colIdx == 0) Modifier.focusRequester(firstFocus) else Modifier)
                                    .onFocusChanged { focused = it.isFocused }
                                    .focusable()
                            ) {
                                Text("R$rowIdx C$colIdx ${if (focused) "*" else ""}")
                            }
                        }
                    }
                }
            }

            LaunchedEffect(Unit) {
                firstFocus.requestFocus()
            }
        }

        rule.waitForIdle()
        rule.onNodeWithTag("cell-0-0").assertIsFocused()

        // Pressing Left on col 0 or Up on row 0 stays strictly on cell-0-0
        press("cell-0-0", AndroidKeyEvent.KEYCODE_DPAD_LEFT)
        rule.onNodeWithTag("cell-0-0").assertIsFocused()
        press("cell-0-0", AndroidKeyEvent.KEYCODE_DPAD_UP)
        rule.onNodeWithTag("cell-0-0").assertIsFocused()

        // Pressing Right to col 2, then Right again stays strictly on cell-0-2 (no row jump!)
        press("cell-0-0", AndroidKeyEvent.KEYCODE_DPAD_RIGHT)
        press("cell-0-1", AndroidKeyEvent.KEYCODE_DPAD_RIGHT)
        rule.onNodeWithTag("cell-0-2").assertIsFocused()
        press("cell-0-2", AndroidKeyEvent.KEYCODE_DPAD_RIGHT)
        rule.onNodeWithTag("cell-0-2").assertIsFocused()

        // Move down 6 rows -> scrollState must advance well past 0 to centre the focused row
        for (r in 0 until 6) {
            press("cell-$r-2", AndroidKeyEvent.KEYCODE_DPAD_DOWN)
        }
        rule.mainClock.advanceTimeBy(400)
        rule.waitForIdle()
        rule.onNodeWithTag("cell-6-2").assertIsFocused()
        assertTrue("Expected vertical scroll > 0, was ${scrollState.value}", scrollState.value > 0)

        // Move back up to row 0 -> scrollState returns cleanly to 0
        for (r in 6 downTo 1) {
            press("cell-$r-2", AndroidKeyEvent.KEYCODE_DPAD_UP)
        }
        rule.mainClock.advanceTimeBy(400)
        rule.waitForIdle()
        rule.onNodeWithTag("cell-0-2").assertIsFocused()
        assertEquals(0, scrollState.value)
    }
}
