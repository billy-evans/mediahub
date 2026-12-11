package local.mediahub.tv.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.core.PersonDto
import local.mediahub.tv.core.StudioDto
import local.mediahub.tv.core.TvDesignMetricsDto
import local.mediahub.tv.ui.AppViewModel
import local.mediahub.tv.ui.components.ArtworkSize
import local.mediahub.tv.ui.components.CatalogGrid
import local.mediahub.tv.ui.components.CinemaPanel
import local.mediahub.tv.ui.components.CountPill
import local.mediahub.tv.ui.components.CoverPage
import local.mediahub.tv.ui.components.DetailPreviewPanel
import local.mediahub.tv.ui.components.GridKeyAction
import local.mediahub.tv.ui.components.GridMoveResult
import local.mediahub.tv.ui.components.PosterCard
import local.mediahub.tv.ui.components.PosterTargetHeight
import local.mediahub.tv.ui.components.PosterTargetWidth
import local.mediahub.tv.ui.components.SearchTile
import local.mediahub.tv.ui.components.SearchTileGrid
import local.mediahub.tv.ui.components.StillTargetHeight
import local.mediahub.tv.ui.components.StillTargetWidth
import local.mediahub.tv.ui.components.TvChip
import local.mediahub.tv.ui.components.TvLazyRowController
import local.mediahub.tv.ui.components.TvMaturityTag
import local.mediahub.tv.ui.components.animatedBorder
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.clipToShape
import local.mediahub.tv.ui.components.currentDesignMetrics
import local.mediahub.tv.ui.components.gridMetrics
import local.mediahub.tv.ui.components.rememberArtworkRequest
import local.mediahub.tv.ui.components.rememberRowContainer
import local.mediahub.tv.ui.components.rememberRowItem
import local.mediahub.tv.ui.components.rememberTvLazyColumnController
import local.mediahub.tv.ui.components.rememberTvLazyGridController
import local.mediahub.tv.ui.components.rememberTvLazyRowController
import local.mediahub.tv.ui.components.resolveStrictGridMove
import local.mediahub.tv.ui.components.strictRowEdges
import local.mediahub.tv.ui.components.tvClickable
import local.mediahub.tv.ui.components.tvLazyRowItem
import local.mediahub.tv.ui.homeGenreNames
import local.mediahub.tv.ui.hoverLength
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.Motion
import local.mediahub.tv.ui.theme.TvDimens

internal data class SearchLayoutState(
    val layoutId: String,
    val query: String,
    val editing: Boolean,
    val mode: SearchMode,
    val typing: Boolean,
    val searched: Boolean,
    val loading: Boolean,
    val loadingMore: Boolean,
    val error: String?,
    val shownTitles: List<MediaItemDto>,
    val people: List<PersonDto>,
    val studios: List<StudioDto>,
    val suggestions: List<String>,
    val heading: String,
    val downloadedIds: Set<String>,
    val gridResetTick: Int,
    val gridRestoreTick: Int,
    val fieldFocus: FocusRequester,
    val gridFocus: FocusRequester,
    val modeFocuses: List<FocusRequester>,
    val suggestionsController: TvLazyRowController
)

internal data class SearchLayoutCallbacks(
    val onQueryChange: (String) -> Unit,
    val onEditingChange: (Boolean) -> Unit,
    val onSelectMode: (SearchMode) -> Unit,
    val onSuggestionClick: (String) -> Unit,
    val onOpenItem: (MediaItemDto) -> Unit,
    val onItemMenu: (MediaItemDto) -> Unit,
    val onOpenPerson: (PersonDto) -> Unit,
    val onOpenStudio: (StudioDto) -> Unit,
    val onTitleFocused: (MediaItemDto) -> Unit,
    val onTileFocused: () -> Unit,
    val onSearchBarFocused: () -> Unit,
    val onModesFocused: () -> Unit,
    val onSuggestionsFocused: () -> Unit,
    val onLoadMore: () -> Unit,
    val onNavigateUpFromPage: () -> Unit,
    val onFocusSearchBarFromResults: () -> Unit
)

@Composable
internal fun AdaptiveSearchLayout(
    vm: AppViewModel,
    state: SearchLayoutState,
    callbacks: SearchLayoutCallbacks
) {
    val metrics = currentDesignMetrics("searchLayout")
    when (state.layoutId) {
        "search-classic" -> ClassicSearchLayout(vm, state, callbacks, metrics)
        "search-cinema-split" -> CinemaSplitSearchLayout(vm, state, callbacks, metrics)
        "search-top-banner" -> TopBannerSearchLayout(vm, state, callbacks, metrics)
        "search-sidebar-studio" -> SidebarStudioSearchLayout(vm, state, callbacks, metrics)
        "search-landscape-list" -> LandscapeListSearchLayout(vm, state, callbacks, metrics)
        "search-spotlight-filmstrip" -> SpotlightFilmstripSearchLayout(vm, state, callbacks, metrics)
        else -> FullDossierSearchLayout(vm, state, callbacks, metrics)
    }
}

/* ----------------------------------------------------------- 1. Full Dossier (Default: 58/42 full-height right panel) */

@Composable
private fun FullDossierSearchLayout(
    vm: AppViewModel,
    state: SearchLayoutState,
    callbacks: SearchLayoutCallbacks,
    metrics: TvDesignMetricsDto
) {
    val artDensity = LocalDensity.current.density
    val screenPadH = metrics.safeScreenPaddingH.dp
    val panelRatio = metrics.safePreviewPanelRatio.coerceIn(0.24f, 0.62f)
    val leftWeight = (1f - panelRatio).coerceAtLeast(0.35f)
    val sectionGap = (metrics.safeSectionSpacing * 0.6f).dp.coerceAtLeast(4.dp)
    val scope = rememberCoroutineScope()

    var focusedTitle by remember(state.gridResetTick, state.shownTitles.firstOrNull()?.id) {
        mutableStateOf(state.shownTitles.firstOrNull())
    }
    var focusedPerson by remember(state.mode, state.people.firstOrNull()?.id) {
        mutableStateOf(state.people.firstOrNull())
    }
    var focusedStudio by remember(state.mode, state.studios.firstOrNull()?.id) {
        mutableStateOf(state.studios.firstOrNull())
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                start = screenPadH,
                end = screenPadH,
                top = 72.dp,
                bottom = 20.dp
            ),
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Left ~58% column: Search header + input + modes + suggestions + results grid
        Column(modifier = Modifier.weight(leftWeight).fillMaxHeight()) {
            SearchHeaderRow(state = state)
            Spacer(Modifier.height(sectionGap))
            SearchQueryField(
                state = state,
                callbacks = callbacks,
                modifier = Modifier.fillMaxWidth().height(42.dp),
                onDown = {
                    runCatching { state.modeFocuses[state.mode.ordinal].requestFocus() }
                }
            )
            Spacer(Modifier.height(8.dp))
            SearchModesBar(
                state = state,
                callbacks = callbacks,
                onUp = { runCatching { state.fieldFocus.requestFocus() } },
                onDown = {
                    if (state.suggestions.isNotEmpty()) {
                        state.suggestionsController.focusRemembered(scope, state.suggestions.size)
                    } else {
                        runCatching { state.gridFocus.requestFocus() }
                    }
                }
            )
            if (state.suggestions.isNotEmpty()) {
                SearchSuggestionsStrip(
                    state = state,
                    callbacks = callbacks,
                    onUp = { runCatching { state.modeFocuses[state.mode.ordinal].requestFocus() } },
                    onDown = { runCatching { state.gridFocus.requestFocus() } }
                )
            }
            Spacer(Modifier.height(sectionGap))
            SearchSectionHeading(state.heading)
            Spacer(Modifier.height(6.dp))

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                SearchResultsGridContent(
                    vm = vm,
                    state = state,
                    callbacks = callbacks,
                    metrics = metrics,
                    defaultMinCols = 4,
                    onTitleSelected = { focusedTitle = it },
                    onPersonSelected = { focusedPerson = it },
                    onStudioSelected = { focusedStudio = it },
                    onNavigateUp = callbacks.onFocusSearchBarFromResults
                )
            }
        }

        // Right ~42% FULL-HEIGHT Dossier Panel (from top 72.dp all the way to bottom!)
        Box(
            modifier = Modifier
                .weight(panelRatio)
                .fillMaxHeight()
        ) {
            SearchRightDossierPanel(
                vm = vm,
                state = state,
                focusedTitle = focusedTitle,
                focusedPerson = focusedPerson,
                focusedStudio = focusedStudio,
                panelRatio = panelRatio,
                artDensity = artDensity,
                metrics = metrics
            )
        }
    }
}

/* ----------------------------------------------------------- 2. Cinema Split (Single compact top row + 55/45 split) */

@Composable
private fun CinemaSplitSearchLayout(
    vm: AppViewModel,
    state: SearchLayoutState,
    callbacks: SearchLayoutCallbacks,
    metrics: TvDesignMetricsDto
) {
    val artDensity = LocalDensity.current.density
    val screenPadH = metrics.safeScreenPaddingH.dp
    val panelRatio = metrics.safePreviewPanelRatio.coerceIn(0.28f, 0.62f)
    val leftWeight = (1f - panelRatio).coerceAtLeast(0.35f)
    val scope = rememberCoroutineScope()

    var focusedTitle by remember(state.gridResetTick, state.shownTitles.firstOrNull()?.id) {
        mutableStateOf(state.shownTitles.firstOrNull())
    }
    var focusedPerson by remember(state.mode, state.people.firstOrNull()?.id) {
        mutableStateOf(state.people.firstOrNull())
    }
    var focusedStudio by remember(state.mode, state.studios.firstOrNull()?.id) {
        mutableStateOf(state.studios.firstOrNull())
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 72.dp, bottom = 18.dp)
    ) {
        // Single sleek horizontal top row: "Search" + Search input + 3 Mode chips
        CompactSingleRowSearchHeader(
            state = state,
            callbacks = callbacks,
            screenPadH = screenPadH,
            onDown = {
                if (state.suggestions.isNotEmpty()) {
                    state.suggestionsController.focusRemembered(scope, state.suggestions.size)
                } else {
                    runCatching { state.gridFocus.requestFocus() }
                }
            }
        )

        if (state.suggestions.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Box(modifier = Modifier.padding(horizontal = screenPadH)) {
                SearchSuggestionsStrip(
                    state = state,
                    callbacks = callbacks,
                    onUp = { runCatching { state.fieldFocus.requestFocus() } },
                    onDown = { runCatching { state.gridFocus.requestFocus() } }
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Box(modifier = Modifier.padding(horizontal = screenPadH)) {
            SearchSectionHeading(state.heading)
        }
        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = screenPadH),
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Box(modifier = Modifier.weight(leftWeight).fillMaxHeight()) {
                SearchResultsGridContent(
                    vm = vm,
                    state = state,
                    callbacks = callbacks,
                    metrics = metrics,
                    defaultMinCols = 4,
                    onTitleSelected = { focusedTitle = it },
                    onPersonSelected = { focusedPerson = it },
                    onStudioSelected = { focusedStudio = it },
                    onNavigateUp = {
                        if (state.suggestions.isNotEmpty()) {
                            state.suggestionsController.focusRemembered(scope, state.suggestions.size)
                        } else {
                            runCatching { state.fieldFocus.requestFocus() }
                        }
                    }
                )
            }
            Box(modifier = Modifier.weight(panelRatio).fillMaxHeight()) {
                SearchRightDossierPanel(
                    vm = vm,
                    state = state,
                    focusedTitle = focusedTitle,
                    focusedPerson = focusedPerson,
                    focusedStudio = focusedStudio,
                    panelRatio = panelRatio,
                    artDensity = artDensity,
                    metrics = metrics
                )
            }
        }
    }
}

/* ----------------------------------------------------------- 3. Top Banner (Full-width spotlight + 6-col grid) */

@Composable
private fun TopBannerSearchLayout(
    vm: AppViewModel,
    state: SearchLayoutState,
    callbacks: SearchLayoutCallbacks,
    metrics: TvDesignMetricsDto
) {
    val artDensity = LocalDensity.current.density
    val screenPadH = metrics.safeScreenPaddingH.dp
    val scope = rememberCoroutineScope()
    val cornerRadius = metrics.safeCardCornerRadius.dp.coerceAtLeast(8.dp)
    val bannerHeight = (168f * metrics.safeHeaderHeightScale).dp.coerceIn(116.dp, 240.dp)

    var focusedTitle by remember(state.gridResetTick, state.shownTitles.firstOrNull()?.id) {
        mutableStateOf(state.shownTitles.firstOrNull())
    }
    var focusedPerson by remember(state.mode, state.people.firstOrNull()?.id) {
        mutableStateOf(state.people.firstOrNull())
    }
    var focusedStudio by remember(state.mode, state.studios.firstOrNull()?.id) {
        mutableStateOf(state.studios.firstOrNull())
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 72.dp, bottom = 14.dp)
    ) {
        CompactSingleRowSearchHeader(
            state = state,
            callbacks = callbacks,
            screenPadH = screenPadH,
            onDown = {
                if (state.suggestions.isNotEmpty()) {
                    state.suggestionsController.focusRemembered(scope, state.suggestions.size)
                } else {
                    runCatching { state.gridFocus.requestFocus() }
                }
            }
        )

        if (state.suggestions.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Box(modifier = Modifier.padding(horizontal = screenPadH)) {
                SearchSuggestionsStrip(
                    state = state,
                    callbacks = callbacks,
                    onUp = { runCatching { state.fieldFocus.requestFocus() } },
                    onDown = { runCatching { state.gridFocus.requestFocus() } }
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // Full-width spacious horizontal Details Spotlight Banner
        CinemaPanel(
            cornerRadius = cornerRadius,
            modifier = Modifier
                .fillMaxWidth()
                .height(bannerHeight)
                .padding(horizontal = screenPadH)
        ) {
            when (state.mode) {
                SearchMode.Titles -> {
                    val resolved = focusedTitle?.let { vm.hoverDetailsFor(it) }
                    if (resolved != null) {
                        HorizontalTitleBannerBody(
                            item = resolved,
                            backdropUrl = vm.api.imageUrl(
                                resolved.backdropPath ?: resolved.posterPath,
                                ArtworkSize.backdrop(420.dp, artDensity)
                            ),
                            textScale = metrics.safeTextScale
                        )
                    } else {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = state.heading,
                                color = MediaHubColors.TextMuted,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                SearchMode.CastCrew -> {
                    HorizontalEntityBannerBody(
                        title = focusedPerson?.name ?: "Cast & Crew",
                        subtitle = focusedPerson?.knownFor?.replaceFirstChar { it.uppercase() } ?: "Select a person below",
                        imageUrl = focusedPerson?.let { vm.api.imageUrl(it.profilePath, "w300") },
                        round = true,
                        plate = false
                    )
                }
                SearchMode.Studios -> {
                    HorizontalEntityBannerBody(
                        title = focusedStudio?.name ?: "Studios & Networks",
                        subtitle = focusedStudio?.kind?.replaceFirstChar { it.uppercase() } ?: "Select a studio below",
                        imageUrl = focusedStudio?.let { vm.api.imageUrl(it.logoPath, "w300") },
                        round = false,
                        plate = true
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Box(modifier = Modifier.padding(horizontal = screenPadH)) {
            SearchSectionHeading(state.heading)
        }
        Spacer(Modifier.height(4.dp))

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = screenPadH)
        ) {
            SearchResultsGridContent(
                vm = vm,
                state = state,
                callbacks = callbacks,
                metrics = metrics,
                defaultMinCols = 6,
                onTitleSelected = { focusedTitle = it },
                onPersonSelected = { focusedPerson = it },
                onStudioSelected = { focusedStudio = it },
                onNavigateUp = {
                    if (state.suggestions.isNotEmpty()) {
                        state.suggestionsController.focusRemembered(scope, state.suggestions.size)
                    } else {
                        runCatching { state.fieldFocus.requestFocus() }
                    }
                }
            )
        }
    }
}

/* ----------------------------------------------------------- 4. Sidebar Studio (Left 250dp sidebar + middle grid + right dossier) */

@Composable
private fun SidebarStudioSearchLayout(
    vm: AppViewModel,
    state: SearchLayoutState,
    callbacks: SearchLayoutCallbacks,
    metrics: TvDesignMetricsDto
) {
    val artDensity = LocalDensity.current.density
    val screenPadH = metrics.safeScreenPaddingH.dp
    val panelRatio = metrics.safePreviewPanelRatio.coerceIn(0.24f, 0.50f)
    val cornerRadius = metrics.safeCardCornerRadius.dp.coerceAtLeast(8.dp)
    val suggestionsListState = rememberLazyListState()
    val suggestionsColController = rememberTvLazyColumnController(suggestionsListState)

    var focusedTitle by remember(state.gridResetTick, state.shownTitles.firstOrNull()?.id) {
        mutableStateOf(state.shownTitles.firstOrNull())
    }
    var focusedPerson by remember(state.mode, state.people.firstOrNull()?.id) {
        mutableStateOf(state.people.firstOrNull())
    }
    var focusedStudio by remember(state.mode, state.studios.firstOrNull()?.id) {
        mutableStateOf(state.studios.firstOrNull())
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                start = screenPadH,
                end = screenPadH,
                top = 72.dp,
                bottom = 20.dp
            ),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Left vertical Search Sidebar (~248 dp)
        CinemaPanel(
            cornerRadius = cornerRadius,
            modifier = Modifier
                .width(248.dp)
                .fillMaxHeight()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Search",
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    CountPill(
                        text = when {
                            state.typing -> "Query"
                            state.mode == SearchMode.Titles -> "Catalog"
                            state.mode == SearchMode.CastCrew -> "Cast"
                            else -> "Studios"
                        }
                    )
                }

                SearchQueryField(
                    state = state,
                    callbacks = callbacks,
                    modifier = Modifier.fillMaxWidth().height(42.dp),
                    onDown = { runCatching { state.modeFocuses[0].requestFocus() } },
                    onRight = { runCatching { state.gridFocus.requestFocus() } }
                )

                Text(
                    text = "SEARCH IN",
                    color = MediaHubColors.TextDim,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SearchMode.entries.forEachIndexed { index, option ->
                        TvChip(
                            text = option.label,
                            selected = option == state.mode,
                            focusRequester = state.modeFocuses[index],
                            modifier = Modifier
                                .fillMaxWidth()
                                .blockDpadEdges(
                                    left = true,
                                    down = index == SearchMode.entries.lastIndex && state.suggestions.isEmpty()
                                )
                                .onFocusChanged { if (it.isFocused) callbacks.onModesFocused() }
                                .onPreviewKeyEvent { event ->
                                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when (event.key) {
                                        Key.DirectionUp -> {
                                            if (index == 0) runCatching { state.fieldFocus.requestFocus() }
                                            else runCatching { state.modeFocuses[index - 1].requestFocus() }
                                            true
                                        }
                                        Key.DirectionDown -> {
                                            if (index < SearchMode.entries.lastIndex) {
                                                runCatching { state.modeFocuses[index + 1].requestFocus() }
                                            } else if (state.suggestions.isNotEmpty()) {
                                                runCatching { suggestionsColController.requesterFor(0).requestFocus() }
                                            }
                                            true
                                        }
                                        Key.DirectionRight -> {
                                            runCatching { state.gridFocus.requestFocus() }
                                            true
                                        }
                                        else -> false
                                    }
                                },
                            onClick = { callbacks.onSelectMode(option) }
                        )
                    }
                }

                if (state.suggestions.isNotEmpty()) {
                    Text(
                        text = "QUICK PICKS",
                        color = MediaHubColors.TextDim,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    val scope = rememberCoroutineScope()
                    LazyColumn(
                        state = suggestionsListState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        itemsIndexed(state.suggestions) { idx, suggestion ->
                            TvChip(
                                text = suggestion,
                                selected = state.query.equals(suggestion, ignoreCase = true),
                                focusRequester = suggestionsColController.requesterFor(idx),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .blockDpadEdges(left = true, down = idx == state.suggestions.lastIndex)
                                    .onFocusChanged { focus ->
                                        if (focus.isFocused) {
                                            callbacks.onSuggestionsFocused()
                                            suggestionsColController.noteFocused(
                                                layoutIndex = idx,
                                                isTopItem = idx == 0,
                                                isBottomItem = idx == state.suggestions.lastIndex,
                                                scope = scope
                                            )
                                        }
                                    }
                                    .onPreviewKeyEvent { event ->
                                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                        when (event.key) {
                                            Key.DirectionUp -> if (idx == 0) {
                                                runCatching { state.modeFocuses.last().requestFocus() }
                                                true
                                            } else false
                                            Key.DirectionRight -> {
                                                runCatching { state.gridFocus.requestFocus() }
                                                true
                                            }
                                            else -> false
                                        }
                                    },
                                onClick = { callbacks.onSuggestionClick(suggestion) }
                            )
                        }
                    }
                }
            }
        }

        // Middle results grid
        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
            SearchSectionHeading(state.heading)
            Spacer(Modifier.height(6.dp))
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                SearchResultsGridContent(
                    vm = vm,
                    state = state,
                    callbacks = callbacks,
                    metrics = metrics,
                    defaultMinCols = 3,
                    onTitleSelected = { focusedTitle = it },
                    onPersonSelected = { focusedPerson = it },
                    onStudioSelected = { focusedStudio = it },
                    onNavigateUp = callbacks.onNavigateUpFromPage,
                    onNavigateLeftFromCol0 = {
                        runCatching { state.modeFocuses[state.mode.ordinal].requestFocus() }
                    }
                )
            }
        }

        // Right full-height spacious Details Panel
        val rightWidth = (330f * (panelRatio / 0.42f)).dp.coerceIn(240.dp, 440.dp)
        Box(modifier = Modifier.width(rightWidth).fillMaxHeight()) {
            SearchRightDossierPanel(
                vm = vm,
                state = state,
                focusedTitle = focusedTitle,
                focusedPerson = focusedPerson,
                focusedStudio = focusedStudio,
                panelRatio = panelRatio,
                artDensity = artDensity,
                metrics = metrics
            )
        }
    }
}

/* ----------------------------------------------------------- 5. Landscape List (Full-width rich horizontal rows) */

@Composable
private fun LandscapeListSearchLayout(
    vm: AppViewModel,
    state: SearchLayoutState,
    callbacks: SearchLayoutCallbacks,
    metrics: TvDesignMetricsDto
) {
    val artDensity = LocalDensity.current.density
    val screenPadH = metrics.safeScreenPaddingH.dp
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val colController = rememberTvLazyColumnController(listState)

    LaunchedEffect(state.gridRestoreTick) {
        if (state.gridRestoreTick > 0) {
            colController.focusRemembered(scope)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 72.dp, bottom = 18.dp)
    ) {
        CompactSingleRowSearchHeader(
            state = state,
            callbacks = callbacks,
            screenPadH = screenPadH,
            onDown = {
                if (state.suggestions.isNotEmpty()) {
                    state.suggestionsController.focusRemembered(scope, state.suggestions.size)
                } else {
                    runCatching { state.gridFocus.requestFocus() }
                }
            }
        )

        if (state.suggestions.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Box(modifier = Modifier.padding(horizontal = screenPadH)) {
                SearchSuggestionsStrip(
                    state = state,
                    callbacks = callbacks,
                    onUp = { runCatching { state.fieldFocus.requestFocus() } },
                    onDown = { runCatching { state.gridFocus.requestFocus() } }
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Box(modifier = Modifier.padding(horizontal = screenPadH)) {
            SearchSectionHeading(state.heading)
        }
        Spacer(Modifier.height(6.dp))

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.error != null -> CenteredSearchMessage(state.error, isError = true)
                state.loading && currentResultCount(state) == 0 -> LoadingState("Searching…")
                state.typing && currentResultCount(state) == 0 ->
                    CenteredSearchMessage("Nothing found for \"${state.query.trim()}\"")
                state.mode == SearchMode.CastCrew -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = screenPadH, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(metrics.safeCardGap.dp)
                    ) {
                        itemsIndexed(state.people, key = { i, p -> "lp-${p.id}:$i" }) { idx, person ->
                            val req = if (idx == 0) state.gridFocus else colController.requesterFor(idx)
                            EntityLandscapeRow(
                                title = person.name,
                                subtitle = person.knownFor.replaceFirstChar { it.uppercase() },
                                badge = "CAST & CREW",
                                imageUrl = vm.api.imageUrl(person.profilePath, "w300"),
                                round = true,
                                plate = false,
                                cornerRadius = metrics.safeCardCornerRadius.dp.coerceAtLeast(8.dp),
                                focusRequester = req,
                                isTop = idx == 0,
                                isLast = idx == state.people.lastIndex,
                                onUpAtTop = callbacks.onFocusSearchBarFromResults,
                                onFocused = {
                                    callbacks.onTileFocused()
                                    colController.noteFocused(idx, idx == 0, idx == state.people.lastIndex, scope)
                                },
                                onClick = { callbacks.onOpenPerson(person) }
                            )
                        }
                    }
                }
                state.mode == SearchMode.Studios -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = screenPadH, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(metrics.safeCardGap.dp)
                    ) {
                        itemsIndexed(state.studios, key = { i, st -> "ls-${st.kind}-${st.id}:$i" }) { idx, studio ->
                            val req = if (idx == 0) state.gridFocus else colController.requesterFor(idx)
                            EntityLandscapeRow(
                                title = studio.name,
                                subtitle = "Browse catalog from ${studio.name}",
                                badge = studio.kind.uppercase(),
                                imageUrl = vm.api.imageUrl(studio.logoPath, "w300"),
                                round = false,
                                plate = true,
                                cornerRadius = metrics.safeCardCornerRadius.dp.coerceAtLeast(8.dp),
                                focusRequester = req,
                                isTop = idx == 0,
                                isLast = idx == state.studios.lastIndex,
                                onUpAtTop = callbacks.onFocusSearchBarFromResults,
                                onFocused = {
                                    callbacks.onTileFocused()
                                    colController.noteFocused(idx, idx == 0, idx == state.studios.lastIndex, scope)
                                },
                                onClick = { callbacks.onOpenStudio(studio) }
                            )
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = screenPadH, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(metrics.safeCardGap.dp)
                    ) {
                        itemsIndexed(
                            state.shownTitles,
                            key = { i, item -> "lt-${item.mediaType}-${item.id}:$i" }
                        ) { idx, raw ->
                            val item = vm.hoverDetailsFor(raw)
                            val isDownloaded = "${raw.mediaType}:${raw.tmdbId.takeIf { it > 0 } ?: raw.id}" in state.downloadedIds
                            val req = if (idx == 0) state.gridFocus else colController.requesterFor(idx)
                            TitleLandscapeRow(
                                item = item,
                                backdropUrl = vm.api.imageUrl(
                                    item.backdropPath ?: item.posterPath,
                                    ArtworkSize.backdrop(220.dp, artDensity)
                                ),
                                downloaded = isDownloaded,
                                metrics = metrics,
                                focusRequester = req,
                                isTop = idx == 0,
                                isLast = idx == state.shownTitles.lastIndex,
                                onUpAtTop = callbacks.onFocusSearchBarFromResults,
                                onFocused = {
                                    callbacks.onTitleFocused(raw)
                                    colController.noteFocused(idx, idx == 0, idx == state.shownTitles.lastIndex, scope)
                                    if (state.typing && idx >= state.shownTitles.size - 8) callbacks.onLoadMore()
                                },
                                onClick = { callbacks.onOpenItem(raw) },
                                onLongClick = { callbacks.onItemMenu(raw) }
                            )
                        }
                    }
                }
            }
        }
    }
}

/* ----------------------------------------------------------- 6. Spotlight Filmstrip (Top Hero + Bottom Horizontal Rail) */

@Composable
private fun SpotlightFilmstripSearchLayout(
    vm: AppViewModel,
    state: SearchLayoutState,
    callbacks: SearchLayoutCallbacks,
    metrics: TvDesignMetricsDto
) {
    val artDensity = LocalDensity.current.density
    val screenPadH = metrics.safeScreenPaddingH.dp
    val scope = rememberCoroutineScope()
    val railState = rememberLazyListState()
    val railController = rememberTvLazyRowController(railState)
    val cornerRadius = metrics.safeCardCornerRadius.dp.coerceAtLeast(8.dp)

    var focusedTitle by remember(state.gridResetTick, state.shownTitles.firstOrNull()?.id) {
        mutableStateOf(state.shownTitles.firstOrNull())
    }
    var focusedPerson by remember(state.mode, state.people.firstOrNull()?.id) {
        mutableStateOf(state.people.firstOrNull())
    }
    var focusedStudio by remember(state.mode, state.studios.firstOrNull()?.id) {
        mutableStateOf(state.studios.firstOrNull())
    }

    LaunchedEffect(state.gridResetTick) {
        if (state.shownTitles.isNotEmpty()) {
            railController.reset(0)
            runCatching { railState.scrollToItem(0, 0) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 72.dp, bottom = 16.dp)
    ) {
        CompactSingleRowSearchHeader(
            state = state,
            callbacks = callbacks,
            screenPadH = screenPadH,
            onDown = {
                if (state.suggestions.isNotEmpty()) {
                    state.suggestionsController.focusRemembered(scope, state.suggestions.size)
                } else {
                    runCatching { state.gridFocus.requestFocus() }
                }
            }
        )

        if (state.suggestions.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Box(modifier = Modifier.padding(horizontal = screenPadH)) {
                SearchSuggestionsStrip(
                    state = state,
                    callbacks = callbacks,
                    onUp = { runCatching { state.fieldFocus.requestFocus() } },
                    onDown = { runCatching { state.gridFocus.requestFocus() } }
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Upper half: Large Hero Spotlight for the currently focused result
        CinemaPanel(
            cornerRadius = cornerRadius,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = screenPadH)
        ) {
            when {
                state.error != null -> CenteredSearchMessage(state.error, isError = true)
                state.loading && currentResultCount(state) == 0 -> LoadingState("Searching…")
                state.typing && currentResultCount(state) == 0 ->
                    CenteredSearchMessage("Nothing found for \"${state.query.trim()}\"")
                state.mode == SearchMode.Titles -> {
                    val resolved = focusedTitle?.let { vm.hoverDetailsFor(it) }
                    if (resolved != null) {
                        HorizontalTitleBannerBody(
                            item = resolved,
                            backdropUrl = vm.api.imageUrl(
                                resolved.backdropPath ?: resolved.posterPath,
                                ArtworkSize.billboard(artDensity)
                            ),
                            textScale = metrics.safeTextScale,
                            maxSynopsisLines = 6
                        )
                    }
                }
                state.mode == SearchMode.CastCrew -> {
                    HorizontalEntityBannerBody(
                        title = focusedPerson?.name ?: "Cast & Crew",
                        subtitle = focusedPerson?.knownFor?.replaceFirstChar { it.uppercase() } ?: "",
                        imageUrl = focusedPerson?.let { vm.api.imageUrl(it.profilePath, "w300") },
                        round = true,
                        plate = false
                    )
                }
                state.mode == SearchMode.Studios -> {
                    HorizontalEntityBannerBody(
                        title = focusedStudio?.name ?: "Studios",
                        subtitle = focusedStudio?.kind?.replaceFirstChar { it.uppercase() } ?: "",
                        imageUrl = focusedStudio?.let { vm.api.imageUrl(it.logoPath, "w300") },
                        round = false,
                        plate = true
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Box(modifier = Modifier.padding(horizontal = screenPadH)) {
            SearchSectionHeading(state.heading)
        }
        Spacer(Modifier.height(6.dp))

        // Bottom horizontal filmstrip rail (TvLazyRowController + exact screenPadH edges)
        val railGap = metrics.safeCardGap.dp.coerceAtLeast(8.dp)
        val cardWidth = (108f * metrics.safeCardScale).dp.coerceIn(82.dp, 160.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height((cardWidth.value * 1.5f + 46f).dp)
        ) {
            when (state.mode) {
                SearchMode.Titles -> if (state.shownTitles.isNotEmpty()) {
                    LazyRow(
                        state = railState,
                        contentPadding = PaddingValues(horizontal = screenPadH),
                        horizontalArrangement = Arrangement.spacedBy(railGap),
                        modifier = Modifier
                            .fillMaxSize()
                            .onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                                    callbacks.onFocusSearchBarFromResults()
                                    true
                                } else false
                            }
                    ) {
                        itemsIndexed(
                            state.shownTitles,
                            key = { i, item -> "sf-${item.mediaType}-${item.id}:$i" }
                        ) { index, item ->
                            val req = if (index == 0) state.gridFocus else railController.requesterFor(index)
                            PosterCard(
                                item = item,
                                imageUrl = vm.api.imageUrl(item.posterPath, ArtworkSize.poster(cardWidth, artDensity)),
                                width = cardWidth,
                                downloaded = "${item.mediaType}:${item.tmdbId.takeIf { it > 0 } ?: item.id}" in state.downloadedIds,
                                page = CoverPage.Search,
                                focusRequester = req,
                                modifier = Modifier.tvLazyRowItem(
                                    controller = railController,
                                    index = index,
                                    totalCount = state.shownTitles.size,
                                    blockDown = true,
                                    onFocused = {
                                        focusedTitle = item
                                        callbacks.onTitleFocused(item)
                                        if (state.typing && index >= state.shownTitles.size - 6) callbacks.onLoadMore()
                                    }
                                ),
                                onClick = { callbacks.onOpenItem(item) },
                                onLongClick = { callbacks.onItemMenu(item) }
                            )
                        }
                    }
                }
                SearchMode.CastCrew -> if (state.people.isNotEmpty()) {
                    LazyRow(
                        state = railState,
                        contentPadding = PaddingValues(horizontal = screenPadH),
                        horizontalArrangement = Arrangement.spacedBy(railGap),
                        modifier = Modifier
                            .fillMaxSize()
                            .onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                                    callbacks.onFocusSearchBarFromResults()
                                    true
                                } else false
                            }
                    ) {
                        itemsIndexed(state.people, key = { i, p -> "sfp-${p.id}:$i" }) { index, person ->
                            val req = if (index == 0) state.gridFocus else railController.requesterFor(index)
                            FilmstripEntityTile(
                                title = person.name,
                                subtitle = person.knownFor.replaceFirstChar { it.uppercase() },
                                imageUrl = vm.api.imageUrl(person.profilePath, "w300"),
                                round = true,
                                plate = false,
                                width = cardWidth,
                                focusRequester = req,
                                modifier = Modifier.tvLazyRowItem(
                                    controller = railController,
                                    index = index,
                                    totalCount = state.people.size,
                                    blockDown = true,
                                    onFocused = {
                                        focusedPerson = person
                                        callbacks.onTileFocused()
                                    }
                                ),
                                onClick = { callbacks.onOpenPerson(person) }
                            )
                        }
                    }
                }
                SearchMode.Studios -> if (state.studios.isNotEmpty()) {
                    LazyRow(
                        state = railState,
                        contentPadding = PaddingValues(horizontal = screenPadH),
                        horizontalArrangement = Arrangement.spacedBy(railGap),
                        modifier = Modifier
                            .fillMaxSize()
                            .onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                                    callbacks.onFocusSearchBarFromResults()
                                    true
                                } else false
                            }
                    ) {
                        itemsIndexed(state.studios, key = { i, s -> "sfs-${s.kind}-${s.id}:$i" }) { index, studio ->
                            val req = if (index == 0) state.gridFocus else railController.requesterFor(index)
                            FilmstripEntityTile(
                                title = studio.name,
                                subtitle = studio.kind.replaceFirstChar { it.uppercase() },
                                imageUrl = vm.api.imageUrl(studio.logoPath, "w300"),
                                round = false,
                                plate = true,
                                width = cardWidth,
                                focusRequester = req,
                                modifier = Modifier.tvLazyRowItem(
                                    controller = railController,
                                    index = index,
                                    totalCount = state.studios.size,
                                    blockDown = true,
                                    onFocused = {
                                        focusedStudio = studio
                                        callbacks.onTileFocused()
                                    }
                                ),
                                onClick = { callbacks.onOpenStudio(studio) }
                            )
                        }
                    }
                }
            }
        }
    }
}

/* ----------------------------------------------------------- 7. Classic Search Layout */

@Composable
private fun ClassicSearchLayout(
    vm: AppViewModel,
    state: SearchLayoutState,
    callbacks: SearchLayoutCallbacks,
    metrics: TvDesignMetricsDto
) {
    val artDensity = LocalDensity.current.density
    val screenPadH = metrics.safeScreenPaddingH.dp
    val scope = rememberCoroutineScope()

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = screenPadH, end = screenPadH, top = 72.dp)
        ) {
            SearchHeaderRow(state = state)
            Spacer(Modifier.height(10.dp))

            SearchQueryField(
                state = state,
                callbacks = callbacks,
                modifier = Modifier.width(500.dp).height(44.dp),
                onDown = { runCatching { state.modeFocuses[state.mode.ordinal].requestFocus() } }
            )

            Spacer(Modifier.height(12.dp))

            SearchModesBar(
                state = state,
                callbacks = callbacks,
                onUp = { runCatching { state.fieldFocus.requestFocus() } },
                onDown = {
                    if (state.suggestions.isNotEmpty()) {
                        state.suggestionsController.focusRemembered(scope, state.suggestions.size)
                    } else {
                        runCatching { state.gridFocus.requestFocus() }
                    }
                }
            )

            if (state.suggestions.isNotEmpty()) {
                SearchSuggestionsStrip(
                    state = state,
                    callbacks = callbacks,
                    onUp = { runCatching { state.modeFocuses[state.mode.ordinal].requestFocus() } },
                    onDown = { runCatching { state.gridFocus.requestFocus() } }
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        when {
            state.mode == SearchMode.CastCrew -> ClassicPeopleResults(
                people = state.people,
                query = state.query.trim(),
                loading = state.loading,
                error = state.error,
                imageUrlFor = { vm.api.imageUrl(it.profilePath, "w300") },
                onOpen = callbacks.onOpenPerson,
                firstFocusRequester = state.gridFocus,
                onNavigateUp = callbacks.onFocusSearchBarFromResults,
                onFocusItem = callbacks.onTileFocused
            )

            state.mode == SearchMode.Studios -> ClassicStudioResults(
                studios = state.studios,
                query = state.query.trim(),
                loading = state.loading,
                error = state.error,
                imageUrlFor = { vm.api.imageUrl(it.logoPath, "w300") },
                onOpen = callbacks.onOpenStudio,
                firstFocusRequester = state.gridFocus,
                onNavigateUp = callbacks.onFocusSearchBarFromResults,
                onFocusItem = callbacks.onTileFocused
            )

            state.error != null -> Box(
                modifier = Modifier.fillMaxWidth().padding(top = 30.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    state.error,
                    color = MediaHubColors.Danger,
                    style = MaterialTheme.typography.bodyLarge
                )
            }

            state.loading && state.shownTitles.isEmpty() -> CatalogGrid(
                items = emptyList(),
                imageUrlFor = { vm.api.imageUrl(it.posterPath, "w500") },
                backdropUrlFor = { vm.api.imageUrl(it.backdropPath ?: it.posterPath, ArtworkSize.backdrop(500.dp, artDensity)) },
                onClick = {},
                downloadedIds = state.downloadedIds,
                page = CoverPage.Search,
                loading = true,
                previewPanelRatio = metrics.safePreviewPanelRatio,
                contentPadding = PaddingValues(
                    start = screenPadH,
                    end = 12.dp,
                    top = TvDimens.GridTopPadding,
                    bottom = 84.dp
                )
            )

            state.typing && state.shownTitles.isEmpty() -> Box(
                modifier = Modifier.fillMaxWidth().padding(top = 30.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Nothing found for \"${state.query.trim()}\"",
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodyLarge
                )
            }

            else -> Column(modifier = Modifier.weight(1f)) {
                Box(modifier = Modifier.padding(horizontal = screenPadH)) {
                    SearchSectionHeading(state.heading)
                }
                Spacer(Modifier.height(6.dp))
                CatalogGrid(
                    items = state.shownTitles,
                    imageUrlFor = { vm.api.imageUrl(it.posterPath, "w500") },
                    backdropUrlFor = { vm.api.imageUrl(it.backdropPath ?: it.posterPath, ArtworkSize.backdrop(500.dp, artDensity)) },
                    onClick = callbacks.onOpenItem,
                    onLongClick = callbacks.onItemMenu,
                    onFocusItem = callbacks.onTitleFocused,
                    resolveItem = vm::hoverDetailsFor,
                    downloadedIds = state.downloadedIds,
                    page = CoverPage.Search,
                    firstFocusRequester = state.gridFocus,
                    focusTick = state.gridRestoreTick,
                    previewPanelRatio = metrics.safePreviewPanelRatio,
                    contentPadding = PaddingValues(
                        start = screenPadH,
                        end = 12.dp,
                        top = TvDimens.GridTopPadding,
                        bottom = 84.dp
                    ),
                    resetKey = state.gridResetTick,
                    onNavigateUp = callbacks.onFocusSearchBarFromResults,
                    onNearEnd = { if (state.typing) callbacks.onLoadMore() }
                )
            }
        }
    }
}

/* ----------------------------------------------------------- Shared Search Building Blocks */

@Composable
private fun SearchHeaderRow(state: SearchLayoutState) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Search",
            color = MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.headlineLarge,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        CountPill(
            text = when {
                state.typing -> "Query"
                state.mode == SearchMode.Titles -> "Trending & catalog"
                state.mode == SearchMode.CastCrew -> "Cast & crew"
                else -> "Studios & networks"
            }
        )
    }
}

@Composable
private fun CompactSingleRowSearchHeader(
    state: SearchLayoutState,
    callbacks: SearchLayoutCallbacks,
    screenPadH: Dp,
    onDown: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = screenPadH),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Search",
            color = MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )

        SearchQueryField(
            state = state,
            callbacks = callbacks,
            modifier = Modifier.weight(1f).height(42.dp),
            onDown = onDown,
            onRight = { runCatching { state.modeFocuses[0].requestFocus() } }
        )

        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(TvDimens.RadiusPill))
                .background(MediaHubColors.Surface)
                .border(1.dp, MediaHubColors.Border, RoundedCornerShape(TvDimens.RadiusPill))
                .padding(horizontal = 5.dp, vertical = 4.dp)
                .rememberRowContainer("search-modes-inline")
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionUp -> {
                            callbacks.onNavigateUpFromPage()
                            true
                        }
                        Key.DirectionDown -> {
                            onDown()
                            true
                        }
                        else -> false
                    }
                },
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SearchMode.entries.forEachIndexed { index, option ->
                TvChip(
                    text = option.label,
                    selected = option == state.mode,
                    focusRequester = state.modeFocuses[index],
                    modifier = Modifier
                        .blockDpadEdges(right = index == SearchMode.entries.lastIndex)
                        .rememberRowItem("search-modes-inline", index)
                        .onFocusChanged { if (it.isFocused) callbacks.onModesFocused() }
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown &&
                                event.key == Key.DirectionLeft &&
                                index == 0
                            ) {
                                runCatching { state.fieldFocus.requestFocus() }
                                true
                            } else false
                        },
                    onClick = { callbacks.onSelectMode(option) }
                )
            }
        }
    }
}

@Composable
private fun SearchQueryField(
    state: SearchLayoutState,
    callbacks: SearchLayoutCallbacks,
    modifier: Modifier = Modifier,
    onDown: () -> Unit,
    onRight: (() -> Unit)? = null
) {
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value = state.query,
        onValueChange = callbacks.onQueryChange,
        readOnly = !state.editing,
        textStyle = MaterialTheme.typography.bodyLarge,
        placeholder = {
            Text(
                when (state.mode) {
                    SearchMode.Titles -> "Search films and series"
                    SearchMode.CastCrew -> "Search cast and crew"
                    SearchMode.Studios -> "Search studios and networks"
                },
                color = MediaHubColors.TextDim,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        },
        leadingIcon = {
            Icon(
                Icons.Rounded.Search,
                contentDescription = null,
                tint = if (state.editing) MediaHubColors.Accent else MediaHubColors.TextMuted,
                modifier = Modifier.size(18.dp)
            )
        },
        trailingIcon = {
            if (state.query.isNotEmpty()) {
                Icon(
                    Icons.Rounded.Clear,
                    contentDescription = null,
                    tint = MediaHubColors.TextMuted,
                    modifier = Modifier.size(18.dp)
                )
            } else if (!state.editing) {
                CountPill(
                    text = "OK to type",
                    modifier = Modifier.padding(end = 6.dp)
                )
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(TvDimens.RadiusPill),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = MediaHubColors.TextPrimary,
            unfocusedTextColor = MediaHubColors.TextPrimary,
            focusedBorderColor = MediaHubColors.TextPrimary,
            unfocusedBorderColor = MediaHubColors.Border,
            cursorColor = MediaHubColors.Accent,
            focusedContainerColor = MediaHubColors.Elevated,
            unfocusedContainerColor = MediaHubColors.Elevated
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(
            onSearch = {
                keyboard?.hide()
                callbacks.onEditingChange(false)
                runCatching { state.gridFocus.requestFocus() }
            }
        ),
        modifier = modifier
            .focusRequester(state.fieldFocus)
            .blockDpadEdges(left = !state.editing, right = !state.editing && onRight == null)
            .onFocusChanged { if (it.isFocused) callbacks.onSearchBarFocused() }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionUp -> {
                        keyboard?.hide()
                        callbacks.onEditingChange(false)
                        callbacks.onNavigateUpFromPage()
                        true
                    }
                    Key.DirectionDown -> {
                        keyboard?.hide()
                        callbacks.onEditingChange(false)
                        onDown()
                        true
                    }
                    Key.DirectionRight -> if (!state.editing && onRight != null) {
                        onRight()
                        true
                    } else false
                    Key.DirectionCenter, Key.Enter -> {
                        if (!state.editing) {
                            callbacks.onEditingChange(true)
                            true
                        } else false
                    }
                    else -> false
                }
            }
    )
}

@Composable
private fun SearchModesBar(
    state: SearchLayoutState,
    callbacks: SearchLayoutCallbacks,
    onUp: () -> Unit,
    onDown: () -> Unit
) {
    Row(
        modifier = Modifier
            .padding(bottom = 8.dp)
            .clip(RoundedCornerShape(TvDimens.RadiusPill))
            .background(MediaHubColors.Surface)
            .border(1.dp, MediaHubColors.Border, RoundedCornerShape(TvDimens.RadiusPill))
            .padding(horizontal = 5.dp, vertical = 4.dp)
            .rememberRowContainer("search-modes")
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) false
                else when (event.key) {
                    Key.DirectionUp -> { onUp(); true }
                    Key.DirectionDown -> { onDown(); true }
                    else -> false
                }
            },
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        SearchMode.entries.forEachIndexed { index, option ->
            TvChip(
                text = option.label,
                selected = option == state.mode,
                focusRequester = state.modeFocuses[index],
                modifier = Modifier
                    .strictRowEdges(index = index, count = SearchMode.entries.size)
                    .rememberRowItem("search-modes", index)
                    .onFocusChanged { if (it.isFocused) callbacks.onModesFocused() },
                onClick = { callbacks.onSelectMode(option) }
            )
        }
    }
}

@Composable
private fun SearchSuggestionsStrip(
    state: SearchLayoutState,
    callbacks: SearchLayoutCallbacks,
    onUp: () -> Unit,
    onDown: () -> Unit
) {
    LazyRow(
        state = state.suggestionsController.listState,
        contentPadding = PaddingValues(0.dp),
        modifier = Modifier
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) false
                else when (event.key) {
                    Key.DirectionUp -> { onUp(); true }
                    Key.DirectionDown -> { onDown(); true }
                    else -> false
                }
            },
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        itemsIndexed(state.suggestions) { index, suggestion ->
            TvChip(
                text = suggestion,
                selected = state.query.equals(suggestion, ignoreCase = true),
                focusRequester = state.suggestionsController.requesterFor(index),
                modifier = Modifier.tvLazyRowItem(
                    controller = state.suggestionsController,
                    index = index,
                    totalCount = state.suggestions.size,
                    onFocused = callbacks.onSuggestionsFocused
                ),
                onClick = { callbacks.onSuggestionClick(suggestion) }
            )
        }
    }
}

@Composable
private fun SearchSectionHeading(heading: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(14.dp)
                .clip(RoundedCornerShape(100.dp))
                .background(MediaHubColors.Accent)
        )
        Text(
            text = heading,
            color = MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SearchResultsGridContent(
    vm: AppViewModel,
    state: SearchLayoutState,
    callbacks: SearchLayoutCallbacks,
    metrics: TvDesignMetricsDto,
    defaultMinCols: Int,
    onTitleSelected: (MediaItemDto) -> Unit,
    onPersonSelected: (PersonDto) -> Unit,
    onStudioSelected: (StudioDto) -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateLeftFromCol0: (() -> Unit)? = null
) {
    val artDensity = LocalDensity.current.density
    val minCols = metrics.safeGridColumns.takeIf { it > 0 } ?: defaultMinCols

    when {
        state.error != null -> CenteredSearchMessage(state.error, isError = true)
        state.loading && currentResultCount(state) == 0 -> LoadingState("Searching…")
        state.typing && currentResultCount(state) == 0 ->
            CenteredSearchMessage("Nothing found for \"${state.query.trim()}\"")

        state.mode == SearchMode.CastCrew -> {
            val tiles = remember(state.people) {
                state.people.map { p ->
                    SearchTile(
                        key = "p-${p.id}",
                        title = p.name,
                        subtitle = p.knownFor.replaceFirstChar { it.uppercase() },
                        imageUrl = vm.api.imageUrl(p.profilePath, "w300"),
                        round = true
                    )
                }
            }
            CompactSearchEntityGrid(
                tiles = tiles,
                firstFocusRequester = state.gridFocus,
                minColumns = minCols,
                cardGap = metrics.safeCardGap.dp,
                onFocusTile = { tile ->
                    callbacks.onTileFocused()
                    state.people.firstOrNull { "p-${it.id}" == tile.key }?.let(onPersonSelected)
                },
                onOpenTile = { tile ->
                    state.people.firstOrNull { "p-${it.id}" == tile.key }?.let(callbacks.onOpenPerson)
                },
                onNavigateUp = onNavigateUp,
                onNavigateLeftFromCol0 = onNavigateLeftFromCol0
            )
        }

        state.mode == SearchMode.Studios -> {
            val tiles = remember(state.studios) {
                state.studios.map { st ->
                    SearchTile(
                        key = "s-${st.kind}-${st.id}",
                        title = st.name,
                        subtitle = st.kind.replaceFirstChar { it.uppercase() },
                        imageUrl = vm.api.imageUrl(st.logoPath, "w300"),
                        round = false,
                        plate = true
                    )
                }
            }
            CompactSearchEntityGrid(
                tiles = tiles,
                firstFocusRequester = state.gridFocus,
                minColumns = minCols,
                cardGap = metrics.safeCardGap.dp,
                onFocusTile = { tile ->
                    callbacks.onTileFocused()
                    state.studios.firstOrNull { "s-${it.kind}-${it.id}" == tile.key }?.let(onStudioSelected)
                },
                onOpenTile = { tile ->
                    state.studios.firstOrNull { "s-${it.kind}-${it.id}" == tile.key }?.let(callbacks.onOpenStudio)
                },
                onNavigateUp = onNavigateUp,
                onNavigateLeftFromCol0 = onNavigateLeftFromCol0
            )
        }

        else -> {
            val gridState = rememberLazyGridState()
            val controller = rememberTvLazyGridController(gridState)
            val scope = rememberCoroutineScope()

            LaunchedEffect(state.gridResetTick) {
                if (state.shownTitles.isNotEmpty()) {
                    runCatching { gridState.scrollToItem(0, 0) }
                }
            }
            LaunchedEffect(state.gridRestoreTick) {
                if (state.gridRestoreTick > 0 && state.shownTitles.isNotEmpty()) {
                    controller.focusRemembered(scope)
                }
            }

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val gm = gridMetrics(
                    availableWidth = maxWidth,
                    availableHeight = maxHeight,
                    horizontalPadding = 0.dp,
                    minColumns = minCols
                )
                val cols = gm.columns
                val cardGap = metrics.safeCardGap.dp.coerceAtLeast(6.dp)
                val lastRow = ((state.shownTitles.size - 1).coerceAtLeast(0)) / cols

                LazyVerticalGrid(
                    columns = GridCells.Fixed(cols),
                    state = gridState,
                    contentPadding = PaddingValues(top = 6.dp, bottom = 36.dp),
                    horizontalArrangement = Arrangement.spacedBy(cardGap),
                    verticalArrangement = Arrangement.spacedBy(cardGap),
                    modifier = Modifier.fillMaxSize()
                ) {
                    gridItemsIndexed(
                        state.shownTitles,
                        key = { idx, item -> "sg-${item.mediaType}-${item.id}-$idx" }
                    ) { index, item ->
                        val row = index / cols
                        val col = index % cols
                        val req = if (index == 0) state.gridFocus else controller.requesterFor(index)
                        PosterCard(
                            item = item,
                            imageUrl = vm.api.imageUrl(
                                item.posterPath,
                                ArtworkSize.poster(gm.cardWidth, artDensity)
                            ),
                            width = gm.cardWidth,
                            downloaded = "${item.mediaType}:${item.tmdbId.takeIf { it > 0 } ?: item.id}" in state.downloadedIds,
                            page = CoverPage.Search,
                            focusRequester = req,
                            modifier = Modifier
                                .blockDpadEdges(
                                    left = col == 0 && onNavigateLeftFromCol0 == null,
                                    right = col == cols - 1 || index >= state.shownTitles.lastIndex,
                                    down = row >= lastRow
                                )
                                .focusProperties { up = FocusRequester.Cancel }
                                .onPreviewKeyEvent { event ->
                                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when (val move = resolveStrictGridMove(index, state.shownTitles.size, cols, event.key)) {
                                        is GridMoveResult.Action -> when (move.action) {
                                            GridKeyAction.EdgeUp -> {
                                                onNavigateUp()
                                                true
                                            }
                                            GridKeyAction.EdgeLeft -> {
                                                onNavigateLeftFromCol0?.invoke()
                                                true
                                            }
                                            GridKeyAction.Stay -> true
                                        }
                                        is GridMoveResult.MoveTo -> {
                                            val targetRow = move.index / cols
                                            if (move.index == 0) {
                                                runCatching { state.gridFocus.requestFocus() }
                                                controller.centerItem(0, isTopRow = true, isBottomRow = lastRow == 0, scope = scope)
                                            } else {
                                                controller.focusTarget(
                                                    scope = scope,
                                                    targetLayoutIndex = move.index,
                                                    isTopRow = targetRow == 0,
                                                    isBottomRow = targetRow >= lastRow
                                                )
                                            }
                                            true
                                        }
                                        null -> false
                                    }
                                }
                                .onFocusChanged { focus ->
                                    if (focus.isFocused) {
                                        onTitleSelected(item)
                                        callbacks.onTitleFocused(item)
                                        controller.noteFocused(
                                            layoutIndex = index,
                                            isTopRow = row == 0,
                                            isBottomRow = row >= lastRow,
                                            scope = scope
                                        )
                                        if (state.typing && index >= state.shownTitles.size - 10) {
                                            callbacks.onLoadMore()
                                        }
                                    }
                                },
                            onClick = { callbacks.onOpenItem(item) },
                            onLongClick = { callbacks.onItemMenu(item) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun CompactSearchEntityGrid(
    tiles: List<SearchTile>,
    firstFocusRequester: FocusRequester,
    minColumns: Int,
    cardGap: Dp,
    onFocusTile: (SearchTile) -> Unit,
    onOpenTile: (SearchTile) -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateLeftFromCol0: (() -> Unit)? = null
) {
    val gridState = rememberLazyGridState()
    val controller = rememberTvLazyGridController(gridState)
    val scope = rememberCoroutineScope()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val gm = gridMetrics(
            availableWidth = maxWidth,
            availableHeight = maxHeight,
            horizontalPadding = 0.dp,
            minColumns = minColumns
        )
        val cols = gm.columns
        val lastRow = ((tiles.size - 1).coerceAtLeast(0)) / cols

        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            state = gridState,
            contentPadding = PaddingValues(top = 6.dp, bottom = 36.dp),
            horizontalArrangement = Arrangement.spacedBy(cardGap.coerceAtLeast(6.dp)),
            verticalArrangement = Arrangement.spacedBy(cardGap.coerceAtLeast(6.dp)),
            modifier = Modifier.fillMaxSize()
        ) {
            gridItemsIndexed(tiles, key = { _, t -> t.key }) { index, tile ->
                var isFocused by remember { mutableStateOf(false) }
                val row = index / cols
                val col = index % cols
                val req = if (index == 0) firstFocusRequester else controller.requesterFor(index)
                val ringShape = if (tile.round) CircleShape else RoundedCornerShape(TvDimens.Radius)

                Column(
                    modifier = Modifier
                        .width(gm.cardWidth)
                        .clip(RoundedCornerShape(TvDimens.Radius))
                        .blockDpadEdges(
                            left = col == 0 && onNavigateLeftFromCol0 == null,
                            right = col == cols - 1 || index == tiles.lastIndex,
                            down = row >= lastRow
                        )
                        .focusProperties { up = FocusRequester.Cancel }
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (val move = resolveStrictGridMove(index, tiles.size, cols, event.key)) {
                                is GridMoveResult.Action -> when (move.action) {
                                    GridKeyAction.EdgeUp -> { onNavigateUp(); true }
                                    GridKeyAction.EdgeLeft -> { onNavigateLeftFromCol0?.invoke(); true }
                                    GridKeyAction.Stay -> true
                                }
                                is GridMoveResult.MoveTo -> {
                                    val targetRow = move.index / cols
                                    if (move.index == 0) {
                                        runCatching { firstFocusRequester.requestFocus() }
                                        controller.centerItem(0, isTopRow = true, isBottomRow = lastRow == 0, scope = scope)
                                    } else {
                                        controller.focusTarget(
                                            scope = scope,
                                            targetLayoutIndex = move.index,
                                            isTopRow = targetRow == 0,
                                            isBottomRow = targetRow >= lastRow
                                        )
                                    }
                                    true
                                }
                                null -> false
                            }
                        }
                        .tvClickable(
                            focusRequester = req,
                            onFocusChanged = {
                                isFocused = it
                                if (it) {
                                    onFocusTile(tile)
                                    controller.noteFocused(index, row == 0, row >= lastRow, scope)
                                }
                            },
                            onClick = { onOpenTile(tile) }
                        )
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(TvDimens.PosterAspect)
                            .clip(ringShape)
                            .background(if (tile.plate) MediaHubColors.TextMuted else MediaHubColors.Elevated)
                            .border(
                                if (isFocused) 2.dp else 1.dp,
                                if (isFocused) MediaHubColors.FocusRing else MediaHubColors.Border,
                                ringShape
                            )
                    ) {
                        val url = tile.imageUrl
                        if (url != null) {
                            AsyncImage(
                                model = url,
                                contentDescription = tile.title,
                                contentScale = if (tile.plate) ContentScale.Fit else ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().then(
                                    if (tile.plate) Modifier.padding(8.dp) else Modifier
                                )
                            )
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    text = tile.title.take(1),
                                    color = MediaHubColors.TextDim,
                                    style = MaterialTheme.typography.headlineMedium,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = tile.title,
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (tile.subtitle.isNotBlank()) {
                        Text(
                            text = tile.subtitle,
                            color = MediaHubColors.TextDim,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchRightDossierPanel(
    vm: AppViewModel,
    state: SearchLayoutState,
    focusedTitle: MediaItemDto?,
    focusedPerson: PersonDto?,
    focusedStudio: StudioDto?,
    panelRatio: Float,
    artDensity: Float,
    metrics: TvDesignMetricsDto
) {
    val cornerRadius = metrics.safeCardCornerRadius.dp.coerceAtLeast(8.dp)
    when (state.mode) {
        SearchMode.Titles -> {
            val resolved = focusedTitle?.let { vm.hoverDetailsFor(it) }
            DetailPreviewPanel(
                item = resolved,
                backdropUrl = resolved?.let {
                    vm.api.imageUrl(it.backdropPath ?: it.posterPath, ArtworkSize.backdrop(500.dp, artDensity))
                },
                panelRatio = panelRatio,
                cornerRadius = cornerRadius,
                topPadding = 0.dp,
                bottomPadding = 0.dp
            )
        }
        SearchMode.CastCrew -> {
            EntityDossierPanel(
                title = focusedPerson?.name,
                subtitle = focusedPerson?.knownFor?.replaceFirstChar { it.uppercase() },
                badge = "CAST & CREW",
                imageUrl = focusedPerson?.let { vm.api.imageUrl(it.profilePath, "w500") },
                round = true,
                plate = false,
                cornerRadius = cornerRadius
            )
        }
        SearchMode.Studios -> {
            EntityDossierPanel(
                title = focusedStudio?.name,
                subtitle = focusedStudio?.kind?.replaceFirstChar { it.uppercase() },
                badge = "STUDIO / NETWORK",
                imageUrl = focusedStudio?.let { vm.api.imageUrl(it.logoPath, "w500") },
                round = false,
                plate = true,
                cornerRadius = cornerRadius
            )
        }
    }
}

@Composable
private fun EntityDossierPanel(
    title: String?,
    subtitle: String?,
    badge: String,
    imageUrl: String?,
    round: Boolean,
    plate: Boolean,
    cornerRadius: Dp
) {
    CinemaPanel(
        cornerRadius = cornerRadius,
        modifier = Modifier.fillMaxSize()
    ) {
        if (title == null) {
            Spacer(Modifier.fillMaxSize())
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                val shape = if (round) CircleShape else RoundedCornerShape(cornerRadius)
                Box(
                    modifier = Modifier
                        .size(164.dp)
                        .clipToShape(shape)
                        .background(if (plate) MediaHubColors.TextMuted else MediaHubColors.Elevated)
                        .border(1.dp, MediaHubColors.Border, shape),
                    contentAlignment = Alignment.Center
                ) {
                    if (imageUrl != null) {
                        AsyncImage(
                            model = imageUrl,
                            contentDescription = title,
                            contentScale = if (plate) ContentScale.Fit else ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().then(if (plate) Modifier.padding(14.dp) else Modifier)
                        )
                    } else {
                        Text(
                            text = title.take(1),
                            color = MediaHubColors.TextDim,
                            style = MaterialTheme.typography.displaySmall,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                CountPill(text = badge, accent = true)
                Spacer(Modifier.height(10.dp))
                Text(
                    text = title,
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.headlineMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = subtitle,
                        color = MediaHubColors.TextMuted,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "Press OK to view full catalog",
                    color = MediaHubColors.TextDim,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun HorizontalTitleBannerBody(
    item: MediaItemDto,
    backdropUrl: String?,
    textScale: Float = 1f,
    maxSynopsisLines: Int = 4
) {
    Row(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(0.42f)
                .fillMaxHeight()
                .background(MediaHubColors.Elevated)
        ) {
            if (backdropUrl != null) {
                AsyncImage(
                    model = rememberArtworkRequest(backdropUrl, StillTargetWidth, StillTargetHeight),
                    contentDescription = item.resolvedTitle,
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
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(
                text = item.resolvedTitle,
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = (22f * textScale).sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val rating = item.voteAverage.takeIf { it > 0 } ?: item.weightedRating?.takeIf { it > 0 }
                if (rating != null && rating > 0) {
                    SearchBadge(
                        text = "★ ${String.format("%.1f", rating)}",
                        bg = MediaHubColors.Success.copy(alpha = 0.16f),
                        fg = MediaHubColors.Success,
                        border = MediaHubColors.Success.copy(alpha = 0.45f)
                    )
                }
                if (item.year.isNotBlank()) {
                    SearchBadge(text = item.year, bg = MediaHubColors.Elevated, fg = MediaHubColors.TextMuted)
                }
                hoverLength(item)?.let { len ->
                    SearchBadge(text = len, bg = MediaHubColors.Elevated, fg = MediaHubColors.TextMuted)
                }
                if (item.contentRating.isNotBlank()) TvMaturityTag(item.contentRating)
                val genres = item.genres.map { it.name }.ifEmpty { item.homeGenreNames() }
                genres.take(3).forEach { g ->
                    SearchBadge(text = g, bg = MediaHubColors.ElevatedHigh, fg = MediaHubColors.TextPrimary)
                }
            }

            if (item.overview.isNotBlank()) {
                Text(
                    text = item.overview,
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = (12.5f * textScale).sp,
                        lineHeight = (16.5f * textScale).sp
                    ),
                    maxLines = maxSynopsisLines,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.weight(1f))
            Text(
                text = "Press OK to open  ·  Hold OK for menu",
                color = MediaHubColors.TextDim,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HorizontalEntityBannerBody(
    title: String,
    subtitle: String,
    imageUrl: String?,
    round: Boolean,
    plate: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        val shape = if (round) CircleShape else RoundedCornerShape(TvDimens.RadiusLarge)
        Box(
            modifier = Modifier
                .size(116.dp)
                .clipToShape(shape)
                .background(if (plate) MediaHubColors.TextMuted else MediaHubColors.Elevated)
                .border(1.dp, MediaHubColors.Border, shape),
            contentAlignment = Alignment.Center
        ) {
            if (imageUrl != null) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = title,
                    contentScale = if (plate) ContentScale.Fit else ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().then(if (plate) Modifier.padding(10.dp) else Modifier)
                )
            } else {
                Text(
                    text = title.take(1),
                    color = MediaHubColors.TextDim,
                    style = MaterialTheme.typography.headlineLarge,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = title,
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.headlineMedium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "Press OK to open filmography & catalog",
                color = MediaHubColors.TextDim,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TitleLandscapeRow(
    item: MediaItemDto,
    backdropUrl: String?,
    downloaded: Boolean,
    metrics: TvDesignMetricsDto,
    focusRequester: FocusRequester,
    isTop: Boolean,
    isLast: Boolean,
    onUpAtTop: () -> Unit,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(metrics.safeCardCornerRadius.dp.coerceAtLeast(6.dp))
    val genres = item.genres.map { it.name }.ifEmpty { item.homeGenreNames() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (focused) MediaHubColors.FocusFill else MediaHubColors.Surface)
            .border(1.dp, if (focused) MediaHubColors.FocusFill else MediaHubColors.Border, shape)
            .blockDpadEdges(left = true, right = true, up = isTop, down = isLast)
            .onPreviewKeyEvent { event ->
                if (isTop && event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                    onUpAtTop()
                    true
                } else false
            }
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = {
                    focused = it
                    if (it) onFocused()
                },
                onLongClick = onLongClick,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            modifier = Modifier
                .width(172.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(MediaHubColors.Elevated)
        ) {
            if (backdropUrl != null) {
                AsyncImage(
                    model = rememberArtworkRequest(backdropUrl, StillTargetWidth, StillTargetHeight),
                    contentDescription = item.resolvedTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = item.resolvedTitle,
                    color = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (item.voteAverage > 0.0) {
                    SearchBadge(
                        text = "★ ${String.format("%.1f", item.voteAverage)}",
                        bg = if (focused) MediaHubColors.Background else MediaHubColors.Success.copy(alpha = 0.16f),
                        fg = if (focused) MediaHubColors.Success else MediaHubColors.Success
                    )
                }
                if (item.year.isNotBlank()) {
                    SearchBadge(
                        text = item.year,
                        bg = if (focused) MediaHubColors.Background.copy(alpha = 0.12f) else MediaHubColors.Elevated,
                        fg = if (focused) MediaHubColors.Background else MediaHubColors.TextMuted
                    )
                }
                hoverLength(item)?.let { len ->
                    SearchBadge(
                        text = len,
                        bg = if (focused) MediaHubColors.Background.copy(alpha = 0.12f) else MediaHubColors.Elevated,
                        fg = if (focused) MediaHubColors.Background else MediaHubColors.TextMuted
                    )
                }
                genres.take(2).forEach { g ->
                    SearchBadge(
                        text = g,
                        bg = if (focused) MediaHubColors.Background.copy(alpha = 0.12f) else MediaHubColors.ElevatedHigh,
                        fg = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary
                    )
                }
                if (downloaded) {
                    SearchBadge(
                        text = "OFFLINE",
                        bg = if (focused) MediaHubColors.Background else MediaHubColors.LocalBlue.copy(alpha = 0.24f),
                        fg = if (focused) MediaHubColors.TextPrimary else MediaHubColors.LocalBlue
                    )
                }
            }

            if (item.overview.isNotBlank()) {
                Text(
                    text = item.overview,
                    color = if (focused) MediaHubColors.Background.copy(alpha = 0.82f) else MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 16.sp),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun EntityLandscapeRow(
    title: String,
    subtitle: String,
    badge: String,
    imageUrl: String?,
    round: Boolean,
    plate: Boolean,
    cornerRadius: Dp,
    focusRequester: FocusRequester,
    isTop: Boolean,
    isLast: Boolean,
    onUpAtTop: () -> Unit,
    onFocused: () -> Unit,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(cornerRadius)
    val thumbShape = if (round) CircleShape else RoundedCornerShape(8.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (focused) MediaHubColors.FocusFill else MediaHubColors.Surface)
            .border(1.dp, if (focused) MediaHubColors.FocusFill else MediaHubColors.Border, shape)
            .blockDpadEdges(left = true, right = true, up = isTop, down = isLast)
            .onPreviewKeyEvent { event ->
                if (isTop && event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                    onUpAtTop()
                    true
                } else false
            }
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = {
                    focused = it
                    if (it) onFocused()
                },
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clipToShape(thumbShape)
                .background(if (plate) MediaHubColors.TextMuted else MediaHubColors.Elevated),
            contentAlignment = Alignment.Center
        ) {
            if (imageUrl != null) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = title,
                    contentScale = if (plate) ContentScale.Fit else ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().then(if (plate) Modifier.padding(6.dp) else Modifier)
                )
            } else {
                Text(
                    text = title.take(1),
                    color = MediaHubColors.TextDim,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = title,
                color = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = if (focused) MediaHubColors.Background.copy(alpha = 0.78f) else MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        SearchBadge(
            text = badge,
            bg = if (focused) MediaHubColors.Background else MediaHubColors.ElevatedHigh,
            fg = if (focused) MediaHubColors.TextPrimary else MediaHubColors.TextMuted
        )
    }
}

@Composable
private fun FilmstripEntityTile(
    title: String,
    subtitle: String,
    imageUrl: String?,
    round: Boolean,
    plate: Boolean,
    width: Dp,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 620f),
        label = "filmstripEntityScale"
    )
    val ringColor = animateColorAsState(
        targetValue = if (focused) MediaHubColors.FocusRing else MediaHubColors.Border,
        animationSpec = tween(Motion.FastMs),
        label = "filmstripEntityRing"
    )
    val shape = if (round) CircleShape else RoundedCornerShape(TvDimens.Radius)

    Column(
        modifier = modifier
            .width(width)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onClick = onClick
            ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(TvDimens.PosterAspect)
                .clipToShape(shape)
                .background(if (plate) MediaHubColors.TextMuted else MediaHubColors.Elevated)
                .border(if (focused) 2.dp else 1.dp, ringColor.value, shape),
            contentAlignment = Alignment.Center
        ) {
            if (imageUrl != null) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = title,
                    contentScale = if (plate) ContentScale.Fit else ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().then(if (plate) Modifier.padding(8.dp) else Modifier)
                )
            } else {
                Text(
                    text = title.take(1),
                    color = MediaHubColors.TextDim,
                    style = MaterialTheme.typography.headlineMedium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = title,
            color = MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                color = MediaHubColors.TextDim,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SearchBadge(
    text: String,
    bg: Color,
    fg: Color,
    border: Color = MediaHubColors.Border
) {
    val shape = RoundedCornerShape(5.dp)
    Text(
        text = text,
        color = fg,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .padding(horizontal = 7.dp, vertical = 2.dp)
    )
}

@Composable
private fun CenteredSearchMessage(text: String, isError: Boolean = false) {
    Box(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (isError) MediaHubColors.Danger else MediaHubColors.TextMuted,
            style = MaterialTheme.typography.bodyLarge
        )
    }
}

private fun currentResultCount(state: SearchLayoutState): Int = when (state.mode) {
    SearchMode.Titles -> state.shownTitles.size
    SearchMode.CastCrew -> state.people.size
    SearchMode.Studios -> state.studios.size
}

@Composable
private fun ClassicPeopleResults(
    people: List<PersonDto>,
    query: String,
    loading: Boolean,
    error: String?,
    imageUrlFor: (PersonDto) -> String?,
    onOpen: (PersonDto) -> Unit,
    firstFocusRequester: FocusRequester,
    onNavigateUp: () -> Unit,
    onFocusItem: () -> Unit
) {
    val tiles = remember(people) {
        people.map { p ->
            SearchTile(
                key = "p-${p.id}",
                title = p.name,
                subtitle = p.knownFor.replaceFirstChar { it.uppercase() },
                imageUrl = imageUrlFor(p),
                round = true
            )
        }
    }
    when {
        error != null -> EmptyState("Search failed", error)
        loading && people.isEmpty() -> LoadingState("Searching…")
        query.trim().length < 2 && people.isEmpty() -> EmptyState(
            "Search cast and crew",
            "Type a name — an actor, director, writer or anyone else credited."
        )
        people.isEmpty() -> EmptyState("Nobody found", "No one matches \"$query\".")
        else -> SearchTileGrid(
            items = tiles,
            firstFocusRequester = firstFocusRequester,
            onOpen = { tile -> people.firstOrNull { "p-${it.id}" == tile.key }?.let(onOpen) },
            onFocusItem = { onFocusItem() },
            onNavigateUp = onNavigateUp
        )
    }
}

@Composable
private fun ClassicStudioResults(
    studios: List<StudioDto>,
    query: String,
    loading: Boolean,
    error: String?,
    imageUrlFor: (StudioDto) -> String?,
    onOpen: (StudioDto) -> Unit,
    firstFocusRequester: FocusRequester,
    onNavigateUp: () -> Unit,
    onFocusItem: () -> Unit
) {
    val tiles = remember(studios) {
        studios.map { st ->
            SearchTile(
                key = "s-${st.kind}-${st.id}",
                title = st.name,
                subtitle = st.kind.replaceFirstChar { it.uppercase() },
                imageUrl = imageUrlFor(st),
                round = false,
                plate = true
            )
        }
    }
    when {
        error != null -> EmptyState("Search failed", error)
        loading && studios.isEmpty() -> LoadingState("Searching…")
        query.trim().length < 2 && studios.isEmpty() -> EmptyState(
            "Search studios",
            "Type a production company or TV network — for example A24, Pixar or HBO."
        )
        studios.isEmpty() -> EmptyState("No studios found", "Nothing matches \"$query\".")
        else -> SearchTileGrid(
            items = tiles,
            firstFocusRequester = firstFocusRequester,
            onOpen = { tile -> studios.firstOrNull { "s-${it.kind}-${it.id}" == tile.key }?.let(onOpen) },
            onFocusItem = { onFocusItem() },
            onNavigateUp = onNavigateUp
        )
    }
}
