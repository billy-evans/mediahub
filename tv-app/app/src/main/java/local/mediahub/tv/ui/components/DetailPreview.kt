package local.mediahub.tv.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.ui.homeGenreNames
import local.mediahub.tv.ui.hoverLength
import local.mediahub.tv.ui.minutesLeft
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.Motion
import local.mediahub.tv.ui.theme.TvDimens

/**
 * The panel that sits beside a grid and describes the tile the remote is on.
 *
 * Netflix's TV browse works this way: the grid never reflows, so the thing that
 * has to move is the *information* — this column cross-fades to the focused
 * title with its artwork, score, certificate, genres and synopsis. It is not a
 * focus target; the grid keeps the remote, which is what makes the movement
 * along a row of posters feel uninterrupted.
 */
@Composable
fun DetailPreviewPanel(
    item: MediaItemDto?,
    backdropUrl: String?,
    modifier: Modifier = Modifier,
    panelRatio: Float = 0.38f,
    cornerRadius: Dp? = null,
    topPadding: Dp = TvDimens.GridTopPadding,
    bottomPadding: Dp = 24.dp
) {
    Box(modifier = modifier.fillMaxSize()) {
        Crossfade(
            targetState = item,
            animationSpec = tween(Motion.StandardMs, easing = Motion.EaseStandard),
            label = "preview"
        ) { shown ->
            if (shown == null) {
                Spacer(Modifier.fillMaxSize())
            } else {
                PreviewBody(
                    item = shown,
                    backdropUrl = backdropUrl,
                    panelRatio = panelRatio,
                    cornerRadius = cornerRadius,
                    topPadding = topPadding,
                    bottomPadding = bottomPadding
                )
            }
        }
    }
}

@Composable
private fun PreviewBody(
    item: MediaItemDto,
    backdropUrl: String?,
    panelRatio: Float = 0.38f,
    cornerRadius: Dp? = null,
    topPadding: Dp = TvDimens.GridTopPadding,
    bottomPadding: Dp = 24.dp
) {
    var artReady by remember(backdropUrl) { mutableStateOf(false) }
    val metrics = currentDesignMetrics()
    val resolvedRadius = cornerRadius ?: metrics.safeCardCornerRadius.dp.coerceAtLeast(8.dp)
    val textScale = metrics.safeTextScale.coerceIn(0.8f, 1.35f)

    // The panel is not focusable, so it can never be scrolled: everything it
    // says has to fit. Measuring the space lets the synopsis take exactly the
    // lines that are left over after the artwork, title and action row, so the
    // Play affordance is always on screen and the text ends on a clean word.
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = topPadding, bottom = bottomPadding)
            .cinemaPanel(cornerRadius = resolvedRadius, shadow = 16f)
    ) {
        val innerWidth = maxWidth
        val panelHeight = maxHeight
        val isTallPanel = panelHeight >= 380.dp
        val isWidePanel = innerWidth >= 320.dp || panelRatio >= 0.40f
        val spacing = if (isTallPanel) 10.dp else 8.dp
        val lineHeight = (16f * textScale).dp
        val genreLabels = item.genres.map { it.name }.ifEmpty { item.homeGenreNames() }
        val hasProgress = item.progressFraction > 0f
        val otherFixed = 24.dp +
            24.dp + spacing +
            (if (genreLabels.isNotEmpty()) 24.dp + spacing else 0.dp) +
            (if (hasProgress) 4.dp + spacing else 0.dp) +
            20.dp + spacing
        val minOverviewLines = if (isTallPanel) 4 else 3
        val preferredOverview = lineHeight * minOverviewLines
        val maxArtShare = (panelHeight * 0.48f).coerceAtLeast(108.dp)
        val artCeiling = (panelHeight - otherFixed - preferredOverview)
            .coerceAtMost(maxArtShare)
            .coerceAtLeast(108.dp)
        val artHeight = (innerWidth * 9f / 16f).coerceAtMost(artCeiling)
        val remainingForOverview = (panelHeight - otherFixed - artHeight).coerceAtLeast(0.dp)
        val overviewLines = if (item.overview.isBlank()) {
            0
        } else {
            (remainingForOverview.value / lineHeight.value).toInt().coerceIn(0, 10)
        }

        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(artHeight)
                    .background(MediaHubColors.Elevated)
            ) {
                if (backdropUrl != null) {
                    AsyncImage(
                        model = sizedModel(backdropUrl, StillTargetWidth, StillTargetHeight),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        onSuccess = { artReady = true },
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = if (artReady) 1f else 0f }
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.40f to Color.Transparent,
                                1f to MediaHubColors.Surface
                            )
                        )
                )
                Text(
                    text = item.resolvedTitle,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    color = MediaHubColors.TextPrimary,
                    style = if (isWidePanel) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(spacing)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val rating = item.voteAverage.takeIf { it > 0 }
                        ?: item.weightedRating?.takeIf { it > 0 }
                    if (rating != null && rating > 0) {
                        Text(
                            text = "★ " + String.format("%.1f", rating) +
                                (voteCountLabel(item.voteCount)?.let { " · $it" } ?: ""),
                            color = MediaHubColors.Success,
                            fontSize = (11f * textScale).sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(MediaHubColors.Success.copy(alpha = 0.14f))
                                .border(1.dp, MediaHubColors.Success.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    if (item.year.isNotEmpty()) MetaText(item.year, textScale)
                    hoverLength(item)?.let { MetaText(it, textScale) }
                    if (item.contentRating.isNotBlank()) MaturityChip(item.contentRating, textScale)
                    if (item.progressFraction > 0f) MetaText(minutesLeft(item), textScale)
                }

                if (genreLabels.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        genreLabels.take(if (isWidePanel) 4 else 3).forEach { g ->
                            Text(
                                text = g,
                                color = MediaHubColors.TextMuted,
                                fontSize = (10f * textScale).sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(MediaHubColors.Elevated)
                                    .border(1.dp, MediaHubColors.Border, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                if (hasProgress) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(100.dp))
                            .background(MediaHubColors.BorderStrong)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(item.progressFraction)
                                .height(4.dp)
                                .background(MediaHubColors.Accent)
                        )
                    }
                }

                if (overviewLines > 0) {
                    Text(
                        text = item.overview,
                        color = MediaHubColors.TextMuted,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = (12.5f * textScale).sp,
                            lineHeight = (16.5f * textScale).sp
                        ),
                        maxLines = overviewLines,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.weight(1f))
                Text(
                    text = "Press OK to open  ·  Hold OK for menu",
                    color = MediaHubColors.TextDim,
                    style = MaterialTheme.typography.labelMedium,
                    fontSize = 10.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun MetaText(text: String, textScale: Float = 1f) {
    Text(
        text = text,
        color = MediaHubColors.TextMuted,
        fontSize = (11f * textScale).sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun MaturityChip(text: String, textScale: Float = 1f) {
    Text(
        text = text,
        color = MediaHubColors.TextPrimary.copy(alpha = 0.82f),
        fontSize = (10f * textScale).sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(RoundedCornerShape(3.dp))
            .border(1.dp, MediaHubColors.BorderStrong, RoundedCornerShape(3.dp))
            .padding(horizontal = 4.dp, vertical = 1.dp)
    )
}

/**
 * A grid and the panel that describes its focused tile.
 *
 * Wrapped here rather than in each screen so Browse, Search and My List cannot
 * drift apart: the column count, the panel width and the fade all come from one
 * place.
 */
@Composable
fun CatalogGrid(
    items: List<MediaItemDto>,
    imageUrlFor: (MediaItemDto) -> String?,
    backdropUrlFor: (MediaItemDto) -> String?,
    onClick: (MediaItemDto) -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: ((MediaItemDto) -> Unit)? = null,
    onFocusItem: (MediaItemDto) -> Unit = {},
    // Grid rows are thin; the screen upgrades the focused tile with details
    // from the title endpoint so the panel can show a full description.
    resolveItem: ((MediaItemDto) -> MediaItemDto)? = null,
    showProgress: Boolean = false,
    downloadedIds: Set<String> = emptySet(),
    loading: Boolean = false,
    page: CoverPage = CoverPage.Browse,
    autoFocusFirst: Boolean = false,
    firstFocusRequester: androidx.compose.ui.focus.FocusRequester? = null,
    focusTick: Int = 0,
    onNearEnd: (() -> Unit)? = null,
    // When set, Up from the grid's first row hands the remote to the nav bar
    // instead of letting geometric search pick whichever pill is nearest.
    onNavigateUp: (() -> Unit)? = null,
    // Change this when the list means something new (a new search term, or
    // entering the page). The side panel returns to the top-left tile and the
    // grid's cursor goes back to the top, without stealing focus.
    resetKey: Any? = null,
    minColumns: Int = 5,
    previewPanelRatio: Float? = null,
    showPreviewPanel: Boolean = true,
    contentPadding: androidx.compose.foundation.layout.PaddingValues? = null
) {
    val metrics = currentDesignMetrics()
    val effectiveRatio = (previewPanelRatio ?: metrics.safePreviewPanelRatio).coerceIn(0.20f, 0.65f)
    val effectiveMinCols = metrics.safeGridColumns.takeIf { it > 0 } ?: minColumns
    val screenPadH = metrics.safeScreenPaddingH.dp
    val resolvedPadding = contentPadding ?: androidx.compose.foundation.layout.PaddingValues(
        start = screenPadH,
        end = if (showPreviewPanel) 12.dp else screenPadH,
        top = TvDimens.GridTopPadding,
        // Room for the bottom row's title and meta line.
        bottom = 84.dp
    )

    var focused by remember { mutableStateOf<MediaItemDto?>(null) }
    var focusedIndex by remember { mutableStateOf(-1) }
    var resetTick by remember { mutableStateOf(0) }

    // Warm the art for the tiles just past the one the remote is on, including
    // the wide still the side panel shows for them. The grid itself composes a
    // tile only when it is on screen, so without this a scroll paints each
    // poster in after it arrives.
    val context = LocalContext.current
    LaunchedEffect(focusedIndex, items.size) {
        if (focusedIndex < 0 || items.isEmpty()) return@LaunchedEffect
        val last = (focusedIndex + GridWarmAhead).coerceAtMost(items.lastIndex)
        for (i in focusedIndex..last) {
            val item = items[i]
            context.prefetchArtwork(backdropUrlFor(item))
            context.prefetchArtwork(imageUrlFor(item), PosterTargetWidth, PosterTargetHeight)
        }
    }

    // The panel describes the top-left tile before anything has been hovered,
    // and resets to it whenever the caller says the list has changed meaning.
    LaunchedEffect(resetKey, items.isNotEmpty()) {
        if (items.isNotEmpty()) {
            resetTick++
            focusedIndex = 0
            focused = items.first()
            onFocusItem(items.first())
        }
    }

    val navUp = if (onNavigateUp != null) {
        Modifier.upToNavBar({ onNavigateUp() }, { focusedIndex in 0 until effectiveMinCols })
    } else {
        Modifier
    }

    Box(modifier = modifier.fillMaxSize().then(navUp)) {
    Row(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(if (showPreviewPanel) (1f - effectiveRatio).coerceAtLeast(0.30f) else 1f)
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    val fadePx = (TvDimens.GridTopPadding + 6.dp).toPx()
                    val h = size.height.coerceAtLeast(1f)
                    val clearStop = (fadePx * 0.45f / h).coerceIn(0.001f, 0.98f)
                    val solidStop = (fadePx / h).coerceIn(clearStop + 0.001f, 1f)
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.Transparent,
                            clearStop to Color.Transparent,
                            solidStop to Color.Black,
                            1f to Color.Black
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }
        ) {
            PosterGrid(
                items = items,
                imageUrlFor = imageUrlFor,
                onClick = onClick,
                modifier = Modifier.fillMaxSize(),
                onLongClick = onLongClick,
                onFocusItem = { focused = it; onFocusItem(it) },
                onFocusIndex = { focusedIndex = it },
                minColumns = effectiveMinCols,
                showProgress = showProgress,
                downloadedIds = downloadedIds,
                loading = loading,
                page = page,
                autoFocusFirst = autoFocusFirst,
                onNearEnd = onNearEnd,
                firstFocusRequester = firstFocusRequester,
                focusTick = focusTick,
                resetTick = resetTick,
                contentPadding = resolvedPadding
            )
        }
        if (showPreviewPanel) {
            val resolved = focused?.let { raw -> resolveItem?.invoke(raw) ?: raw }
            if (loading && items.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(effectiveRatio)
                        .padding(start = 18.dp, end = screenPadH)
                )
            } else {
                DetailPreviewPanel(
                    item = resolved,
                    backdropUrl = resolved?.let(backdropUrlFor),
                    panelRatio = effectiveRatio,
                    modifier = Modifier
                        .weight(effectiveRatio)
                        .padding(start = 18.dp, end = screenPadH)
                )
            }
        }
    }
    }
}

/** Tiles ahead of the remote whose artwork is warmed while the grid is used. */
private const val GridWarmAhead = 10

/**
 * An image request decoded at an explicit size, so it shares Coil's cache entry
 * with the prefetch that warmed it. The panel is the case that matters: a
 * layout-sized request decodes a w1280 backdrop again on every focus move.
 */
@androidx.compose.runtime.Composable
private fun sizedModel(url: String?, width: Int, height: Int): Any? {
    val context = androidx.compose.ui.platform.LocalContext.current
    return androidx.compose.runtime.remember(url, width, height) {
        url?.let {
            coil.request.ImageRequest.Builder(context)
                .data(it)
                .size(width, height)
                .crossfade(false)
                .build()
        }
    }
}
