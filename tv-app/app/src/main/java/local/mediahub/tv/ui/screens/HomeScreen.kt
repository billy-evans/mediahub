package local.mediahub.tv.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MovieFilter
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import local.mediahub.tv.BuildConfig
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.size.Scale
import local.mediahub.tv.ui.components.cinemaPanel
import local.mediahub.tv.ui.homeGenreNames
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.ui.AppViewModel
import local.mediahub.tv.ui.formatRuntimeMinutes
import local.mediahub.tv.ui.components.CoverPage
import local.mediahub.tv.ui.components.LocalTvDesignConfig
import local.mediahub.tv.ui.components.MediaRow
import local.mediahub.tv.ui.components.ArtworkSize
import local.mediahub.tv.ui.components.BackdropTargetHeight
import local.mediahub.tv.ui.components.BackdropTargetWidth
import local.mediahub.tv.ui.components.LogoBitmapCache
import local.mediahub.tv.ui.components.StillTargetWidth
import local.mediahub.tv.ui.components.StillTargetHeight
import local.mediahub.tv.ui.components.RowFocusCoordinator
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.currentDesignMetrics
import local.mediahub.tv.ui.components.logoDrawSize
import local.mediahub.tv.ui.components.prefetchArtwork
import local.mediahub.tv.ui.components.rememberArtworkRequest
import local.mediahub.tv.ui.components.TvButton
import local.mediahub.tv.ui.components.TvButtonStyle
import local.mediahub.tv.ui.components.TvMaturityTag
import local.mediahub.tv.ui.components.defaultSubtitle
import local.mediahub.tv.ui.components.focusWhenReady
import local.mediahub.tv.ui.components.restoreWhenReady
import local.mediahub.tv.ui.continueWatchingSubtitle
import local.mediahub.tv.ui.ShelfWindow
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.Motion
import local.mediahub.tv.ui.theme.TvDimens

/**
 * The title the billboard is describing.
 *
 * Held as a plain state holder rather than two `remember { mutableStateOf }`
 * values so the shelves can write to it without HomeScreen reading it. Nothing
 * in HomeScreen's own body touches [item] or [title]; only the backdrop and the
 * billboard do. That keeps a focus move from recomposing every shelf, which is
 * where the frame budget was going.
 */
private class HeroState {
    var item by mutableStateOf<MediaItemDto?>(null)
    var title by mutableStateOf("")
}

@Composable
fun HomeScreen(
    vm: AppViewModel,
    coordinator: RowFocusCoordinator,
    onOpenItem: (MediaItemDto, String) -> Unit,
    onItemMenu: (MediaItemDto) -> Unit,
    focusTick: Int = 0,
    onNavigateUp: () -> Unit = {}
) {
    val rows = vm.homeRows
    val api = vm.api
    val hero = remember { HeroState() }
    val homeLayout = LocalTvDesignConfig.current.homeLayout
    val isClassicHome = homeLayout == "classic-billboard" || homeLayout.isBlank()

    // The only actionable controls when the page has no shelves at all: Try
    // again on a failure and Refresh on an empty library. They take the remote
    // as they appear, so a page with no content is never a dead surface.
    val homeRetryFocus = remember { FocusRequester() }
    val homeEmptyActionFocus = remember { FocusRequester() }

    LaunchedEffect(vm.profiles?.activeProfileId) { vm.loadHome(force = true) }

    // The remote must land on content as soon as the first row exists, otherwise
    // the first D-pad press goes nowhere and the screen feels broken. The row is
    // composed asynchronously by the LazyColumn, so retry until the request lands.
    // Keyed on the warm-up as well: while the loading screen is up the shelves
    // are not composed, so a request made then could not land and its retries
    // would be spent before the screen appears.
    LaunchedEffect(rows.isNotEmpty(), vm.homeWarming, isClassicHome) {
        if (isClassicHome && rows.isNotEmpty() && !vm.homeWarming) {
            kotlinx.coroutines.delay(80)
            // Land on the shelf the viewer was last on, not always the top one:
            // coming back to Home from another tab should resume where they
            // left off. A fresh session has no memory yet, so this is row 0.
            val row = coordinator.lastRow.coerceIn(0, rows.lastIndex)
            coordinator.focusWhenReady(row)
        }
    }

    // Down from the top bar. The bar's Down key cannot reach the rails by
    // geometry — the hero image sits between the pills and the first card —
    // so the shell hands the key down and this returns to the last card the
    // user was on (row 0 on a fresh screen).
    //
    // When the page has no content at all (still loading, failed, or a profile
    // with nothing in it) there is no rail to return to: Down lands on the
    // one actionable control in the body, so the press always does something.
    LaunchedEffect(focusTick, isClassicHome) {
        if (focusTick > 0) {
            if (rows.isNotEmpty()) {
                if (isClassicHome) {
                    kotlinx.coroutines.delay(40)
                    coordinator.restoreWhenReady()
                }
            } else {
                kotlinx.coroutines.delay(40)
                val target = when {
                    vm.homeError != null -> homeRetryFocus
                    vm.homeLoading || vm.homeWarming -> null
                    else -> homeEmptyActionFocus
                }
                if (target != null) runCatching { target.requestFocus() }
            }
        }
    }

    // Pass 1: queue every row's tiny title logos (~20 KB) FIRST so 20 heavy
    // 1280x720 backdrops never saturate TMDB CDN sockets ahead of them.
    // Pass 2: warm every row's 640x360 card still and 1280x720 billboard.
    val context = LocalContext.current
    val artDensity = LocalDensity.current.density
    LaunchedEffect(rows) {
        val leadItems = rows.mapIndexedNotNull { rowIndex, row ->
            val index = coordinator.remembered(rowIndex, row.items.size)
            row.items.getOrNull(index) ?: row.items.firstOrNull()
        }
        leadItems.forEach { item ->
            val detailed = vm.hoverDetailsFor(item)
            val directLogo = vm.cachedTitleLogoUrl(
                item.mediaType,
                item.tmdbId.takeIf { it > 0 } ?: item.id,
                detailed.logoPath ?: item.logoPath
            )
            if (directLogo != null) {
                vm.prefetchLogo(directLogo)
            } else {
                val tid = item.tmdbId.takeIf { it > 0 } ?: item.id
                launch { vm.titleLogoUrl(item.mediaType, tid) }
            }
        }
        leadItems.forEach { item ->
            val detailed = vm.hoverDetailsFor(item)
            val cardBackdrop = detailed.backdropPath ?: item.backdropPath
            if (cardBackdrop != null) {
                context.prefetchArtwork(
                    api.imageUrl(cardBackdrop, ArtworkSize.backdrop(300.dp, artDensity)),
                    StillTargetWidth,
                    StillTargetHeight
                )
            }
            val backdrop = detailed.backdropPath ?: item.backdropPath ?: item.posterPath
            val billboardUrl = api.imageUrl(backdrop, ArtworkSize.billboard(artDensity))
            context.prefetchArtwork(billboardUrl, BackdropTargetWidth, BackdropTargetHeight)
        }
    }

    // Default the backdrop to the first card of the first row so the screen is
    // never a flat black panel while the user has not moved yet.
    LaunchedEffect(rows) {
        if (hero.item == null) {
            rows.firstOrNull()?.let { row ->
                row.items.firstOrNull()?.let {
                    hero.item = it
                    hero.title = row.title
                }
            }
        }
    }

    // Vertical movement is handled explicitly instead of relying on Compose's
    // lazy focus search. When the row above is scrolled out of view that search
    // lands on the row's *last* card — Up from the second row jumped three
    // columns to the right — and there is no way to tell it to prefer the
    // nearest card. Moving row by row makes every press predictable, however
    // fast the user presses.
    // A step between shelves is a translation this screen owns, not a scroll.
    // Nothing in the shelf area is scrollable, so the focus system's
    // bring-into-view has no axis to fight over: the remote can land on the
    // incoming shelf on the very first frame, while that shelf is still sliding
    // into place. That overlap is what makes a press read as one gesture
    // instead of a slide followed by a late selection.
    val scope = rememberCoroutineScope()

    // Time of the last vertical move, so a held Up/Down cannot outrun the art.

    // Titles already on the drive, for the offline tick on the row cards.
    var downloadedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(Unit) {
        downloadedIds = runCatching {
            vm.hub.downloads().items
                .map { "${it.mediaType}:${it.tmdbId.takeIf { id -> id > 0 } ?: it.id}" }
                .toSet()
        }.getOrDefault(emptySet())
    }

    fun moveVertical(delta: Int): Boolean {
        // The pace is capped app-wide (DpadThrottle at the root), so a repeat
        // that arrives too fast has already been swallowed before it gets here.
        val from = coordinator.lastRow
        val fromIndex = coordinator.lastIndex
        val target = from + delta
        if (target < 0 || target > rows.lastIndex) return false
        // Land on the card this row remembers (leftmost if it has never been
        // focused), not on the column of the row we are leaving.
        val previous = coordinator.rememberedOrNull(target)
        val index = coordinator.remembered(target, rows[target].items.size)
        coordinator.noteFocus(target, index)

        // The shelf area recomposes around the new anchor and slides itself;
        // this only has to hand the remote over. It retries a few frames in
        // case the new anchor has not been composed yet.
        scope.launch {
            repeat(20) {
                if (coordinator.focus(target)) return@launch
                delay(16)
            }
            // The shelf never took the remote: put the record back so the next
            // press starts from where the viewer really is.
            coordinator.noteFocus(from, fromIndex)
            coordinator.restoreRemembered(target, previous)
        }
        return true
    }

    // The hero reads through the hover cache, so when the focused title's
    // details arrive the synopsis and tags fill in without another fetch. That
    // read happens inside the backdrop and billboard composables, not here, so
    // a focus move never recomposes the shelves.

    // The Jump to top control, live only under the lowest shelf. Its focus flag
    // lives here rather than inside the chip: the shelf loop above it has a
    // variable number of children, so a state held inside the chip is discarded
    // and rebuilt as the window changes, which left it focused but unlit.
    val jumpFocus = remember { FocusRequester() }
    val jumpFocused = remember { mutableStateOf(false) }

    if (!isClassicHome && rows.isNotEmpty() && !vm.homeWarming) {
        AdaptiveHomeLayout(
            layoutId = homeLayout,
            rows = rows,
            vm = vm,
            downloadedIds = downloadedIds,
            focusTick = focusTick,
            onOpenItem = onOpenItem,
            onItemMenu = onItemMenu,
            onNavigateUp = onNavigateUp
        )
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MediaHubColors.Background)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    // Down from the lowest shelf is left to the focus system,
                    // which the row wires to the Jump to top control.
                    Key.DirectionDown ->
                        moveVertical(1) || run {
                            // Past the lowest shelf there is only the Jump to
                            // top control, so Down lands on it instead of doing
                            // nothing.
                            rows.size > 1 && coordinator.lastRow >= rows.lastIndex &&
                                runCatching { jumpFocus.requestFocus() }.isSuccess
                        }
                    // Up from the top shelf reaches the nav bar; between shelves
                    // it steps up a row. Up from the Jump control returns to
                    // the shelf it sits under.
                    Key.DirectionUp -> when {
                        jumpFocused.value -> {
                            jumpFocused.value = false
                            coordinator.restore()
                            true
                        }
                        else -> moveVertical(-1) || run {
                            onNavigateUp()
                            true
                        }
                    }
                    else -> false
                }
            }
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // Three layers, back to front: the billboard photo, the scrim over it,
        // then the shelves. The photo is drawn from the top of the screen down
        // to the end of the fade below the selected shelf's midline, so it
        // dissolves into the dark instead of being cut off on a hard edge. The
        // scrim holds a light tint over the picture for the title's legibility,
        // then deepens to solid page black across the fade — so the gradient is
        // actually visible, which it was not when the picture stopped at the
        // cut and the fade ran over an already-black page.
        // (1) The billboard still, full-bleed. It runs on behind the shelves
        // rather than being cut off, so there is no hard edge that needed a
        // fade to hide it.
        Box(modifier = Modifier.fillMaxSize()) {
            HomeBackdrop(hero = hero, vm = vm)
        }

        // (2) The scrim over the still: a left-to-right darkening plus a
        // vertical fade to page black across the shelf band.
        //
        // It used to be two full-screen gradient rects drawn every frame. That
        // is four million blended pixels of shader work on top of the still and
        // the shelves, and on the television it was the single largest part of
        // the per-frame GPU cost (7.6 ms/frame, which pushed every other frame
        // past its deadline). The gradients never change, so they are baked
        // once into one screen-sized bitmap: two shader passes per frame become
        // one texture blit, with identical colours, stops and alpha.
        val scrimDensity = LocalDensity.current
        val scrim = remember(maxWidth, maxHeight, scrimDensity) {
            // Smooth linear gradients upscale cleanly from half resolution
            // (960x540 = ~2 MB instead of 1920x1080 = ~8.3 MB), cutting both
            // texture bandwidth and one-time creation cost by 4x.
            buildScrimBitmap(
                width = (with(scrimDensity) { maxWidth.toPx() }.toInt() / 2).coerceAtLeast(1),
                height = (with(scrimDensity) { maxHeight.toPx() }.toInt() / 2).coerceAtLeast(1)
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawImage(
                        image = scrim,
                        dstSize = IntSize(
                            size.width.toInt().coerceAtLeast(1),
                            size.height.toInt().coerceAtLeast(1)
                        ),
                        filterQuality = FilterQuality.Low
                    )
                }
        )
        }

        // The screen is two bands: a billboard that owns the top and a shelf
        // area pinned to the bottom. The shelf area is exactly one shelf tall
        // plus a peek, so the focused shelf always sits at the bottom with the
        // next one showing through underneath it, and every shelf above has
        // been pushed off behind the billboard.
        Column(
            modifier = Modifier
                .fillMaxSize()
                // Reserve the nav-bar band so the billboard never sits under it.
                .padding(top = TvDimens.TopBarHeight)
        ) {
            when {
                // The loading screen also covers the warm-up, so the first
                // card the viewer hovers already has its artwork instead of
                // showing it arrive.
                (vm.homeLoading && rows.isEmpty()) || vm.homeWarming ->
                    Box(modifier = Modifier.weight(1f)) {
                        LoadingState("Preparing your library…")
                    }

                vm.homeError != null && rows.isEmpty() ->
                    Box(modifier = Modifier.weight(1f)) {
                        ErrorState(
                            message = vm.homeError ?: "Could not load Home",
                            focusRequester = homeRetryFocus,
                            onRetry = { vm.refreshHome() }
                        )
                    }

                rows.isEmpty() ->
                    Box(modifier = Modifier.weight(1f)) {
                        EmptyState(
                            title = "Nothing to show yet",
                            message = "Your rows will appear once the server has something for this profile.",
                            actionLabel = "Refresh",
                            focusRequester = homeEmptyActionFocus,
                            onAction = { vm.refreshHome() }
                        )
                    }

                else -> {
                    HeroBlock(
                        hero = hero,
                        vm = vm,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )

                    HomeShelves(
                        rows = rows,
                        vm = vm,
                        coordinator = coordinator,
                        hero = hero,
                        artDensity = artDensity,
                        downloadedIds = downloadedIds,
                        jumpFocus = jumpFocus,
                        onOpenItem = onOpenItem,
                        onItemMenu = onItemMenu
                    )
                }
            }
        }

        JumpToTopOverlay(
            rowCount = rows.size,
            coordinator = coordinator,
            jumpFocus = jumpFocus,
            jumpFocused = jumpFocused,
            onJumpTop = { moveVertical(-coordinator.lastRow) },
            modifier = Modifier.align(Alignment.BottomEnd)
        )
    }
}

@Composable
private fun HomeShelves(
    rows: List<local.mediahub.tv.core.RowDto>,
    vm: AppViewModel,
    coordinator: RowFocusCoordinator,
    hero: HeroState,
    artDensity: Float,
    downloadedIds: Set<String>,
    jumpFocus: FocusRequester,
    onOpenItem: (MediaItemDto, String) -> Unit,
    onItemMenu: (MediaItemDto) -> Unit
) {
    val api = vm.api
    val anchor = coordinator.lastRow.coerceIn(0, rows.lastIndex)
    val density = LocalDensity.current
    val rowStepPx = with(density) {
        (TvDimens.RowBlockHeight + TvDimens.RowSpacing).toPx()
    }

    val slide = remember { Animatable(1f) }
    var fromEff by remember { mutableStateOf(anchor.toFloat()) }
    var toAnchor by remember { mutableStateOf(anchor) }

    LaunchedEffect(anchor) {
        if (anchor == toAnchor) return@LaunchedEffect
        fromEff = ShelfWindow.blend(fromEff, toAnchor, slide.value)
        toAnchor = anchor
        slide.snapTo(0f)
        slide.animateTo(
            1f,
            tween(Motion.CardMs, easing = Motion.EaseScroll)
        )
    }

    val imageUrlFor = remember(api, artDensity) {
        { item: MediaItemDto ->
            api.imageUrl(
                item.posterPath,
                ArtworkSize.poster(300.dp, artDensity, floor = "w780")
            )
        }
    }
    val backdropUrlFor = remember(api, artDensity) {
        { item: MediaItemDto ->
            api.imageUrl(
                item.backdropPath,
                ArtworkSize.backdrop(300.dp, artDensity)
            )
        }
    }
    val resolveBackdrop = remember(vm, artDensity) {
        { item: MediaItemDto ->
            vm.api.imageUrl(
                vm.hoverDetailsFor(item).backdropPath,
                ArtworkSize.backdrop(300.dp, artDensity)
            )
        }
    }
    val billboardUrlFor = remember(vm, artDensity) {
        { item: MediaItemDto ->
            val detailed = vm.hoverDetailsFor(item)
            vm.api.imageUrl(
                detailed.backdropPath ?: detailed.posterPath,
                ArtworkSize.billboard(artDensity)
            )
        }
    }
    val logoUrlFor = remember(vm) {
        { item: MediaItemDto ->
            vm.cachedTitleLogoUrl(
                item.mediaType,
                item.tmdbId.takeIf { it > 0 } ?: item.id,
                item.logoPath
            )
        }
    }
    val onHover: (MediaItemDto) -> Unit = remember(vm) { { item -> vm.prefetchHoverDetails(item) } }
    val onHeroArt: (MediaItemDto) -> Unit = remember(vm) { { item -> vm.warmTitlePageArt(item) } }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(TvDimens.RowsViewport)
            .clipToBounds()
    ) {
        for (i in ShelfWindow.window(fromEff, toAnchor, rows.size)) {
            val row = rows[i]
            key(row.id) {
                val resolveSubtitle = remember(vm, row.type) {
                    { item: MediaItemDto ->
                        val detailed = vm.hoverDetailsFor(item)
                        if (row.type == "local-progress") {
                            continueWatchingSubtitle(detailed)
                        } else {
                            defaultSubtitle(detailed)
                        }
                    }
                }
                val onNearEnd = remember(vm, row) { { vm.loadMoreRow(row) } }
                val onRowClick = remember(hero, row.id, row.title, onOpenItem) {
                    { item: MediaItemDto ->
                        hero.item = item
                        hero.title = row.title
                        onOpenItem(item, row.id)
                    }
                }
                val onRowFocused = remember(hero, row.title) {
                    { item: MediaItemDto ->
                        hero.item = item
                        hero.title = row.title
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            val effective = ShelfWindow.blend(
                                fromEff, toAnchor, slide.value
                            )
                            translationY =
                                ShelfWindow.offsetRows(i, effective) * rowStepPx
                        }
                ) {
                    MediaRow(
                        title = row.title,
                        count = row.count.takeIf { it > 0 },
                        items = row.items,
                        rowIndex = i,
                        coordinator = coordinator,
                        imageUrlFor = imageUrlFor,
                        backdropUrlFor = backdropUrlFor,
                        resolveBackdrop = resolveBackdrop,
                        billboardUrlFor = billboardUrlFor,
                        logoUrlFor = logoUrlFor,
                        resolveSubtitle = resolveSubtitle,
                        onHover = onHover,
                        onHeroArt = onHeroArt,
                        hasMore = vm.rowHasMore(row),
                        onNearEnd = onNearEnd,
                        downFocus = if (i == rows.lastIndex && rows.size > 1) jumpFocus else null,
                        showRankings = row.id == "top-10-today",
                        showProgress = row.type == "local-progress",
                        downloadedIds = downloadedIds,
                        coverPage = CoverPage.Home,
                        onClick = onRowClick,
                        onLongClick = onItemMenu,
                        onFocused = onRowFocused
                    )
                }
            }
        }
    }
}

@Composable
private fun JumpToTopOverlay(
    rowCount: Int,
    coordinator: RowFocusCoordinator,
    jumpFocus: FocusRequester,
    jumpFocused: androidx.compose.runtime.MutableState<Boolean>,
    onJumpTop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val showJump by remember(rowCount, coordinator) {
        derivedStateOf { rowCount > 1 && coordinator.lastRow >= rowCount - 1 }
    }
    val screenPadH = currentDesignMetrics("homeLayout").safeScreenPaddingH.dp
    if (showJump) {
        key("jump-to-top") {
            JumpToTopChip(
                modifier = modifier
                    .padding(end = screenPadH, bottom = 10.dp)
                    .blockDpadEdges(left = true, right = true, down = true)
                    .focusRequester(jumpFocus),
                onFocusChanged = {
                    jumpFocused.value = it
                    if (BuildConfig.DEBUG || BuildConfig.FRAME_STATS) {
                        android.util.Log.i("MediaHubNav", if (it) "jump" else "jump-out")
                    }
                },
                onClick = {
                    jumpFocused.value = false
                    onJumpTop()
                }
            )
        }
    }
}

/**
 * The "Jump to top" pill that fills the empty peek under the lowest shelf.
 *
 * Built on [TvButton] so it inherits the same focus highlight every other
 * control in the app uses.
 */
@Composable
private fun JumpToTopChip(
    modifier: Modifier = Modifier,
    onFocusChanged: (Boolean) -> Unit = {},
    onClick: () -> Unit
) {
    TvButton(
        text = "Jump to top",
        icon = Icons.Rounded.KeyboardArrowUp,
        style = TvButtonStyle.Secondary,
        modifier = modifier.onFocusChanged { onFocusChanged(it.isFocused) },
        onClick = onClick
    )
}

@Composable
private fun HomeBackdrop(hero: HeroState, vm: AppViewModel) {
    // Read the hero state in this leaf so a focus move only recomposes the
    // backdrop, not the shelves that sit on top of it.
    val shown = hero.item?.let { vm.hoverDetailsFor(it) }
    val artDensity = LocalDensity.current.density
    // The billboard and the hover card share the title's landscape still.
    Backdrop(
        vm.api.imageUrl(
            shown?.backdropPath ?: shown?.posterPath,
            ArtworkSize.billboard(artDensity)
        )
    )
}

@Composable
private fun HeroBlock(
    hero: HeroState,
    vm: AppViewModel,
    modifier: Modifier = Modifier
) {
    // Read the hero state here rather than in HomeScreen: a focus move updates
    // this composable only, so the shelves underneath are never recomposed.
    val item = hero.item?.let { vm.hoverDetailsFor(it) }
    val density = LocalDensity.current
    // The box the logo is drawn in, so the prefetch uses the same Coil key.
    val (logoW, logoH) = remember(density) { logoDrawSize(density.density) }
    if (item == null) {
        Spacer(modifier)
        return
    }

    val titleId = item.tmdbId.takeIf { it > 0 } ?: item.id

    // TMDB's logo for the hero title, taken straight from the row payload or
    // synchronously from the session cache so it starts on frame 0 and never
    // flashes back to text when returning to a row.
    var heroLogo by remember(item.mediaType, titleId, item.logoPath) {
        mutableStateOf(vm.cachedTitleLogoUrl(item.mediaType, titleId, item.logoPath))
    }
    val logoWantedAtMs = remember(item.mediaType, titleId) {
        android.os.SystemClock.elapsedRealtime()
    }
    LaunchedEffect(item.mediaType, titleId, item.logoPath) {
        if (heroLogo == null) {
            val fetched = vm.titleLogoUrl(item.mediaType, titleId)
            heroLogo = fetched
            if (fetched == null && (BuildConfig.DEBUG || BuildConfig.FRAME_STATS)) {
                android.util.Log.i(
                    "MediaHubLogo",
                    "no-logo title\"${item.resolvedTitle}\" ms=${android.os.SystemClock.elapsedRealtime() - logoWantedAtMs}"
                )
            }
        }
    }
    // Compose directly without BoxWithConstraints subcomposition so the logo
    // Image enters the composition tree on the exact same frame as the
    // backdrop instead of waiting a layout+frame cycle.
    val homeMetrics = currentDesignMetrics("homeLayout")
    val screenPadH = homeMetrics.safeScreenPaddingH.dp
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(
                start = screenPadH,
                end = screenPadH,
                top = 4.dp,
                bottom = 10.dp
            ),
        // Anchor the words to the bottom of the billboard so they sit just
        // above the shelf, where the eye already is, instead of floating in
        // the middle of the backdrop when the title happens to be short.
        verticalArrangement = Arrangement.Bottom
    ) {
            val logo = heroLogo
            val titleStyle = MaterialTheme.typography.displayLarge.copy(
                fontSize = 37.sp,
                lineHeight = 40.sp
            )
            if (logo != null) {
                val cachedLogo = LogoBitmapCache.get(logo)
                if (cachedLogo != null) {
                    var loggedHit by remember(item.mediaType, titleId, logo) { mutableStateOf(false) }
                    Image(
                        bitmap = cachedLogo,
                        contentDescription = item.resolvedTitle,
                        contentScale = ContentScale.Fit,
                        alignment = Alignment.CenterStart,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .height(46.dp)
                            .widthIn(max = 470.dp)
                    )
                    if (!loggedHit && (BuildConfig.DEBUG || BuildConfig.FRAME_STATS)) {
                        SideEffect {
                            if (!loggedHit) {
                                loggedHit = true
                                android.util.Log.i(
                                    "MediaHubLogo",
                                    "ready title\"${item.resolvedTitle}\" " +
                                        "ms=${android.os.SystemClock.elapsedRealtime() - logoWantedAtMs} " +
                                        "src=LOGO_BITMAP_CACHE size=${cachedLogo.width}x${cachedLogo.height} url=$logo"
                                )
                            }
                        }
                    }
                } else {
                    val logoRequest = rememberArtworkRequest(logo, logoW, logoH, Scale.FIT)
                    // No text placeholder: the slot stays empty until the wordmark
                    // is decoded, so a display-font title never flashes over it.
                    AsyncImage(
                        model = logoRequest,
                        contentDescription = item.resolvedTitle,
                        contentScale = ContentScale.Fit,
                        alignment = Alignment.CenterStart,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .height(46.dp)
                            .widthIn(max = 470.dp),
                        onSuccess = { result ->
                            LogoBitmapCache.putDrawable(logo, result.result.drawable)
                            if (BuildConfig.DEBUG || BuildConfig.FRAME_STATS) {
                                android.util.Log.i(
                                    "MediaHubLogo",
                                    "ready title\"${item.resolvedTitle}\" ms=${android.os.SystemClock.elapsedRealtime() - logoWantedAtMs} " +
                                        "src=${result.result.dataSource} " +
                                        "size=${result.result.drawable.intrinsicWidth}x${result.result.drawable.intrinsicHeight} " +
                                        "url=$logo"
                                )
                            }
                        },
                        onError = { if (heroLogo == logo) heroLogo = null }
                    )
                }
            } else {
                Text(
                    text = item.resolvedTitle,
                    modifier = Modifier.padding(top = 2.dp),
                    color = MediaHubColors.TextPrimary,
                    style = titleStyle,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // The facts line, in place of the old chip row: year · seasons (or
            // runtime) · certificate. The certificate keeps the outlined badge
            // the title page uses, so the same fact reads the same way twice.
            Row(
                modifier = Modifier
                    .padding(top = 5.dp)
                    .height(22.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (item.voteAverage > 0) {
                    Text(
                        text = "★ ${String.format("%.1f", item.voteAverage)}",
                        color = MediaHubColors.Success,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val facts = buildList {
                    if (item.year.isNotEmpty()) add(item.year)
                    if (item.mediaType == "tv") {
                        item.numberOfSeasons.takeIf { it > 0 }?.let {
                            add("$it season${if (it > 1) "s" else ""}")
                        }
                    } else {
                        item.runtime.takeIf { it > 0 }?.let { add(formatRuntimeMinutes(it)) }
                    }
                    addAll(item.homeGenreNames())
                }
                if (facts.isNotEmpty()) {
                    Text(
                        text = facts.joinToString("  ·  "),
                        color = MediaHubColors.TextPrimary.copy(alpha = 0.86f),
                        style = MaterialTheme.typography.labelLarge,
                        // A title with a long genre list used to wrap under the
                        // 22 dp line and clip against the row name below. One
                        // line, ellipsised, keeps the billboard's rhythm.
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                if (item.contentRating.isNotBlank()) TvMaturityTag(item.contentRating)
            }

            // The synopsis takes up to two lines so the block stays fixed-height
            // and never pushes the shelves below.
            if (item.overview.isNotBlank()) {
                Text(
                    text = item.overview,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .fillMaxWidth(0.55f),
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 16.sp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // A small gap only: the info block sits directly above the row
            // (whose name is drawn by MediaRow), not floating high on the old
            // Resume / My List footprint.
            Spacer(Modifier.height(14.dp))
        }
}


fun buildMetaLine(item: MediaItemDto): String {
    val parts = mutableListOf<String>()
    if (item.year.isNotEmpty()) parts += item.year
    parts += if (item.mediaType == "tv") "Series" else "Film"
    if (item.voteAverage > 0) parts += "★ ${String.format("%.1f", item.voteAverage)}"
    if (item.numberOfSeasons > 0) parts += "${item.numberOfSeasons} Season${if (item.numberOfSeasons > 1) "s" else ""}"
    if (item.progressFraction > 0f) {
        val left = ((item.totalDurationSec - item.currentTimeSec) / 60.0).toInt().coerceAtLeast(1)
        parts += "${left}m left"
    }
    return parts.joinToString("   •   ")
}

@Composable
fun Backdrop(url: String?) {
    // The last picture that actually arrived is kept underneath the incoming
    // one. Without it the billboard drops to black for the moment between the
    // hero changing and its art decoding, which reads as buffering even though
    // the next image is already on its way.
    var shown by remember { mutableStateOf<String?>(null) }

    // Decode at the billboard's own size with Scale.FILL so the draw shares
    // Coil's exact cache key with `prefetchArtwork`.
    val incoming = rememberArtworkRequest(url, BackdropTargetWidth, BackdropTargetHeight, Scale.FILL)
    // The same picture at the card's own decode size, which the shelf already
    // warmed. Drawn underneath while the 1280x720 billboard decodes so the
    // right title's image appears immediately and sharpens in place.
    val preview = rememberArtworkRequest(url, StillTargetWidth, StillTargetHeight, Scale.FILL)
    val retained = shown
    val kept = rememberArtworkRequest(retained, BackdropTargetWidth, BackdropTargetHeight, Scale.FILL)

    // Capture start time synchronously when `url` changes so memory-cache hits
    // that complete before LaunchedEffect runs still report accurate latency.
    val wantedAtMs = remember(url) { android.os.SystemClock.elapsedRealtime() }
    LaunchedEffect(url) {
        if (BuildConfig.DEBUG || BuildConfig.FRAME_STATS) {
            android.util.Log.i("MediaHubHero", "want \"${url ?: "null"}\"")
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(MediaHubColors.Background)) {
        if (kept != null && retained != url) {
            AsyncImage(
                model = kept,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        if (preview != null && shown != url) {
            AsyncImage(
                model = preview,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onSuccess = {
                    if (BuildConfig.DEBUG || BuildConfig.FRAME_STATS) {
                        val since = wantedAtMs
                        if (since > 0L) {
                            android.util.Log.i(
                                "MediaHubHero",
                                "preview ms=${android.os.SystemClock.elapsedRealtime() - since}"
                            )
                        }
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
        if (incoming != null) {
            AsyncImage(
                model = incoming,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onSuccess = {
                    shown = url
                    if (BuildConfig.DEBUG || BuildConfig.FRAME_STATS) {
                        val since = wantedAtMs
                        if (since > 0L) {
                            android.util.Log.i(
                                "MediaHubHero",
                                "ready ms=${android.os.SystemClock.elapsedRealtime() - since}"
                            )
                        }
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun LoadingState(message: String = "Loading…") {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator(
                color = MediaHubColors.Accent,
                trackColor = MediaHubColors.Border,
                strokeWidth = 2.5.dp,
                modifier = Modifier.widthIn(max = 28.dp).height(28.dp)
            )
            Text(
                text = message,
                color = MediaHubColors.TextMuted,
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}

@Composable
fun ErrorState(
    message: String,
    /** When given, the retry action takes the remote as it appears. */
    focusRequester: FocusRequester? = null,
    onRetry: () -> Unit
) {
    if (focusRequester != null) RequestFocusOnAppear(focusRequester, key = message)
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .widthIn(min = 360.dp, max = 460.dp)
                .cinemaPanel(cornerRadius = TvDimens.RadiusLarge, highlighted = true)
                .padding(horizontal = 28.dp, vertical = 26.dp)
        ) {
            Box(
                modifier = Modifier
                    .height(44.dp)
                    .widthIn(min = 44.dp, max = 44.dp)
                    .clip(CircleShape)
                    .background(MediaHubColors.Accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MediaHubColors.Accent
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Something went wrong",
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.headlineMedium
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = message,
                color = MediaHubColors.TextMuted,
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(16.dp))
            local.mediahub.tv.ui.components.TvButton(
                text = "Try again",
                style = local.mediahub.tv.ui.components.TvButtonStyle.Primary,
                focusRequester = focusRequester,
                onClick = onRetry
            )
        }
    }
}

@Composable
fun EmptyState(
    title: String,
    message: String,
    /** An optional action under the message, e.g. Refresh on an empty Home. */
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null
) {
    if (focusRequester != null) RequestFocusOnAppear(focusRequester, key = title)
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .widthIn(min = 360.dp, max = 480.dp)
                .cinemaPanel(cornerRadius = TvDimens.RadiusLarge)
                .padding(horizontal = 28.dp, vertical = 26.dp)
        ) {
            Box(
                modifier = Modifier
                    .height(44.dp)
                    .widthIn(min = 44.dp, max = 44.dp)
                    .clip(CircleShape)
                    .background(MediaHubColors.Elevated),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MovieFilter,
                    contentDescription = null,
                    tint = MediaHubColors.TextMuted
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = title,
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.headlineMedium
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = message,
                color = MediaHubColors.TextMuted,
                style = MaterialTheme.typography.bodyMedium
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(16.dp))
                local.mediahub.tv.ui.components.TvButton(
                    text = actionLabel,
                    style = local.mediahub.tv.ui.components.TvButtonStyle.Secondary,
                    focusRequester = focusRequester,
                    onClick = onAction
                )
            }
        }
    }
}

/**
 * The home scrim baked into one bitmap: the horizontal darkening then the
 * vertical fade to page black, exactly as the two gradient draws had them.
 *
 * Built once per screen size in the composition, not per frame. Same Skia
 * gradients, same stops and alphas — only the number of times they are
 * evaluated changes.
 */
private fun buildScrimBitmap(width: Int, height: Int): ImageBitmap {
    val bitmap = android.graphics.Bitmap.createBitmap(
        width, height, android.graphics.Bitmap.Config.ARGB_8888
    )
    val canvas = android.graphics.Canvas(bitmap)
    val paint = android.graphics.Paint()
    paint.shader = android.graphics.LinearGradient(
        0f, 0f, width.toFloat(), 0f,
        intArrayOf(0xD607080C.toInt(), 0xA807080C.toInt(), 0x4D07080C.toInt(), 0x1A07080C.toInt()),
        floatArrayOf(0f, 0.46f, 0.74f, 1f),
        android.graphics.Shader.TileMode.CLAMP
    )
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    paint.shader = android.graphics.LinearGradient(
        0f, height * 0.40f, 0f, height * 0.68f,
        android.graphics.Color.TRANSPARENT,
        MediaHubColors.Background.toArgb(),
        android.graphics.Shader.TileMode.CLAMP
    )
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    return bitmap.asImageBitmap()
}
