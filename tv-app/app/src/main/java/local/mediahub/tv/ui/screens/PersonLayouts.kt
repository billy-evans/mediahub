package local.mediahub.tv.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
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
import local.mediahub.tv.core.FilmographyDto
import local.mediahub.tv.core.FilmographyTitleDto
import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.core.TvDesignMetricsDto
import local.mediahub.tv.ui.components.CinemaPanel
import local.mediahub.tv.ui.components.GridKeyAction
import local.mediahub.tv.ui.components.GridMoveResult
import local.mediahub.tv.ui.components.LocalTvDesignConfig
import local.mediahub.tv.ui.components.PosterCard
import local.mediahub.tv.ui.components.PosterTargetHeight
import local.mediahub.tv.ui.components.PosterTargetWidth
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.ui.components.StillTargetHeight
import local.mediahub.tv.ui.components.StillTargetWidth
import local.mediahub.tv.ui.components.TvLazyRowController
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.clipToShape
import local.mediahub.tv.ui.components.rememberArtworkRequest
import local.mediahub.tv.ui.components.rememberTvLazyColumnController
import local.mediahub.tv.ui.components.rememberTvLazyGridController
import local.mediahub.tv.ui.components.rememberTvLazyRowController
import local.mediahub.tv.ui.components.resolveStrictGridMove
import local.mediahub.tv.ui.components.tvClickable
import local.mediahub.tv.ui.components.tvLazyRowItem
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.Motion
import local.mediahub.tv.ui.theme.TvDimens

@Composable
internal fun PersonAdaptiveBody(
    layoutId: String,
    data: FilmographyDto,
    fallbackName: String,
    imageUrlFor: (String?, String) -> String?,
    backFocus: FocusRequester,
    onBindDownFromBack: ((() -> Unit) -> Unit),
    onClose: () -> Unit,
    onOpenTitle: (MediaItemDto) -> Unit
) {
    val metrics = LocalTvDesignConfig.current.metricsFor("personLayout")
    when (layoutId) {
        "person-hero-rails" -> PersonHeroRailsLayout(
            data = data,
            fallbackName = fallbackName,
            metrics = metrics,
            imageUrlFor = imageUrlFor,
            backFocus = backFocus,
            onClose = onClose,
            onOpenTitle = onOpenTitle
        )
        "person-split-sidebar" -> PersonSplitSidebarLayout(
            data = data,
            metrics = metrics,
            imageUrlFor = imageUrlFor,
            onBindDownFromBack = onBindDownFromBack,
            onFocusBack = { runCatching { backFocus.requestFocus() } },
            onOpenTitle = onOpenTitle
        )
        "person-tabs-landscape" -> PersonTabsLandscapeLayout(
            data = data,
            metrics = metrics,
            imageUrlFor = imageUrlFor,
            onBindDownFromBack = onBindDownFromBack,
            onFocusBack = { runCatching { backFocus.requestFocus() } },
            onOpenTitle = onOpenTitle
        )
    }
}

/* ----------------------------------------------------------- 1. Hero + Rails */

@Composable
private fun PersonHeroRailsLayout(
    data: FilmographyDto,
    fallbackName: String,
    metrics: TvDesignMetricsDto,
    imageUrlFor: (String?, String) -> String?,
    backFocus: FocusRequester,
    onClose: () -> Unit,
    onOpenTitle: (MediaItemDto) -> Unit
) {
    val sections = data.sections.filter { it.titles.isNotEmpty() }
    val colState = rememberLazyListState()
    val colController = rememberTvLazyColumnController(colState)
    val rowStates = remember(sections.size) { List(sections.size) { LazyListState() } }
    val rowControllers = rowStates.map { rememberTvLazyRowController(it) }
    val scope = rememberCoroutineScope()

    if (sections.isNotEmpty()) {
        RequestFocusOnAppear(rowControllers.first().requesterFor(0), key = "person-rails-${sections.size}")
    } else {
        RequestFocusOnAppear(backFocus, key = "person-rails-back")
    }

    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val cardW = (112f * metrics.safeCardScale).coerceIn(84f, 170f).dp

    LazyColumn(
        state = colState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 28.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(metrics.safeSectionSpacing.dp)
    ) {
        item(key = "person-hero-banner") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = padH),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .blockDpadEdges(left = true, right = true, up = true, down = sections.isEmpty())
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionDown && sections.isNotEmpty()) {
                                rowControllers[0].focusRemembered(scope, sections[0].titles.size)
                                true
                            } else false
                        }
                ) {
                    BackButton(onClick = onClose, focusRequester = backFocus)
                }

                CinemaPanel(
                    cornerRadius = TvDimens.RadiusLarge,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val portraitUrl = imageUrlFor(data.profilePath, "w342")
                        Box(
                            modifier = Modifier
                                .width(104.dp)
                                .aspectRatio(TvDimens.PosterAspect)
                                .clipToShape(RoundedCornerShape(12.dp))
                                .background(MediaHubColors.Elevated)
                                .border(1.dp, MediaHubColors.Border, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (portraitUrl != null) {
                                AsyncImage(
                                    model = rememberArtworkRequest(portraitUrl, PosterTargetWidth, PosterTargetHeight),
                                    contentDescription = data.name.ifBlank { fallbackName },
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    text = data.name.ifBlank { fallbackName }.take(1).uppercase(),
                                    color = MediaHubColors.TextDim,
                                    fontSize = 32.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = data.name.ifBlank { fallbackName },
                                color = MediaHubColors.TextPrimary,
                                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Black),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (data.knownFor.isNotBlank()) PersonMetaPill(data.knownFor, accent = true)
                                if (data.birthday.isNotBlank()) PersonMetaPill(data.birthday)
                                data.counts?.let {
                                    PersonMetaPill("${it.available} of ${it.total} in library")
                                }
                            }
                            if (data.biography.isNotBlank()) {
                                Text(
                                    text = data.biography,
                                    color = MediaHubColors.TextMuted,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        sections.forEachIndexed { sIdx, section ->
            val layoutIndex = sIdx + 1
            val controller = rowControllers[sIdx]
            val listState = rowStates[sIdx]
            item(key = "person-rail-${section.department}") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.padding(horizontal = padH),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = section.department,
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        PersonMetaPill("${section.titles.size}")
                    }
                    LazyRow(
                        state = listState,
                        contentPadding = PaddingValues(horizontal = padH),
                        horizontalArrangement = Arrangement.spacedBy(gap),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        itemsIndexed(
                            items = section.titles,
                            key = { idx, c -> "rail-${section.department}-${c.mediaType}-${c.id}:$idx" }
                        ) { cIdx, credit ->
                            val item = credit.asItem()
                            Box(
                                modifier = Modifier
                                    .graphicsLayer { alpha = if (credit.available) 1f else 0.45f }
                                    .tvLazyRowItem(
                                        controller = controller,
                                        index = cIdx,
                                        totalCount = section.titles.size,
                                        blockDown = sIdx == sections.lastIndex,
                                        onFocused = {
                                            colController.noteFocused(
                                                layoutIndex = layoutIndex,
                                                isTopItem = sIdx == 0,
                                                isBottomItem = sIdx == sections.lastIndex,
                                                scope = scope
                                            )
                                        }
                                    )
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                        when (ev.key) {
                                            Key.DirectionUp -> {
                                                if (sIdx == 0) {
                                                    runCatching { backFocus.requestFocus() }
                                                } else {
                                                    rowControllers[sIdx - 1].focusRemembered(scope, sections[sIdx - 1].titles.size)
                                                }
                                                true
                                            }
                                            Key.DirectionDown -> {
                                                if (sIdx < sections.lastIndex) {
                                                    rowControllers[sIdx + 1].focusRemembered(scope, sections[sIdx + 1].titles.size)
                                                }
                                                true
                                            }
                                            else -> false
                                        }
                                    }
                            ) {
                                PosterCard(
                                    item = item,
                                    imageUrl = imageUrlFor(credit.posterPath, "w500"),
                                    width = cardW,
                                    subtitleOverride = credit.role.ifBlank { null },
                                    focusRequester = controller.requesterFor(cIdx),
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

/* ----------------------------------------------------------- 2. Split Sidebar + Live Preview */

@Composable
private fun PersonSplitSidebarLayout(
    data: FilmographyDto,
    metrics: TvDesignMetricsDto,
    imageUrlFor: (String?, String) -> String?,
    onBindDownFromBack: ((() -> Unit) -> Unit),
    onFocusBack: () -> Unit,
    onOpenTitle: (MediaItemDto) -> Unit
) {
    val sections = data.sections
    val gridState = rememberLazyGridState()
    val gridController = rememberTvLazyGridController(gridState)
    val scope = rememberCoroutineScope()
    val jumpRequesters = remember(sections.size) { List(sections.size.coerceAtLeast(1)) { FocusRequester() } }
    var lastJumpIndex by remember { mutableIntStateOf(0) }
    var pendingJump by remember { mutableStateOf<String?>(null) }
    var focusedCredit by remember(sections) {
        mutableStateOf(sections.firstOrNull { it.titles.isNotEmpty() }?.titles?.firstOrNull())
    }

    val cols = if (metrics.safeGridColumns > 0) metrics.safeGridColumns.coerceIn(2, 6) else 4
    val sectionStartGridIndices = remember(sections) {
        val list = mutableListOf<Int>()
        var idx = 0
        sections.forEach { sec ->
            list += idx
            idx += 1 + sec.titles.size
        }
        list
    }
    val headingIndex = remember(sections) {
        sections.mapIndexed { sIdx, sec -> sec.department to sectionStartGridIndices[sIdx] }.toMap()
    }
    val firstTitleGridIndex = remember(sections) {
        sections.indices.firstOrNull { sections[it].titles.isNotEmpty() }
            ?.let { sectionStartGridIndices[it] + 1 } ?: -1
    }

    LaunchedEffect(sections.size) {
        onBindDownFromBack {
            if (sections.isNotEmpty()) {
                runCatching { jumpRequesters[lastJumpIndex.coerceIn(0, sections.lastIndex)].requestFocus() }
            }
        }
    }
    if (sections.isNotEmpty()) {
        RequestFocusOnAppear(jumpRequesters.first(), key = "person-split-${sections.size}")
    }

    LaunchedEffect(pendingJump, sections.size) {
        val target = pendingJump ?: return@LaunchedEffect
        val sIdx = sections.indexOfFirst { it.department == target }
        val index = headingIndex[target] ?: return@LaunchedEffect
        gridState.animateScrollToItem(index)
        if (sIdx >= 0 && sections[sIdx].titles.isNotEmpty()) {
            gridController.focusTarget(
                scope = scope,
                targetLayoutIndex = index + 1,
                isTopRow = sIdx == 0,
                isBottomRow = sIdx == sections.lastIndex && sections[sIdx].titles.size <= cols
            )
        }
        pendingJump = null
    }

    val padH = metrics.safeScreenPaddingH.dp
    val previewRatio = metrics.safePreviewPanelRatio.coerceIn(0.24f, 0.48f)

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = padH, end = padH, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(
            modifier = Modifier
                .width(184.dp)
                .fillMaxHeight()
                .padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            sections.forEachIndexed { jumpIndex, section ->
                var focused by remember { mutableStateOf(false) }
                val shape = RoundedCornerShape(TvDimens.Radius)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .blockDpadEdges(left = true, down = jumpIndex == sections.lastIndex)
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.key) {
                                Key.DirectionUp -> if (jumpIndex == 0) {
                                    onFocusBack()
                                    true
                                } else false
                                Key.DirectionRight -> {
                                    if (firstTitleGridIndex >= 0) {
                                        gridController.focusRemembered(scope, fallbackLayoutIndex = firstTitleGridIndex)
                                    }
                                    true
                                }
                                else -> false
                            }
                        }
                        .clip(shape)
                        .background(if (focused) MediaHubColors.FocusFill else MediaHubColors.Surface)
                        .border(1.dp, if (focused) MediaHubColors.FocusFill else MediaHubColors.Border, shape)
                        .tvClickable(
                            focusRequester = jumpRequesters.getOrNull(jumpIndex),
                            onFocusChanged = {
                                focused = it
                                if (it) lastJumpIndex = jumpIndex
                            },
                            onClick = { pendingJump = section.department }
                        )
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = section.department,
                        color = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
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

        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            state = gridState,
            modifier = Modifier
                .weight(1f - previewRatio)
                .fillMaxHeight(),
            contentPadding = PaddingValues(top = 12.dp, bottom = 42.dp),
            horizontalArrangement = Arrangement.spacedBy(metrics.safeCardGap.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            sections.forEachIndexed { sectionIndex, section ->
                val headerGridIdx = sectionStartGridIndices[sectionIndex]
                item(
                    span = { GridItemSpan(maxLineSpan) },
                    key = "split-head-${section.department}"
                ) {
                    Text(
                        text = "${section.department} · ${section.count}",
                        color = MediaHubColors.Accent,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Black),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = if (sectionIndex == 0) 0.dp else 10.dp)
                    )
                }

                val lastSectionRow = (section.titles.lastIndex).coerceAtLeast(0) / cols
                gridItemsIndexed(
                    items = section.titles,
                    key = { idx, credit -> "split-c-${section.department}-${credit.mediaType}-${credit.id}:$idx" }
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
                            .graphicsLayer { alpha = if (credit.available) 1f else 0.45f }
                            .blockDpadEdges(right = atRightEdge, down = isVeryLastRow)
                            .onPreviewKeyEvent { ev ->
                                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (ev.key) {
                                    Key.DirectionLeft -> if (col == 0) {
                                        runCatching { jumpRequesters[lastJumpIndex.coerceIn(0, sections.lastIndex)].requestFocus() }
                                        true
                                    } else {
                                        gridController.focusTarget(scope, layoutIndex - 1, isTopRow = isTopSectionRow, isBottomRow = isVeryLastRow)
                                        true
                                    }
                                    Key.DirectionRight -> if (atRightEdge) true else {
                                        gridController.focusTarget(scope, layoutIndex + 1, isTopRow = isTopSectionRow, isBottomRow = isVeryLastRow)
                                        true
                                    }
                                    Key.DirectionUp -> when {
                                        row > 0 -> {
                                            val targetCredit = creditIndex - cols
                                            gridController.focusTarget(
                                                scope,
                                                headerGridIdx + 1 + targetCredit,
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
                                                    scope,
                                                    sectionStartGridIndices[prevIdx] + 1 + targetCredit,
                                                    isTopRow = prevIdx == 0 && targetCredit < cols
                                                )
                                            } else onFocusBack()
                                            true
                                        }
                                        else -> {
                                            onFocusBack()
                                            true
                                        }
                                    }
                                    Key.DirectionDown -> when {
                                        row < lastSectionRow -> {
                                            val targetCredit = (creditIndex + cols).coerceAtMost(section.titles.lastIndex)
                                            gridController.focusTarget(
                                                scope,
                                                headerGridIdx + 1 + targetCredit,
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
                                                    scope,
                                                    sectionStartGridIndices[nextIdx] + 1 + targetCredit,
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
                                    focusedCredit = credit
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
                            imageUrl = imageUrlFor(credit.posterPath, "w500"),
                            focusRequester = gridController.requesterFor(layoutIndex),
                            onClick = { onOpenTitle(item) }
                        )
                    }
                }
            }
        }

        CinemaPanel(
            cornerRadius = TvDimens.RadiusLarge,
            modifier = Modifier
                .weight(previewRatio)
                .fillMaxHeight()
                .padding(top = 8.dp)
        ) {
            Crossfade(
                targetState = focusedCredit,
                animationSpec = tween(Motion.FastMs),
                label = "personSplitPreview"
            ) { credit ->
                if (credit != null) {
                    val stillUrl = imageUrlFor(credit.backdropPath ?: credit.posterPath, "w780")
                    Column(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(TvDimens.StillAspect)
                                .background(MediaHubColors.Elevated)
                        ) {
                            if (stillUrl != null) {
                                AsyncImage(
                                    model = rememberArtworkRequest(stillUrl, StillTargetWidth, StillTargetHeight),
                                    contentDescription = credit.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            0.5f to Color.Transparent,
                                            1f to MediaHubColors.Surface
                                        )
                                    )
                            )
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = credit.title,
                                color = MediaHubColors.TextPrimary,
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PersonMetaPill(if (credit.mediaType == "tv") "Series" else "Film")
                                if (credit.year.isNotBlank()) PersonMetaPill(credit.year)
                                if (credit.voteAverage > 0) {
                                    PersonMetaPill("★ ${String.format("%.1f", credit.voteAverage)}", success = true)
                                }
                            }
                            if (credit.role.isNotBlank()) {
                                PersonMetaPill("Role: ${credit.role}", accent = true)
                            }
                            PersonMetaPill(
                                text = if (credit.available) "In Library" else "Not in Library",
                                success = credit.available
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = "Press OK to open title",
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
        }
    }
}

/* ----------------------------------------------------------- 3. Tabs + 3-Col Landscape */

@Composable
private fun PersonTabsLandscapeLayout(
    data: FilmographyDto,
    metrics: TvDesignMetricsDto,
    imageUrlFor: (String?, String) -> String?,
    onBindDownFromBack: ((() -> Unit) -> Unit),
    onFocusBack: () -> Unit,
    onOpenTitle: (MediaItemDto) -> Unit
) {
    val sections = data.sections.filter { it.titles.isNotEmpty() }
    var selectedTabIdx by remember(sections.size) { mutableIntStateOf(0) }
    val activeTitles = sections.getOrNull(selectedTabIdx)?.titles.orEmpty()

    val tabsState = rememberLazyListState()
    val tabsController = rememberTvLazyRowController(tabsState)
    val gridState = rememberLazyGridState()
    val gridController = rememberTvLazyGridController(gridState)
    val scope = rememberCoroutineScope()

    val cols = if (metrics.safeGridColumns > 0) metrics.safeGridColumns.coerceIn(2, 5) else 3
    val lastRow = (activeTitles.lastIndex).coerceAtLeast(0) / cols

    LaunchedEffect(sections.size) {
        onBindDownFromBack { tabsController.focusRemembered(scope, sections.size) }
    }
    if (sections.isNotEmpty()) {
        RequestFocusOnAppear(tabsController.requesterFor(0), key = "person-tabs-${sections.size}")
    }

    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val radius = metrics.safeCardCornerRadius.dp

    Column(modifier = Modifier.fillMaxSize()) {
        LazyRow(
            state = tabsState,
            contentPadding = PaddingValues(horizontal = padH),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
        ) {
            itemsIndexed(sections, key = { idx, s -> "ptab-${s.department}:$idx" }) { index, sec ->
                val selected = index == selectedTabIdx
                var focused by remember { mutableStateOf(false) }
                val shape = RoundedCornerShape(TvDimens.RadiusPill)
                Box(
                    modifier = Modifier
                        .tvLazyRowItem(
                            controller = tabsController,
                            index = index,
                            totalCount = sections.size,
                            blockDown = activeTitles.isEmpty(),
                            onFocused = { selectedTabIdx = index }
                        )
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.key) {
                                Key.DirectionUp -> { onFocusBack(); true }
                                Key.DirectionDown -> {
                                    if (activeTitles.isNotEmpty()) {
                                        gridController.focusRemembered(scope, fallbackLayoutIndex = 0)
                                        true
                                    } else false
                                }
                                else -> false
                            }
                        }
                        .clip(shape)
                        .background(
                            when {
                                focused -> MediaHubColors.FocusFill
                                selected -> MediaHubColors.Accent.copy(alpha = 0.2f)
                                else -> MediaHubColors.Elevated
                            }
                        )
                        .border(
                            1.dp,
                            when {
                                focused -> MediaHubColors.FocusFill
                                selected -> MediaHubColors.Accent.copy(alpha = 0.65f)
                                else -> MediaHubColors.Border
                            },
                            shape
                        )
                        .tvClickable(
                            focusRequester = tabsController.requesterFor(index),
                            onFocusChanged = { focused = it },
                            onClick = {
                                selectedTabIdx = index
                                if (activeTitles.isNotEmpty()) {
                                    gridController.focusTarget(scope, 0, isTopRow = true)
                                }
                            }
                        )
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "${sec.department} (${sec.count})",
                        color = when {
                            focused -> MediaHubColors.Background
                            selected -> MediaHubColors.TextPrimary
                            else -> MediaHubColors.TextMuted
                        },
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = (12f * metrics.safeChipScale).sp
                        ),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = padH, end = padH, top = 10.dp, bottom = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            gridItemsIndexed(
                items = activeTitles,
                key = { idx, c -> "pland-${c.mediaType}-${c.id}:$idx" }
            ) { index, credit ->
                val row = index / cols
                val col = index % cols
                var focused by remember { mutableStateOf(false) }
                val shape = RoundedCornerShape(radius)
                val item = credit.asItem()
                val stillUrl = imageUrlFor(credit.backdropPath ?: credit.posterPath, "w780")

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { alpha = if (credit.available) 1f else 0.45f }
                        .blockDpadEdges(
                            left = col == 0,
                            right = col == cols - 1 || index == activeTitles.lastIndex,
                            down = row >= lastRow
                        )
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (val move = resolveStrictGridMove(index, activeTitles.size, cols, ev.key)) {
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
                                        tabsController.focusRemembered(scope, sections.size)
                                        true
                                    }
                                    GridKeyAction.EdgeLeft, GridKeyAction.Stay -> true
                                }
                                null -> false
                            }
                        }
                        .clipToShape(shape)
                        .background(if (focused) MediaHubColors.ElevatedHigh else MediaHubColors.Surface)
                        .border(
                            if (focused) 2.dp else 1.dp,
                            if (focused) MediaHubColors.FocusRing else MediaHubColors.Border,
                            shape
                        )
                        .tvClickable(
                            focusRequester = gridController.requesterFor(index),
                            onFocusChanged = { now ->
                                focused = now
                                if (now) {
                                    gridController.noteFocused(
                                        layoutIndex = index,
                                        isTopRow = row == 0,
                                        isBottomRow = row >= lastRow,
                                        scope = scope
                                    )
                                }
                            },
                            onClick = { onOpenTitle(item) }
                        )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(TvDimens.StillAspect)
                            .background(MediaHubColors.Elevated)
                    ) {
                        if (stillUrl != null) {
                            AsyncImage(
                                model = rememberArtworkRequest(stillUrl, StillTargetWidth, StillTargetHeight),
                                contentDescription = credit.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .fillMaxWidth()
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            PersonMetaPill(if (credit.mediaType == "tv") "Series" else "Film")
                            if (credit.voteAverage > 0) {
                                PersonMetaPill("★ ${String.format("%.1f", credit.voteAverage)}", success = true)
                            }
                        }
                    }
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = credit.title,
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        val sub = listOfNotNull(
                            credit.year.takeIf { it.isNotBlank() },
                            credit.role.takeIf { it.isNotBlank() }
                        ).joinToString(" · ")
                        if (sub.isNotBlank()) {
                            Text(
                                text = sub,
                                color = MediaHubColors.TextMuted,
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
}

@Composable
private fun PersonMetaPill(
    text: String,
    accent: Boolean = false,
    success: Boolean = false
) {
    Text(
        text = text,
        color = when {
            accent -> MediaHubColors.TextPrimary
            success -> MediaHubColors.Success
            else -> MediaHubColors.TextMuted
        },
        style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp
        ),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(
                when {
                    accent -> MediaHubColors.Accent.copy(alpha = 0.22f)
                    success -> MediaHubColors.Success.copy(alpha = 0.16f)
                    else -> MediaHubColors.Elevated
                }
            )
            .border(
                1.dp,
                when {
                    accent -> MediaHubColors.Accent.copy(alpha = 0.6f)
                    success -> MediaHubColors.Success.copy(alpha = 0.45f)
                    else -> MediaHubColors.Border
                },
                RoundedCornerShape(6.dp)
            )
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}
