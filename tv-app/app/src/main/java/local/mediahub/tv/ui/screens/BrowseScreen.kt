package local.mediahub.tv.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.ui.AppViewModel
import local.mediahub.tv.ui.components.CinemaPanel
import local.mediahub.tv.ui.components.CountPill
import local.mediahub.tv.ui.components.CoverPage
import local.mediahub.tv.ui.components.CatalogGrid
import local.mediahub.tv.ui.components.DetailPreviewPanel
import local.mediahub.tv.ui.components.GridKeyAction
import local.mediahub.tv.ui.components.GridMoveResult
import local.mediahub.tv.ui.components.LocalTvDesignConfig
import local.mediahub.tv.ui.components.ArtworkSize
import local.mediahub.tv.ui.components.LocalRowFocusMemory
import local.mediahub.tv.ui.components.PosterCard
import local.mediahub.tv.ui.components.ScreenAtmosphere
import local.mediahub.tv.ui.components.StillTargetHeight
import local.mediahub.tv.ui.components.StillTargetWidth
import local.mediahub.tv.ui.components.TvMaturityTag
import local.mediahub.tv.ui.components.cinemaPanel
import local.mediahub.tv.ui.components.currentDesignMetrics
import local.mediahub.tv.ui.components.gridMetrics
import local.mediahub.tv.ui.components.rememberArtworkRequest
import local.mediahub.tv.ui.components.rememberRowContainer
import local.mediahub.tv.ui.components.rememberRowFocusMemory
import local.mediahub.tv.ui.components.rememberRowItem
import local.mediahub.tv.ui.components.PickerOption
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.ui.components.TvButton
import local.mediahub.tv.ui.components.TvButtonStyle
import local.mediahub.tv.ui.components.TvChip
import local.mediahub.tv.ui.components.TvDialogShell
import local.mediahub.tv.ui.components.TvMultiPickerDialog
import local.mediahub.tv.ui.components.TvPickerDialog
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.rememberTvLazyColumnController
import local.mediahub.tv.ui.components.rememberTvLazyGridController
import local.mediahub.tv.ui.components.rememberTvLazyRowController
import local.mediahub.tv.ui.components.resolveStrictGridMove
import local.mediahub.tv.ui.components.strictRowEdges
import local.mediahub.tv.ui.components.tvClickable
import local.mediahub.tv.ui.components.tvLazyRowItem
import local.mediahub.tv.ui.components.upToNavBar
import local.mediahub.tv.ui.homeGenreNames
import local.mediahub.tv.ui.hoverLength
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.TvDimens

private data class FilterOption(val value: String, val label: String, val detail: String = "")

/** Corner radius for the filter bench: squared off, nowhere near a pill. */
private val FilterChipCorner = 8.dp

private val BROWSE_TYPES = listOf(
    FilterOption("", "All", "Everything in the library"),
    FilterOption("movie", "Films", "Feature films only"),
    FilterOption("tv", "TV Series", "Series and shows only"),
    FilterOption("trending", "Trending", "What people are watching now"),
    FilterOption("recommended", "For you", "Picked from your taste")
)

private val BROWSE_SORTS = listOf(
    FilterOption("vote_count.desc", "Most voted", "The most-watched titles first"),
    FilterOption("popularity.desc", "Popular", "What is hot this week"),
    FilterOption("vote_average.desc", "Top rated", "Best reviewed first"),
    FilterOption("primary_release_date.desc", "Newest", "Freshest releases first")
)

private val BROWSE_GENRES = listOf(
    FilterOption("", "Any", "Any genre"),
    FilterOption("28", "Action"), FilterOption("12", "Adventure"),
    FilterOption("16", "Animation"), FilterOption("35", "Comedy"),
    FilterOption("80", "Crime"), FilterOption("99", "Documentary"),
    FilterOption("18", "Drama"), FilterOption("10751", "Family"),
    FilterOption("14", "Fantasy"), FilterOption("36", "History"),
    FilterOption("27", "Horror"), FilterOption("10402", "Music"),
    FilterOption("9648", "Mystery"), FilterOption("10749", "Romance"),
    FilterOption("878", "Sci-Fi"), FilterOption("53", "Thriller"),
    FilterOption("10752", "War"), FilterOption("37", "Western")
)

private val BROWSE_DECADES = listOf(
    FilterOption("", "Any", "Any release year"),
    FilterOption("2020", "2020s"), FilterOption("2010", "2010s"),
    FilterOption("2000", "2000s"), FilterOption("1990", "1990s"),
    FilterOption("1980", "1980s"), FilterOption("1970", "1970s"),
    FilterOption("1960", "1960s"), FilterOption("1950", "1950s")
)

private val BROWSE_VOTES = listOf(
    FilterOption("0", "Any", "No minimum votes"),
    FilterOption("50", "50+", "At least 50 votes"),
    FilterOption("100", "100+", "At least 100 votes"),
    FilterOption("500", "500+", "At least 500 votes"),
    FilterOption("1000", "1k+", "At least 1,000 votes"),
    FilterOption("3000", "3k+", "At least 3,000 votes"),
    FilterOption("10000", "10k+", "At least 10,000 votes")
)

private val BROWSE_RATINGS = listOf(
    FilterOption("", "Any", "No minimum score"),
    FilterOption("6", "6+", "Rated 6.0 or more"),
    FilterOption("7", "7+", "Rated 7.0 or more"),
    FilterOption("7.5", "7.5+", "Rated 7.5 or more"),
    FilterOption("8", "8+", "Rated 8.0 or more")
)

private val BROWSE_RUNTIMES = listOf(
    FilterOption("", "Any", "Any length"),
    FilterOption("short", "<90m", "A quick watch"),
    FilterOption("medium", "90-130m", "A standard feature"),
    FilterOption("long", ">130m", "An epic")
)

private val BROWSE_LANGS = listOf(
    FilterOption("", "Any", "Any original language"),
    FilterOption("en", "English"), FilterOption("ja", "Japanese"),
    FilterOption("ko", "Korean"), FilterOption("fr", "French"),
    FilterOption("es", "Spanish"), FilterOption("de", "German"),
    FilterOption("it", "Italian"), FilterOption("hi", "Hindi"),
    FilterOption("pt", "Portuguese"), FilterOption("zh", "Chinese")
)

private val BROWSE_LISTS = listOf(
    FilterOption("both", "All", "Your whole library"),
    FilterOption("in", "In list", "Only titles you have saved"),
    FilterOption("out", "Not in list", "Only titles you have not saved")
)

private val SURPRISE_TYPES = listOf(
    FilterOption("", "Anything"),
    FilterOption("movie", "A film"),
    FilterOption("tv", "A series")
)

private enum class FilterKind { Type, Sort, Genre, Decade, Votes, Rating, Runtime, Language, List_ }

private fun label(options: List<FilterOption>, value: String, fallback: String): String =
    options.firstOrNull { it.value == value }?.label ?: fallback

private fun genreChipLabel(genre: String): String {
    val ids = genre.split("|", ",").filter { it.isNotBlank() }
    return when {
        ids.isEmpty() -> "Any"
        ids.size == 1 -> label(BROWSE_GENRES, ids.first(), "Any")
        else -> "${ids.size} genres"
    }
}

private fun runtimeBounds(value: String): Pair<Int, Int> = when (value) {
    "short" -> 0 to 89
    "medium" -> 90 to 130
    "long" -> 131 to 0
    else -> 0 to 0
}

/**
 * Browse is the catalogue with a proper filter bench.
 *
 * The old page offered five fixed choices in a single row. This one names every
 * filter, shows the value in force on the chip itself, keeps genres
 * multi-select, and adds rating, length, language and "already in My List" — all
 * of which the catalogue endpoint has always supported. A "Surprise me" button
 * rolls a random title through whatever filters you choose.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun BrowseScreen(
    vm: AppViewModel,
    onOpenItem: (MediaItemDto, String) -> Unit,
    onItemMenu: (MediaItemDto) -> Unit,
    focusTick: Int = 0,
    onNavigateUp: () -> Unit = {}
) {
    // The defaults By design,: everything, most popular, at least 100 votes.
    var type by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf("popularity.desc") }
    var genre by remember { mutableStateOf("") }
    var decade by remember { mutableStateOf("") }
    var votes by remember { mutableStateOf("100") }
    var rating by remember { mutableStateOf("") }
    var runtime by remember { mutableStateOf("") }
    var language by remember { mutableStateOf("") }
    var listMode by remember { mutableStateOf("both") }

    var items by remember { mutableStateOf<List<MediaItemDto>>(emptyList()) }
    var page by remember { mutableIntStateOf(1) }
    var hasMore by remember { mutableStateOf(true) }
    var loading by remember { mutableStateOf(false) }
    val artDensity = LocalDensity.current.density
    // Titles already on the drive, for the offline tick on the posters.
    var downloadedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(Unit) {
        downloadedIds = runCatching {
            vm.hub.downloads().items
                .map { "${it.mediaType}:${it.tmdbId.takeIf { id -> id > 0 } ?: it.id}" }
                .toSet()
        }.getOrDefault(emptySet())
    }
    var firstLoad by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var openPicker by remember { mutableStateOf<FilterKind?>(null) }
    var showSurprise by remember { mutableStateOf(false) }
    var rolling by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val rowMemory = rememberRowFocusMemory()

    // Where the remote was before it went up to the bar: the filter bench or
    // the grid. Kept only so Down can restore the grid once the viewer has been
    // in it; the ladder itself is nav → bench → grid, so the bench is always
    // reachable from the top.
    var gridWasLast by remember { mutableStateOf(false) }
    var gridRestoreTick by remember { mutableStateOf(0) }

    // Down from the nav bar lands on the filter bench, the top rung of this
    // page. It used to restore the grid directly from the bar, which left the
    // filters unreachable without pressing Back.
    val filtersListState = rememberLazyListState()
    val filtersController = rememberTvLazyRowController(filtersListState)

    fun isDefault(): Boolean =
        type == "" && sort == "popularity.desc" && genre.isEmpty() &&
            decade.isEmpty() && votes == "100" && rating.isEmpty() &&
            runtime.isEmpty() && language.isEmpty() && listMode == "both"

    val totalFilterChips = if (isDefault()) 10 else 11

    val browseLayout = LocalTvDesignConfig.current.browseLayout
    val metrics = currentDesignMetrics("browseLayout")
    val screenPadH = metrics.safeScreenPaddingH.dp
    val isLeftFilters = browseLayout == "browse-left-filters"
    val isTopSpotlight = browseLayout == "browse-top-spotlight"
    val sidebarListState = rememberLazyListState()
    val sidebarController = rememberTvLazyColumnController(sidebarListState)

    LaunchedEffect(focusTick, browseLayout) {
        if (focusTick > 0) {
            if (isLeftFilters) {
                sidebarController.focusRemembered(scope)
            } else {
                filtersController.focusRemembered(scope, totalFilterChips)
            }
        }
    }

    // Moving up from the top of the grid returns to the bench (remembered chip,
    // never failing if Genre scrolled off-screen).
    fun focusBench() {
        if (isLeftFilters) {
            sidebarController.focusRemembered(scope)
        } else {
            filtersController.focusRemembered(scope, totalFilterChips)
        }
    }

    // The page opens on the filter bench rather than the grid: choosing what to
    // browse is the job of this screen, and the grid is one Down away.
    RequestFocusOnAppear(
        if (isLeftFilters) sidebarController.requesterFor(0) else filtersController.requesterFor(0),
        key = browseLayout
    )

    // Back from the grid returns the remote to the settings bar, not the nav
    // bar; from the bar this handler is off and the shell takes Back to the
    // nav bar (its usual behaviour).
    androidx.activity.compose.BackHandler(enabled = gridWasLast) { focusBench() }

    fun resetFilters() {
        type = ""; sort = "popularity.desc"; genre = ""
        decade = ""; votes = "100"; rating = ""; runtime = ""
        language = ""; listMode = "both"
    }

    suspend fun fetch(targetPage: Int, reset: Boolean) {
        if (loading) return
        loading = true
        error = null
        try {
            val (rMin, rMax) = runtimeBounds(runtime)
            val payload = if (type == "recommended") {
                vm.hub.forYou()
            } else {
                vm.hub.catalog(
                    type = type,
                    sortBy = sort,
                    minVotes = votes,
                    genre = genre,
                    decade = decade,
                    page = targetPage,
                    limit = 60,
                    minRating = rating,
                    minRuntime = rMin,
                    maxRuntime = rMax,
                    language = language,
                    watchlistMode = listMode
                )
            }
            val fresh = payload.results.filter { it.posterPath != null }
            items = if (reset) fresh else items + fresh.filter { new ->
                items.none { it.id == new.id && it.mediaType == new.mediaType }
            }
            hasMore = if (type == "recommended") false else payload.hasMore
            page = targetPage
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Could not load the catalog"
        } finally {
            loading = false
            firstLoad = false
        }
    }

    // The refresh tick is a key too: Refresh from the exit menu reloads the
    // first page without disturbing the filters.
    LaunchedEffect(type, sort, genre, decade, votes, rating, runtime, language, listMode, vm.refreshTick) {
        items = emptyList()
        hasMore = true
        firstLoad = true
        page = 1
        loading = false
        fetch(1, reset = true)
    }

    fun surprise(sType: String, sGenre: String, sDecade: String) {
        if (rolling) return
        rolling = true
        scope.launch {
            try {
                val payload = vm.hub.catalog(
                    type = sType,
                    sortBy = "vote_count.desc",
                    minVotes = "50",
                    genre = sGenre,
                    decade = sDecade,
                    page = 1,
                    limit = 100
                )
                val pool = payload.results.filter { it.posterPath != null }
                if (pool.isEmpty()) {
                    vm.toasts.show("Nothing matches those filters — try loosening them")
                } else {
                    onOpenItem(pool.random(), "browse")
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                vm.toasts.error(e.message ?: "Could not roll a title")
            } finally {
                rolling = false
            }
        }
    }

    val activeCount = listOf(
        genre.isNotEmpty(),
        type.isNotEmpty(),
        decade.isNotEmpty(),
        votes != "100",
        rating.isNotEmpty(),
        runtime.isNotEmpty(),
        language.isNotEmpty(),
        listMode != "both"
    ).count { it }

    androidx.compose.runtime.CompositionLocalProvider(LocalRowFocusMemory provides rowMemory) {
    ScreenAtmosphere {
    when {
        isLeftFilters -> {
            val leftGridState = rememberLazyGridState()
            val leftGridController = rememberTvLazyGridController(leftGridState)
            var focusedTitle by remember(items.firstOrNull()?.id) { mutableStateOf(items.firstOrNull()) }
            val panelRatio = metrics.safePreviewPanelRatio.coerceIn(0.24f, 0.56f)
            val cornerRadius = metrics.safeCardCornerRadius.dp.coerceAtLeast(6.dp)
            val sidebarEntries = buildList {
                add(Triple("Genre", genreChipLabel(genre), genre.isNotEmpty()) to { openPicker = FilterKind.Genre })
                add(Triple("Type", label(BROWSE_TYPES, type, "All"), type != "") to { openPicker = FilterKind.Type })
                add(Triple("Year", label(BROWSE_DECADES, decade, "Any"), decade.isNotEmpty()) to { openPicker = FilterKind.Decade })
                add(Triple("Votes", label(BROWSE_VOTES, votes, "100+"), votes != "100") to { openPicker = FilterKind.Votes })
                add(Triple("Rating", label(BROWSE_RATINGS, rating, "Any"), rating.isNotEmpty()) to { openPicker = FilterKind.Rating })
                add(Triple("Length", label(BROWSE_RUNTIMES, runtime, "Any"), runtime.isNotEmpty()) to { openPicker = FilterKind.Runtime })
                add(Triple("Language", label(BROWSE_LANGS, language, "Any"), language.isNotEmpty()) to { openPicker = FilterKind.Language })
                add(Triple("My List", label(BROWSE_LISTS, listMode, "All"), listMode != "both") to { openPicker = FilterKind.List_ })
                if (!isDefault()) {
                    add(Triple("Reset", "All", true) to { resetFilters() })
                }
                add(Triple("SURPRISE", if (rolling) "Rolling…" else "Surprise me", false) to { showSurprise = true })
                add(Triple("Sort", label(BROWSE_SORTS, sort, "Popular"), sort != "popularity.desc") to { openPicker = FilterKind.Sort })
            }

            LaunchedEffect(gridRestoreTick) {
                if (gridRestoreTick > 0 && items.isNotEmpty()) {
                    leftGridController.focusRemembered(scope)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = screenPadH, end = screenPadH, top = 72.dp, bottom = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Left vertical Filter & Sort Sidebar (cleanly scrollable via TvLazyColumnController)
                CinemaPanel(
                    cornerRadius = cornerRadius,
                    modifier = Modifier.width(248.dp).fillMaxHeight()
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Browse",
                                color = MediaHubColors.TextPrimary,
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            CountPill(
                                text = when {
                                    firstLoad -> "…"
                                    items.isEmpty() -> "0"
                                    else -> "${items.size}${if (hasMore) "+" else ""}"
                                }
                            )
                            if (activeCount > 0) {
                                CountPill(text = "$activeCount active", accent = true)
                            }
                        }

                        LazyColumn(
                            state = sidebarListState,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            itemsIndexed(sidebarEntries) { idx, (triple, action) ->
                                val (fName, fVal, fActive) = triple
                                val navMod = Modifier
                                    .fillMaxWidth()
                                    .blockDpadEdges(left = true, down = idx == sidebarEntries.lastIndex)
                                    .onFocusChanged { focus ->
                                        if (focus.isFocused) {
                                            gridWasLast = false
                                            sidebarController.noteFocused(
                                                layoutIndex = idx,
                                                isTopItem = idx == 0,
                                                isBottomItem = idx == sidebarEntries.lastIndex,
                                                scope = scope
                                            )
                                        }
                                    }
                                    .onPreviewKeyEvent { event ->
                                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                        when (event.key) {
                                            Key.DirectionUp -> if (idx == 0) {
                                                onNavigateUp()
                                                true
                                            } else false
                                            Key.DirectionRight -> {
                                                if (items.isNotEmpty()) {
                                                    leftGridController.focusRemembered(scope)
                                                }
                                                true
                                            }
                                            else -> false
                                        }
                                    }
                                if (fName == "SURPRISE") {
                                    SurpriseChip(
                                        rolling = rolling,
                                        focusRequester = sidebarController.requesterFor(idx),
                                        modifier = navMod,
                                        onClick = action
                                    )
                                } else {
                                    FilterChip(
                                        name = fName,
                                        value = fVal,
                                        active = fActive,
                                        menu = fName == "Sort",
                                        focusRequester = sidebarController.requesterFor(idx),
                                        modifier = navMod,
                                        onClick = action
                                    )
                                }
                            }
                        }
                    }
                }

                // Right FULL-HEIGHT grid + spacious Details Panel
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when {
                        error != null && items.isEmpty() -> ErrorState(error.orEmpty()) {
                            firstLoad = true
                            loading = false
                            scope.launch { fetch(1, reset = true) }
                        }
                        firstLoad -> LoadingState("Loading catalog…")
                        items.isEmpty() -> EmptyState(
                            "No titles match these filters",
                            "Try a different genre, decade or vote count — or press Reset."
                        )
                        else -> Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            BoxWithConstraints(
                                modifier = Modifier
                                    .weight((1f - panelRatio).coerceAtLeast(0.35f))
                                    .fillMaxHeight()
                            ) {
                                val gm = gridMetrics(
                                    availableWidth = maxWidth,
                                    availableHeight = maxHeight,
                                    horizontalPadding = 0.dp,
                                    minColumns = metrics.safeGridColumns.takeIf { it > 0 } ?: 3
                                )
                                val cols = gm.columns
                                val gap = metrics.safeCardGap.dp.coerceAtLeast(6.dp)
                                val cardWidth = (gm.cardWidth * metrics.safeCardScale).coerceIn(72.dp, 200.dp)
                                val lastRow = ((items.size - 1).coerceAtLeast(0)) / cols

                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(cols),
                                    state = leftGridState,
                                    contentPadding = PaddingValues(top = 6.dp, bottom = 36.dp),
                                    horizontalArrangement = Arrangement.spacedBy(gap),
                                    verticalArrangement = Arrangement.spacedBy(gap),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    gridItemsIndexed(
                                        items,
                                        key = { idx, item -> "blf-${item.mediaType}-${item.id}-$idx" }
                                    ) { index, item ->
                                        val row = index / cols
                                        val col = index % cols
                                        PosterCard(
                                            item = item,
                                            imageUrl = vm.api.imageUrl(item.posterPath, "w500"),
                                            width = cardWidth,
                                            downloaded = "${item.mediaType}:${item.tmdbId.takeIf { it > 0 } ?: item.id}" in downloadedIds,
                                            page = CoverPage.Browse,
                                            focusRequester = leftGridController.requesterFor(index),
                                            modifier = Modifier
                                                .blockDpadEdges(
                                                    right = col == cols - 1 || index >= items.lastIndex,
                                                    down = row >= lastRow
                                                )
                                                .focusProperties { up = FocusRequester.Cancel }
                                                .onPreviewKeyEvent { event ->
                                                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                                    when (val move = resolveStrictGridMove(index, items.size, cols, event.key)) {
                                                        is GridMoveResult.Action -> when (move.action) {
                                                            GridKeyAction.EdgeUp -> { onNavigateUp(); true }
                                                            GridKeyAction.EdgeLeft -> {
                                                                sidebarController.focusRemembered(scope)
                                                                true
                                                            }
                                                            GridKeyAction.Stay -> true
                                                        }
                                                        is GridMoveResult.MoveTo -> {
                                                            val targetRow = move.index / cols
                                                            leftGridController.focusTarget(
                                                                scope = scope,
                                                                targetLayoutIndex = move.index,
                                                                isTopRow = targetRow == 0,
                                                                isBottomRow = targetRow >= lastRow
                                                            )
                                                            true
                                                        }
                                                        null -> false
                                                    }
                                                }
                                                .onFocusChanged { focus ->
                                                    if (focus.isFocused) {
                                                        gridWasLast = true
                                                        focusedTitle = item
                                                        vm.prefetchHoverDetails(item)
                                                        leftGridController.noteFocused(index, row == 0, row >= lastRow, scope)
                                                        if (hasMore && !loading && index >= items.size - 10) {
                                                            scope.launch { fetch(page + 1, reset = false) }
                                                        }
                                                    }
                                                },
                                            onClick = { onOpenItem(item, "browse") },
                                            onLongClick = { onItemMenu(item) }
                                        )
                                    }
                                }
                            }

                            val resolved = (focusedTitle ?: items.firstOrNull())?.let { vm.hoverDetailsFor(it) }
                            DetailPreviewPanel(
                                item = resolved,
                                backdropUrl = resolved?.let {
                                    vm.api.imageUrl(it.backdropPath ?: it.posterPath, ArtworkSize.backdrop(500.dp, artDensity))
                                },
                                panelRatio = panelRatio,
                                cornerRadius = cornerRadius,
                                topPadding = 0.dp,
                                bottomPadding = 0.dp,
                                modifier = Modifier.weight(panelRatio).fillMaxHeight()
                            )
                        }
                    }
                }
            }
        }

        isTopSpotlight -> {
            val topGridState = rememberLazyGridState()
            val topGridController = rememberTvLazyGridController(topGridState)
            var focusedTitle by remember(items.firstOrNull()?.id) { mutableStateOf(items.firstOrNull()) }
            val cornerRadius = metrics.safeCardCornerRadius.dp.coerceAtLeast(6.dp)
            val heroHeight = (158f * metrics.safeHeaderHeightScale).dp.coerceIn(112.dp, 230.dp)

            LaunchedEffect(gridRestoreTick) {
                if (gridRestoreTick > 0 && items.isNotEmpty()) {
                    topGridController.focusRemembered(scope)
                }
            }

            Column(modifier = Modifier.fillMaxSize().padding(top = 72.dp, bottom = 14.dp)) {
                // Compact single-line filter trigger strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = screenPadH),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Browse",
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    CountPill(
                        text = when {
                            firstLoad -> "…"
                            items.isEmpty() -> "0"
                            else -> "${items.size}${if (hasMore) "+" else ""}"
                        }
                    )
                    LazyRow(
                        state = filtersListState,
                        modifier = Modifier
                            .weight(1f)
                            .upToNavBar(onNavigateUp)
                            .onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                                    if (items.isNotEmpty()) gridRestoreTick++
                                    true
                                } else false
                            },
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        var chipIdx = 0
                        val genreIdx = chipIdx++
                        item {
                            FilterChip(
                                name = "Genre",
                                value = genreChipLabel(genre),
                                active = genre.isNotEmpty(),
                                focusRequester = filtersController.requesterFor(genreIdx),
                                modifier = Modifier.tvLazyRowItem(filtersController, genreIdx, totalFilterChips) { gridWasLast = false }
                            ) { openPicker = FilterKind.Genre }
                        }
                        val typeIdx = chipIdx++
                        item {
                            FilterChip(
                                name = "Type",
                                value = label(BROWSE_TYPES, type, "All"),
                                active = type != "",
                                focusRequester = filtersController.requesterFor(typeIdx),
                                modifier = Modifier.tvLazyRowItem(filtersController, typeIdx, totalFilterChips) { gridWasLast = false }
                            ) { openPicker = FilterKind.Type }
                        }
                        val yearIdx = chipIdx++
                        item {
                            FilterChip(
                                name = "Year",
                                value = label(BROWSE_DECADES, decade, "Any"),
                                active = decade.isNotEmpty(),
                                focusRequester = filtersController.requesterFor(yearIdx),
                                modifier = Modifier.tvLazyRowItem(filtersController, yearIdx, totalFilterChips) { gridWasLast = false }
                            ) { openPicker = FilterKind.Decade }
                        }
                        val votesIdx = chipIdx++
                        item {
                            FilterChip(
                                name = "Votes",
                                value = label(BROWSE_VOTES, votes, "100+"),
                                active = votes != "100",
                                focusRequester = filtersController.requesterFor(votesIdx),
                                modifier = Modifier.tvLazyRowItem(filtersController, votesIdx, totalFilterChips) { gridWasLast = false }
                            ) { openPicker = FilterKind.Votes }
                        }
                        val ratingIdx = chipIdx++
                        item {
                            FilterChip(
                                name = "Rating",
                                value = label(BROWSE_RATINGS, rating, "Any"),
                                active = rating.isNotEmpty(),
                                focusRequester = filtersController.requesterFor(ratingIdx),
                                modifier = Modifier.tvLazyRowItem(filtersController, ratingIdx, totalFilterChips) { gridWasLast = false }
                            ) { openPicker = FilterKind.Rating }
                        }
                        val lengthIdx = chipIdx++
                        item {
                            FilterChip(
                                name = "Length",
                                value = label(BROWSE_RUNTIMES, runtime, "Any"),
                                active = runtime.isNotEmpty(),
                                focusRequester = filtersController.requesterFor(lengthIdx),
                                modifier = Modifier.tvLazyRowItem(filtersController, lengthIdx, totalFilterChips) { gridWasLast = false }
                            ) { openPicker = FilterKind.Runtime }
                        }
                        val langIdx = chipIdx++
                        item {
                            FilterChip(
                                name = "Language",
                                value = label(BROWSE_LANGS, language, "Any"),
                                active = language.isNotEmpty(),
                                focusRequester = filtersController.requesterFor(langIdx),
                                modifier = Modifier.tvLazyRowItem(filtersController, langIdx, totalFilterChips) { gridWasLast = false }
                            ) { openPicker = FilterKind.Language }
                        }
                        val listIdx = chipIdx++
                        item {
                            FilterChip(
                                name = "My List",
                                value = label(BROWSE_LISTS, listMode, "All"),
                                active = listMode != "both",
                                focusRequester = filtersController.requesterFor(listIdx),
                                modifier = Modifier.tvLazyRowItem(filtersController, listIdx, totalFilterChips) { gridWasLast = false }
                            ) { openPicker = FilterKind.List_ }
                        }
                        if (!isDefault()) {
                            val resetIdx = chipIdx++
                            item {
                                FilterChip(
                                    name = "Reset",
                                    value = "All",
                                    active = true,
                                    focusRequester = filtersController.requesterFor(resetIdx),
                                    modifier = Modifier.tvLazyRowItem(filtersController, resetIdx, totalFilterChips) { gridWasLast = false }
                                ) { resetFilters() }
                            }
                        }
                        val surpriseIdx = chipIdx++
                        item {
                            SurpriseChip(
                                rolling = rolling,
                                focusRequester = filtersController.requesterFor(surpriseIdx),
                                modifier = Modifier.tvLazyRowItem(filtersController, surpriseIdx, totalFilterChips) { gridWasLast = false }
                            ) { showSurprise = true }
                        }
                        val sortIdx = chipIdx
                        item {
                            FilterChip(
                                name = "Sort",
                                value = label(BROWSE_SORTS, sort, "Popular"),
                                active = sort != "popularity.desc",
                                menu = true,
                                focusRequester = filtersController.requesterFor(sortIdx),
                                modifier = Modifier.tvLazyRowItem(filtersController, sortIdx, totalFilterChips) { gridWasLast = false }
                            ) { openPicker = FilterKind.Sort }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Full-width Focused Title Spotlight Hero
                val shownHero = (focusedTitle ?: items.firstOrNull())?.let { vm.hoverDetailsFor(it) }
                CinemaPanel(
                    cornerRadius = cornerRadius,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(heroHeight)
                        .padding(horizontal = screenPadH)
                ) {
                    if (shownHero != null) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .weight(0.42f)
                                    .fillMaxHeight()
                                    .background(MediaHubColors.Elevated)
                            ) {
                                val backdropUrl = vm.api.imageUrl(
                                    shownHero.backdropPath ?: shownHero.posterPath,
                                    ArtworkSize.backdrop(420.dp, artDensity)
                                )
                                if (backdropUrl != null) {
                                    AsyncImage(
                                        model = rememberArtworkRequest(backdropUrl, StillTargetWidth, StillTargetHeight),
                                        contentDescription = shownHero.resolvedTitle,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.horizontalGradient(
                                                0.62f to Color.Transparent,
                                                1f to MediaHubColors.Surface
                                            )
                                        )
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .weight(0.58f)
                                    .fillMaxHeight()
                                    .padding(horizontal = 20.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = shownHero.resolvedTitle,
                                    color = MediaHubColors.TextPrimary,
                                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (shownHero.voteAverage > 0.0) {
                                        Text(
                                            text = "★ ${String.format("%.1f", shownHero.voteAverage)}",
                                            color = MediaHubColors.Success,
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (shownHero.year.isNotBlank()) {
                                        Text(
                                            text = shownHero.year,
                                            color = MediaHubColors.TextMuted,
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    hoverLength(shownHero)?.let { len ->
                                        Text(
                                            text = len,
                                            color = MediaHubColors.TextMuted,
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (shownHero.contentRating.isNotBlank()) TvMaturityTag(shownHero.contentRating)
                                    val genres = shownHero.genres.map { it.name }.ifEmpty { shownHero.homeGenreNames() }
                                    genres.take(3).forEach { g ->
                                        Text(
                                            text = g,
                                            color = MediaHubColors.TextMuted,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(MediaHubColors.ElevatedHigh)
                                                .border(1.dp, MediaHubColors.Border, RoundedCornerShape(5.dp))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                if (shownHero.overview.isNotBlank()) {
                                    Text(
                                        text = shownHero.overview,
                                        color = MediaHubColors.TextMuted,
                                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 16.sp),
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    } else {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = if (firstLoad) "Loading catalog…" else "Browse Library",
                                color = MediaHubColors.TextMuted,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Wide 6-column full-width poster grid below
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = screenPadH)
                ) {
                    when {
                        error != null && items.isEmpty() -> ErrorState(error.orEmpty()) {
                            firstLoad = true
                            loading = false
                            scope.launch { fetch(1, reset = true) }
                        }
                        firstLoad -> LoadingState("Loading catalog…")
                        items.isEmpty() -> EmptyState(
                            "No titles match these filters",
                            "Try a different genre, decade or vote count — or press Reset."
                        )
                        else -> {
                            val gm = gridMetrics(
                                availableWidth = maxWidth,
                                availableHeight = maxHeight,
                                horizontalPadding = 0.dp,
                                minColumns = metrics.safeGridColumns.takeIf { it > 0 } ?: 6
                            )
                            val cols = gm.columns
                            val gap = metrics.safeCardGap.dp.coerceAtLeast(6.dp)
                            val cardWidth = (gm.cardWidth * metrics.safeCardScale).coerceIn(72.dp, 180.dp)
                            val lastRow = ((items.size - 1).coerceAtLeast(0)) / cols

                            LazyVerticalGrid(
                                columns = GridCells.Fixed(cols),
                                state = topGridState,
                                contentPadding = PaddingValues(top = 6.dp, bottom = 36.dp),
                                horizontalArrangement = Arrangement.spacedBy(gap),
                                verticalArrangement = Arrangement.spacedBy(gap),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                gridItemsIndexed(
                                    items,
                                    key = { idx, item -> "bts-${item.mediaType}-${item.id}-$idx" }
                                ) { index, item ->
                                    val row = index / cols
                                    val col = index % cols
                                    PosterCard(
                                        item = item,
                                        imageUrl = vm.api.imageUrl(item.posterPath, "w500"),
                                        width = cardWidth,
                                        downloaded = "${item.mediaType}:${item.tmdbId.takeIf { it > 0 } ?: item.id}" in downloadedIds,
                                        page = CoverPage.Browse,
                                        focusRequester = topGridController.requesterFor(index),
                                        modifier = Modifier
                                            .blockDpadEdges(
                                                left = col == 0,
                                                right = col == cols - 1 || index >= items.lastIndex,
                                                down = row >= lastRow
                                            )
                                            .focusProperties { up = FocusRequester.Cancel }
                                            .onPreviewKeyEvent { event ->
                                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                                when (val move = resolveStrictGridMove(index, items.size, cols, event.key)) {
                                                    is GridMoveResult.Action -> when (move.action) {
                                                        GridKeyAction.EdgeUp -> { focusBench(); true }
                                                        GridKeyAction.EdgeLeft, GridKeyAction.Stay -> true
                                                    }
                                                    is GridMoveResult.MoveTo -> {
                                                        val targetRow = move.index / cols
                                                        topGridController.focusTarget(
                                                            scope = scope,
                                                            targetLayoutIndex = move.index,
                                                            isTopRow = targetRow == 0,
                                                            isBottomRow = targetRow >= lastRow
                                                        )
                                                        true
                                                    }
                                                    null -> false
                                                }
                                            }
                                            .onFocusChanged { focus ->
                                                if (focus.isFocused) {
                                                    gridWasLast = true
                                                    focusedTitle = item
                                                    vm.prefetchHoverDetails(item)
                                                    topGridController.noteFocused(index, row == 0, row >= lastRow, scope)
                                                    if (hasMore && !loading && index >= items.size - 10) {
                                                        scope.launch { fetch(page + 1, reset = false) }
                                                    }
                                                }
                                            },
                                        onClick = { onOpenItem(item, "browse") },
                                        onLongClick = { onItemMenu(item) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        else -> Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 72.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = screenPadH),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Browse",
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.headlineLarge,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                CountPill(
                    text = when {
                        firstLoad -> "Loading…"
                        items.isEmpty() -> "No titles"
                        else -> "${items.size}${if (hasMore) "+" else ""} titles"
                    }
                )
                if (activeCount > 0) {
                    CountPill(
                        text = "$activeCount filter${if (activeCount == 1) "" else "s"} active",
                        accent = true
                    )
                }
                Spacer(Modifier.weight(1f))
            }

            Spacer(Modifier.height(10.dp))

            // Horizontal LazyRow keeps every filter crisp even when Reset appears
            // or multi-select genre counts grow.
            LazyRow(
                state = filtersListState,
                contentPadding = PaddingValues(horizontal = screenPadH),
                modifier = Modifier
                    .fillMaxWidth()
                    .upToNavBar(onNavigateUp)
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                            if (items.isNotEmpty()) gridRestoreTick++
                            true
                        } else {
                            false
                        }
                    },
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                var chipIdx = 0
                val genreIdx = chipIdx++
                item {
                    FilterChip(
                        name = "Genre",
                        value = genreChipLabel(genre),
                        active = genre.isNotEmpty(),
                        focusRequester = filtersController.requesterFor(genreIdx),
                        modifier = Modifier.tvLazyRowItem(
                            controller = filtersController,
                            index = genreIdx,
                            totalCount = totalFilterChips,
                            onFocused = { gridWasLast = false }
                        )
                    ) { openPicker = FilterKind.Genre }
                }
                val typeIdx = chipIdx++
                item {
                    FilterChip(
                        name = "Type",
                        value = label(BROWSE_TYPES, type, "All"),
                        active = type != "",
                        modifier = Modifier.tvLazyRowItem(
                            controller = filtersController,
                            index = typeIdx,
                            totalCount = totalFilterChips,
                            onFocused = { gridWasLast = false }
                        ),
                        focusRequester = filtersController.requesterFor(typeIdx)
                    ) { openPicker = FilterKind.Type }
                }
                val yearIdx = chipIdx++
                item {
                    FilterChip(
                        name = "Year",
                        value = label(BROWSE_DECADES, decade, "Any"),
                        active = decade.isNotEmpty(),
                        modifier = Modifier.tvLazyRowItem(
                            controller = filtersController,
                            index = yearIdx,
                            totalCount = totalFilterChips,
                            onFocused = { gridWasLast = false }
                        ),
                        focusRequester = filtersController.requesterFor(yearIdx)
                    ) { openPicker = FilterKind.Decade }
                }
                val votesIdx = chipIdx++
                item {
                    FilterChip(
                        name = "Votes",
                        value = label(BROWSE_VOTES, votes, "100+"),
                        active = votes != "100",
                        modifier = Modifier.tvLazyRowItem(
                            controller = filtersController,
                            index = votesIdx,
                            totalCount = totalFilterChips,
                            onFocused = { gridWasLast = false }
                        ),
                        focusRequester = filtersController.requesterFor(votesIdx)
                    ) { openPicker = FilterKind.Votes }
                }
                val ratingIdx = chipIdx++
                item {
                    FilterChip(
                        name = "Rating",
                        value = label(BROWSE_RATINGS, rating, "Any"),
                        active = rating.isNotEmpty(),
                        modifier = Modifier.tvLazyRowItem(
                            controller = filtersController,
                            index = ratingIdx,
                            totalCount = totalFilterChips,
                            onFocused = { gridWasLast = false }
                        ),
                        focusRequester = filtersController.requesterFor(ratingIdx)
                    ) { openPicker = FilterKind.Rating }
                }
                val lengthIdx = chipIdx++
                item {
                    FilterChip(
                        name = "Length",
                        value = label(BROWSE_RUNTIMES, runtime, "Any"),
                        active = runtime.isNotEmpty(),
                        modifier = Modifier.tvLazyRowItem(
                            controller = filtersController,
                            index = lengthIdx,
                            totalCount = totalFilterChips,
                            onFocused = { gridWasLast = false }
                        ),
                        focusRequester = filtersController.requesterFor(lengthIdx)
                    ) { openPicker = FilterKind.Runtime }
                }
                val langIdx = chipIdx++
                item {
                    FilterChip(
                        name = "Language",
                        value = label(BROWSE_LANGS, language, "Any"),
                        active = language.isNotEmpty(),
                        modifier = Modifier.tvLazyRowItem(
                            controller = filtersController,
                            index = langIdx,
                            totalCount = totalFilterChips,
                            onFocused = { gridWasLast = false }
                        ),
                        focusRequester = filtersController.requesterFor(langIdx)
                    ) { openPicker = FilterKind.Language }
                }
                val listIdx = chipIdx++
                item {
                    FilterChip(
                        name = "My List",
                        value = label(BROWSE_LISTS, listMode, "All"),
                        active = listMode != "both",
                        modifier = Modifier.tvLazyRowItem(
                            controller = filtersController,
                            index = listIdx,
                            totalCount = totalFilterChips,
                            onFocused = { gridWasLast = false }
                        ),
                        focusRequester = filtersController.requesterFor(listIdx)
                    ) { openPicker = FilterKind.List_ }
                }
                if (!isDefault()) {
                    val resetIdx = chipIdx++
                    item {
                        FilterChip(
                            name = "Reset",
                            value = "All",
                            active = true,
                            modifier = Modifier.tvLazyRowItem(
                                controller = filtersController,
                                index = resetIdx,
                                totalCount = totalFilterChips,
                                onFocused = { gridWasLast = false }
                            ),
                            focusRequester = filtersController.requesterFor(resetIdx)
                        ) { resetFilters() }
                    }
                }
                val surpriseIdx = chipIdx++
                item {
                    SurpriseChip(
                        rolling = rolling,
                        modifier = Modifier.tvLazyRowItem(
                            controller = filtersController,
                            index = surpriseIdx,
                            totalCount = totalFilterChips,
                            onFocused = { gridWasLast = false }
                        ),
                        focusRequester = filtersController.requesterFor(surpriseIdx)
                    ) { showSurprise = true }
                }
                val sortIdx = chipIdx
                item {
                    FilterChip(
                        name = "Sort",
                        value = label(BROWSE_SORTS, sort, "Popular"),
                        active = sort != "popularity.desc",
                        modifier = Modifier.tvLazyRowItem(
                            controller = filtersController,
                            index = sortIdx,
                            totalCount = totalFilterChips,
                            onFocused = { gridWasLast = false }
                        ),
                        focusRequester = filtersController.requesterFor(sortIdx),
                        menu = true
                    ) { openPicker = FilterKind.Sort }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Box(modifier = Modifier.weight(1f)) {
            when {
                error != null && items.isEmpty() -> ErrorState(error.orEmpty()) {
                    firstLoad = true
                    loading = false
                    scope.launch { fetch(1, reset = true) }
                }
                firstLoad -> CatalogGrid(
                    items = emptyList(),
                    imageUrlFor = { vm.api.imageUrl(it.posterPath, "w500") },
                    backdropUrlFor = { vm.api.imageUrl(it.backdropPath ?: it.posterPath, ArtworkSize.backdrop(500.dp, artDensity)) },
                    onClick = {},
                    loading = true
                )
                items.isEmpty() -> EmptyState(
                    "No titles match these filters",
                    "Try a different genre, decade or vote count — or press Reset."
                )
                else -> AdaptiveCatalogContent(
                    layoutId = browseLayout,
                    items = items,
                    imageUrlFor = { vm.api.imageUrl(it.posterPath, "w500") },
                    backdropUrlFor = { vm.api.imageUrl(it.backdropPath ?: it.posterPath, ArtworkSize.backdrop(500.dp, artDensity)) },
                    onClick = { onOpenItem(it, "browse") },
                    onLongClick = onItemMenu,
                    page = CoverPage.Browse,
                    onFocusItem = { gridWasLast = true; vm.prefetchHoverDetails(it) },
                    resolveItem = vm::hoverDetailsFor,
                    downloadedIds = downloadedIds,
                    autoFocusFirst = false,
                    focusTick = gridRestoreTick,
                    onNearEnd = {
                        if (hasMore && !loading) {
                            scope.launch { fetch(page + 1, reset = false) }
                        }
                    },
                    // Up from the grid's top row returns to the filter bench;
                    // Up from the bench goes to the nav bar.
                    onNavigateUp = { focusBench() }
                )
            }
        }
    }
    }
    }
    }

    // Multi-select Genres ("Action or Comedy").
    if (openPicker == FilterKind.Genre) {
        val selectedSet = genre.split("|", ",").filter { it.isNotBlank() }.toSet()
        TvMultiPickerDialog(
            title = "Genres",
            options = BROWSE_GENRES
                .filter { it.value.isNotEmpty() }
                .map { PickerOption(it.value, it.label) },
            selected = selectedSet,
            onToggle = { id ->
                val next = if (id in selectedSet) selectedSet - id else selectedSet + id
                genre = next.joinToString("|")
            },
            onClear = { genre = "" },
            onDismiss = { openPicker = null }
        )
    }

    // Single-choice filters.
    val singleOptions: List<FilterOption>? = when (openPicker) {
        FilterKind.Type -> BROWSE_TYPES
        FilterKind.Sort -> BROWSE_SORTS
        FilterKind.Decade -> BROWSE_DECADES
        FilterKind.Votes -> BROWSE_VOTES
        FilterKind.Rating -> BROWSE_RATINGS
        FilterKind.Runtime -> BROWSE_RUNTIMES
        FilterKind.Language -> BROWSE_LANGS
        FilterKind.List_ -> BROWSE_LISTS
        else -> null
    }
    if (singleOptions != null) {
        val selected = when (openPicker) {
            FilterKind.Type -> type
            FilterKind.Sort -> sort
            FilterKind.Genre -> genre
            FilterKind.Decade -> decade
            FilterKind.Votes -> votes
            FilterKind.Rating -> rating
            FilterKind.Runtime -> runtime
            FilterKind.Language -> language
            else -> listMode
        }
        TvPickerDialog(
            title = when (openPicker) {
                FilterKind.Type -> "What do you want to browse?"
                FilterKind.Sort -> "Sort by"
                FilterKind.Genre -> "Genre"
                FilterKind.Decade -> "Release decade"
                FilterKind.Votes -> "Minimum votes"
                FilterKind.Rating -> "Minimum rating"
                FilterKind.Runtime -> "How long?"
                FilterKind.Language -> "Original language"
                else -> "My List"
            },
            options = singleOptions.map { PickerOption(it.value, it.label, it.detail) },
            selected = selected,
            onSelect = { value ->
                when (openPicker) {
                    FilterKind.Type -> type = value
                    FilterKind.Sort -> sort = value
                    FilterKind.Genre -> genre = value
                    FilterKind.Decade -> decade = value
                    FilterKind.Votes -> votes = value
                    FilterKind.Rating -> rating = value
                    FilterKind.Runtime -> runtime = value
                    FilterKind.Language -> language = value
                    else -> listMode = value
                }
            },
            onDismiss = { openPicker = null }
        )
    }

    if (showSurprise) {
        SurpriseDialog(
            initialType = when (type) {
                "movie", "tv" -> type
                else -> ""
            },
            initialGenre = genre,
            initialDecade = decade,
            onRoll = { t, g, d ->
                showSurprise = false
                surprise(t, g, d)
            },
            onDismiss = { showSurprise = false }
        )
    }
}

/**
 * A filter chip: the filter's name and the value it holds on one line, in a
 * low-radius box so the row reads as a bench of controls rather than a row of
 * pills. Accent-tinted when it is doing something.
 */
@Composable
private fun FilterChip(
    name: String,
    value: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    // A chevron marks a control that opens a menu (Sort) rather than one that
    // holds a value the viewer picks from a list.
    menu: Boolean = false,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 700f),
        label = "filterScale"
    )
    val shape = RoundedCornerShape(FilterChipCorner)
    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                shadowElevation = if (focused) 14f else 0f
                ambientShadowColor = Color.White
                spotShadowColor = Color.White
                this.shape = shape
            }
            .clip(shape)
            .background(
                when {
                    focused -> MediaHubColors.FocusFill
                    active -> MediaHubColors.ElevatedHigh
                    else -> MediaHubColors.Elevated
                }
            )
            .border(
                1.dp,
                when {
                    focused -> MediaHubColors.FocusFill
                    active -> MediaHubColors.BorderStrong
                    else -> MediaHubColors.Border
                },
                shape
            )
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onClick = onClick
            )
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = name.uppercase(),
            color = if (focused) MediaHubColors.TextDim else MediaHubColors.TextDim,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, letterSpacing = 0.6.sp),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            color = when {
                focused -> MediaHubColors.Background
                else -> MediaHubColors.TextPrimary
            },
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (menu) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = if (focused) MediaHubColors.Background else MediaHubColors.TextDim,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

/**
 * The Surprise action as a chip of the same shape as the filters, so it sits on
 * the row as one of them instead of looking like a button that wandered in from
 * elsewhere. Accent-filled so it still reads as the one thing on the row that
 * does something rather than filters.
 */
@Composable
private fun SurpriseChip(
    rolling: Boolean,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 700f),
        label = "surpriseScale"
    )
    val shape = RoundedCornerShape(FilterChipCorner)
    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                shadowElevation = if (focused) 14f else 0f
                ambientShadowColor = Color.White
                spotShadowColor = Color.White
                this.shape = shape
            }
            .clip(shape)
            .background(if (focused) MediaHubColors.FocusFill else MediaHubColors.Accent)
            .tvClickable(
                enabled = !rolling,
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onClick = onClick
            )
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Casino,
            contentDescription = null,
            tint = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = if (rolling) "Rolling…" else "Surprise me",
            color = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SurpriseDialog(
    initialType: String,
    initialGenre: String,
    initialDecade: String,
    onRoll: (String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var type by remember { mutableStateOf(initialType) }
    var genre by remember { mutableStateOf(initialGenre) }
    var decade by remember { mutableStateOf(initialDecade) }
    val rollFocus = remember { FocusRequester() }
    val typeOptions = SURPRISE_TYPES
    val genreOptions = BROWSE_GENRES
    val decadeOptions = BROWSE_DECADES

    TvDialogShell(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .widthIn(min = 460.dp, max = 660.dp)
                .cinemaPanel(cornerRadius = TvDimens.RadiusLarge, shadow = 24f)
                .padding(horizontal = 26.dp, vertical = 22.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(42.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(100.dp))
                    .background(MediaHubColors.Accent)
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Surprise me",
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.headlineMedium
            )
            Text(
                text = "Roll the dice on something that fits. Narrow it down first if you like.",
                modifier = Modifier.padding(top = 4.dp),
                color = MediaHubColors.TextMuted,
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(14.dp))

            SurpriseChipRow("Type", typeOptions, type, isTopRow = true) { type = it }
            Spacer(Modifier.height(12.dp))
            SurpriseChipRow("Genre", genreOptions, genre) { genre = it }
            Spacer(Modifier.height(12.dp))
            SurpriseChipRow("Year", decadeOptions, decade) { decade = it }

            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvButton(
                    text = "Roll the dice",
                    icon = Icons.Rounded.Casino,
                    style = TvButtonStyle.Primary,
                    focusRequester = rollFocus,
                    modifier = Modifier.strictRowEdges(0, 2, blockDown = true),
                    onClick = { onRoll(type, genre, decade) }
                )
                TvButton(
                    text = "Cancel",
                    style = TvButtonStyle.Secondary,
                    modifier = Modifier.strictRowEdges(1, 2, blockDown = true),
                    onClick = onDismiss
                )
            }
        }
    }
    RequestFocusOnAppear(rollFocus)
}

@Composable
private fun SurpriseChipRow(
    label: String,
    options: List<FilterOption>,
    selected: String,
    isTopRow: Boolean = false,
    onSelect: (String) -> Unit
) {
    val listState = rememberLazyListState()
    val controller = rememberTvLazyRowController(listState)
    Column {
        Text(
            text = label.uppercase(),
            color = MediaHubColors.TextDim,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
        )
        Spacer(Modifier.height(6.dp))
        LazyRow(
            state = listState,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            itemsIndexed(options) { index, option ->
                TvChip(
                    text = option.label,
                    selected = option.value == selected,
                    focusRequester = controller.requesterFor(index),
                    modifier = Modifier.tvLazyRowItem(
                        controller = controller,
                        index = index,
                        totalCount = options.size,
                        blockUp = isTopRow
                    ),
                    onClick = { onSelect(option.value) }
                )
            }
        }
    }
}
