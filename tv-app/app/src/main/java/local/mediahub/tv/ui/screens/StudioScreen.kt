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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.core.StudioPageDto
import local.mediahub.tv.ui.AppViewModel
import local.mediahub.tv.ui.Route
import local.mediahub.tv.ui.components.CountPill
import local.mediahub.tv.ui.components.GridKeyAction
import local.mediahub.tv.ui.components.GridMoveResult
import local.mediahub.tv.ui.components.LocalTvDesignConfig
import local.mediahub.tv.ui.components.PosterCard
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.ui.components.ScreenAtmosphere
import local.mediahub.tv.ui.components.StudioLogoTarget
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.clipToShape
import local.mediahub.tv.ui.components.rememberArtworkRequest
import local.mediahub.tv.ui.components.rememberTvLazyGridController
import local.mediahub.tv.ui.components.resolveStrictGridMove
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.TvDimens

/**
 * Everything a studio made, films and series together, most popular first.
 *
 * A production company and a TV network are different things in TMDB but the
 * same thing to a viewer, so they are one kind of page and one list.
 */
@Composable
fun StudioScreen(
    vm: AppViewModel,
    route: Route.Studio,
    onClose: () -> Unit,
    onOpenTitle: (MediaItemDto) -> Unit
) {
    var page by remember { mutableStateOf<StudioPageDto?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var retryTick by remember { mutableIntStateOf(0) }
    val backFocus = remember { FocusRequester() }
    val gridState = rememberLazyGridState()
    val gridController = rememberTvLazyGridController(gridState)
    val scope = rememberCoroutineScope()

    LaunchedEffect(route.studioId, route.kind, retryTick) {
        loading = true
        error = null
        try {
            page = vm.hub.studioPage(route.studioId, route.kind)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Could not load this studio"
        } finally {
            loading = false
        }
    }

    val data = page
    val titles = data?.titles.orEmpty()
    val layoutId = LocalTvDesignConfig.current.studioLayout
    var downFromBackAction by remember(layoutId) {
        mutableStateOf<() -> Unit>({ gridController.focusRemembered(scope, fallbackLayoutIndex = 0) })
    }

    if (loading || error != null || titles.isEmpty()) {
        // Loading, empty or failed: Back is the only control that exists, so
        // it holds the remote rather than leaving the route dead.
        RequestFocusOnAppear(backFocus, "studio-back")
    } else if (layoutId == "studio-classic" || layoutId.isBlank()) {
        RequestFocusOnAppear(gridController.requesterFor(0))
    }

    ScreenAtmosphere {
    if (layoutId == "studio-banner-preview" && !loading && error == null && titles.isNotEmpty()) {
        StudioAdaptiveBody(
            layoutId = layoutId,
            page = data,
            fallbackName = route.name,
            titles = titles,
            imageUrlFor = { path, size -> vm.api.imageUrl(path, size) },
            backFocus = backFocus,
            onBindDownFromBack = { downFromBackAction = it },
            onClose = onClose,
            onOpenTitle = onOpenTitle
        )
    } else {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = TvDimens.ScreenPaddingH, end = TvDimens.ScreenPaddingH, top = 32.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .blockDpadEdges(left = true, right = true, up = true, down = titles.isEmpty())
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown && titles.isNotEmpty()) {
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
            val logo = vm.api.imageUrl(data?.logoPath, "w300")
            if (logo != null) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clipToShape(RoundedCornerShape(10.dp))
                        .background(StudioLogoPlate)
                        .border(1.dp, MediaHubColors.Border, RoundedCornerShape(10.dp))
                ) {
                    AsyncImage(
                        model = rememberArtworkRequest(
                            logo, StudioLogoTarget, StudioLogoTarget, coil.size.Scale.FIT
                        ),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(4.dp)
                    )
                }
                Spacer(Modifier.width(14.dp))
            }
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = data?.name?.ifBlank { route.name } ?: route.name,
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.headlineLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!loading && titles.isNotEmpty()) {
                        CountPill(text = "${titles.size} titles")
                    }
                }
                Text(
                    text = if (data?.kind == "network") "Network" else "Studio",
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        when {
            loading -> LoadingState("Loading their titles…")
            error != null -> ErrorState(error.orEmpty(), onRetry = { retryTick++ })
            titles.isEmpty() -> EmptyState("Nothing here", "No titles are recorded for this studio.")
            layoutId != "studio-classic" && layoutId.isNotBlank() -> StudioAdaptiveBody(
                layoutId = layoutId,
                page = data,
                fallbackName = route.name,
                titles = titles,
                imageUrlFor = { path, size -> vm.api.imageUrl(path, size) },
                backFocus = backFocus,
                onBindDownFromBack = { downFromBackAction = it },
                onClose = onClose,
                onOpenTitle = onOpenTitle
            )
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(5),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = TvDimens.ScreenPaddingH,
                    end = TvDimens.ScreenPaddingH,
                    top = TvDimens.GridTopPadding,
                    bottom = 56.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(TvDimens.CardGap),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val cols = 5
                val lastRow = (titles.lastIndex).coerceAtLeast(0) / cols
                itemsIndexed(titles, key = { _, it -> "${it.mediaType}-${it.tmdbId}-${it.id}" }) { index, item ->
                    val row = index / cols
                    val col = index % cols
                    Box(
                        modifier = Modifier
                            .graphicsLayer { alpha = if (item.available) 1f else 0.45f }
                            .blockDpadEdges(
                                left = col == 0,
                                right = col == cols - 1 || index == titles.lastIndex,
                                down = row >= lastRow
                            )
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (val move = resolveStrictGridMove(index, titles.size, cols, event.key)) {
                                    is GridMoveResult.MoveTo -> {
                                        gridController.focusTarget(
                                            scope = scope,
                                            targetLayoutIndex = move.index,
                                            isTopRow = move.index < cols,
                                            isBottomRow = move.index / cols >= lastRow
                                        )
                                        true
                                    }
                                    is GridMoveResult.Action -> when (move.action) {
                                        GridKeyAction.EdgeUp -> {
                                            runCatching { backFocus.requestFocus() }
                                            true
                                        }
                                        GridKeyAction.EdgeLeft, GridKeyAction.Stay -> true
                                    }
                                    null -> false
                                }
                            }
                            .onFocusChanged { st ->
                                if (st.hasFocus) {
                                    gridController.noteFocused(
                                        layoutIndex = index,
                                        isTopRow = row == 0,
                                        isBottomRow = row >= lastRow,
                                        scope = scope
                                    )
                                }
                            }
                    ) {
                        PosterCard(
                            item = item,
                            imageUrl = vm.api.imageUrl(item.posterPath, "w500"),
                            focusRequester = gridController.requesterFor(index),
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
