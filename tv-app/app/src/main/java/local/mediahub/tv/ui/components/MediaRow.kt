package local.mediahub.tv.ui.components

import local.mediahub.tv.BuildConfig

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.Motion
import local.mediahub.tv.ui.theme.TvDimens

/**
 * The geometry of a shelf.
 *
 * A resting card is a 2:3 poster [TvDimens.CardWidthMedium] wide. The selected
 * card, when its row holds the remote, is the wide 16:9 still
 * [TvDimens.CardWidthExpanded] wide and stays pinned at the left of the row
 * while the rest of the shelf slides underneath it.
 */
private val SmallCardWidth = TvDimens.CardWidthMedium

/**
 * How much of the outgoing card stays visible at the left edge of a shelf that
 * runs off the screen. It is the hero's own inset: the previous card's tail
 * sits between the screen edge and the hero, so the row reads as a belt rather
 * than as a shelf that starts at its selection.
 */
private const val PeekDp = 44

/** How long one slot of the conveyor takes to slide. */
private const val StepMs = 260

/**
 * How much of a shelf is composed around its selected card: [SlotsBefore]
 * behind it and up to [SlotsAfter] ahead of it, clipped to the shelf's own
 * length so a short row can never show the same title twice. Two behind is
 * enough that pressing Left always brings in a card that is already decoded;
 * ten ahead fills the 880 dp row even when every card is a resting poster.
 */
private const val SlotsBefore = 1
private const val SlotsAfter = 6

/**
 * How many titles past the selection are warmed on each step.
 *
 * This used to be eight *on top of* the six composed ahead — seventeen titles
 * per press, each one a details fetch and two decodes. That burst was the
 * visible stall on the first run along a shelf (a ~300 ms frame on the panel),
 * and it bought nothing: with the app-wide 160 ms pace, two titles ahead is
 * ~320 ms of travel — enough cushion for the next decode without flooding GC.
 * The titles behind the selection are still re-warmed, which is free (they are
 * in the request cache).
 */
private const val WarmLead = 2

/**
 * Cards composed beyond the window on each side. The window is anchored on the
 * destination, and this is the room the slide has to travel: how far behind the
 * animation may be when the remote is pressed faster than a slide completes.
 */
private const val WindowSlack = 1

/**
 * Tracks which card the remote is on so returning from a pushed screen puts the
 * user back exactly where they left off, rather than at the top of the page.
 */
class RowFocusCoordinator {
    var lastRow by mutableIntStateOf(0)
        private set
    var lastIndex by mutableIntStateOf(0)
        private set

    // The column the remote was last on in each row. Moving up or down returns
    // to that column, so a row remembers where you left it instead of dragging
    // you to the same column as the row you came from. A row that has never
    // been focused starts at its leftmost card.
    private val rowIndices = mutableMapOf<Int, Int>()

    // One requester per row: a shelf's selected card is always in the same
    // place, so there is only ever one node to land on. Keying these by
    // (row, index) meant a restored index could point at a card that was no
    // longer composed.
    private val requesters = mutableMapOf<Int, FocusRequester>()

    fun requester(row: Int): FocusRequester =
        requesters.getOrPut(row) { FocusRequester() }

    fun noteFocus(row: Int, index: Int) {
        lastRow = row
        lastIndex = index
        rowIndices[row] = index
    }

    /** The card to land on in [row]: the one last focused there, else the first. */
    fun remembered(row: Int, itemCount: Int): Int =
        (rowIndices[row] ?: 0).coerceIn(0, (itemCount - 1).coerceAtLeast(0))

    fun rememberedOrNull(row: Int): Int? = rowIndices[row]

    fun restoreRemembered(row: Int, value: Int?) {
        if (value == null) rowIndices.remove(row) else rowIndices[row] = value
    }

    fun reset(row: Int = 0, index: Int = 0) {
        lastRow = row
        lastIndex = index
        rowIndices.clear()
        rowIndices[row] = index
    }

    fun restore(): Boolean {
        val requester = requesters[lastRow] ?: return false
        return runCatching {
            requester.requestFocus()
            true
        }.getOrDefault(false)
    }

    /**
     * Focuses [row]'s selected card. [index] is kept for callers that think in
     * columns; the shelf itself decides which card is selected, and it has
     * already been told the same index by [noteFocus].
     */
    fun focus(row: Int): Boolean {
        val requester = requesters[row] ?: return false
        return runCatching { requester.requestFocus(); true }.getOrDefault(false)
    }

    fun forget(row: Int) {
        requesters.remove(row)
    }
}

/**
 * Retries a focus request until it lands.
 *
 * A shelf composes a frame or two after the screen appears, so a single request
 * shortly after launch can arrive before the card exists and silently do
 * nothing — the remote then looks dead until the user presses a key that happens
 * to move focus. Retrying briefly makes the first press always land on content
 * without ever stealing focus from a card the user already owns.
 */
suspend fun RowFocusCoordinator.focusWhenReady(
    row: Int,
    attempts: Int = 12,
    gapMs: Long = 120
): Boolean {
    repeat(attempts) {
        if (focus(row)) return true
        kotlinx.coroutines.delay(gapMs)
    }
    return false
}

/** [focusWhenReady] for the remembered card, used when returning to a tab. */
suspend fun RowFocusCoordinator.restoreWhenReady(
    attempts: Int = 12,
    gapMs: Long = 120
): Boolean {
    repeat(attempts) {
        if (restore()) return true
        kotlinx.coroutines.delay(gapMs)
    }
    return false
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MediaRow(
    title: String,
    items: List<MediaItemDto>,
    rowIndex: Int,
    coordinator: RowFocusCoordinator,
    imageUrlFor: (MediaItemDto) -> String?,
    onClick: (MediaItemDto) -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: ((MediaItemDto) -> Unit)? = null,
    onFocused: ((MediaItemDto) -> Unit)? = null,
    backdropUrlFor: ((MediaItemDto) -> String?)? = null,
    // A late-arriving backdrop for the focused card, asked for only once that
    // card is focused. Rows whose items have no backdrop of their own (My
    // Watchlist) use it so the focused tile still becomes a landscape still.
    resolveBackdrop: ((MediaItemDto) -> String?)? = null,
    // The full-screen billboard's own URL for a card. It is a bigger TMDB size
    // (w1920) and a bigger decoded size (1920x1080) than the row tile, so the
    // window warm below — which uses the tile's size — does not cover it. The
    // row warms the hero slot, and its two neighbours while the row owns the
    // remote, at *this* size so a move finds the hero already decoded.
    billboardUrlFor: ((MediaItemDto) -> String?)? = null,
    // The hero title logo for a card. The hero draws it with ContentScale.Fit
    // at a fixed box, so the row warms it at that exact size and scale — which
    // is what makes the logo appear the instant the row takes the remote.
    logoUrlFor: ((MediaItemDto) -> String?)? = null,
    // The caption line for the focused card, resolved from the title's details
    // so thin rows show the same year/type/rating a grid tile does.
    resolveSubtitle: ((MediaItemDto) -> String)? = null,
    // Row items are thin; the screen upgrades the focused one with details from
    // the title endpoint. [onHover] is asked to prefetch them.
    onHover: ((MediaItemDto) -> Unit)? = null,
    // One call per hero change once this row owns the remote, to warm the
    // title page's own artwork (a bigger decode than the billboard) for the
    // card the viewer can actually open next.
    onHeroArt: ((MediaItemDto) -> Unit)? = null,
    showRankings: Boolean = false,
    showProgress: Boolean = false,
    downloadedIds: Set<String> = emptySet(),
    // Which screen this shelf is on. Labels that would repeat on every card of
    // a page (IN MY LIST, OFFLINE) are hidden by the screen, not the card.
    coverPage: CoverPage = CoverPage.Home,
    // Total behind the row when the payload only holds a page of it. Shown as
    // a quiet suffix on the row title ("My Watchlist  307 titles").
    count: Int? = null,
    // When set, Down from any card in this row moves here instead of being left
    // to geometric search. Home uses it to send the lowest shelf down to the
    // "Jump to top" control that sits under it.
    downFocus: FocusRequester? = null,
    // When set, the row's leading card also answers to this requester, so a
    // caller (the title page's Collection tab) can land focus on it directly.
    leadingFocusRequester: FocusRequester? = null,
    // A shelf may hold only the first slice of a much longer list — the
    // watchlist can run to hundreds of titles. [hasMore] says a further slice
    // exists; the row then calls [onNearEnd] as the selection approaches the end
    // of what it has, so the rest arrives before the viewer gets there.
    hasMore: Boolean = false,
    onNearEnd: (() -> Unit)? = null,
    headerAction: (@Composable () -> Unit)? = null
) {
    if (items.isEmpty()) return

    if (BuildConfig.DEBUG || BuildConfig.FRAME_STATS) {
        RecomposeCounters.mediaRow.incrementAndGet()
    }

    val size = items.size
    val density = LocalDensity.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // The logo's drawn box, so the prefetch and the hero's draw share one key.
    val logoSize = remember(density) { logoDrawSize(density.density) }

    // The shelf's position measured in cards. It is unbounded — card `k` is
    // item `k mod size` — so running off either end simply brings the shelf's
    // other end round, and nothing has to be reordered to do it.
    val startIndex = remember { coordinator.remembered(rowIndex, size) }
    var heroTarget by remember { mutableIntStateOf(startIndex) }
    val position = remember { Animatable(startIndex.toFloat()) }
    val rowRequester = remember { coordinator.requester(rowIndex) }
    var wantsFocus by remember { mutableStateOf(false) }

    val heroIndex = ((heroTarget % size) + size) % size

    // Whether this row owns the remote. The selected card is only large while
    // it does: an unfocused shelf is a plain strip of posters.
    var rowFocused by remember { mutableStateOf(false) }
    val focusAmount = animateFloatAsState(
        targetValue = if (rowFocused) 1f else 0f,
        animationSpec = tween(
            Motion.CardMs,
            easing = if (rowFocused) Motion.EaseOut else Motion.EaseIn
        ),
        label = "rowFocus"
    )

    // How far the shelf may slide before one more card would still fit: a row
    // that already fits the screen has nothing to convey, and looping it showed
    // the same title twice, so those rows bounce at the ends instead.
    val rowWidth = LocalConfiguration.current.screenWidthDp.dp -
        TvDimens.ScreenPaddingH * 2f
    val restingWidth = SmallCardWidth
    val loops = TvDimens.CardWidthExpanded +
        (restingWidth + TvDimens.CardGap) * (size - 1).toFloat() > rowWidth

    // A short row's bounce, in pixels. Read in layout, so it costs a re-layout
    // of the row and no composition at all.
    val bounceOffset = remember { Animatable(0f) }

    // Warm the titles the remote is about to reach, rather than the one it is
    // on: the details, the wide still and the billboard are then already in the
    // cache when focus arrives, so nothing is ever seen loading. The window is
    // the composed one plus a lead, so a run along the shelf stays ahead of the
    // viewer; asking again for a title already warmed costs nothing.
    // The card the remote will land on is warmed even while the row is cold.
    // Otherwise arriving on a row shows its poster stretched into the wide slot
    // until the still arrives, which is what a title page's bottom shelf looked
    // like. One item per row, so a page of five shelves still costs five images.
    LaunchedEffect(heroIndex, size) {
        val hero = items[heroIndex]
        onHover?.invoke(hero)
        context.prefetchArtwork(resolveBackdrop?.invoke(hero) ?: backdropUrlFor?.invoke(hero))
        context.prefetchArtwork(imageUrlFor(hero), PosterTargetWidth, PosterTargetHeight)
        logoUrlFor?.invoke(hero)?.let { url ->
            launch(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { LogoBitmapCache.prefetch(context, url, logoSize.first, logoSize.second) }
            }
        }
    }

    LaunchedEffect(heroIndex, size, rowFocused) {
        if (!rowFocused) return@LaunchedEffect
        // The full-size title-page hero, for this card only. Rows warm nine
        // titles per move for their own surfaces; the page hero is too heavy to
        // warm nine times, and only this one can be opened next.
        items.getOrNull(heroIndex)?.let { onHeroArt?.invoke(it) }
        // Two cards ahead is ~320 ms of travel at the app-wide pace — enough for
        // a decode to finish. Warming further was a wash on the first pass (the
        // card would have been decoded on arrival anyway) and only piled
        // allocations up: five GCs and a ~300 ms hitch on the panel.
        for (offset in -2..WarmLead) {
            val item = items[((heroIndex + offset) % size + size) % size]
            // Details for the card the remote can reach next: a network fetch
            // and a JSON decode. The images below need no fetch — the row
            // already carries the poster, backdrop and logo paths.
            onHover?.invoke(item)
            // Titles that carry their own backdrop path can be warmed without
            // waiting for their details to come back.
            context.prefetchArtwork(backdropUrlFor?.invoke(item))
            // The poster too: a card composed by a fast scroll would otherwise
            // paint its own art in after arriving.
            context.prefetchArtwork(
                imageUrlFor(item),
                PosterTargetWidth,
                PosterTargetHeight
            )
            logoUrlFor?.invoke(item)?.let { url ->
                launch(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { LogoBitmapCache.prefetch(context, url, logoSize.first, logoSize.second) }
                }
            }
        }
    }

    // The billboard is a different TMDB size (w1280, same file as the card)
    // and a different decoded size (1280x720) than the row tile, so the card
    // warming above does not decode it. Warm a sliding window — the two behind
    // and the three ahead of the focused card — at the billboard size. The
    // window slides as the remote moves, so each step finds the next three
    // already decoded, exactly like the posters, without holding a whole row
    // of 3.7 MB bitmaps that would evict the near ones.
    LaunchedEffect(heroIndex, size, rowFocused) {
        val range = if (rowFocused) -2..3 else 0..0
        for (offset in range) {
            val item = items[((heroIndex + offset) % size + size) % size]
            billboardUrlFor?.invoke(item)?.let {
                context.prefetchArtwork(it, BackdropTargetWidth, BackdropTargetHeight)
            }
        }
    }

    /**
     * A row that fits the screen cannot loop without repeating a title, so at
     * its ends it nudges the way the remote was pushed and springs back with
     * the selection moved to the other end.
     */
    fun bounce(delta: Int) {
        if (bounceOffset.isRunning) return
        val next = if (loops) {
            heroTarget + delta
        } else {
            ((heroTarget + delta) % size + size) % size
        }
        scope.launch {
            val push = with(density) { 13.dp.toPx() } * -delta
            bounceOffset.animateTo(push, tween(90, easing = Motion.EaseOut))
            heroTarget = next
            coordinator.noteFocus(rowIndex, ((next % size) + size) % size)
            wantsFocus = true
            runCatching { position.snapTo(next.toFloat()) }
            bounceOffset.animateTo(0f, tween(230, easing = Motion.EaseOut))
        }
    }

    /** Moves the conveyor one card and carries the remote with it. */
    fun step(delta: Int) {
        // The pace of repeats is capped once, app-wide, at the root of the app
        // (see DpadThrottle): the key is still consumed by the caller, so
        // nothing leaks to another row, and every surface moves at the same
        // six-a-second rate.
        val current = ((heroTarget % size) + size) % size
        val atEnd = if (delta > 0) current == size - 1 else current == 0
        if (!loops && atEnd) {
            bounce(delta)
            return
        }
        val next = heroTarget + delta
        heroTarget = next
        coordinator.noteFocus(rowIndex, ((next % size) + size) % size)
        wantsFocus = true
        scope.launch {
            position.animateTo(
                targetValue = next.toFloat(),
                animationSpec = tween(StepMs, easing = Motion.EaseOut)
            )
        }
    }

    /** The remote's left and right belong to the conveyor. */
    val onArrowKey: (androidx.compose.ui.input.key.KeyEvent) -> Boolean = { event ->
        if (event.type != KeyEventType.KeyDown) {
            false
        } else {
            when (event.key) {
                Key.DirectionRight -> {
                    step(1)
                    true
                }
                Key.DirectionLeft -> {
                    step(-1)
                    true
                }
                else -> false
            }
        }
    }

    // Hand the remote to the card that is becoming the hero. Doing it in an
    // effect means the card has already been recomposed with the row's
    // requester, and the request cannot land on the one that is leaving.
    LaunchedEffect(heroTarget, wantsFocus) {
        if (!wantsFocus) return@LaunchedEffect
        repeat(2) {
            if (!rowFocused) return@LaunchedEffect
            runCatching { rowRequester.requestFocus() }
            kotlinx.coroutines.delay(24)
        }
    }

    // Coming back to this row (or landing on it from another) puts the remote
    // where it was left. Observed via snapshotFlow so horizontal movement on
    // another shelf never invalidates this row's composition.
    LaunchedEffect(coordinator, rowIndex, size, loops) {
        snapshotFlow { coordinator.lastRow to coordinator.lastIndex }
            .collect { (activeRow, want) ->
                if (activeRow != rowIndex) return@collect
                val currentHeroIndex = ((heroTarget % size) + size) % size
                if (want != currentHeroIndex) {
                    val next = if (loops) {
                        val laps = ((heroTarget - want).toFloat() / size).roundToInt()
                        want + laps * size
                    } else {
                        want
                    }
                    heroTarget = next
                    runCatching { position.snapTo(next.toFloat()) }
                }
            }
    }

    // A shelf that is holding only the first slice of a long list asks for the
    // rest while the selection is still a window away from the end, so the
    // titles are already in place by the time the viewer reaches them.
    LaunchedEffect(heroTarget, size, hasMore) {
        if (hasMore && onNearEnd != null && heroTarget >= size - 1 - SlotsAfter) onNearEnd()
    }

    // The composed window: the selection, [SlotsBefore] cards behind it, and as
    // many ahead as the shelf can show.
    //
    // It is anchored on the card the remote is *heading for* (heroTarget), not
    // on the animated position. Following the animation meant every shift of the
    // window mid-slide invalidated this scope, and because a card cannot be
    // skipped once this scope recomposes, all thirteen re-executed — measured at
    // 109 row runs and 1,459 card runs in ten seconds of holding Right. Anchored
    // on the destination, the row recomposes once per press and the animation
    // frames in between compose nothing.
    //
    // The extra slack on both sides is what makes that safe: the belt passes
    // through the cards between where it was and where it is going, and a burst
    // of presses can leave the animation up to a few cards behind.
    val afterCount = min(SlotsAfter, size - 1).coerceAtLeast(1)
    // A looping shelf reads item `k mod size`, so its window may run past either
    // end. A row too short to loop has no such copies — wrapping its window
    // would put the same title on screen twice — so it is pinned to the shelf's
    // own indices instead.
    //
    // A row that fits the screen composes all of itself: there is nothing to
    // slide, so the whole shelf stays on screen and the selected card grows in
    // place, with its neighbours visible on both sides.
    val firstSlot = if (loops) heroTarget - SlotsBefore - WindowSlack else 0
    val lastSlot = if (loops) heroTarget + afterCount + WindowSlack else size - 1
    val slotCount = (lastSlot - firstSlot + 1).coerceAtLeast(1)

    // Derived so only the outgoing and incoming rows react when the active
    // shelf changes, and animation states are read strictly inside
    // graphicsLayer so the 150 ms header transition never recomposes this row
    // or its cards.
    val active by remember(coordinator, rowIndex) {
        derivedStateOf { coordinator.lastRow == rowIndex }
    }
    val headerAlpha = animateFloatAsState(
        targetValue = if (active) 1f else 0.55f,
        animationSpec = tween(Motion.FastMs),
        label = "rowHeaderAlpha"
    )
    val headerShift = animateFloatAsState(
        targetValue = if (active) 4f else 0f,
        animationSpec = tween(Motion.FastMs, easing = Motion.EaseOut),
        label = "rowHeaderShift"
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(TvDimens.RowHeaderHeight)
                .padding(horizontal = TvDimens.ScreenPaddingH),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .graphicsLayer {
                        alpha = headerAlpha.value
                        translationX = headerShift.value
                    }
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(14.dp)
                        .clip(RoundedCornerShape(100.dp))
                        .background(
                            MediaHubColors.Accent.copy(
                                alpha = if (rowFocused) 1f else 0.38f
                            )
                        )
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = title,
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (count != null && count > 0) {
                    Spacer(Modifier.width(10.dp))
                    CountPill(
                        text = if (count == 1) "1 title" else "$count titles",
                        accent = rowFocused
                    )
                }
            }
            headerAction?.invoke()
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = TvDimens.RowHeaderSpacing)
                .height(TvDimens.CardSlotHeight)
                .onFocusChanged { rowFocused = it.hasFocus }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
            ) {
                Layout(
                    content = {
                        for (slot in 0 until slotCount) {
                            if (BuildConfig.DEBUG || BuildConfig.FRAME_STATS) {
                                RecomposeCounters.mediaRowCard.incrementAndGet()
                            }
                            val card = firstSlot + slot
                            key(card) {
                                val index = ((card % size) + size) % size
                                val item = items[index]
                                CarouselPosterCard(
                                    item = item,
                                    imageUrl = imageUrlFor(item),
                                    backdropUrl = backdropUrlFor?.invoke(item),
                                    resolvedBackdropUrl = resolveBackdrop?.let { fn ->
                                        { fn(item) }
                                    },
                                    resolvedSubtitle = resolveSubtitle?.let { fn ->
                                        { fn(item) }
                                    },
                                    // How much of this card should look like the
                                    // big one: 1 in the hero slot, 0 once it is
                                    // a full card away.
                                    expand = {
                                        val at = if (loops) {
                                            position.value
                                        } else {
                                            position.value.coerceIn(0f, (size - 1).toFloat())
                                        }
                                        focusAmount.value * (1f - min(1f, abs(card - at)))
                                    },
                                    // Compose the landscape still for the hero
                                    // and its neighbours only. Three cards hold
                                    // an image request instead of the whole row.
                                    // Not gated on rowFocused: when a row loses
                                    // the remote the card still has to fade its
                                    // still back to the poster, exactly as it
                                    // does moving along the row. Gating it on
                                    // focus deleted the layer in one frame, which
                                    // is the cut to the cropped poster.
                                    // The landscape still is composed for the
                                    // focused card and its neighbours.
                                    wideArtwork = card >= heroTarget - 1 &&
                                        card <= heroTarget + 1,
                                    rank = if (showRankings) index + 1 else null,
                                    showProgress = showProgress,
                                    downloaded = "${item.mediaType}:${item.tmdbId.takeIf { it > 0 } ?: item.id}" in downloadedIds,
                                    page = coverPage,
                                    modifier = Modifier
                                        .then(
                                            if (card == heroTarget) {
                                                Modifier.focusRequester(rowRequester)
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .then(
                                            if (leadingFocusRequester != null && index == 0) {
                                                Modifier.focusRequester(leadingFocusRequester)
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .onPreviewKeyEvent(onArrowKey)
                                        .focusProperties {
                                            if (downFocus != null) down = downFocus
                                        }
                                        .onFocusChanged { state ->
                                            if (state.isFocused) {
                                                // Focus that arrives from outside
                                                // the row (geometric search) selects
                                                // that card outright.
                                                if (card != heroTarget) {
                                                    heroTarget = card
                                                    scope.launch {
                                                        position.snapTo(card.toFloat())
                                                    }
                                                }
                                                rowFocused = true
                                                coordinator.noteFocus(rowIndex, index)
                                                if (BuildConfig.DEBUG || BuildConfig.FRAME_STATS) {
                                                    // Navigation trace for the randomised
                                                    // shelf test: exactly which row and
                                                    // column the remote is on.
                                                    android.util.Log.i(
                                                        "MediaHubNav",
                                                        "row=$rowIndex title\"$title\" index=$index"
                                                    )
                                                }
                                                onFocused?.invoke(item)
                                                onHover?.invoke(item)
                                            }
                                        },
                                    onClick = { onClick(item) },
                                    onLongClick = onLongClick?.let { { it(item) } }
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                ) { measurables, constraints ->
                    val smallPx = with(density) { restingWidth.toPx() }
                    val heroPx = with(density) { TvDimens.CardWidthExpanded.toPx() }
                    val gapPx = with(density) { TvDimens.CardGap.toPx() }
                    // The page margin for a shelf that fits the screen, and the
                    // handful of dp of the outgoing card left visible before the
                    // hero on one that runs off the edge.
                    val leadPx = with(density) { TvDimens.ScreenPaddingH.toPx() }
                    val peekPx = with(density) { PeekDp.dp.toPx() }
                    // A resting card is a 2:3 poster; a focused card grows into
                    // the 16:9 still in the same slot.
                    val smallHeightPx = with(density) {
                        (restingWidth * 1.5f).toPx()
                    }
                    val heroHeightPx = with(density) {
                        (TvDimens.CardWidthExpanded / TvDimens.StillAspect).toPx()
                    }

                    val at = if (loops) {
                        position.value
                    } else {
                        position.value.coerceIn(0f, (size - 1).toFloat())
                    }
                    val emphasis = focusAmount.value
                    val nudge = bounceOffset.value
                    val cards = measurables.size
                    val widths = FloatArray(cards)
                    val heights = FloatArray(cards)
                    val lefts = FloatArray(cards)

                    var x = if (loops) 0f else leadPx
                    for (i in 0 until cards) {
                        val distance = abs((firstSlot + i) - at)
                        val grow = (1f - min(1f, distance)) * emphasis
                        widths[i] = smallPx + (heroPx - smallPx) * grow
                        heights[i] = smallHeightPx + (heroHeightPx - smallHeightPx) * grow
                        lefts[i] = x
                        x += widths[i] + gapPx
                    }

                    // The hero's left edge is the interpolated left of the two
                    // cards straddling the position. Deriving it from the same
                    // widths that are being placed is what keeps the card
                    // exactly still while it grows. A shelf that fits the
                    // screen never slides, so its left edge is the row's.
                    val shift = if (loops) {
                        val relative = (at - firstSlot).coerceIn(0f, (cards - 1).toFloat())
                        val lower = floor(relative).toInt().coerceIn(0, cards - 1)
                        val upper = (lower + 1).coerceAtMost(cards - 1)
                        val fraction = (relative - lower).coerceIn(0f, 1f)
                        val heroLeft = lefts[lower] + (lefts[upper] - lefts[lower]) * fraction
                        heroLeft - peekPx
                    } else {
                        0f
                    }

                    val placeables = measurables.mapIndexed { i, measurable ->
                        measurable.measure(
                            Constraints.fixed(
                                widths[i].roundToInt().coerceAtLeast(1),
                                heights[i].roundToInt().coerceAtLeast(1)
                            )
                        )
                    }

                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeables.forEachIndexed { i, placeable ->
                            placeable.placeRelative(
                                (lefts[i] - shift + nudge).roundToInt(),
                                ((constraints.maxHeight - placeable.height) / 2f).roundToInt()
                            )
                        }
                    }
                }
            }
        }
    }
}
