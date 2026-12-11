package local.mediahub.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.foundation.lazy.grid.itemsIndexed
import local.mediahub.tv.core.PersonDto
import local.mediahub.tv.core.StudioDto
import local.mediahub.tv.ui.components.CountPill
import local.mediahub.tv.ui.components.CoverPage
import local.mediahub.tv.ui.components.LocalRowFocusMemory
import local.mediahub.tv.ui.components.ScreenAtmosphere
import local.mediahub.tv.ui.components.rememberRowContainer
import local.mediahub.tv.ui.components.rememberRowFocusMemory
import local.mediahub.tv.ui.components.rememberRowItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.core.mergeSearchPage
import local.mediahub.tv.ui.AppViewModel
import local.mediahub.tv.ui.components.CatalogGrid
import local.mediahub.tv.ui.components.ArtworkSize
import local.mediahub.tv.ui.components.SearchTile
import local.mediahub.tv.ui.components.SearchTileGrid
import local.mediahub.tv.ui.components.TvChip
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.rememberTvLazyRowController
import local.mediahub.tv.ui.components.strictRowEdges
import local.mediahub.tv.ui.components.tvLazyRowItem
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.TvDimens

private val SUGGESTIONS_TITLES = listOf(
    "Dune", "Blade Runner", "The Shining", "Severance", "Oppenheimer",
    "Kill Bill", "Interstellar", "The Bear", "The Last of Us"
)
private val SUGGESTIONS_CAST = listOf(
    "Christopher Nolan", "Cillian Murphy", "Zendaya", "Florence Pugh",
    "Pedro Pascal", "Denis Villeneuve", "Tom Hanks", "Margot Robbie"
)
private val SUGGESTIONS_STUDIOS = listOf(
    "A24", "HBO", "Studio Ghibli", "Pixar", "Netflix",
    "Warner Bros.", "Universal", "Lionsgate"
)
private fun suggestionsFor(mode: SearchMode): List<String> = when (mode) {
    SearchMode.Titles -> SUGGESTIONS_TITLES
    SearchMode.CastCrew -> SUGGESTIONS_CAST
    SearchMode.Studios -> SUGGESTIONS_STUDIOS
}

/**
 * Search uses the same smart endpoint as the web app, which resolves people
 * ("Tom Hanks") as well as titles. Typing is debounced so holding a D-pad key
 * never floods the server; results stay on screen while the next query loads.
 */
@Composable
fun SearchScreen(
    vm: AppViewModel,
    onOpenPerson: (Int, String) -> Unit = { _, _ -> },
    onOpenStudio: (Int, String, String) -> Unit = { _, _, _ -> },
    onOpenItem: (MediaItemDto, String) -> Unit,
    onItemMenu: (MediaItemDto) -> Unit,
    focusTick: Int = 0,
    onNavigateUp: () -> Unit = {}
) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<MediaItemDto>>(emptyList()) }
    // Which kind of thing the page is searching. The choice belongs to the
    // profile and lives on the server, so it follows the viewer; the three are
    // never mixed into one list.
    val mode = SearchMode.from(vm.searchMode)
    var people by remember { mutableStateOf<List<PersonDto>>(emptyList()) }
    var studios by remember { mutableStateOf<List<StudioDto>>(emptyList()) }
    var trending by remember { mutableStateOf<List<MediaItemDto>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    // Titles already on the drive, for the offline tick on the posters.
    var downloadedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(Unit) {
        downloadedIds = runCatching {
            vm.hub.downloads().items
                .map { "${it.mediaType}:${it.tmdbId.takeIf { id -> id > 0 } ?: it.id}" }
                .toSet()
        }.getOrDefault(emptySet())
    }
    var searched by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf(false) }
    // Paging. The first page arrives with the query; each time the viewer
    // reaches the bottom of the grid another page of the same query is fetched,
    // so the results keep growing for as long as they still match.
    var page by remember { mutableIntStateOf(1) }
    var hasMore by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val artDensity = LocalDensity.current.density
    var moreJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val fieldFocus = remember { FocusRequester() }
    val gridFocus = remember { FocusRequester() }
    val suggestionsListState = rememberLazyListState()
    val suggestionsController = rememberTvLazyRowController(suggestionsListState)
    val modeFocuses = remember { SearchMode.entries.map { FocusRequester() } }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current

    // Where the remote was in each chip row of this page.
    val rowMemory = rememberRowFocusMemory()

    LaunchedEffect(editing) {
        if (editing) {
            // The system keyboard only appears after the viewer activates the
            // field (OK on the search bar), never just from arriving.
            kotlinx.coroutines.delay(120)
            keyboard?.show()
        } else {
            keyboard?.hide()
        }
    }

    androidx.activity.compose.BackHandler(enabled = editing) {
        keyboard?.hide()
        editing = false
        runCatching { fieldFocus.requestFocus() }
    }

    RequestFocusOnAppear(fieldFocus)

    // Where the remote was before it went up to the bar: the search field or
    // the results. Down from the bar returns there rather than always to the
    // field.
    var gridWasLast by remember { mutableStateOf(false) }
    // 0 = search bar, 1 = mode chips, 2 = suggestions, 3 = results. Back walks
    // up this ladder one rung at a time.
    var rung by remember { mutableStateOf(0) }
    var gridRestoreTick by remember { mutableStateOf(0) }
    // Bumped when the query changes or the page is entered: the results go back
    // to the top-left tile and the side panel describes that tile again.
    var gridResetTick by remember { mutableStateOf(0) }

    // Entering Search always starts at the top-left title, however you got here.
    LaunchedEffect(Unit) { gridResetTick++ }

    // Down from the top bar lands on the search field — the top rung of this
    // page. Restoring the grid straight from the bar made the field and the
    // suggestions unreachable except with Back.
    LaunchedEffect(focusTick) {
        if (focusTick > 0) {
            runCatching { fieldFocus.requestFocus() }
        }
    }

    // Up from the top of the results returns to the chips (or the field when
    // there are none) rather than jumping over them to the nav bar.
    // (Declared after the suggestions list is built, further down.)

    // A voice search or a `mediahub://search?q=` link drops its query here.
    // Refresh from the exit menu re-runs the query that is on screen; the
    // tick is part of the fetch effect's key below.
    var searchRefreshTick by remember { mutableStateOf(0) }
    LaunchedEffect(vm.refreshTick) {
        if (vm.refreshTick > 0) searchRefreshTick++
    }

    LaunchedEffect(vm.pendingSearchQuery) {
        val pending = vm.pendingSearchQuery ?: return@LaunchedEffect
        vm.consumeSearchQuery()
        query = pending
        if (pending.isNotBlank()) {
            kotlinx.coroutines.delay(120)
            runCatching { gridFocus.requestFocus() }
        }
    }

    LaunchedEffect(Unit) {
        if (trending.isEmpty()) trending = vm.trendingOrForYou().take(10)
    }

    LaunchedEffect(query, mode, searchRefreshTick) {
        val term = query.trim()
        // A new query invalidates any page two still in flight for the old one.
        moreJob?.cancel()
        loadingMore = false
        page = 1
        hasMore = false
        if (term.length < 2) {
            results = emptyList()
            searched = false
            error = null
            // An empty bar still shows something: the trending cast or the
            // studios holding the most titles. Ten each — a multiple of five.
            loading = true
            try {
                if (mode == SearchMode.CastCrew) {
                    people = vm.hub.peoplePopular(10).results
                } else if (mode == SearchMode.Studios) {
                    studios = vm.hub.studiosPopular(10).results
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Could not load recommendations"
            } finally {
                loading = false
            }
            return@LaunchedEffect
        }
        // Cast & Crew and Studios are their own searches with their own result
        // lists, so they do not touch the title results at all.
        if (mode != SearchMode.Titles) {
            loading = true
            error = null
            try {
                if (mode == SearchMode.CastCrew) {
                    people = vm.hub.searchPeople(term).results
                } else {
                    studios = vm.hub.searchStudios(term).results
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Search failed"
            } finally {
                loading = false
            }
            return@LaunchedEffect
        }

        // A query seen before paints the instant it is recognised; the fetch
        // below still runs so the list is fresh if anything has changed.
        vm.cachedSearch(term)?.let {
            results = it
            searched = true
            error = null
            gridResetTick++
        }
        // A suggestion is a whole query already, so it needs no typing pause —
        // that is where the "why is it waiting?" second goes. Even a typed
        // query only waits 120 ms, short enough to feel immediate.
        // No typing pause: the grid updates on every keystroke. The previous
        // request is cancelled by this LaunchedEffect, so the latest keystroke
        // owns the result.
        loading = true
        error = null
        try {
            val payload = vm.hub.search(term, limit = 40, page = 1)
            results = payload.results
            hasMore = payload.hasMore
            page = 1
            vm.rememberSearch(term, payload.results)
            searched = true
            // A new term means a new list: start it at the top-left.
            gridResetTick++
        } catch (e: kotlinx.coroutines.CancellationException) {
            // The field changed or the screen left: that is not a failure, and
            // showing its message ("the coroutine scope left the composition")
            // would be nonsense to the viewer.
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Search failed"
        } finally {
            loading = false
        }
    }

    // Another page of the same query. Called when the grid reports the viewer
    // is near its end. The page is appended and de-duplicated, so a title that
    // matched both the title and the cast search only appears once. A failed
    // page leaves the results already on screen untouched and stops paging
    // rather than blanking the grid.
    fun loadMore() {
        val term = query.trim()
        if (term.length < 2) return
        if (loading || loadingMore || !hasMore) return
        loadingMore = true
        val next = page + 1
        moreJob = scope.launch {
            try {
                val payload = vm.hub.search(term, limit = 40, page = next)
                // The query changed while the page was in flight: this page
                // belongs to a search the viewer has already left.
                if (term != query.trim()) return@launch
                val merged = mergeSearchPage(results, payload.results, payload.hasMore)
                results = merged.items
                page = next
                hasMore = merged.hasMore
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                hasMore = false
            } finally {
                loadingMore = false
            }
        }
    }

    // The chips are the curated seeds and nothing else. While a real query is
    // typed they used to be every trending/result title that matched, which was
    // the same list the grid below was already showing (flagged in the notes as
    // a duplication) — so they are hidden once there is a query, which also
    // gives the grid the row's height back.
    val typed = query.trim()
    val suggestions = remember(typed, mode) {
        if (typed.length < 2) suggestionsFor(mode) else emptyList()
    }

    // Up from the top of the results returns to the chips (or the field when
    // there are none) rather than jumping over them to the nav bar.
    val focusSearchBar: () -> Unit = {
        if (suggestions.isNotEmpty()) {
            suggestionsController.focusRemembered(scope, suggestions.size)
        } else {
            runCatching { modeFocuses[mode.ordinal].requestFocus() }
        }
    }

    // Back walks up the page one rung at a time: results → suggestions → modes
    // → search bar. From the bar the shell's handler takes over and sends the
    // remote to the nav bar.
    // Back in the results goes to the search bar; on any of the three top rows
    // (bar, modes, suggestions) it is left to the shell, which takes the remote
    // straight to the nav bar.
    androidx.activity.compose.BackHandler(enabled = !editing && rung >= 3) {
        runCatching { fieldFocus.requestFocus() }
    }

    androidx.compose.runtime.CompositionLocalProvider(LocalRowFocusMemory provides rowMemory) {
    ScreenAtmosphere {
    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = TvDimens.ScreenPaddingH, end = TvDimens.ScreenPaddingH, top = 72.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Search",
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.headlineLarge
                )
                CountPill(
                    text = when {
                        query.trim().length >= 2 -> "Query"
                        mode == SearchMode.Titles -> "Trending & catalog"
                        mode == SearchMode.CastCrew -> "Cast & crew"
                        else -> "Studios & networks"
                    }
                )
            }
            Spacer(Modifier.height(10.dp))

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                readOnly = !editing,
                textStyle = MaterialTheme.typography.bodyLarge,
                placeholder = {
                    Text(
                        when (mode) {
                            SearchMode.Titles -> "Search films and series"
                            SearchMode.CastCrew -> "Search cast and crew"
                            SearchMode.Studios -> "Search studios and networks"
                        },
                        color = MediaHubColors.TextDim,
                        style = MaterialTheme.typography.bodyLarge
                    )
                },
                leadingIcon = {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = null,
                        tint = if (editing) MediaHubColors.Accent else MediaHubColors.TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        Icon(
                            Icons.Rounded.Clear,
                            contentDescription = null,
                            tint = MediaHubColors.TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    } else if (!editing) {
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
                        // Pressing Search on the keyboard puts it away and hands
                        // control back to the D-pad over the results.
                        keyboard?.hide()
                        editing = false
                        // The grid may not exist yet (nothing to show), in which
                        // case this requester is unattached and asking it for
                        // focus would throw.
                        runCatching { gridFocus.requestFocus() }
                    }
                ),
                modifier = Modifier
                    .width(500.dp)
                    .height(44.dp)
                    .focusRequester(fieldFocus)
                    .blockDpadEdges(left = !editing, right = !editing)
                    .onFocusChanged { if (it.isFocused) { gridWasLast = false; rung = 0 } }
                    .onPreviewKeyEvent { event ->
                        // A TV remote must be able to walk out of a text field.
                        // OK opens the keyboard, Down jumps to the results and
                        // Back closes the keyboard.
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionUp -> {
                                // The text field swallows Up, so the remote could
                                // never leave the search bar upwards. Hand the key
                                // to the shell so it can focus the nav bar.
                                keyboard?.hide()
                                editing = false
                                onNavigateUp()
                                true
                            }
                            Key.DirectionDown -> {
                                keyboard?.hide()
                                editing = false
                                // Down visits the modes next; the modes' own
                                // handler carries on to the suggestions.
                                runCatching { modeFocuses[mode.ordinal].requestFocus() }
                                true
                            }
                            Key.DirectionCenter, Key.Enter -> {
                                if (!editing) {
                                    editing = true
                                    true
                                } else {
                                    false
                                }
                            }
                            else -> false
                        }
                    }
            )

            Spacer(Modifier.height(12.dp))

            // Films and series are one thing to a viewer, so the first mode is
            // Titles rather than Films; the other two are their own searches,
            // never mixed into the title list. Always visible, so the viewer
            // can change kind even when no suggestion matches what they typed.
            Row(
                modifier = Modifier
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(TvDimens.RadiusPill))
                    .background(MediaHubColors.Surface)
                    .border(1.dp, MediaHubColors.Border, RoundedCornerShape(TvDimens.RadiusPill))
                    .padding(horizontal = 5.dp, vertical = 4.dp)
                    .rememberRowContainer("search-modes")
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) {
                            false
                        } else when (event.key) {
                            Key.DirectionUp -> {
                                runCatching { fieldFocus.requestFocus() }
                                true
                            }
                            Key.DirectionDown -> {
                                if (suggestions.isNotEmpty()) {
                                    suggestionsController.focusRemembered(scope, suggestions.size)
                                } else {
                                    runCatching { gridFocus.requestFocus() }
                                }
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
                        selected = option == mode,
                        focusRequester = modeFocuses[index],
                        modifier = Modifier
                            .strictRowEdges(index = index, count = SearchMode.entries.size)
                            .rememberRowItem("search-modes", index)
                            .onFocusChanged { if (it.isFocused) rung = 1 },
                        onClick = { vm.rememberSearchMode(option.key) }
                    )
                }
                // The Voice chip is deliberately gone: the remote's mic is
                // heard once, globally, by VoiceSearchHost, so a chip here
                // would be a second, deaf microphone.
            }

            if (suggestions.isNotEmpty()) {
                LazyRow(
                    state = suggestionsListState,
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) {
                                false
                            } else when (event.key) {
                                Key.DirectionUp -> {
                                    runCatching { modeFocuses[mode.ordinal].requestFocus() }
                                    true
                                }
                                Key.DirectionDown -> {
                                    runCatching { gridFocus.requestFocus() }
                                    true
                                }
                                else -> false
                            }
                        },
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(suggestions) { index, suggestion ->
                        TvChip(
                            text = suggestion,
                            selected = query.equals(suggestion, ignoreCase = true),
                            focusRequester = suggestionsController.requesterFor(index),
                            modifier = Modifier.tvLazyRowItem(
                                controller = suggestionsController,
                                index = index,
                                totalCount = suggestions.size,
                                onFocused = { gridWasLast = false; rung = 2 }
                            ),
                            onClick = {
                                query = suggestion
                                editing = false
                                keyboard?.hide()
                                runCatching { gridFocus.requestFocus() }
                            }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        val typing = query.trim().length >= 2
        // While a brand-new query is in flight there is nothing of our own to
        // show yet, so the trending grid stays put underneath instead of the
        // whole page blanking to a spinner. Results replace it the moment they
        // land, and the heading says a search is running.
        val shown = when {
            typing && (results.isNotEmpty() || searched) -> results
            else -> trending
        }
        val heading = when {
            typing && searched ->
                "${results.size} result${if (results.size == 1) "" else "s"}" +
                    when {
                        loading -> "  ·  searching…"
                        loadingMore -> "  ·  loading more…"
                        else -> ""
                    }
            typing -> "Searching…"
            else -> "Trending this week"
        }

        when {
            mode == SearchMode.CastCrew -> PeopleResults(
                people, query.trim(), loading, error,
                imageUrlFor = { vm.api.imageUrl(it.profilePath, "w300") },
                onOpen = { onOpenPerson(it.id, it.name) },
                firstFocusRequester = gridFocus,
                onNavigateUp = focusSearchBar,
                onFocusItem = { gridWasLast = true; rung = 3 }
            )

            mode == SearchMode.Studios -> StudioResults(
                studios, query.trim(), loading, error,
                imageUrlFor = { vm.api.imageUrl(it.logoPath, "w300") },
                onOpen = { onOpenStudio(it.id, it.name, it.kind) },
                firstFocusRequester = gridFocus,
                onNavigateUp = focusSearchBar,
                onFocusItem = { gridWasLast = true; rung = 3 }
            )

            error != null -> Box(
                modifier = Modifier.fillMaxWidth().padding(top = 30.dp),
                contentAlignment = Alignment.Center
            ) { Text(error.orEmpty(), color = Color(0xFFFECACA), style = MaterialTheme.typography.bodyLarge) }

            loading && shown.isEmpty() -> CatalogGrid(
                items = emptyList(),
                imageUrlFor = { vm.api.imageUrl(it.posterPath, "w500") },
                backdropUrlFor = { vm.api.imageUrl(it.backdropPath ?: it.posterPath, ArtworkSize.backdrop(500.dp, artDensity)) },
                onClick = {},
                downloadedIds = downloadedIds,
                page = CoverPage.Search,
                loading = true,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = TvDimens.ScreenPaddingH,
                    end = 12.dp,
                    top = TvDimens.GridTopPadding,
                    bottom = 84.dp
                )
            )

            typing && shown.isEmpty() -> Box(
                modifier = Modifier.fillMaxWidth().padding(top = 30.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Nothing found for \"${query.trim()}\"",
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodyLarge
                )
            }

            else -> Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.padding(horizontal = TvDimens.ScreenPaddingH),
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
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(6.dp))
                CatalogGrid(
                    items = shown,
                    imageUrlFor = { vm.api.imageUrl(it.posterPath, "w500") },
                    backdropUrlFor = { vm.api.imageUrl(it.backdropPath ?: it.posterPath, ArtworkSize.backdrop(500.dp, artDensity)) },
                    onClick = { onOpenItem(it, "search") },
                    onLongClick = onItemMenu,
                    onFocusItem = { gridWasLast = true; rung = 3; vm.prefetchHoverDetails(it) },
                    resolveItem = vm::hoverDetailsFor,
                    downloadedIds = downloadedIds,
                    page = CoverPage.Search,
                    firstFocusRequester = gridFocus,
                    focusTick = gridRestoreTick,
                    // The same padding as Browse and My List. A wider right
                    // margin here left the grid 28 dp narrower than the other
                    // two pages, which is 28 dp the cards did not get.
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = TvDimens.ScreenPaddingH,
                        end = 12.dp,
                        top = TvDimens.GridTopPadding,
                        bottom = 84.dp
                    ),
                    // A new query (or entering the page) resets the grid and
                    // the side panel to the top-left title.
                    resetKey = gridResetTick,
                    // Up from the grid's top row returns to the chips/field;
                    // Up from there goes to the nav bar.
                    onNavigateUp = focusSearchBar,
                    // Reaching the bottom of the results pulls the next page of
                    // the same query. Trending has no "parameters" to page
                    // through, so only a real search grows.
                    onNearEnd = { if (typing) loadMore() }
                )
            }
        }
    }

    }
    }
}

/** Backing for a studio logo: readable behind both black and white marks. */
internal val StudioLogoPlate = Color(0xFFA6ACB6)

/** The three kinds of thing search can look for. Never mixed. */
private enum class SearchMode(val key: String, val label: String) {
    Titles("titles", "Titles"),
    CastCrew("cast", "Cast & Crew"),
    Studios("studios", "Studios");

    companion object {
        fun from(key: String): SearchMode =
            entries.firstOrNull { it.key == key } ?: Titles
    }
}

/**
 * People matching a name, or the trending cast when the bar is empty. Same
 * five-across grid and right-hand panel as Titles.
 */
@Composable
private fun PeopleResults(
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

/** Studios matching a name: production companies and networks, mixed. */
@Composable
private fun StudioResults(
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
