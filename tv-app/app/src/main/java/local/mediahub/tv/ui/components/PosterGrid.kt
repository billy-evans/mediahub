package local.mediahub.tv.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import local.mediahub.tv.ui.theme.MediaHubColors
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.ui.theme.TvDimens

private data class GridMove(val target: Int, val atBottom: Boolean)

/** The shortest gap between two grid moves, matching the shelf throttle. */
private const val GridMoveIntervalMs = 160L

/**
 * Scrollable poster grid used by Search, Browse and My List.
 *
 * The grid keeps its own focus map so a page append never steals the remote
 * from the card the user is on.
 */
@Composable
fun PosterGrid(
    items: List<MediaItemDto>,
    imageUrlFor: (MediaItemDto) -> String?,
    onClick: (MediaItemDto) -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: ((MediaItemDto) -> Unit)? = null,
    onFocusItem: ((MediaItemDto) -> Unit)? = null,
    onFocusIndex: ((Int) -> Unit)? = null,
    // The minimum number of columns. The grid adds columns when the cards would
    // otherwise have to shrink a lot to fit two rows, so the row still fills the
    // width instead of leaving wide gaps.
    minColumns: Int = 5,
    showProgress: Boolean = false,
    // Which screen owns the grid. A label true of every tile on the page is
    // hidden there; see CoverPage.
    page: CoverPage = CoverPage.Browse,
    // Show placeholder tiles while the first payload is in flight; the real
    // tiles then fade the placeholders away in the same positions.
    loading: Boolean = false,
    // Keys of the titles that are ready offline, as "type:tmdbId".
    downloadedIds: Set<String> = emptySet(),
    autoFocusFirst: Boolean = false,
    onNearEnd: (() -> Unit)? = null,
    firstFocusRequester: FocusRequester? = null,
    focusTick: Int = 0,
    // Bumped by the screen when the list means something new (a new search
    // term, entering the page): the cursor returns to the top-left tile and the
    // grid scrolls back to the top, without stealing focus from a text field.
    resetTick: Int = 0,
    contentPadding: PaddingValues = PaddingValues(
        start = TvDimens.ScreenPaddingH,
        end = TvDimens.ScreenPaddingH,
        top = 8.dp,
        // Room for the last row's title and meta line. Without it the bottom
        // row can never be scrolled high enough to show them.
        bottom = 84.dp
    )
) {
    val state = rememberLazyGridState()
    val requesters = remember { mutableMapOf<Int, FocusRequester>() }
    // Tile 0 can be given an external requester (Search hands it `gridFocus`).
    // The move worker asks `requesters[0]`, so it must be the same object or a
    // move to the first tile never lands focus — which is why Up from the second
    // row to the first needed two presses, and only on the search page.
    if (firstFocusRequester != null) requesters[0] = firstFocusRequester
    // The tile the remote was last on. Coming back down from the nav bar must
    // land here, not back at the top of the grid.
    var lastFocusedIndex by remember { mutableStateOf(0) }
    // Where the remote *logically* is. Rapid key presses advance this
    // immediately, so three fast Downs mean "three rows down", not "the same
    // row three times because focus had not moved yet".
    var cursor by remember { mutableStateOf(0) }
    // The shortest gap between two grid moves. Kept in step with the shelf
    // throttle: on a TV the D-pad repeats faster than Coil can decode a fresh
    // poster, so an unthrottled grid leaves tiles blank or showing the one
    // before. A repeat inside this window is swallowed, not queued.
    var lastMoveAt by remember { mutableStateOf(0L) }
    // The column count actually in use. It starts at the minimum and is raised
    // by the sizing pass below when the cards would otherwise shrink too far to
    // fit two rows. The move worker reads it so row maths always matches what
    // is drawn.
    var effectiveColumns by remember { mutableStateOf(minColumns) }
    var gridHasFocus by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val currentItems by rememberUpdatedState(items)

    // Moves are funnelled through one worker instead of each press cancelling
    // the last. Cancelling mid-animation left the grid scrolled halfway with
    // the selector still on the old card — the "screen moved but the cursor
    // didn't" bug. Conflated means a burst of presses collapses to the final
    // destination, which is what a chaotic thumb actually wants.
    val moves = remember { Channel<GridMove>(Channel.CONFLATED) }

    /**
     * Glides the grid by [deltaPx] over about 130 ms. Deliberately not
     * `animateScrollToItem`: that runs for ~300 ms and, more importantly,
     * cannot start until the destination is composed, which made a single Down
     * feel like a second of nothing.
     */
    val smoothScroll: suspend (Float) -> Unit = { deltaPx ->
        if (deltaPx != 0f) {
            val frames = 8
            var applied = 0f
            for (frame in 1..frames) {
                val progress = frame.toFloat() / frames
                // Ease-out: quick off the mark, settles gently.
                val eased = 1f - (1f - progress) * (1f - progress)
                val wanted = deltaPx * eased
                val step = wanted - applied
                applied = wanted
                runCatching { state.scrollBy(step) }
                kotlinx.coroutines.delay(16)
            }
        }
    }

    /**
     * Nudges the focused cell fully into view if it is clipped.
     *
     * The row maths places the row, but the last row (or a row whose title block
     * is taller than assumed) can still be cut off at the bottom. A small
     * correction here is what keeps the title and meta line visible. Small
     * corrections are instant — a 10 px glide would read as lag — while a large
     * one is animated so it is visible as movement rather than a jump.
     */
    val nudgeIntoView: suspend (Int) -> Unit = { target ->
        repeat(3) {
            val layout = state.layoutInfo
            val info = layout.visibleItemsInfo.firstOrNull { it.index == target } ?: return@repeat
            val top = info.offset.y
            val bottom = top + info.size.height
            // Measure against the real screen edge, not `viewportEndOffset`:
            // that value already excludes the bottom content padding, so a card
            // clipped by the screen looked "inside" and was never corrected.
            // A small margin keeps the title and meta line off the very edge
            // instead of ending on it, which is what read as "cut off".
            val margin = with(density) { 2.dp.toPx() }
            val screenBottom = layout.viewportSize.height - margin
            val screenTop = layout.viewportStartOffset + margin
            val delta = when {
                bottom > screenBottom -> (bottom - screenBottom).toFloat()
                top < screenTop -> (top - screenTop).toFloat()
                else -> 0f
            }
            if (delta == 0f) return@repeat
            if (kotlin.math.abs(delta) < 48f) {
                runCatching { state.scrollBy(delta) }
            } else {
                smoothScroll(delta)
            }
            kotlinx.coroutines.delay(24)
        }
    }

    LaunchedEffect(Unit) {
        for (move in moves) {
            val target = move.target
            if (target !in currentItems.indices) continue

            // Fast path: moving along the row the remote is already on. Focus
            // the cell now and only correct any clipping — no scroll, no glide,
            // so Left and Right feel instant.
            //
            // A move to a different row deliberately does not take this path. It
            // goes through the anchor below, which parks the entered row at the
            // top of the viewport. That is what keeps a selected title whole on a
            // grid too short to show two full rows: previously the test was only
            // "is the destination composed", and a row sitting half off the
            // bottom edge is composed, so a Down took the fast path and merely
            // nudged the row up a little — leaving the selected title's details
            // cut off at the bottom.
            val sameRow = lastFocusedIndex / effectiveColumns == target / effectiveColumns
            val onScreen = state.layoutInfo.visibleItemsInfo.any { it.index == target }
            if (sameRow && onScreen) {
                val focused = runCatching {
                    requesters.getOrPut(target) { FocusRequester() }.requestFocus()
                }.isSuccess
                if (focused) {
                    nudgeIntoView(target)
                    continue
                }
            }

            val layout = state.layoutInfo
            val firstVisible = layout.visibleItemsInfo.firstOrNull()
            val itemHeight = firstVisible?.size?.height ?: 0
            val gapPx = with(density) { 14.dp.toPx() }.toInt()
            // Measure the real distance between two rows when two are on screen.
            // Item height + gap should equal it, but a couple of pixels of
            // rounding per row is exactly what left the bottom row's meta line
            // clipped; two measured rows remove the guess.
            val rowTops = layout.visibleItemsInfo
                .groupBy { it.index / effectiveColumns }
                .toSortedMap()
                .values
                .mapNotNull { cells -> cells.minByOrNull { it.index }?.offset?.y }
            val rowHeight = if (rowTops.size >= 2) {
                (rowTops[1] - rowTops[0]).coerceAtLeast(1)
            } else {
                itemHeight + gapPx
            }
            val targetRow = target / effectiveColumns
            val firstRow = anchorRowFor(targetRow)
            val firstIndex = (firstRow * effectiveColumns).coerceIn(0, currentItems.lastIndex)

            // Exact distance that puts `firstRow` at the top of the viewport.
            // It is derived from the first visible item's offset rather than
            // from the target's own position, so it is correct even when the
            // target row has not been composed yet. The old estimate moved a
            // whole row and then snapped, which is why the first Up after
            // scrolling down jumped.
            val currentRow = (firstVisible?.index ?: 0) / effectiveColumns
            val topOffset = (firstVisible?.offset?.y ?: 0) - layout.viewportStartOffset
            // Returning to the first row must return to the top of the PAGE.
            // Row 0 is not the top of the list: the grid's own top padding, and
            // the heading above it, live before it. Pinning row 0 to the
            // viewport edge scrolled them away, so a Down-then-Up left the grid
            // sitting higher than it started — the bug that occurred on every grid.
            val deltaPx = if (firstRow <= 0) {
                -(currentRow * rowHeight + topOffset)
            } else {
                (firstRow - currentRow) * rowHeight + topOffset
            }

            // Only a genuinely long jump is a cut. Everything else glides.
            val bigJump = rowHeight > 0 && kotlin.math.abs(deltaPx) > rowHeight * 4f
            if (bigJump) {
                runCatching { state.scrollToItem(firstIndex, 0) }
            }

            coroutineScope {
                if (!bigJump) launch { smoothScroll(deltaPx.toFloat()) }
                // Ask for focus while the glide runs, so the ring arrives with
                // the row instead of after it.
                var landed = false
                for (attempt in 0 until 10) {
                    landed = runCatching {
                        requesters.getOrPut(target) { FocusRequester() }.requestFocus()
                    }.isSuccess
                    if (landed) break
                    kotlinx.coroutines.delay(16)
                }
                // Only if the estimate was short and the cell never composed:
                // land on it outright rather than leaving the remote with no
                // focus. Never snap after a successful focus, which would move
                // the picture again after the viewer has arrived.
                if (!landed) {
                    runCatching { state.scrollToItem(firstIndex, 0) }
                    // The snap composes the row on the next frame; retry for a
                    // few frames so a single Up lands instead of scrolling and
                    // then needing a second press.
                    for (attempt in 0 until 20) {
                        landed = runCatching {
                            requesters.getOrPut(target) { FocusRequester() }.requestFocus()
                        }.isSuccess
                        if (landed) break
                        kotlinx.coroutines.delay(16)
                    }
                }
            }
            nudgeIntoView(target)
        }
    }

    // A new search term, or entering the page: the cursor goes back to the
    // top-left tile and the list returns to the top. Focus is deliberately not
    // taken here — the viewer may still be typing.
    LaunchedEffect(resetTick) {
        if (resetTick > 0 && items.isNotEmpty()) {
            val keepFocus = gridHasFocus
            cursor = 0
            lastFocusedIndex = 0
            runCatching { state.scrollToItem(0, 0) }
            if (keepFocus) {
                kotlinx.coroutines.delay(16)
                runCatching { requesters[0]?.requestFocus() }
            }
        }
    }

    /** Queues a move and advances the logical cursor at once. */
    val moveTo: (Int, Boolean) -> Unit = { target, atBottom ->
        val now = android.os.SystemClock.elapsedRealtime()
        if (items.isNotEmpty() && now - lastMoveAt >= GridMoveIntervalMs) {
            lastMoveAt = now
            val clamped = target.coerceIn(0, items.lastIndex)
            cursor = clamped
            moves.trySend(GridMove(clamped, atBottom))
        }
    }

    // Entering a tab with the remote should land on content, not nowhere.
    LaunchedEffect(items.isNotEmpty()) {
        if (autoFocusFirst && items.isNotEmpty()) {
            kotlinx.coroutines.delay(16)
            runCatching { requesters[0]?.requestFocus() }
        }
    }

    // Down from the top bar. The bar's Down key cannot reach the grid by
    // geometry (nothing sits directly below the pills), so the screen hands the
    // key down explicitly and this effect returns the remote to the tile it was
    // last on.
    LaunchedEffect(focusTick) {
        if (focusTick > 0 && items.isNotEmpty()) {
            val target = lastFocusedIndex.coerceIn(0, items.lastIndex)
            cursor = target
            // Same queue as a key press, so a tile that is not composed yet is
            // scrolled to and focused rather than silently ignored.
            moves.trySend(GridMove(target, atBottom = false))
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        // Size the cards so two full rows fit the grid's height. Two rows at the
        // default width do not fit on a 540 dp-tall screen once the page header
        // and the side panel take their share, and the clipped row was what read
        // as "details cut off". The card width is therefore capped by height and
        // the spare width is turned into wider gaps, so the row still spans the
        // grid evenly.
        val layoutDirection = LocalLayoutDirection.current
        val horizontalPadding =
            contentPadding.calculateLeftPadding(layoutDirection) +
                contentPadding.calculateRightPadding(layoutDirection)

        // One shared calculation, so the Cast & Crew and Studios grids can be
        // exactly 1:1 with this one.
        val metrics = gridMetrics(maxWidth, maxHeight, horizontalPadding, minColumns)
        val cols = metrics.columns
        val cardWidth = metrics.cardWidth
        val horizontalGap = metrics.horizontalGap
        val rowGap = metrics.rowGap
        LaunchedEffect(cols) { effectiveColumns = cols }

        // The tile's measured pixel size, and warming for the next screenful.
        //
        // A grid tile asks Coil for its layout size; there is no fixed prefetch
        // size to share with it the way a shelf card has (its wide slot is
        // always 640x360). Measuring the first tile gives the exact size every
        // other tile resolves to, so warming at that size is a real cache hit —
        // and measuring rather than computing matters, because a round-off in
        // the column arithmetic would otherwise make every key differ by a pixel.
        var tilePx by remember { mutableStateOf(IntSize.Zero) }
        val artContext = LocalContext.current
        LaunchedEffect(cursor, tilePx, items, effectiveColumns) {
            if (tilePx.width <= 0 || items.isEmpty() || effectiveColumns <= 0) {
                return@LaunchedEffect
            }
            val first = (cursor / effectiveColumns) * effectiveColumns
            val last = (first + effectiveColumns * 4).coerceAtMost(items.lastIndex)
            for (index in first..last) {
                artContext.prefetchArtwork(
                    imageUrlFor(items[index]),
                    tilePx.width,
                    tilePx.height
                )
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            state = state,
            modifier = Modifier
                .fillMaxSize()
                .onFocusChanged { gridHasFocus = it.hasFocus },
            contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(horizontalGap),
            verticalArrangement = Arrangement.spacedBy(rowGap)
        ) {
            itemsIndexed(items, key = { index, item -> "${item.mediaType}:${item.id}:$index" }) { index, item ->
                val requester = if (index == 0 && firstFocusRequester != null) {
                    requesters[0] = firstFocusRequester
                    firstFocusRequester
                } else {
                    requesters.getOrPut(index) { FocusRequester() }
                }
                PosterCard(
                    item = item,
                    imageUrl = imageUrlFor(item),
                    width = cardWidth,
                    downloaded = "${item.mediaType}:${item.tmdbId.takeIf { it > 0 } ?: item.id}" in downloadedIds,
                    page = page,
                    focusRequester = requester,
                    modifier = Modifier
                        // Grid edges wrap instead of escaping. Left off an edge
                        // goes one row up to the right-most title; right off an
                        // edge goes one row down to the left-most; Down on the
                        // bottom row holds position. Only Up from the top row and
                        // Back leave the grid.
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            // Navigate from the logical cursor, not from the card
                            // that happens to hold focus: after a fast press the two
                            // can differ for a frame, and using the stale index made
                            // a second Down go to the same place as the first.
                            val here = cursor.coerceIn(0, items.lastIndex)
                            val row = here / cols
                            val lastRow = (items.size - 1) / cols
                            when (event.key) {
                                Key.DirectionLeft -> when {
                                    // Top-left corner: no row above to wrap into.
                                    here == 0 -> true
                                    // Left edge of a lower row: up one, right-most.
                                    here % cols == 0 -> { moveTo(here - 1, false); true }
                                    else -> false
                                }
                                Key.DirectionRight -> when {
                                    // Final tile: no row below to wrap into.
                                    here >= items.lastIndex -> true
                                    // Right edge: down one, left-most.
                                    here % cols == cols - 1 -> { moveTo(here + 1, true); true }
                                    else -> false
                                }
                                Key.DirectionUp -> when {
                                    // Top row: leave it to the screen, which hands
                                    // the remote to the bar or nav.
                                    row == 0 -> false
                                    // Second row to the first: the row above is
                                    // almost always still composed on the search
                                    // page, so focus it directly. Going through
                                    // the scroll-anchor path scrolled the grid and
                                    // only landed focus on a later frame, which is
                                    // why it took two presses there.
                                    row == 1 -> {
                                        val target = here - cols
                                        val req = requesters.getOrPut(target) {
                                            FocusRequester()
                                        }
                                        if (runCatching { req.requestFocus() }.isSuccess) {
                                            cursor = target
                                            true
                                        } else {
                                            moveTo(target, false)
                                            true
                                        }
                                    }
                                    // Otherwise move up inside the grid. Handled
                                    // explicitly so geometric focus search cannot
                                    // jump over the grid to the nav bar.
                                    else -> { moveTo(here - cols, false); true }
                                }
                                Key.DirectionDown -> when {
                                    // Bottom row: the grid is not left by Down.
                                    row == lastRow -> true
                                    // A short last row leaves holes under some
                                    // columns; fall to that row's left-most title.
                                    here + cols > items.lastIndex -> {
                                        moveTo((row + 1) * cols, true); true
                                    }
                                    // Otherwise keep the same column. Handled
                                    // explicitly so a row that has not been
                                    // composed yet cannot make the default focus
                                    // search land on its left-most title instead.
                                    else -> { moveTo(here + cols, true); true }
                                }
                                else -> false
                            }
                        }
                        .onFocusChanged { focus ->
                            if (focus.isFocused) {
                                lastFocusedIndex = index
                                cursor = index
                                onFocusIndex?.invoke(index)
                                onFocusItem?.invoke(item)
                                if (onNearEnd != null && index >= items.size - 12) onNearEnd.invoke()
                            }
                        },
                    showProgress = showProgress,
                    onImageSize = { size ->
                        if (index == 0 && size.width > 0 && size != tilePx) tilePx = size
                    },
                    onClick = { onClick(item) },
                    onLongClick = onLongClick?.let { { it(item) } }
                )
            }
        }

        AnimatedVisibility(
            visible = loading && items.isEmpty(),
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(240))
        ) {
            SkeletonGrid(
                columns = cols,
                count = cols * 2,
                cardWidth = cardWidth,
                horizontalGap = horizontalGap,
                rowGap = rowGap,
                contentPadding = contentPadding
            )
        }
    }
}

/**
 * The placeholder grid that keeps the exact final geometry: same columns, card
 * width, gaps and padding as the real grid, so nothing moves when the artwork
 * arrives. It cannot be clicked or focused; there is nothing to select yet.
 */
@Composable
private fun SkeletonGrid(
    columns: Int,
    count: Int,
    cardWidth: androidx.compose.ui.unit.Dp,
    horizontalGap: androidx.compose.ui.unit.Dp,
    rowGap: androidx.compose.ui.unit.Dp,
    contentPadding: PaddingValues
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        modifier = Modifier.fillMaxSize().focusable(false),
        userScrollEnabled = false,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(horizontalGap),
        verticalArrangement = Arrangement.spacedBy(rowGap)
    ) {
        items(count) {
            SkeletonTile(cardWidth)
        }
    }
}

@Composable
private fun SkeletonTile(width: androidx.compose.ui.unit.Dp) {
    val pulse = rememberInfiniteTransition(label = "skeletonPulse")
    val pulseAlpha by pulse.animateFloat(
        initialValue = 0.16f,
        targetValue = 0.34f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "skeletonAlpha"
    )
    Column(modifier = Modifier.width(width)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(TvDimens.PosterAspect)
                .clip(RoundedCornerShape(TvDimens.Radius))
                .graphicsLayer { alpha = pulseAlpha }
                .background(MediaHubColors.Elevated)
        )
        Spacer(Modifier.height(7.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth(0.72f)
                .height(11.dp)
                .clip(RoundedCornerShape(4.dp))
                .graphicsLayer { alpha = pulseAlpha }
                .background(MediaHubColors.Elevated)
        )
        Spacer(Modifier.height(5.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth(0.44f)
                .height(9.dp)
                .clip(RoundedCornerShape(4.dp))
                .graphicsLayer { alpha = pulseAlpha }
                .background(MediaHubColors.Elevated)
        )
    }
}
