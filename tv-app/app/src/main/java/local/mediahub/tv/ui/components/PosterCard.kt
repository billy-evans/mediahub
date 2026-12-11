package local.mediahub.tv.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.size.Scale
import local.mediahub.tv.BuildConfig
import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.Motion
import local.mediahub.tv.ui.theme.TvDimens

/**
 * The title tile used in grids, where the cell size is fixed: the card lifts
 * and brightens on focus and the caption stays underneath. Shelves use
 * [CarouselPosterCard] instead, because there the size is the shelf's decision.
 */
@Composable
fun PosterCard(
    item: MediaItemDto,
    imageUrl: String?,
    modifier: Modifier = Modifier,
    width: Dp = TvDimens.CardWidthMedium,
    subtitleOverride: String? = null,
    showProgress: Boolean = false,
    downloaded: Boolean = false,
    page: CoverPage = CoverPage.Browse,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    // The art's measured pixel size once it is laid out. Grids use it to warm
    // the next screenful at exactly the size the draw resolves to — the only
    // way a prefetch can share Coil's cache key with a layout-sized draw.
    onImageSize: ((IntSize) -> Unit)? = null
) {
    CompactPosterCard(
        item = item,
        imageUrl = imageUrl,
        modifier = modifier,
        width = width,
        subtitleOverride = subtitleOverride,
        showProgress = showProgress,
        downloaded = downloaded,
        page = page,
        focusRequester = focusRequester,
        onImageSize = onImageSize,
        onClick = onClick,
        onLongClick = onLongClick
    )
}

/* ---------------------------------------------------------------- row card */

/**
 * A shelf tile whose size is decided by the shelf, not by the card.
 *
 * The shelf measures every card itself and hands down an exact width, because
 * the whole point of the row is that the selected card stays in one place while
 * the others slide underneath it. What the card still owns is its *look*:
 * [expand] is 0 for a resting poster and 1 for the wide selected card, and the
 * artwork, the scrim and the caption all follow it. It is read in draw and
 * layout lambdas rather than in composition, so the slide re-lays-out the two
 * cards that are growing or shrinking and re-composes none of them.
 */
@Composable
fun CarouselPosterCard(
    item: MediaItemDto,
    imageUrl: String?,
    backdropUrl: String?,
    resolvedBackdropUrl: (() -> String?)?,
    resolvedSubtitle: (() -> String?)?,
    expand: () -> Float,
    wideArtwork: Boolean,
    rank: Int?,
    showProgress: Boolean,
    downloaded: Boolean = false,
    page: CoverPage = CoverPage.Home,
    modifier: Modifier = Modifier,
    onFocusChanged: ((Boolean) -> Unit)? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?
) {
    var focused by remember { mutableStateOf(false) }
    // When this card took the remote, so the wide art's arrival can be timed.
    var focusAtMs by remember(item) { mutableStateOf(0L) }
    val ringColor = animateColorAsState(
        targetValue = if (focused) Color.White else MediaHubColors.Border,
        animationSpec = tween(Motion.FastMs),
        label = "carouselRing"
    )

    // Warm the landscape still while the card is merely near the slot: the
    // download then starts before the viewer gets there, so arriving is instant.
    val context = LocalContext.current
    LaunchedEffect(backdropUrl) {
        context.prefetchArtwork(backdropUrl)
    }

    // Only the card that owns the remote reads the hover cache, so a shelf of
    // resting posters does no work and one prefetch cannot recompose the row.
    val artUrl = if (focused) (resolvedBackdropUrl?.invoke() ?: backdropUrl) else backdropUrl
    // A still that has not decoded yet must not be revealed as a black panel:
    // the poster stays on screen until the landscape art is actually there.
    var wideReady by remember(imageUrl, artUrl) { mutableStateOf(false) }

    val shape = RoundedCornerShape(TvDimens.Radius)
    val labels = coverLabels(item, page, downloaded, rank)

    Box(
        modifier = modifier
            .graphicsLayer {
                shadowElevation = if (focused) 18f else 0f
                ambientShadowColor = Color.White
                spotShadowColor = Color.White
                this.shape = shape
            }
            .clipToShape(shape)
            .background(MediaHubColors.Elevated)
            .animatedBorder(if (focused) 2.dp else 1.dp, ringColor, TvDimens.Radius)
            .tvClickable(
                onFocusChanged = {
                    focused = it
                    if (it) {
                        focusAtMs = android.os.SystemClock.elapsedRealtime()
                        if (BuildConfig.DEBUG || BuildConfig.FRAME_STATS) {
                            android.util.Log.i(
                                "MediaHubArt",
                                "focus title\"${item.resolvedTitle}\" warm=$wideReady"
                            )
                        }
                    }
                    onFocusChanged?.invoke(it)
                },
                onLongClick = onLongClick,
                onClick = onClick
            )
    ) {
        // The poster is always there and fades out as the wide art fades in.
        Box(
            modifier = Modifier
                .fillMaxSize()
                // Stay opaque. Fading the poster out as the card grows meant
                // that leaving the card cross-faded poster -> wide art through
                // the card's grey background, which is the black flash. With the
                // poster always there the wide art simply dissolves back to it.
                .graphicsLayer { alpha = 1f }
        ) {
            Artwork(
                url = imageUrl,
                fallback = item.resolvedTitle,
                alpha = 1f,
                width = PosterTargetWidth,
                height = PosterTargetHeight,
                modifier = Modifier.fillMaxSize()
            )
        }

        if (wideArtwork) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // The still is revealed as the card grows into the
                        // focused slot.
                        alpha = expand().coerceIn(0f, 1f)
                    }
            ) {
                Artwork(
                    url = artUrl ?: imageUrl,
                    fallback = item.resolvedTitle,
                    alpha = 1f,
                    // The landscape still is warmed at the shelf's 640x360; a
                    // card with no still falls back to its poster, which is
                    // warmed at the poster size — so each branch shares its own
                    // cache key with the prefetch.
                    width = if (artUrl != null) StillTargetWidth else PosterTargetWidth,
                    height = if (artUrl != null) StillTargetHeight else PosterTargetHeight,
                    modifier = Modifier.fillMaxSize(),
                    onLoaded = {
                        wideReady = true
                        if (BuildConfig.DEBUG || BuildConfig.FRAME_STATS) {
                            val since = focusAtMs
                            if (since > 0L) {
                                android.util.Log.i(
                                    "MediaHubArt",
                                    "ready title\"${item.resolvedTitle}\" " +
                                        "ms=${android.os.SystemClock.elapsedRealtime() - since}"
                                )
                            }
                        }
                    }
                )
            }
        }

        // Keep the top labels legible over bright key-art.
        if (labels.any {
                it.alignment == CoverAlignment.TopStart || it.alignment == CoverAlignment.TopEnd
            }) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0x99000000),
                            1f to Color.Transparent
                        )
                    )
            )
        }

        // One stack per corner. A label can sit anywhere, so two labels on the
        // same card may belong to different edges; grouping by alignment is what
        // makes the editor's per-label position true on the TV.
        CoverLabelStacks(
            labels = labels,
            topInset = 7.dp,
            bottomInset = if (focused) 58.dp else 8.dp
        )

        // The rank is part of the label stack, not a second big numeral: one cover
        // cannot say "TOP 10 · #3" twice.

        // The selected card names the title along its bottom edge and repeats
        // the line the grid tiles carry under theirs (year · type · rating).
        // Only the card holding the remote composes it, and it fades in with the
        // card's growth, so during a slide the two cards cross-fade rather than
        // one caption popping over the other.
        if (focused) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = ((expand() - 0.35f) / 0.65f).coerceIn(0f, 1f)
                    }
                    .background(Color(0xB3000000))
                    .padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 8.dp)
            ) {
                Column {
                    Text(
                        text = item.resolvedTitle,
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = resolvedSubtitle?.invoke() ?: defaultSubtitle(item),
                        color = MediaHubColors.TextMuted,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (showProgress && item.progressFraction > 0f) {
            ProgressBar(
                fraction = item.progressFraction,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(3.dp)
            )
        }

        // Personal state sits at the bottom right. On the selected wide card the
        // caption strip owns that edge, so the labels lift above it rather than
        // being painted over; CoverLabelStacks applies that bottom inset.
    }
}

/**
 * Draw every label in the corner it belongs to.
 *
 * Four independent full-width stacks would overlap when, say, NEW is top-right
 * and IN CINEMAS is top-left. Splitting the width in half instead made a word
 * like DOWNLOADED break into three lines on a 104 dp shelf poster. So each edge
 * is a column of full-width groups: the left group first, the right group
 * below it, each group wrapping only within itself. Every label stays on its
 * chosen side, no label is ever painted over another, and no single word is
 * forced to wrap because the other corner is occupied.
 */
@Composable
private fun BoxScope.CoverLabelStacks(
    labels: List<CoverLabel>,
    topInset: Dp,
    bottomInset: Dp
) {
    val gap = LocalLabelConfig.current.gap.dp
    val topGroups = listOf(
        labels.filter { it.alignment == CoverAlignment.TopStart },
        labels.filter { it.alignment == CoverAlignment.TopEnd }
    ).filter { it.isNotEmpty() }
    val bottomGroups = listOf(
        labels.filter { it.alignment == CoverAlignment.BottomStart },
        labels.filter { it.alignment == CoverAlignment.BottomEnd }
    ).filter { it.isNotEmpty() }

    if (topGroups.isNotEmpty()) {
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(start = 6.dp, end = 6.dp, top = topInset),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            topGroups.forEach { group ->
                CoverLabelStack(
                    labels = group,
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(
                        gap,
                        if (group.first().alignment == CoverAlignment.TopStart) {
                            Alignment.Start
                        } else {
                            Alignment.End
                        }
                    )
                )
            }
        }
    }

    if (bottomGroups.isNotEmpty()) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 6.dp, end = 6.dp, bottom = bottomInset),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            bottomGroups.forEach { group ->
                CoverLabelStack(
                    labels = group,
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(
                        gap,
                        if (group.first().alignment == CoverAlignment.BottomStart) {
                            Alignment.Start
                        } else {
                            Alignment.End
                        }
                    )
                )
            }
        }
    }
}

/* --------------------------------------------------------------- grid card */

@Composable
private fun CompactPosterCard(
    item: MediaItemDto,
    imageUrl: String?,
    modifier: Modifier,
    width: Dp,
    subtitleOverride: String?,
    showProgress: Boolean,
    downloaded: Boolean,
    page: CoverPage,
    focusRequester: FocusRequester? = null,
    onImageSize: ((IntSize) -> Unit)? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?
) {
    var focused by remember { mutableStateOf(false) }
    val lift = animateFloatAsState(
        targetValue = if (focused) 1.045f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 620f),
        label = "gridLift"
    )
    val ringColor = animateColorAsState(
        targetValue = if (focused) Color.White else MediaHubColors.Border,
        animationSpec = tween(Motion.FastMs),
        label = "gridRing"
    )

    val shape = RoundedCornerShape(TvDimens.Radius)
    val labels = coverLabels(item, page, downloaded)

    Column(
        modifier = modifier
            .width(width)
            .graphicsLayer {
                scaleX = lift.value
                scaleY = lift.value
            }
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onLongClick = onLongClick,
                onClick = onClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(TvDimens.PosterAspect)
                .graphicsLayer {
                    shadowElevation = if (focused) 16f else 0f
                    ambientShadowColor = Color.White
                    spotShadowColor = Color.White
                    this.shape = shape
                }
                .clipToShape(shape)
                .background(MediaHubColors.Elevated)
                .animatedBorder(if (focused) 2.dp else 1.dp, ringColor, TvDimens.Radius)
                .then(
                    if (onImageSize != null) {
                        Modifier.onSizeChanged { onImageSize(it) }
                    } else {
                        Modifier
                    }
                )
        ) {
            Artwork(
                url = imageUrl,
                fallback = item.resolvedTitle,
                alpha = 1f,
                modifier = Modifier.fillMaxSize()
            )

            // Only a resume bar needs the help; the status pill sits on its own
            // filled background. Flat, not a gradient, for the same reason as
            // the row card: a grid of these is a lot of gradient area.
            if (showProgress && item.progressFraction > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .fillMaxHeight(0.3f)
                        .background(Color(0x8C000000))
                )
            }

            // Everything that applies, wrapped: release state at the top left,
            // personal state at the bottom right. No priority cut — a label that
            // exists stays readable. One stack per corner, as on the row card.
            CoverLabelStacks(
                labels = labels,
                topInset = 6.dp,
                bottomInset = 6.dp
            )

            if (showProgress && item.progressFraction > 0f) {
                ProgressBar(
                    fraction = item.progressFraction,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(4.dp)
                )
            }

            // Ready offline and already in My List, said in words, at the bottom
            // in their own hues; the same four-corner stacks as the row card.
        }

        // Exactly the height the grid reserves for a caption. Left to its own
        // devices the two lines measured about the same, but only by accident of
        // font padding; a row is now poster + this, so the grid's arithmetic and
        // the tile's drawing cannot disagree and clip a title.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(TvDimens.GridCaptionHeight)
                .padding(top = 5.dp)
        ) {
            Text(
                text = item.resolvedTitle,
                color = if (focused) Color.White else MediaHubColors.TextPrimary.copy(alpha = 0.90f),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = if (focused) FontWeight.Bold else FontWeight.SemiBold
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            val subtitle = subtitleOverride ?: defaultSubtitle(item, includeVotes = false)
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    color = MediaHubColors.TextDim,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/* ------------------------------------------------------------------ pieces */

@Composable
private fun Artwork(
    url: String?,
    fallback: String,
    alpha: Float,
    modifier: Modifier = Modifier,
    // The exact decode size when this surface is warmed by a prefetch (a shelf
    // card is); null for a surface that is not (a grid tile), where Coil's
    // layout size is already the cheapest correct answer.
    width: Int? = null,
    height: Int? = null,
    scale: Scale = Scale.FILL,
    onLoaded: (() -> Unit)? = null
) {
    if (url != null) {
        AsyncImage(
            model = rememberArtworkRequest(url, width, height, scale),
            contentDescription = fallback,
            contentScale = ContentScale.Crop,
            alpha = alpha.coerceIn(0f, 1f),
            onSuccess = { onLoaded?.invoke() },
            modifier = modifier
        )
    } else if (alpha > 0.01f) {
        Box(
            modifier = modifier
                .graphicsLayer { this.alpha = alpha }
                .background(
                    Brush.verticalGradient(
                        listOf(MediaHubColors.ElevatedHigh, MediaHubColors.Surface)
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = fallback.take(1).uppercase(),
                color = MediaHubColors.TextDim,
                fontSize = 24.sp,
                fontWeight = FontWeight.Black
            )
        }
    }
}

@Composable
private fun ProgressBar(fraction: Float, modifier: Modifier = Modifier) {
    Box(modifier = modifier.background(Color(0x66FFFFFF))) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction)
                .background(MediaHubColors.Accent)
        )
    }
}

/* ------------------------------------------------------------ shared bits */

/**
 * What is behind a rating, for the line under it: "14k votes".
 *
 * A 4.6 from 57 votes and a 4.6 from 14,000 are not the same claim, and the
 * number alone cannot say which it is. Null when there are no votes to mention,
 * so a caller can leave the rating clean.
 */
fun voteCountLabel(voteCount: Int): String? = when {
    voteCount >= 1_000_000 -> "${voteCount / 1_000_000}M votes"
    voteCount >= 10_000 -> "${voteCount / 1000}k votes"
    voteCount == 1 -> "1 vote"
    voteCount > 1 -> "$voteCount votes"
    else -> null
}

fun defaultSubtitle(item: MediaItemDto, includeVotes: Boolean = true): String {
    val parts = mutableListOf<String>()
    if (item.year.isNotEmpty()) parts += item.year
    if (item.mediaType == "tv") parts += "Series" else parts += "Film"
    // The true TMDB average, not the weighted score the shelves are ranked by.
// That score shrinks every title toward a 6.8 prior, so a film people rate 4.6
// is displayed as 6.7 — fine for ordering a shelf, actively misleading as a
// rating. The weighted figure is kept only as a last resort, for a title that
// somehow has one and no average.
    val rating = item.voteAverage.takeIf { it > 0 }
        ?: item.weightedRating?.takeIf { it > 0 }
    if (rating != null && rating > 0) {
        // Grid tiles drop the count: three parts plus a vote label does not fit
        // the caption and was truncating to an ellipsis. The rating stays.
        val votes = if (includeVotes) voteCountLabel(item.voteCount) else null
        parts += String.format("%.1f", rating) + (votes?.let { " · $it" } ?: "")
    }
    return parts.joinToString(" · ")
}

fun statusColor(code: String): Color = when (code) {
    "in_cinemas" -> MediaHubColors.Warning.copy(alpha = 0.9f)
    "upcoming" -> MediaHubColors.LocalBlue.copy(alpha = 0.9f)
    else -> MediaHubColors.Success.copy(alpha = 0.85f)
}

/** Compact horizontal card used for cast members and similar-title lists. */
@Composable
fun WideInfoCard(
    title: String,
    subtitle: String,
    imageUrl: String?,
    modifier: Modifier = Modifier,
    width: Dp = 150.dp
) {
    var focused by remember { mutableStateOf(false) }
    val scale = animateFloatAsState(
        targetValue = if (focused) 1.05f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 620f),
        label = "wideScale"
    )
    val ringColor = animateColorAsState(
        targetValue = if (focused) Color.White else MediaHubColors.Border,
        animationSpec = tween(Motion.FastMs),
        label = "wideRing"
    )
    Column(
        modifier = modifier
            .width(width)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(TvDimens.StillAspect)
                .clipToShape(RoundedCornerShape(TvDimens.Radius))
                .background(MediaHubColors.Elevated)
                .animatedBorder(
                    if (focused) 2.dp else 1.dp,
                    ringColor,
                    TvDimens.Radius
                )
        ) {
            if (imageUrl != null) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Text(
            text = title,
            modifier = Modifier.padding(top = 5.dp),
            color = MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (subtitle.isNotEmpty()) {
            Text(
                text = subtitle,
                color = MediaHubColors.TextDim,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
