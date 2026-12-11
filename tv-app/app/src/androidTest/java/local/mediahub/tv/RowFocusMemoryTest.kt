package local.mediahub.tv

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import local.mediahub.tv.ui.components.LocalRowFocusMemory
import local.mediahub.tv.ui.components.rememberRowContainer
import local.mediahub.tv.ui.components.rememberRowFocusMemory
import local.mediahub.tv.ui.components.rememberRowItem

/**
 * Focus memory, asserted rather than eyeballed.
 *
 * These behaviours used to be checked by pushing a D-pad over adb and reading a
 * screenshot, which cannot tell "focus moved where I meant" from "focus moved
 * somewhere plausible" — and cannot run at all when the television is in use.
 * Here the focus position is read from the semantics tree, on an emulator, in
 * seconds.
 */
@RunWith(AndroidJUnit4::class)
class RowFocusMemoryTest {

    @get:Rule
    val rule = createComposeRule()

    private val perRow = 5

    /** Two rows of focusable boxes, wired the way a real screen wires them. */
    private fun twoRows() {
        rule.setContent {
            val memory = rememberRowFocusMemory()
            CompositionLocalProvider(LocalRowFocusMemory provides memory) {
                Column {
                    for (rowId in listOf("a", "b")) {
                        Row(modifier = Modifier.rememberRowContainer(rowId)) {
                            for (index in 0 until perRow) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("$rowId$index")
                                        .rememberRowItem(rowId, index)
                                        .focusable()
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun focus(tag: String) {
        rule.onNodeWithTag(tag).requestFocus()
        rule.waitForIdle()
    }

    private fun holdsFocus(tag: String): Boolean =
        runCatching { rule.onNodeWithTag(tag).assertIsFocused() }.isSuccess

    /**
     * Waits for [tag] to take focus — the restore is deferred by a frame, so it
     * is not instantaneous — then asserts it, so a failure prints the node it
     * did land on.
     */
    private fun assertFocus(tag: String) {
        val deadline = System.currentTimeMillis() + 2_000
        while (System.currentTimeMillis() < deadline && !holdsFocus(tag)) {
            rule.waitForIdle()
            Thread.sleep(25)
        }
        rule.onNodeWithTag(tag).assertIsFocused()
    }

    @Test
    fun returningToARowGoesBackToTheItemItWasLeftOn() {
        twoRows()

        focus("a3")
        assertFocus("a3")

        // Leave for the other row.
        focus("b1")
        assertFocus("b1")

        // Come back on the wrong item, the way geometry would land it.
        focus("a0")
        assertFocus("a3")
    }

    @Test
    fun aRowNeverVisitedStaysWhereItWasPut() {
        twoRows()

        // Row "b" holds no memory, so nothing may move focus off this item.
        focus("b2")
        assertFocus("b2")
    }

    /**
     * Moving along a row must never be read as leaving and re-entering it —
     * that would send the remote straight back to where it started, which
     * looks like left and right being dead inside a row.
     */
    @Test
    fun movingWithinARowIsRecordedNotRewound() {
        twoRows()

        focus("a1")
        assertFocus("a1")

        focus("a4")
        assertFocus("a4")

        // Leave and come back: the third step is what must be restored.
        focus("b0")
        assertFocus("b0")
        focus("a0")
        assertFocus("a4")
    }
}
