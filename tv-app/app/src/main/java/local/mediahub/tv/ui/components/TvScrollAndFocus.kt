package local.mediahub.tv.ui.components

import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridLayoutInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import local.mediahub.tv.ui.theme.Motion

/** Standard TV scroll glide duration (ms): quick, smooth, keeps up with held D-pad. */
internal const val TvScrollGlideMs = 200

/** Vertical viewport anchor fraction (~42% from top) for comfortable TV reading context. */
internal const val TvVerticalCenterFraction = 0.42f

/* ----------------------------------------------------------- Pure Math Helpers */

/**
 * Computes the exact horizontal scroll delta (in pixels) needed for a [LazyRow]
 * so that:
 * - Item 0 ALWAYS aligns flush with [beforeContentPadding] (the left page margin).
 * - The last item ALWAYS aligns flush with [afterContentPadding] (the right page margin).
 * - Middle items glide smoothly inside the safe bounds `[0, viewportEnd - afterContentPadding]`
 *   without shifting unnecessarily when already fully visible.
 *
 * Coordinate system matches Compose's [LazyListLayoutInfo]:
 * - `viewportStartOffset == -beforeContentPadding`
 * - Content origin (after `beforeContentPadding`) is `0`
 * - Content end (before `afterContentPadding`) is `viewportEndOffset - afterContentPadding`
 */
internal fun computeHorizontalRowDeltaPx(
    index: Int,
    totalCount: Int,
    itemOffset: Int,
    itemSize: Int,
    viewportEndOffset: Int,
    afterContentPadding: Int,
    firstVisibleIndex: Int,
    firstVisibleScrollOffset: Int
): Float {
    if (totalCount <= 0) return 0f
    val safeStart = 0
    val safeEnd = (viewportEndOffset - afterContentPadding).coerceAtLeast(safeStart + 1)

    return when {
        index <= 0 -> {
            // Item 0 must ALWAYS align flush with beforeContentPadding (offset == 0).
            itemOffset.toFloat()
        }
        index >= totalCount - 1 -> {
            // Last item must ALWAYS align flush with afterContentPadding (right edge == safeEnd),
            // unless the whole row already fits within the viewport starting at 0.
            val atVeryStart = firstVisibleIndex == 0 && firstVisibleScrollOffset == 0
            val desired = (itemOffset + itemSize) - safeEnd
            if (atVeryStart && desired <= 0) 0f else desired.toFloat()
        }
        itemOffset < safeStart -> (itemOffset - safeStart).toFloat()
        itemOffset + itemSize > safeEnd -> ((itemOffset + itemSize) - safeEnd).toFloat()
        else -> 0f
    }
}

/**
 * Computes the vertical scroll delta (in pixels) for a [LazyColumn] or [LazyVerticalGrid]
 * to centre the focused item comfortably at [anchorFraction] of the viewport height,
 * snapping cleanly to the top on [isTopItem] and bottom margin on [isBottomItem].
 */
internal fun computeVerticalLazyDeltaPx(
    itemOffset: Int,
    itemSize: Int,
    viewportStartOffset: Int,
    viewportEndOffset: Int,
    afterContentPadding: Int,
    isTopItem: Boolean,
    isBottomItem: Boolean,
    anchorFraction: Float = TvVerticalCenterFraction
): Float {
    val viewportHeight = (viewportEndOffset - viewportStartOffset).coerceAtLeast(1)
    if (isTopItem) {
        // Negative offset pulls item 0 back down to content origin (offset == 0).
        return itemOffset.toFloat()
    }
    if (isBottomItem) {
        val safeEnd = viewportEndOffset - afterContentPadding
        val desiredCenter = viewportStartOffset + viewportHeight * anchorFraction
        val centerDelta = (itemOffset + itemSize / 2f) - desiredCenter
        val endDelta = ((itemOffset + itemSize) - safeEnd).toFloat()
        // Never scroll past the end; pick whichever keeps the bottom cleanly framed.
        return minOf(centerDelta, endDelta).takeIf { abs(it) > 1f } ?: 0f
    }
    val desiredCenter = viewportStartOffset + viewportHeight * anchorFraction
    val itemCenter = itemOffset + itemSize / 2f
    val delta = itemCenter - desiredCenter
    return if (abs(delta) < 2f) 0f else delta
}

/**
 * Computes target scroll offset (in pixels) for a standard [ScrollState] vertical column.
 */
internal fun computeVerticalScrollTargetPx(
    currentScroll: Int,
    maxScroll: Int,
    viewportTop: Float,
    viewportHeight: Float,
    itemTop: Float,
    itemHeight: Float,
    isTopItem: Boolean,
    isBottomItem: Boolean,
    anchorFraction: Float = TvVerticalCenterFraction
): Int {
    if (maxScroll <= 0 || viewportHeight <= 0f) return 0
    if (isTopItem) return 0
    if (isBottomItem) return maxScroll
    val itemCenterInContent = currentScroll + (itemTop - viewportTop) + itemHeight / 2f
    val target = (itemCenterInContent - viewportHeight * anchorFraction).roundToInt()
    return target.coerceIn(0, maxScroll)
}

/* ----------------------------------------------------------- Grid Boundary Math */

enum class GridKeyAction { Stay, EdgeLeft, EdgeUp }

sealed class GridMoveResult {
    data class MoveTo(val index: Int) : GridMoveResult()
    data class Action(val action: GridKeyAction) : GridMoveResult()
}

/**
 * Strict directional D-pad resolution for a rectangular grid of [itemCount] items
 * laid out in [columns] columns:
 * - Left on column 0 -> [GridKeyAction.EdgeLeft] (hard stop or jump menu)
 * - Right on last column or last item -> [GridKeyAction.Stay]
 * - Up on row 0 -> [GridKeyAction.EdgeUp]
 * - Down on bottom row -> [GridKeyAction.Stay]
 * - Down from second-to-last row above an empty slot in a short final row -> last item
 */
internal fun resolveStrictGridMove(
    currentIndex: Int,
    itemCount: Int,
    columns: Int,
    key: Key
): GridMoveResult? {
    if (itemCount <= 0 || columns <= 0) return null
    val here = currentIndex.coerceIn(0, itemCount - 1)
    val lastIndex = itemCount - 1
    val row = here / columns
    val col = here % columns
    val lastRow = lastIndex / columns

    return when (key) {
        Key.DirectionLeft -> if (col == 0) {
            GridMoveResult.Action(GridKeyAction.EdgeLeft)
        } else {
            GridMoveResult.MoveTo(here - 1)
        }
        Key.DirectionRight -> if (col == columns - 1 || here >= lastIndex) {
            GridMoveResult.Action(GridKeyAction.Stay)
        } else {
            GridMoveResult.MoveTo(here + 1)
        }
        Key.DirectionUp -> if (row == 0) {
            GridMoveResult.Action(GridKeyAction.EdgeUp)
        } else {
            GridMoveResult.MoveTo(here - columns)
        }
        Key.DirectionDown -> if (row >= lastRow) {
            GridMoveResult.Action(GridKeyAction.Stay)
        } else {
            val below = (here + columns).coerceAtMost(lastIndex)
            GridMoveResult.MoveTo(below)
        }
        else -> null
    }
}

/* ----------------------------------------------------------- Strict Boundary Modifier */

/**
 * Enforces strict directional D-pad boundaries on any focusable node.
 *
 * Uses BOTH [FocusRequester.Cancel] (stopping Compose focus search) and
 * [onPreviewKeyEvent] (consuming the key so Android's View fallback never jumps).
 * Pressing a blocked direction stays completely still.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.blockDpadEdges(
    left: Boolean = false,
    right: Boolean = false,
    up: Boolean = false,
    down: Boolean = false
): Modifier = this
    .focusProperties {
        if (left) this.left = FocusRequester.Cancel
        if (right) this.right = FocusRequester.Cancel
        if (up) this.up = FocusRequester.Cancel
        if (down) this.down = FocusRequester.Cancel
    }
    .onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (event.key) {
            Key.DirectionLeft -> left
            Key.DirectionRight -> right
            Key.DirectionUp -> up
            Key.DirectionDown -> down
            else -> false
        }
    }

/**
 * Convenience edge blocker for a horizontal row of [count] items at [index].
 */
fun Modifier.strictRowEdges(
    index: Int,
    count: Int,
    blockUp: Boolean = false,
    blockDown: Boolean = false
): Modifier = blockDpadEdges(
    left = index <= 0,
    right = index >= count - 1,
    up = blockUp,
    down = blockDown
)

/* ----------------------------------------------------------- Horizontal LazyRow Controller */

/**
 * Crash-proof focus + exact start/end edge alignment controller for any [LazyRow].
 *
 * Solves BOTH:
 * 1. Start & end alignment drift: smoothly glides [listState] so item 0 ALWAYS aligns
 *    flush with `contentPadding.start` and `lastIndex` ALWAYS aligns flush with
 *    `contentPadding.end`.
 * 2. Off-screen focus crash: remembers [lastFocusedIndex] and safely restores focus
 *    by requesting the remembered item (or scrolling it back into composition first,
 *    or falling back to a visible item). Never puts a single recycled lazy-item
 *    [FocusRequester] inside `.focusProperties { up/down = ... }`.
 */
class TvLazyRowController(val listState: LazyListState) {
    var lastFocusedIndex by mutableIntStateOf(0)
        private set
    private val requesters = mutableMapOf<Int, FocusRequester>()
    private var scrollJob: Job? = null
    private var focusJob: Job? = null

    fun requesterFor(index: Int): FocusRequester =
        requesters.getOrPut(index) { FocusRequester() }

    fun reset(index: Int = 0) {
        lastFocusedIndex = index.coerceAtLeast(0)
    }

    fun noteFocused(index: Int, totalCount: Int, scope: CoroutineScope) {
        lastFocusedIndex = index
        alignItem(index, totalCount, scope)
    }

    /**
     * Smoothly aligns the focused item inside [listState] with exact start/end margins.
     */
    fun alignItem(index: Int, totalCount: Int, scope: CoroutineScope) {
        scrollJob?.cancel()
        scrollJob = scope.launch {
            val layout: LazyListLayoutInfo = listState.layoutInfo
            val info = layout.visibleItemsInfo.firstOrNull { it.index == index }
            if (info == null) {
                runCatching { listState.animateScrollToItem(index.coerceIn(0, (totalCount - 1).coerceAtLeast(0)), 0) }
                return@launch
            }
            val delta = computeHorizontalRowDeltaPx(
                index = index,
                totalCount = totalCount,
                itemOffset = info.offset,
                itemSize = info.size,
                viewportEndOffset = layout.viewportEndOffset,
                afterContentPadding = layout.afterContentPadding,
                firstVisibleIndex = listState.firstVisibleItemIndex,
                firstVisibleScrollOffset = listState.firstVisibleItemScrollOffset
            )
            if (index <= 0 && (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)) {
                // Guarantee item 0 reaches scroll offset 0 cleanly even if partially off-screen.
                if (abs(delta) > 0.5f) {
                    runCatching {
                        listState.animateScrollBy(
                            value = delta,
                            animationSpec = tween(TvScrollGlideMs, easing = Motion.EaseOut)
                        )
                    }
                }
                if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
                    runCatching { listState.animateScrollToItem(0, 0) }
                }
            } else if (abs(delta) > 0.5f) {
                runCatching {
                    listState.animateScrollBy(
                        value = delta,
                        animationSpec = tween(TvScrollGlideMs, easing = Motion.EaseOut)
                    )
                }
            }
        }
    }

    /**
     * Safely focuses the remembered item (or [overrideIndex] if supplied) without
     * EVER throwing [IllegalStateException] when item 0 or the remembered item is off-screen.
     */
    fun focusRemembered(
        scope: CoroutineScope,
        totalCount: Int,
        overrideIndex: Int? = null
    ): Boolean {
        if (totalCount <= 0) return false
        val target = (overrideIndex ?: lastFocusedIndex).coerceIn(0, totalCount - 1)
        // Fast synchronous path: item is already composed on screen!
        if (runCatching { requesters[target]?.requestFocus() }.isSuccess && requesters[target] != null) {
            alignItem(target, totalCount, scope)
            return true
        }
        // Fallback async path: scroll target into composition, then focus it (or first visible).
        focusJob?.cancel()
        focusJob = scope.launch {
            runCatching { listState.scrollToItem(target, 0) }
            repeat(12) {
                val req = requesters[target]
                if (req != null && runCatching { req.requestFocus() }.isSuccess) {
                    alignItem(target, totalCount, scope)
                    return@launch
                }
                delay(16)
            }
            // Ultimate safety net: focus any currently visible item so focus is never lost.
            val fallbackIndex = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.index
            if (fallbackIndex != null) {
                runCatching { requesters[fallbackIndex]?.requestFocus() }
            }
        }
        return true
    }
}

@Composable
fun rememberTvLazyRowController(listState: LazyListState): TvLazyRowController =
    remember(listState) { TvLazyRowController(listState) }

/**
 * Attaches focus tracking, crash-safe focus restoration, exact start/end alignment,
 * and strict Left/Right edge stops to an item inside a [LazyRow].
 */
@Composable
fun Modifier.tvLazyRowItem(
    controller: TvLazyRowController,
    index: Int,
    totalCount: Int,
    blockUp: Boolean = false,
    blockDown: Boolean = false,
    onFocused: (() -> Unit)? = null
): Modifier {
    val scope = rememberCoroutineScope()
    val requester = remember(controller, index) { controller.requesterFor(index) }
    var wasFocused by remember(controller, index) { mutableStateOf(false) }
    return this
        .focusRequester(requester)
        .strictRowEdges(index = index, count = totalCount, blockUp = blockUp, blockDown = blockDown)
        .onFocusChanged { state ->
            val nowFocused = state.hasFocus
            if (nowFocused && !wasFocused) {
                controller.noteFocused(index, totalCount, scope)
                onFocused?.invoke()
            }
            wasFocused = nowFocused
        }
}

/* ----------------------------------------------------------- Vertical ScrollState Controller */

/**
 * TV-friendly vertical scroll controller for `Column.verticalScroll(scrollState)` screens
 * (Settings, Party, Auth, ProfileEditor, Picker dialogs, Player subtitle panel).
 *
 * Smoothly glides the focused control to ~42% of the viewport height so surrounding
 * context and section headers remain clearly visible, and snaps cleanly to 0 at the top
 * or `maxValue` at the bottom.
 */
class TvVerticalScrollController(val scrollState: ScrollState) {
    internal var viewportBounds by mutableStateOf(Rect.Zero)
    private var scrollJob: Job? = null

    fun focusItem(
        itemBounds: Rect,
        isTopItem: Boolean = false,
        isBottomItem: Boolean = false,
        scope: CoroutineScope
    ) {
        if (viewportBounds.height <= 0f || itemBounds.height <= 0f) return
        val target = computeVerticalScrollTargetPx(
            currentScroll = scrollState.value,
            maxScroll = scrollState.maxValue,
            viewportTop = viewportBounds.top,
            viewportHeight = viewportBounds.height,
            itemTop = itemBounds.top,
            itemHeight = itemBounds.height,
            isTopItem = isTopItem,
            isBottomItem = isBottomItem
        )
        if (abs(target - scrollState.value) < 2) return
        scrollJob?.cancel()
        scrollJob = scope.launch {
            runCatching {
                scrollState.animateScrollTo(
                    value = target,
                    animationSpec = tween(TvScrollGlideMs, easing = Motion.EaseOut)
                )
            }
        }
    }
}

@Composable
fun rememberTvVerticalScrollController(scrollState: ScrollState): TvVerticalScrollController =
    remember(scrollState) { TvVerticalScrollController(scrollState) }

/** Marks the outer scrollable `Column` that owns `.verticalScroll(controller.scrollState)`. */
fun Modifier.tvVerticalScrollViewport(controller: TvVerticalScrollController): Modifier =
    this.onGloballyPositioned { coords ->
        controller.viewportBounds = coords.boundsInRoot()
    }

/** Makes a focusable control inside a `verticalScroll` smoothly centre itself on TV focus. */
@Composable
fun Modifier.tvVerticalScrollItem(
    controller: TvVerticalScrollController,
    isTopItem: Boolean = false,
    isBottomItem: Boolean = false
): Modifier {
    val scope = rememberCoroutineScope()
    var bounds by remember { mutableStateOf(Rect.Zero) }
    var wasFocused by remember { mutableStateOf(false) }
    return this
        .onGloballyPositioned { coords -> bounds = coords.boundsInRoot() }
        .onFocusChanged { state ->
            val nowFocused = state.hasFocus
            if (nowFocused && !wasFocused) {
                controller.focusItem(
                    itemBounds = bounds,
                    isTopItem = isTopItem,
                    isBottomItem = isBottomItem,
                    scope = scope
                )
            }
            wasFocused = nowFocused
        }
}

/* ----------------------------------------------------------- Vertical LazyColumn Controller */

/**
 * TV-friendly vertical centring + crash-safe focus restoration for [LazyColumn] screens
 * (Sources, SeasonEpisodes, FullCredits).
 */
class TvLazyColumnController(val listState: LazyListState) {
    var lastFocusedIndex by mutableIntStateOf(0)
        private set
    private val requesters = mutableMapOf<Int, FocusRequester>()
    private var scrollJob: Job? = null
    private var focusJob: Job? = null

    fun requesterFor(index: Int): FocusRequester =
        requesters.getOrPut(index) { FocusRequester() }

    fun noteFocused(
        layoutIndex: Int,
        isTopItem: Boolean,
        isBottomItem: Boolean,
        scope: CoroutineScope
    ) {
        lastFocusedIndex = layoutIndex
        centerItem(layoutIndex, isTopItem, isBottomItem, scope)
    }

    fun centerItem(
        layoutIndex: Int,
        isTopItem: Boolean,
        isBottomItem: Boolean,
        scope: CoroutineScope
    ) {
        scrollJob?.cancel()
        scrollJob = scope.launch {
            val layout = listState.layoutInfo
            val info = layout.visibleItemsInfo.firstOrNull { it.index == layoutIndex } ?: return@launch
            if (isTopItem) {
                if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
                    runCatching { listState.animateScrollToItem(0, 0) }
                }
                return@launch
            }
            val delta = computeVerticalLazyDeltaPx(
                itemOffset = info.offset,
                itemSize = info.size,
                viewportStartOffset = layout.viewportStartOffset,
                viewportEndOffset = layout.viewportEndOffset,
                afterContentPadding = layout.afterContentPadding,
                isTopItem = false,
                isBottomItem = isBottomItem
            )
            if (abs(delta) > 1.5f) {
                runCatching {
                    listState.animateScrollBy(
                        value = delta,
                        animationSpec = tween(TvScrollGlideMs, easing = Motion.EaseOut)
                    )
                }
            }
        }
    }

    fun focusRemembered(
        scope: CoroutineScope,
        fallbackIndex: Int = 0,
        overrideIndex: Int? = null
    ): Boolean {
        val target = overrideIndex ?: lastFocusedIndex
        val existing = requesters[target]
        if (existing != null && runCatching { existing.requestFocus() }.isSuccess) return true
        val fallbackReq = requesters[fallbackIndex]
        if (overrideIndex == null && fallbackReq != null && runCatching { fallbackReq.requestFocus() }.isSuccess) {
            return true
        }
        focusJob?.cancel()
        focusJob = scope.launch {
            runCatching { listState.scrollToItem(target.coerceAtLeast(0), 0) }
            repeat(12) {
                val req = requesters[target] ?: requesters[fallbackIndex]
                if (req != null && runCatching { req.requestFocus() }.isSuccess) return@launch
                delay(16)
            }
            val firstVis = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.index
            if (firstVis != null) {
                runCatching { requesters[firstVis]?.requestFocus() }
            }
        }
        return true
    }
}

@Composable
fun rememberTvLazyColumnController(listState: LazyListState): TvLazyColumnController =
    remember(listState) { TvLazyColumnController(listState) }

/* ----------------------------------------------------------- Vertical LazyGrid Controller */

/**
 * TV-friendly vertical centring + crash-safe focus restoration for [LazyVerticalGrid] screens
 * (StudioScreen, PersonScreen, SearchTileGrid).
 */
class TvLazyGridController(val gridState: LazyGridState) {
    var lastFocusedIndex by mutableIntStateOf(0)
        private set
    private val requesters = mutableMapOf<Int, FocusRequester>()
    private var scrollJob: Job? = null
    private var focusJob: Job? = null

    fun requesterFor(index: Int): FocusRequester =
        requesters.getOrPut(index) { FocusRequester() }

    fun noteFocused(
        layoutIndex: Int,
        isTopRow: Boolean,
        isBottomRow: Boolean,
        scope: CoroutineScope
    ) {
        lastFocusedIndex = layoutIndex
        centerItem(layoutIndex, isTopRow, isBottomRow, scope)
    }

    fun centerItem(
        layoutIndex: Int,
        isTopRow: Boolean,
        isBottomRow: Boolean,
        scope: CoroutineScope
    ) {
        scrollJob?.cancel()
        scrollJob = scope.launch {
            val layout: LazyGridLayoutInfo = gridState.layoutInfo
            val info = layout.visibleItemsInfo.firstOrNull { it.index == layoutIndex } ?: return@launch
            if (isTopRow) {
                if (gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0) {
                    runCatching { gridState.animateScrollToItem(0, 0) }
                }
                return@launch
            }
            val delta = computeVerticalLazyDeltaPx(
                itemOffset = info.offset.y,
                itemSize = info.size.height,
                viewportStartOffset = layout.viewportStartOffset,
                viewportEndOffset = layout.viewportEndOffset,
                afterContentPadding = layout.afterContentPadding,
                isTopItem = false,
                isBottomItem = isBottomRow
            )
            if (abs(delta) > 1.5f) {
                runCatching {
                    gridState.animateScrollBy(
                        value = delta,
                        animationSpec = tween(TvScrollGlideMs, easing = Motion.EaseOut)
                    )
                }
            }
        }
    }

    fun focusTarget(
        scope: CoroutineScope,
        targetLayoutIndex: Int,
        isTopRow: Boolean = false,
        isBottomRow: Boolean = false
    ): Boolean {
        val req = requesters[targetLayoutIndex]
        if (req != null && runCatching { req.requestFocus() }.isSuccess) {
            centerItem(targetLayoutIndex, isTopRow, isBottomRow, scope)
            return true
        }
        focusJob?.cancel()
        focusJob = scope.launch {
            runCatching { gridState.animateScrollToItem(targetLayoutIndex.coerceAtLeast(0), 0) }
            repeat(15) {
                val r = requesters[targetLayoutIndex]
                if (r != null && runCatching { r.requestFocus() }.isSuccess) {
                    centerItem(targetLayoutIndex, isTopRow, isBottomRow, scope)
                    return@launch
                }
                delay(16)
            }
        }
        return true
    }

    fun focusRemembered(scope: CoroutineScope, fallbackLayoutIndex: Int = 0): Boolean {
        val target = lastFocusedIndex.takeIf { it >= 0 } ?: fallbackLayoutIndex
        val req = requesters[target]
        if (req != null && runCatching { req.requestFocus() }.isSuccess) return true
        val fallbackReq = requesters[fallbackLayoutIndex]
        if (fallbackReq != null && runCatching { fallbackReq.requestFocus() }.isSuccess) return true
        focusJob?.cancel()
        focusJob = scope.launch {
            runCatching { gridState.scrollToItem(target.coerceAtLeast(0), 0) }
            repeat(12) {
                val r = requesters[target] ?: requesters[fallbackLayoutIndex]
                if (r != null && runCatching { r.requestFocus() }.isSuccess) return@launch
                delay(16)
            }
            val firstVis = gridState.layoutInfo.visibleItemsInfo.firstOrNull()?.index
            if (firstVis != null) {
                runCatching { requesters[firstVis]?.requestFocus() }
            }
        }
        return true
    }
}

@Composable
fun rememberTvLazyGridController(gridState: LazyGridState): TvLazyGridController =
    remember(gridState) { TvLazyGridController(gridState) }
