package local.mediahub.tv.ui.screens

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import kotlinx.coroutines.launch
import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.core.PersonDto
import local.mediahub.tv.core.StudioDto
import local.mediahub.tv.core.mergeSearchPage
import local.mediahub.tv.ui.AppViewModel
import local.mediahub.tv.ui.components.LocalRowFocusMemory
import local.mediahub.tv.ui.components.LocalTvDesignConfig
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.ui.components.ScreenAtmosphere
import local.mediahub.tv.ui.components.rememberRowFocusMemory
import local.mediahub.tv.ui.components.rememberTvLazyRowController
import local.mediahub.tv.ui.theme.MediaHubColors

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

    val typing = query.trim().length >= 2
    val shown = when {
        typing && (results.isNotEmpty() || searched) -> results
        else -> trending
    }
    val heading = when {
        mode == SearchMode.CastCrew -> if (typing) "${people.size} people" else "Trending cast & crew"
        mode == SearchMode.Studios -> if (typing) "${studios.size} studios" else "Popular studios & networks"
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

    val searchLayoutId = LocalTvDesignConfig.current.searchLayout
    val layoutState = SearchLayoutState(
        layoutId = searchLayoutId,
        query = query,
        editing = editing,
        mode = mode,
        typing = typing,
        searched = searched,
        loading = loading,
        loadingMore = loadingMore,
        error = error,
        shownTitles = shown,
        people = people,
        studios = studios,
        suggestions = suggestions,
        heading = heading,
        downloadedIds = downloadedIds,
        gridResetTick = gridResetTick,
        gridRestoreTick = gridRestoreTick,
        fieldFocus = fieldFocus,
        gridFocus = gridFocus,
        modeFocuses = modeFocuses,
        suggestionsController = suggestionsController
    )
    val layoutCallbacks = SearchLayoutCallbacks(
        onQueryChange = { query = it },
        onEditingChange = { editing = it },
        onSelectMode = { vm.rememberSearchMode(it.key) },
        onSuggestionClick = { suggestion ->
            query = suggestion
            editing = false
            keyboard?.hide()
            runCatching { gridFocus.requestFocus() }
        },
        onOpenItem = { onOpenItem(it, "search") },
        onItemMenu = onItemMenu,
        onOpenPerson = { onOpenPerson(it.id, it.name) },
        onOpenStudio = { onOpenStudio(it.id, it.name, it.kind) },
        onTitleFocused = {
            gridWasLast = true
            rung = 3
            vm.prefetchHoverDetails(it)
        },
        onTileFocused = {
            gridWasLast = true
            rung = 3
        },
        onSearchBarFocused = {
            gridWasLast = false
            rung = 0
        },
        onModesFocused = {
            gridWasLast = false
            rung = 1
        },
        onSuggestionsFocused = {
            gridWasLast = false
            rung = 2
        },
        onLoadMore = { if (typing) loadMore() },
        onNavigateUpFromPage = onNavigateUp,
        onFocusSearchBarFromResults = focusSearchBar
    )

    CompositionLocalProvider(LocalRowFocusMemory provides rowMemory) {
        ScreenAtmosphere {
            AdaptiveSearchLayout(
                vm = vm,
                state = layoutState,
                callbacks = layoutCallbacks
            )
        }
    }
}

/** Backing for a studio logo: readable behind both black and white marks. */
internal val StudioLogoPlate = MediaHubColors.TextMuted

/** The three kinds of thing search can look for. Never mixed. */
internal enum class SearchMode(val key: String, val label: String) {
    Titles("titles", "Titles"),
    CastCrew("cast", "Cast & Crew"),
    Studios("studios", "Studios");

    companion object {
        fun from(key: String): SearchMode =
            entries.firstOrNull { it.key == key } ?: Titles
    }
}
