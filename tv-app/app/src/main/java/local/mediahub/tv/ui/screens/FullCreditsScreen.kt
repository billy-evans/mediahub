package local.mediahub.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import local.mediahub.tv.core.CreditPersonDto
import local.mediahub.tv.core.TitleCreditsDto
import local.mediahub.tv.ui.AppViewModel
import local.mediahub.tv.ui.Route
import local.mediahub.tv.ui.components.CountPill
import local.mediahub.tv.ui.components.LocalRowFocusMemory
import local.mediahub.tv.ui.components.LocalTvDesignConfig
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.rememberRowContainer
import local.mediahub.tv.ui.components.rememberRowFocusMemory
import local.mediahub.tv.ui.components.rememberRowItem
import local.mediahub.tv.ui.components.rememberTvLazyColumnController
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.ui.components.ScreenAtmosphere
import local.mediahub.tv.ui.components.FaceTargetHeight
import local.mediahub.tv.ui.components.FaceTargetWidth
import local.mediahub.tv.ui.components.prefetchArtwork
import local.mediahub.tv.ui.components.rememberArtworkRequest
import local.mediahub.tv.ui.components.tvClickable
import local.mediahub.tv.ui.components.clipToShape
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.TvDimens

/**
 * Everyone who worked on a title.
 *
 * The catalogue only ever held a preview of the credits — the top of the cast
 * and the director — which is not enough to answer "what else was this person
 * in". This page shows the whole list, grouped the way IMDb groups it, with a
 * jump menu on the left so a 200-name crew list can still be navigated with a
 * remote. For a series every actor carries the episodes they appeared in.
 */
@Composable
fun FullCreditsScreen(
    vm: AppViewModel,
    route: Route.FullCredits,
    onClose: () -> Unit,
    onPersonClick: (Int, String) -> Unit
) {
    var credits by remember { mutableStateOf<TitleCreditsDto?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var retryTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(route.mediaType, route.tmdbId, retryTick) {
        loading = true
        error = null
        try {
            credits = vm.hub.credits(route.mediaType, route.tmdbId)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Could not load the credits"
        } finally {
            loading = false
        }
    }

    val data = credits
    val entries = remember(data) { data?.let { buildEntries(it) }.orEmpty() }

    // The first screenful of faces is painted as soon as the list appears;
    // warm them at the row avatar's own decode size.
    val artContext = androidx.compose.ui.platform.LocalContext.current
    val faceUrls = remember(entries) {
        entries.filterIsInstance<CreditEntry.Person>()
            .map { vm.api.imageUrl(it.person.profilePath, "w300") }
            .filterNotNull()
            .take(12)
    }
    androidx.compose.runtime.LaunchedEffect(faceUrls) {
        faceUrls.forEach { artContext.prefetchArtwork(it, FaceTargetWidth, FaceTargetHeight) }
    }
    // Where the remote was in the jump menu and in the list of people.
    val rowMemory = rememberRowFocusMemory()
    val listState = rememberLazyListState()
    val listController = rememberTvLazyColumnController(listState)
    val scope = rememberCoroutineScope()
    val jumpRequesters = remember { List(3) { FocusRequester() } }
    var lastJumpIndex by remember { mutableIntStateOf(0) }

    val firstPersonIndex = remember(entries) { entries.indexOfFirst { it is CreditEntry.Person } }
    val lastPersonIndex = remember(entries) { entries.indexOfLast { it is CreditEntry.Person } }

    var pendingJump by remember { mutableStateOf<String?>(null) }
    val firstJumpFocus = jumpRequesters[0]
    val layoutId = LocalTvDesignConfig.current.fullCreditsLayout
    var downFromBackAction by remember(layoutId) {
        mutableStateOf<() -> Unit>({ runCatching { jumpRequesters[lastJumpIndex.coerceIn(0, 2)].requestFocus() } })
    }
    // While the credits fetch, or if they fail, the only control on the page is
    // Back — so it holds the remote instead of the route going dark.
    val backFocus = remember { FocusRequester() }
    if (loading || error != null || entries.isEmpty()) {
        RequestFocusOnAppear(backFocus, "credits-back")
    } else if (layoutId == "credits-classic" || layoutId.isBlank()) {
        RequestFocusOnAppear(firstJumpFocus)
    }

    LaunchedEffect(pendingJump, entries.size) {
        val target = pendingJump ?: return@LaunchedEffect
        val index = entries.indexOfFirst { it.jumpKey == target }
        if (index < 0) {
            pendingJump = null
            return@LaunchedEffect
        }
        listController.focusRemembered(scope, fallbackIndex = index, overrideIndex = index)
        pendingJump = null
    }

    ScreenAtmosphere {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = TvDimens.ScreenPaddingH, end = TvDimens.ScreenPaddingH, top = 32.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .blockDpadEdges(left = true, right = true, up = true, down = entries.isEmpty())
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown && entries.isNotEmpty()) {
                            downFromBackAction()
                            true
                        } else {
                            false
                        }
                    }
            ) {
                BackButton(onClick = onClose, focusRequester = backFocus)
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = route.title,
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.headlineLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    data?.counts?.let {
                        CountPill(text = "${it.total} people")
                    }
                }
                Text(
                    text = data?.counts?.let {
                        "Full credits  ·  ${it.directors} directing, ${it.cast} cast, ${it.crew} crew"
                    } ?: "Full credits",
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        when {
            loading -> LoadingState("Loading the full credits…")
            error != null -> ErrorState(error.orEmpty(), onRetry = { retryTick++ })
            entries.isEmpty() -> EmptyState(
                "No credits",
                "TMDB has no cast or crew recorded for this title."
            )
            layoutId != "credits-classic" && layoutId.isNotBlank() && data != null -> FullCreditsAdaptiveBody(
                layoutId = layoutId,
                credits = data,
                entries = entries,
                imageUrlFor = { path, size -> vm.api.imageUrl(path, size) },
                onBindDownFromBack = { downFromBackAction = it },
                onFocusBack = { runCatching { backFocus.requestFocus() } },
                onPersonClick = onPersonClick
            )
            else -> androidx.compose.runtime.CompositionLocalProvider(
                LocalRowFocusMemory provides rowMemory
            ) {
            Row(modifier = Modifier.fillMaxSize()) {
                CreditJumpMenu(
                    directors = data?.counts?.directors ?: 0,
                    cast = data?.counts?.cast ?: 0,
                    crew = data?.counts?.crew ?: 0,
                    jumpRequesters = jumpRequesters,
                    onFocusIndex = { lastJumpIndex = it },
                    onNavigateUp = { runCatching { backFocus.requestFocus() } },
                    onNavigateRight = {
                        if (firstPersonIndex >= 0) {
                            listController.focusRemembered(scope, fallbackIndex = firstPersonIndex)
                        }
                    },
                    onJump = { pendingJump = it }
                )
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 4.dp,
                        end = TvDimens.ScreenPaddingH,
                        top = 4.dp,
                        bottom = 48.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    entries.forEachIndexed { index, entry ->
                        item(key = "${entry.key}:$index") {
                            when (entry) {
                                is CreditEntry.Section -> CreditSectionHeader(entry)
                                is CreditEntry.Person -> CreditPersonRow(
                                    person = entry.person,
                                    imageUrl = vm.api.imageUrl(entry.person.profilePath, "w300"),
                                    focusRequester = listController.requesterFor(index),
                                    modifier = Modifier
                                        .blockDpadEdges(right = true, down = index == lastPersonIndex)
                                        .onPreviewKeyEvent { event ->
                                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                            when (event.key) {
                                                Key.DirectionLeft -> {
                                                    runCatching { jumpRequesters[lastJumpIndex.coerceIn(0, 2)].requestFocus() }
                                                    true
                                                }
                                                Key.DirectionUp -> if (index == firstPersonIndex) {
                                                    runCatching { backFocus.requestFocus() }
                                                    true
                                                } else {
                                                    false
                                                }
                                                else -> false
                                            }
                                        }
                                        .onFocusChanged { st ->
                                            if (st.hasFocus) {
                                                listController.noteFocused(
                                                    layoutIndex = index,
                                                    isTopItem = index == firstPersonIndex,
                                                    isBottomItem = index == lastPersonIndex,
                                                    scope = scope
                                                )
                                            }
                                        },
                                    onClick = { onPersonClick(entry.person.personId, entry.person.name) }
                                )
                            }
                        }
                    }
                }
            }
            }
        }
    }
    }
}

/** The three jumps the remote can make, down the left of the page. */
@Composable
private fun CreditJumpMenu(
    directors: Int,
    cast: Int,
    crew: Int,
    jumpRequesters: List<FocusRequester>,
    onFocusIndex: (Int) -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateRight: () -> Unit,
    onJump: (String) -> Unit
) {
    val items = listOf(
        Triple("directors", "Director(s)", directors),
        Triple("cast", "Cast", cast),
        Triple("crew", "Crew", crew)
    )
    Column(
        modifier = Modifier
            .width(190.dp)
            .fillMaxHeight()
            .padding(start = TvDimens.ScreenPaddingH, end = 8.dp, top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items.forEachIndexed { index, (key, label, count) ->
            var focused by remember { mutableStateOf(false) }
            val shape = RoundedCornerShape(TvDimens.Radius)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .blockDpadEdges(left = true, down = index == items.lastIndex)
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionUp -> if (index == 0) {
                                onNavigateUp()
                                true
                            } else {
                                false
                            }
                            Key.DirectionRight -> {
                                onNavigateRight()
                                true
                            }
                            else -> false
                        }
                    }
                    .graphicsLayer {
                        shadowElevation = if (focused) 12f else 0f
                        ambientShadowColor = Color.White
                        spotShadowColor = Color.White
                        this.shape = shape
                    }
                    .clip(shape)
                    .background(if (focused) MediaHubColors.FocusFill else MediaHubColors.Surface)
                    .border(
                        1.dp,
                        if (focused) MediaHubColors.FocusFill else MediaHubColors.Border,
                        shape
                    )
                    .tvClickable(
                        focusRequester = jumpRequesters.getOrNull(index),
                        onFocusChanged = {
                            focused = it
                            if (it) onFocusIndex(index)
                        },
                        onClick = { onJump(key) }
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    color = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = count.toString(),
                    color = if (focused) MediaHubColors.Background else MediaHubColors.TextDim,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun CreditSectionHeader(entry: CreditEntry.Section) {
    Column(modifier = Modifier.padding(top = if (entry.topGap) 18.dp else 8.dp, bottom = 2.dp)) {
        Text(
            text = entry.title,
            color = MediaHubColors.Accent,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Black
        )
        if (entry.subtitle.isNotBlank()) {
            Text(
                text = entry.subtitle,
                color = MediaHubColors.TextDim,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

/** One face, their name and what they did. */
@Composable
internal fun CreditPersonRow(
    person: CreditPersonDto,
    imageUrl: String?,
    focusRequester: FocusRequester?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(TvDimens.Radius)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                shadowElevation = if (focused) 12f else 0f
                ambientShadowColor = Color.White
                spotShadowColor = Color.White
                this.shape = shape
            }
            .clipToShape(shape)
            .background(if (focused) MediaHubColors.ElevatedHigh else MediaHubColors.Surface)
            .border(
                if (focused) 1.5.dp else 1.dp,
                if (focused) MediaHubColors.FocusRing else MediaHubColors.Border,
                shape
            )
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onClick = onClick
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clipToShape(CircleShape)
                .background(MediaHubColors.Elevated)
        ) {
            if (imageUrl != null) {
                AsyncImage(
                    model = rememberArtworkRequest(imageUrl, FaceTargetWidth, FaceTargetHeight),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (person.name.isNotBlank()) {
                Text(
                    text = person.name.take(1).uppercase(),
                    color = MediaHubColors.TextDim,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = person.name,
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            val line = person.line
            if (line.isNotBlank()) {
                Text(
                    text = line,
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (person.department.isNotBlank() && person.kind == "crew") {
            Text(
                text = person.department,
                color = MediaHubColors.TextDim,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * The page as one flat list.
 *
 * Headers and people share a list so the lazy column can be scrolled to an
 * index, which is what makes the jump menu exact: the target is a single item
 * number rather than an offset estimated from heights.
 */
internal sealed interface CreditEntry {
    val key: String
    val jumpKey: String?

    data class Section(
        val title: String,
        val subtitle: String,
        val topGap: Boolean,
        override val jumpKey: String?
    ) : CreditEntry {
        override val key: String get() = "section:$title"
    }

    data class Person(
        val person: CreditPersonDto,
        override val jumpKey: String?
    ) : CreditEntry {
        override val key: String get() = "person:$jumpKey:${person.personId}:${person.kind}"
    }
}

private fun buildEntries(credits: TitleCreditsDto): List<CreditEntry> {
    val out = mutableListOf<CreditEntry>()

    if (credits.directors.isNotEmpty()) {
        out += CreditEntry.Section(
            title = "Director(s)",
            subtitle = if (credits.mediaType == "tv") {
                "Directors and creators of the series"
            } else {
                ""
            },
            topGap = false,
            jumpKey = "directors"
        )
        credits.directors.forEachIndexed { index, person ->
            out += CreditEntry.Person(person, if (index == 0) "directors" else null)
        }
    }

    if (credits.cast.isNotEmpty()) {
        out += CreditEntry.Section(
            title = "Cast",
            subtitle = "${credits.cast.size} credited",
            topGap = true,
            jumpKey = "cast"
        )
        credits.cast.forEachIndexed { index, person ->
            out += CreditEntry.Person(person, if (index == 0) "cast" else null)
        }
    }

    if (credits.crew.isNotEmpty()) {
        out += CreditEntry.Section(
            title = "Crew",
            subtitle = "${credits.crew.size} credited",
            topGap = true,
            jumpKey = "crew"
        )
        // Grouped by department, in the order the server sent — Directing first,
        // then the rest alphabetically — so a 200-name list can be scanned and
        // the jump still lands at the top of the whole section.
        var firstInCrew = true
        for (department in credits.departments) {
            val members = credits.crew.filter { it.department == department }
            if (members.isEmpty()) continue
            out += CreditEntry.Section(
                title = department,
                subtitle = "${members.size}",
                topGap = !firstInCrew,
                jumpKey = if (firstInCrew) "crew" else null
            )
            members.forEach { person ->
                out += CreditEntry.Person(person, if (firstInCrew) "crew" else null)
                firstInCrew = false
            }
            firstInCrew = false
        }
        // Anyone whose department TMDB did not name still belongs on the page.
        val known = credits.departments.toSet()
        val strays = credits.crew.filter { it.department !in known }
        if (strays.isNotEmpty()) {
            out += CreditEntry.Section(
                title = "Other",
                subtitle = "${strays.size}",
                topGap = true,
                jumpKey = null
            )
            strays.forEach { out += CreditEntry.Person(it, null) }
        }
    }

    return out
}
