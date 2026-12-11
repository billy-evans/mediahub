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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import local.mediahub.tv.core.FilmographyDto
import local.mediahub.tv.core.FilmographyTitleDto
import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.ui.AppViewModel
import local.mediahub.tv.ui.Route
import local.mediahub.tv.ui.components.CountPill
import local.mediahub.tv.ui.components.LocalRowFocusMemory
import local.mediahub.tv.ui.components.LocalTvDesignConfig
import local.mediahub.tv.ui.components.PosterCard
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.ui.components.ScreenAtmosphere
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.rememberArtworkRequest
import local.mediahub.tv.ui.components.rememberRowContainer
import local.mediahub.tv.ui.components.rememberRowFocusMemory
import local.mediahub.tv.ui.components.rememberRowItem
import local.mediahub.tv.ui.components.rememberTvLazyGridController
import local.mediahub.tv.ui.components.tvClickable
import local.mediahub.tv.ui.components.clipToShape
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.TvDimens

/**
 * Everything a person worked on, grouped by what they did.
 *
 * Acting first, then Directing, Writing and Production, then the rest — each
 * group a poster grid sorted by popularity, which is the order a viewer wants
 * when they are deciding what to watch rather than reading a résumé. The jump
 * menu down the left moves between groups, the same idiom as the full-credits
 * page.
 *
 * A credit the catalogue does not hold is dimmed rather than hidden: it is still
 * part of the filmography, and its absence is information.
 */
@Composable
fun PersonScreen(
    vm: AppViewModel,
    route: Route.Person,
    onClose: () -> Unit,
    onOpenTitle: (MediaItemDto) -> Unit
) {
    val rowMemory = rememberRowFocusMemory()
    var person by remember { mutableStateOf<FilmographyDto?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var retryTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(route.personId, retryTick) {
        loading = true
        error = null
        try {
            person = vm.hub.personFilmography(route.personId)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Could not load this person"
        } finally {
            loading = false
        }
    }

    val data = person
    val sections = data?.sections.orEmpty()
    val grid = rememberLazyGridState()
    val gridController = rememberTvLazyGridController(grid)
    val scope = rememberCoroutineScope()
    var pendingJump by remember { mutableStateOf<String?>(null) }
    val jumpRequesters = remember(sections.size) { List(sections.size.coerceAtLeast(1)) { FocusRequester() } }
    var lastJumpIndex by remember { mutableIntStateOf(0) }
    val jumpMenuFocus = jumpRequesters.first()
    val layoutId = LocalTvDesignConfig.current.personLayout
    var downFromBackAction by remember(layoutId) {
        mutableStateOf<() -> Unit>({
            if (sections.isNotEmpty()) {
                runCatching { jumpRequesters[lastJumpIndex.coerceIn(0, sections.lastIndex)].requestFocus() }
            }
        })
    }
    // The page must own the remote when it opens (see StudioScreen).
    val backFocus = remember { FocusRequester() }
    if (loading || error != null || sections.isEmpty()) {
        // Loading, empty or failed: the header's Back button holds the remote
        // so the D-pad is never dead on this page.
        RequestFocusOnAppear(backFocus, "person-back")
    } else if (layoutId == "person-classic" || layoutId.isBlank()) {
        RequestFocusOnAppear(jumpMenuFocus)
    }

    // Item number of each group's heading & first title in LazyVerticalGrid layout indices.
    val sectionStartGridIndices = remember(sections) {
        val list = mutableListOf<Int>()
        var idx = 0
        sections.forEach { section ->
            list += idx // heading at idx, first title at idx + 1
            idx += 1 + section.titles.size
        }
        list
    }
    val headingIndex = remember(sections) {
        val map = mutableMapOf<String, Int>()
        sections.forEachIndexed { sIdx, section ->
            map[section.department] = sectionStartGridIndices[sIdx]
        }
        map
    }
    val firstTitleGridIndex = remember(sections) {
        sections.indices.firstOrNull { sections[it].titles.isNotEmpty() }
            ?.let { sectionStartGridIndices[it] + 1 } ?: -1
    }
    LaunchedEffect(pendingJump, sections.size) {
        val target = pendingJump ?: return@LaunchedEffect
        val sIdx = sections.indexOfFirst { it.department == target }
        val index = headingIndex[target] ?: return@LaunchedEffect
        grid.animateScrollToItem(index)
        if (sIdx >= 0 && sections[sIdx].titles.isNotEmpty()) {
            gridController.focusTarget(
                scope = scope,
                targetLayoutIndex = index + 1,
                isTopRow = sIdx == 0,
                isBottomRow = sIdx == sections.lastIndex && sections[sIdx].titles.size <= 5
            )
        }
        pendingJump = null
    }

    androidx.compose.runtime.CompositionLocalProvider(LocalRowFocusMemory provides rowMemory) {
    ScreenAtmosphere {
    if (layoutId == "person-hero-rails" && !loading && error == null && sections.isNotEmpty() && data != null) {
        PersonAdaptiveBody(
            layoutId = layoutId,
            data = data,
            fallbackName = route.name,
            imageUrlFor = { path, size -> vm.api.imageUrl(path, size) },
            backFocus = backFocus,
            onBindDownFromBack = { downFromBackAction = it },
            onClose = onClose,
            onOpenTitle = onOpenTitle
        )
    } else {
    Column(modifier = Modifier.fillMaxSize()) {
        PersonHeader(
            name = data?.name ?: route.name,
            profilePath = data?.profilePath,
            birthday = data?.birthday.orEmpty(),
            knownFor = data?.knownFor.orEmpty(),
            api = { path -> vm.api.imageUrl(path, "w300") },
            counts = data?.counts?.let { "${it.available} of ${it.total} in your library" }.orEmpty(),
            backFocus = backFocus,
            hasContent = sections.isNotEmpty(),
            onNavigateDown = { downFromBackAction() },
            onClose = onClose
        )

        Spacer(Modifier.height(10.dp))

        when {
            loading -> LoadingState("Loading their work…")
            error != null -> ErrorState(error.orEmpty(), onRetry = { retryTick++ })
            sections.isEmpty() -> EmptyState("No credits", "TMDB has nothing recorded for them.")
            layoutId != "person-classic" && layoutId.isNotBlank() && data != null -> PersonAdaptiveBody(
                layoutId = layoutId,
                data = data,
                fallbackName = route.name,
                imageUrlFor = { path, size -> vm.api.imageUrl(path, size) },
                backFocus = backFocus,
                onBindDownFromBack = { downFromBackAction = it },
                onClose = onClose,
                onOpenTitle = onOpenTitle
            )
            else -> Row(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .width(210.dp)
                        .fillMaxHeight()
                        .padding(start = TvDimens.ScreenPaddingH, end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    sections.forEachIndexed { jumpIndex, section ->
                        var focused by remember { mutableStateOf(false) }
                        val shape = RoundedCornerShape(TvDimens.Radius)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .blockDpadEdges(left = true, down = jumpIndex == sections.lastIndex)
                                .onPreviewKeyEvent { event ->
                                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when (event.key) {
                                        Key.DirectionUp -> if (jumpIndex == 0) {
                                            runCatching { backFocus.requestFocus() }
                                            true
                                        } else {
                                            false
                                        }
                                        Key.DirectionRight -> {
                                            if (firstTitleGridIndex >= 0) {
                                                gridController.focusRemembered(scope, fallbackLayoutIndex = firstTitleGridIndex)
                                            }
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
                                    focusRequester = jumpRequesters.getOrNull(jumpIndex),
                                    onFocusChanged = {
                                        focused = it
                                        if (it) lastJumpIndex = jumpIndex
                                    },
                                    onClick = { pendingJump = section.department }
                                )
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = section.department,
                                color = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = section.count.toString(),
                                color = if (focused) MediaHubColors.Background else MediaHubColors.TextDim,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    state = grid,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 4.dp,
                        end = TvDimens.ScreenPaddingH,
                        top = TvDimens.GridTopPadding,
                        bottom = 56.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(TvDimens.CardGap),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val cols = 5
                    sections.forEachIndexed { sectionIndex, section ->
                        val headerGridIdx = sectionStartGridIndices[sectionIndex]
                        item(
                            span = { GridItemSpan(maxLineSpan) },
                            key = "head-${section.department}"
                        ) {
                            Column(modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)) {
                                Text(
                                    text = section.department,
                                    color = MediaHubColors.Accent,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Black
                                )
                                Text(
                                    text = "${section.count} " +
                                        if (section.count == 1) "credit" else "credits",
                                    color = MediaHubColors.TextDim,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                        val lastSectionRow = (section.titles.lastIndex).coerceAtLeast(0) / cols
                        itemsIndexed(
                            items = section.titles,
                            key = { _, credit -> "c-${section.department}-${credit.mediaType}-${credit.id}" }
                        ) { creditIndex, credit ->
                            val item = credit.asItem()
                            val layoutIndex = headerGridIdx + 1 + creditIndex
                            val row = creditIndex / cols
                            val col = creditIndex % cols
                            val isTopSectionRow = sectionIndex == 0 && row == 0
                            val isVeryLastRow = sectionIndex == sections.lastIndex && row == lastSectionRow
                            val atRightEdge = col == cols - 1 || creditIndex == section.titles.lastIndex
                            Box(
                                modifier = Modifier
                                    .graphicsLayer {
                                        alpha = if (credit.available) 1f else 0.45f
                                    }
                                    .blockDpadEdges(right = atRightEdge, down = isVeryLastRow)
                                    .onPreviewKeyEvent { event ->
                                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                        when (event.key) {
                                            Key.DirectionLeft -> if (col == 0) {
                                                runCatching { jumpRequesters[lastJumpIndex.coerceIn(0, sections.lastIndex)].requestFocus() }
                                                true
                                            } else {
                                                gridController.focusTarget(scope, layoutIndex - 1, isTopRow = isTopSectionRow, isBottomRow = isVeryLastRow)
                                                true
                                            }
                                            Key.DirectionRight -> if (atRightEdge) {
                                                true
                                            } else {
                                                gridController.focusTarget(scope, layoutIndex + 1, isTopRow = isTopSectionRow, isBottomRow = isVeryLastRow)
                                                true
                                            }
                                            Key.DirectionUp -> when {
                                                row > 0 -> {
                                                    val targetCredit = creditIndex - cols
                                                    gridController.focusTarget(
                                                        scope = scope,
                                                        targetLayoutIndex = headerGridIdx + 1 + targetCredit,
                                                        isTopRow = sectionIndex == 0 && targetCredit < cols
                                                    )
                                                    true
                                                }
                                                sectionIndex > 0 -> {
                                                    val prevIdx = (sectionIndex - 1 downTo 0).firstOrNull { sections[it].titles.isNotEmpty() }
                                                    if (prevIdx != null) {
                                                        val prevSec = sections[prevIdx]
                                                        val prevLastRowStart = (prevSec.titles.lastIndex / cols) * cols
                                                        val targetCredit = (prevLastRowStart + col).coerceAtMost(prevSec.titles.lastIndex)
                                                        gridController.focusTarget(
                                                            scope = scope,
                                                            targetLayoutIndex = sectionStartGridIndices[prevIdx] + 1 + targetCredit,
                                                            isTopRow = prevIdx == 0 && targetCredit < cols
                                                        )
                                                    } else {
                                                        runCatching { backFocus.requestFocus() }
                                                    }
                                                    true
                                                }
                                                else -> {
                                                    runCatching { backFocus.requestFocus() }
                                                    true
                                                }
                                            }
                                            Key.DirectionDown -> when {
                                                row < lastSectionRow -> {
                                                    val targetCredit = (creditIndex + cols).coerceAtMost(section.titles.lastIndex)
                                                    gridController.focusTarget(
                                                        scope = scope,
                                                        targetLayoutIndex = headerGridIdx + 1 + targetCredit,
                                                        isBottomRow = sectionIndex == sections.lastIndex && targetCredit / cols == lastSectionRow
                                                    )
                                                    true
                                                }
                                                else -> {
                                                    val nextIdx = (sectionIndex + 1..sections.lastIndex).firstOrNull { sections[it].titles.isNotEmpty() }
                                                    if (nextIdx != null) {
                                                        val nextSec = sections[nextIdx]
                                                        val targetCredit = col.coerceAtMost(nextSec.titles.lastIndex)
                                                        gridController.focusTarget(
                                                            scope = scope,
                                                            targetLayoutIndex = sectionStartGridIndices[nextIdx] + 1 + targetCredit,
                                                            isBottomRow = nextIdx == sections.lastIndex && nextSec.titles.size <= cols
                                                        )
                                                    }
                                                    true
                                                }
                                            }
                                            else -> false
                                        }
                                    }
                                    .onFocusChanged { st ->
                                        if (st.hasFocus) {
                                            gridController.noteFocused(
                                                layoutIndex = layoutIndex,
                                                isTopRow = isTopSectionRow,
                                                isBottomRow = isVeryLastRow,
                                                scope = scope
                                            )
                                        }
                                    }
                            ) {
                                PosterCard(
                                    item = item,
                                    imageUrl = vm.api.imageUrl(credit.posterPath, "w500"),
                                    focusRequester = gridController.requesterFor(layoutIndex),
                                    onClick = { onOpenTitle(item) }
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
    }
}

@Composable
private fun PersonHeader(
    name: String,
    profilePath: String?,
    birthday: String,
    knownFor: String,
    counts: String,
    api: (String?) -> String?,
    backFocus: FocusRequester? = null,
    hasContent: Boolean = false,
    onNavigateDown: () -> Unit = {},
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = TvDimens.ScreenPaddingH, end = TvDimens.ScreenPaddingH, top = 32.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .blockDpadEdges(left = true, right = true, up = true, down = !hasContent)
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown && hasContent) {
                        onNavigateDown()
                        true
                    } else {
                        false
                    }
                }
        ) {
            BackButton(onClick = onClose, focusRequester = backFocus)
        }
        Spacer(Modifier.width(14.dp))
        Box(
            modifier = Modifier
                .size(64.dp)
                .clipToShape(CircleShape)
                .background(MediaHubColors.Elevated)
                .border(1.5.dp, MediaHubColors.Border, CircleShape)
        ) {
            val url = api(profilePath)
            if (url != null) {
                AsyncImage(
                    model = url,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = name,
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.headlineLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (counts.isNotBlank()) {
                    CountPill(text = counts)
                }
            }
            val line = listOf(knownFor, birthday)
                .filter { it.isNotBlank() }
                .joinToString("  ·  ")
            if (line.isNotBlank()) {
                Text(
                    text = line,
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
    }
}

/** The filmography's credit in the shape the poster tiles want. */
internal fun FilmographyTitleDto.asItem() = MediaItemDto(
    id = id,
    tmdbId = id,
    mediaType = mediaType,
    title = title,
    name = title,
    posterPath = posterPath,
    backdropPath = backdropPath,
    releaseDate = releaseDate,
    voteAverage = voteAverage,
    voteCount = voteCount
)
