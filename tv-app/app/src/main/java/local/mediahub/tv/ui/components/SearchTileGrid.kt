package local.mediahub.tv.ui.components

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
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
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.TvDimens

/** One tile in the Cast & Crew or Studios grid. */
data class SearchTile(
    val key: String,
    val title: String,
    val subtitle: String,
    val imageUrl: String?,
    val round: Boolean,
    val plate: Boolean = false
)

/**
 * Cast & Crew and Studios results in exactly the Titles layout: a five-across
 * grid using the same measurements as the poster grid, plus the same right-hand
 * panel. The tiles keep their look (round portraits, studio logo plates).
 */
@Composable
fun SearchTileGrid(
    items: List<SearchTile>,
    firstFocusRequester: FocusRequester?,
    onOpen: (SearchTile) -> Unit,
    onFocusItem: (SearchTile) -> Unit,
    onNavigateUp: (() -> Unit)? = null
) {
    var focused by remember { mutableStateOf<SearchTile?>(null) }
    val gridState = rememberLazyGridState()
    val gridController = rememberTvLazyGridController(gridState)
    val scope = rememberCoroutineScope()
    Row(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.weight(1f)) {
            val metrics = gridMetrics(
                availableWidth = maxWidth,
                availableHeight = maxHeight,
                horizontalPadding = TvDimens.ScreenPaddingH + 12.dp,
                minColumns = 5
            )
            val cols = metrics.columns
            val lastRow = (items.lastIndex).coerceAtLeast(0) / cols
            LazyVerticalGrid(
                columns = GridCells.Fixed(cols),
                state = gridState,
                contentPadding = PaddingValues(
                    start = TvDimens.ScreenPaddingH,
                    end = 12.dp,
                    top = TvDimens.GridTopPadding,
                    bottom = 84.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(metrics.horizontalGap),
                verticalArrangement = Arrangement.spacedBy(metrics.rowGap),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(items, key = { _, tile -> tile.key }) { index, tile ->
                    var isFocused by remember { mutableStateOf(false) }
                    val row = index / cols
                    val col = index % cols
                    val tileRequester = if (index == 0 && firstFocusRequester != null) {
                        firstFocusRequester
                    } else {
                        gridController.requesterFor(index)
                    }
                    val ringShape = if (tile.round) CircleShape else RoundedCornerShape(TvDimens.Radius)
                    Column(
                        modifier = Modifier
                            .width(metrics.cardWidth)
                            .clip(RoundedCornerShape(TvDimens.Radius))
                            .blockDpadEdges(
                                left = col == 0,
                                right = col == cols - 1 || index == items.lastIndex,
                                down = row >= lastRow
                            )
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (val move = resolveStrictGridMove(index, items.size, cols, event.key)) {
                                    is GridMoveResult.MoveTo -> {
                                        if (move.index == 0 && firstFocusRequester != null) {
                                            runCatching { firstFocusRequester.requestFocus() }
                                            gridController.centerItem(0, isTopRow = true, isBottomRow = lastRow == 0, scope = scope)
                                        } else {
                                            gridController.focusTarget(
                                                scope = scope,
                                                targetLayoutIndex = move.index,
                                                isTopRow = move.index < cols,
                                                isBottomRow = move.index / cols >= lastRow
                                            )
                                        }
                                        true
                                    }
                                    is GridMoveResult.Action -> when (move.action) {
                                        GridKeyAction.EdgeUp -> {
                                            onNavigateUp?.invoke()
                                            true
                                        }
                                        GridKeyAction.EdgeLeft, GridKeyAction.Stay -> true
                                    }
                                    null -> false
                                }
                            }
                            .tvClickable(
                                focusRequester = tileRequester,
                                onFocusChanged = {
                                    isFocused = it
                                    if (it) {
                                        focused = tile
                                        onFocusItem(tile)
                                        gridController.noteFocused(
                                            layoutIndex = index,
                                            isTopRow = row == 0,
                                            isBottomRow = row >= lastRow,
                                            scope = scope
                                        )
                                    }
                                },
                                onClick = { onOpen(tile) }
                            )
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // The cell keeps the poster cell's 2:3 footprint, so the
                        // rows line up with Titles exactly; the portrait inside
                        // is a circle, the studio mark fills the plate.
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(TvDimens.PosterAspect)
                                .graphicsLayer {
                                    shadowElevation = if (isFocused) 14f else 0f
                                    ambientShadowColor = Color.White
                                    spotShadowColor = Color.White
                                    this.shape = ringShape
                                }
                                .clip(ringShape)
                                .background(
                                    if (tile.plate) StudioPlate
                                    else MediaHubColors.Elevated
                                )
                                .then(
                                    if (isFocused) {
                                        Modifier.border(2.dp, MediaHubColors.FocusRing, ringShape)
                                    } else {
                                        Modifier.border(1.dp, MediaHubColors.Border, ringShape)
                                    }
                                )
                        ) {
                            if (tile.round) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .align(Alignment.Center)
                                        .clip(CircleShape)
                                ) {
                                    TileArt(tile)
                                }
                            } else {
                                TileArt(tile)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = tile.title,
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (tile.subtitle.isNotEmpty()) {
                            Text(
                                text = tile.subtitle,
                                color = MediaHubColors.TextDim,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // The same panel width and padding the Titles page gives its panel.
        Box(
            modifier = Modifier
                .weight(0.52f)
                .fillMaxSize()
                .padding(start = 18.dp, end = TvDimens.ScreenPaddingH, top = TvDimens.GridTopPadding, bottom = 24.dp)
                .cinemaPanel(cornerRadius = 18.dp, shadow = 16f)
                .padding(18.dp),
            contentAlignment = Alignment.Center
        ) {
            val tile = focused ?: items.firstOrNull()
            if (tile != null) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val panelShape = if (tile.round) CircleShape else RoundedCornerShape(TvDimens.RadiusLarge)
                    Box(
                        modifier = Modifier
                            .size(136.dp)
                            .clipToShape(panelShape)
                            .background(if (tile.plate) StudioPlate else MediaHubColors.Elevated)
                            .border(1.dp, MediaHubColors.Border, panelShape)
                    ) {
                        TileArt(tile)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = tile.title,
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.headlineMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (tile.subtitle.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = tile.subtitle,
                            color = MediaHubColors.TextMuted,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }
        }
    }
}

/** Readable behind both a black A24 mark and a white Warner Bros one. */
private val StudioPlate = Color(0xFFA6ACB6)

@Composable
private fun TileArt(tile: SearchTile) {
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
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = tile.title.take(1),
                color = MediaHubColors.TextDim,
                style = MaterialTheme.typography.headlineMedium
            )
        }
    }
}