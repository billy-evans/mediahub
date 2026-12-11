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
import local.mediahub.tv.ui.components.PosterCard
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.ui.components.ScreenAtmosphere
import local.mediahub.tv.ui.components.rememberArtworkRequest
import local.mediahub.tv.ui.components.rememberRowContainer
import local.mediahub.tv.ui.components.rememberRowFocusMemory
import local.mediahub.tv.ui.components.rememberRowItem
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
    var pendingJump by remember { mutableStateOf<String?>(null) }
    // The grid swallows Left/Right for its own traversal, so focus at the first
    // column would never reach the jump menu on the left. This hands it over
    // explicitly, and the menu's first item is focused directly.
    val jumpMenuFocus = remember { FocusRequester() }
    // The page must own the remote when it opens (see StudioScreen).
    val backFocus = remember { FocusRequester() }
    if (!loading && error == null && sections.isNotEmpty()) {
        RequestFocusOnAppear(jumpMenuFocus)
    } else {
        // Loading, empty or failed: the header's Back button holds the remote
        // so the D-pad is never dead on this page.
        RequestFocusOnAppear(backFocus, "person-back")
    }
    var focusedCreditColumn by remember { mutableStateOf(-1) }

    // Item number of each group's heading, so a jump is exact.
    val headingIndex = remember(sections) {
        val map = mutableMapOf<String, Int>()
        var index = 0
        sections.forEach { section ->
            map[section.department] = index
            index += 1 + section.titles.size
        }
        map
    }
    LaunchedEffect(pendingJump, sections.size) {
        val target = pendingJump ?: return@LaunchedEffect
        val index = headingIndex[target] ?: return@LaunchedEffect
        grid.animateScrollToItem(index)
        pendingJump = null
    }

    androidx.compose.runtime.CompositionLocalProvider(LocalRowFocusMemory provides rowMemory) {
    ScreenAtmosphere {
    Column(modifier = Modifier.fillMaxSize()) {
        PersonHeader(
            name = data?.name ?: route.name,
            profilePath = data?.profilePath,
            birthday = data?.birthday.orEmpty(),
            knownFor = data?.knownFor.orEmpty(),
            api = { path -> vm.api.imageUrl(path, "w300") },
            counts = data?.counts?.let { "${it.available} of ${it.total} in your library" }.orEmpty(),
            backFocus = backFocus,
            onClose = onClose
        )

        Spacer(Modifier.height(10.dp))

        when {
            loading -> LoadingState("Loading their work…")
            error != null -> ErrorState(error.orEmpty(), onRetry = { retryTick++ })
            sections.isEmpty() -> EmptyState("No credits", "TMDB has nothing recorded for them.")
            else -> Row(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .width(210.dp)
                        .fillMaxHeight()
                        .padding(start = TvDimens.ScreenPaddingH, end = 8.dp)
                        .rememberRowContainer("person-jump"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    sections.forEachIndexed { jumpIndex, section ->
                        var focused by remember { mutableStateOf(false) }
                        val shape = RoundedCornerShape(TvDimens.Radius)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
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
                                .rememberRowItem("person-jump", jumpIndex)
                                .tvClickable(
                                    focusRequester = if (jumpIndex == 0) jumpMenuFocus else null,
                                    onFocusChanged = { focused = it },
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
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = section.count.toString(),
                                color = if (focused) MediaHubColors.Background else MediaHubColors.TextDim,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown &&
                                event.key == Key.DirectionLeft &&
                                focusedCreditColumn == 0
                            ) {
                                runCatching { jumpMenuFocus.requestFocus() }
                                true
                            } else {
                                false
                            }
                        }
                ) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    state = grid,
                    modifier = Modifier.fillMaxSize().rememberRowContainer("person-credits"),
                    contentPadding = PaddingValues(
                        start = 4.dp,
                        end = TvDimens.ScreenPaddingH,
                        top = TvDimens.GridTopPadding,
                        bottom = 48.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(TvDimens.CardGap),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    var runningIndex = 0
                    sections.forEach { section ->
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
                        val sectionOffset = runningIndex
                        runningIndex += section.titles.size
                        itemsIndexed(
                            items = section.titles,
                            key = { _, credit -> "c-${section.department}-${credit.mediaType}-${credit.id}" }
                        ) { creditIndex, credit ->
                            val item = credit.asItem()
                            Box(
                                modifier = Modifier
                                    .graphicsLayer {
                                        alpha = if (credit.available) 1f else 0.45f
                                    }
                                    .rememberRowItem("person-credits", sectionOffset + creditIndex)
                                    .onFocusChanged {
                                        if (it.isFocused) focusedCreditColumn = creditIndex % 5
                                    }
                            ) {
                                PosterCard(
                                    item = item,
                                    imageUrl = vm.api.imageUrl(credit.posterPath, "w500"),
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

@Composable
private fun PersonHeader(
    name: String,
    profilePath: String?,
    birthday: String,
    knownFor: String,
    counts: String,
    api: (String?) -> String?,
    backFocus: FocusRequester? = null,
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = TvDimens.ScreenPaddingH, end = TvDimens.ScreenPaddingH, top = 32.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BackButton(onClick = onClose, focusRequester = backFocus)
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
private fun FilmographyTitleDto.asItem() = MediaItemDto(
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
