package local.mediahub.tv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Where the remote was in each row of one page.
 *
 * Without this, Up and Down land on whichever item in the next row happens to
 * sit closest to the column you were in, so a few presses up and down leave you
 * somewhere different from where you started.
 *
 * The page owns one of these, so a row remembers only while its page is open —
 * going Back and returning to a page starts it fresh, which is what was asked
 * for. Nothing is shared between pages.
 *
 * Deliberately *not* Compose's `focusRestorer`. That marks the row as a focus
 * group, and focus can then come to rest on the group itself with no focused
 * child: the highlight disappears, nothing looks selected, and the next Up does
 * nothing. Here focus only ever moves to a real item, so there is always
 * something visibly focused.
 */
class RowFocusMemory {
    /** The item each row was last on. */
    private val positions = mutableMapOf<String, Int>()

    /** One requester per item, so a remembered item can be asked for directly. */
    private val requesters = mutableMapOf<String, FocusRequester>()

    /** The row holding focus, so entering a different row can be spotted. */
    internal var currentRow: String? = null

    internal fun requester(rowId: String, index: Int): FocusRequester =
        requesters.getOrPut("$rowId#$index") { FocusRequester() }

    internal fun position(rowId: String): Int? = positions[rowId]

    internal fun note(rowId: String, index: Int) {
        positions[rowId] = index
    }

    /** The restore still waiting to run for a row, so a press can cancel it. */
    private val pending = mutableMapOf<String, Job>()

    /**
     * Moves focus to the item the row was left on.
     *
     * Deferred by a frame rather than done inside the focus callback that
     * triggered it: requesting focus while the focus system is still settling
     * the previous move is unreliable, and the request would sometimes be
     * dropped. A request for an item that is not composed — a name scrolled out
     * of a long rail — cannot land and is ignored, which leaves focus where
     * geometry already put it, on something visible.
     */
    internal fun restore(rowId: String, index: Int, scope: CoroutineScope) {
        val requester = requesters["$rowId#$index"] ?: return
        pending.remove(rowId)?.cancel()
        pending[rowId] = scope.launch {
            kotlinx.coroutines.yield()
            // The record is dropped *before* the request, not after it. The
            // focus change this request causes runs back into the item's own
            // callback, which cancels any restore it finds still pending — and
            // cancelling the coroutine that is part-way through requestFocus
            // throws inside it and the move never happens. Clearing first makes
            // that cancellation a no-op.
            pending.remove(rowId)
            runCatching { requester.requestFocus() }
        }
    }

    /**
     * Drops a restore that has not run yet.
     *
     * Without this the deferred request lands *after* the viewer has already
     * pressed through the row, and drags focus back to where they started —
     * which reads as the remote ignoring the press.
     */
    internal fun cancelRestore(rowId: String) {
        pending.remove(rowId)?.cancel()
    }
}

/**
 * The page's row memories. Null on a page that has not opted in, so the helpers
 * below become no-ops rather than changing behaviour anywhere that has not been
 * converted yet.
 */
val LocalRowFocusMemory = compositionLocalOf<RowFocusMemory?> { null }

/**
 * Marks a row's container.
 *
 * The container only needs to notice focus *leaving*: whichever row focused next
 * claims `currentRow` for itself, and if this row still owns it, it is cleared so
 * that coming back counts as entering rather than as moving within the row.
 */
@Composable
fun Modifier.rememberRowContainer(rowId: String): Modifier {
    val memory = LocalRowFocusMemory.current ?: return Modifier
    var inRow by remember { mutableStateOf(false) }

    // Focus leaving is noticed a frame late, on purpose. Moving between two
    // items of the same row reports no focus here for an instant, and clearing
    // the row's identity on that instant made the arriving item look like an
    // entry — so the row sent the remote straight back to where it started and
    // left and right appeared dead within a row. If focus lands on another item
    // of this row first, `inRow` turns true again, this effect is cancelled, and
    // nothing is cleared.
    LaunchedEffect(inRow) {
        if (inRow) return@LaunchedEffect
        withFrameNanos { }
        withFrameNanos { }
        if (memory.currentRow == rowId) memory.currentRow = null
    }

    return this.onFocusChanged { inRow = it.hasFocus }
}

/**
 * Registers one item of a remembered row.
 *
 * On gaining focus the item asks: was focus already in this row? If not, this is
 * an entry, and the row's remembered item is taken instead — unless this item
 * already is it, in which case the position is simply recorded.
 */
@Composable
fun Modifier.rememberRowItem(rowId: String, index: Int): Modifier {
    val memory = LocalRowFocusMemory.current ?: return Modifier
    val scope = rememberCoroutineScope()
    val requester = remember(rowId, index) { memory.requester(rowId, index) }
    return this
        .focusRequester(requester)
        .onFocusChanged { state ->
            if (!state.isFocused) return@onFocusChanged
            if (memory.currentRow != rowId) {
                memory.currentRow = rowId
                val wanted = memory.position(rowId)
                if (wanted != null && wanted != index) {
                    // Entering the row on the wrong item: hand the remote to the
                    // one it was left on, and do not record this detour.
                    memory.restore(rowId, wanted, scope)
                    return@onFocusChanged
                }
            } else {
                // A deliberate move inside the row: any restore still waiting
                // belongs to the entry and must not undo this press.
                memory.cancelRestore(rowId)
            }
            memory.note(rowId, index)
        }
}

/** One memory per page. Provide it at the screen root. */
@Composable
fun rememberRowFocusMemory(): RowFocusMemory = remember { RowFocusMemory() }
