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
import local.mediahub.tv.core.CreditPersonDto
import local.mediahub.tv.core.TitleCreditsDto
import local.mediahub.tv.core.TvDesignMetricsDto
import local.mediahub.tv.ui.components.CinemaPanel
import local.mediahub.tv.ui.components.FaceTargetHeight
import local.mediahub.tv.ui.components.FaceTargetWidth
import local.mediahub.tv.ui.components.GridKeyAction
import local.mediahub.tv.ui.components.GridMoveResult
import local.mediahub.tv.ui.components.LocalTvDesignConfig
import local.mediahub.tv.ui.components.PosterTargetHeight
import local.mediahub.tv.ui.components.PosterTargetWidth
import local.mediahub.tv.ui.components.RequestFocusOnAppear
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
internal fun FullCreditsAdaptiveBody(
    layoutId: String,
    credits: TitleCreditsDto,
    entries: List<CreditEntry>,
    imageUrlFor: (String?, String) -> String?,
    onBindDownFromBack: ((() -> Unit) -> Unit),
    onFocusBack: () -> Unit,
    onPersonClick: (Int, String) -> Unit
) {
    val metrics = LocalTvDesignConfig.current.metricsFor("fullCreditsLayout")
    when (layoutId) {
        "credits-portrait-grid" -> CreditsPortraitGridLayout(
            credits = credits,
            metrics = metrics,
            imageUrlFor = imageUrlFor,
            onBindDownFromBack = onBindDownFromBack,
            onFocusBack = onFocusBack,
            onPersonClick = onPersonClick
        )
        "credits-split-spotlight" -> CreditsSplitSpotlightLayout(
            entries = entries,
            metrics = metrics,
            imageUrlFor = imageUrlFor,
            onBindDownFromBack = onBindDownFromBack,
            onFocusBack = onFocusBack,
            onPersonClick = onPersonClick
        )
        "credits-two-col" -> CreditsTwoColLayout(
            credits = credits,
            metrics = metrics,
            imageUrlFor = imageUrlFor,
            onBindDownFromBack = onBindDownFromBack,
            onFocusBack = onFocusBack,
            onPersonClick = onPersonClick
        )
    }
}

/* ----------------------------------------------------------- 1. Portrait Grid */

private data class CreditDepartmentTab(
    val id: String,
    val label: String,
    val people: List<CreditPersonDto>
)

@Composable
private fun CreditsPortraitGridLayout(
    credits: TitleCreditsDto,
    metrics: TvDesignMetricsDto,
    imageUrlFor: (String?, String) -> String?,
    onBindDownFromBack: ((() -> Unit) -> Unit),
    onFocusBack: () -> Unit,
    onPersonClick: (Int, String) -> Unit
) {
    val tabs = remember(credits) {
        val list = mutableListOf<CreditDepartmentTab>()
        val allPeople = credits.directors + credits.cast + credits.crew
        if (allPeople.isNotEmpty()) {
            list += CreditDepartmentTab("all", "All (${allPeople.size})", allPeople)
        }
        if (credits.directors.isNotEmpty()) {
            list += CreditDepartmentTab("directors", "Directing (${credits.directors.size})", credits.directors)
        }
        if (credits.cast.isNotEmpty()) {
            list += CreditDepartmentTab("cast", "Cast (${credits.cast.size})", credits.cast)
        }
        for (dept in credits.departments) {
            val members = credits.crew.filter { it.department == dept }
            if (members.isNotEmpty()) {
                list += CreditDepartmentTab("dept:$dept", "$dept (${members.size})", members)
            }
        }
        val known = credits.departments.toSet()
        val strays = credits.crew.filter { it.department !in known }
        if (strays.isNotEmpty()) {
            list += CreditDepartmentTab("other", "Other (${strays.size})", strays)
        }
        list
    }

    var selectedTabIdx by remember(tabs.size) { mutableIntStateOf(0) }
    val activePeople = tabs.getOrNull(selectedTabIdx)?.people.orEmpty()

    val tabsState = rememberLazyListState()
    val tabsController = rememberTvLazyRowController(tabsState)
    val gridState = rememberLazyGridState()
    val gridController = rememberTvLazyGridController(gridState)
    val scope = rememberCoroutineScope()

    val cols = if (metrics.safeGridColumns > 0) metrics.safeGridColumns.coerceIn(2, 8) else 5
    val lastRow = (activePeople.lastIndex).coerceAtLeast(0) / cols

    LaunchedEffect(tabs.size) {
        onBindDownFromBack { tabsController.focusRemembered(scope, tabs.size) }
    }
    RequestFocusOnAppear(tabsController.requesterFor(0), key = "credits-tabs-${tabs.size}")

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
            itemsIndexed(tabs, key = { idx, t -> "${t.id}:$idx" }) { index, tab ->
                val selected = index == selectedTabIdx
                var focused by remember { mutableStateOf(false) }
                val shape = RoundedCornerShape(TvDimens.RadiusPill)
                Box(
                    modifier = Modifier
                        .tvLazyRowItem(
                            controller = tabsController,
                            index = index,
                            totalCount = tabs.size,
                            blockDown = activePeople.isEmpty(),
                            onFocused = { selectedTabIdx = index }
                        )
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.key) {
                                Key.DirectionUp -> {
                                    onFocusBack()
                                    true
                                }
                                Key.DirectionDown -> {
                                    if (activePeople.isNotEmpty()) {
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
                                if (activePeople.isNotEmpty()) {
                                    gridController.focusTarget(scope, 0, isTopRow = true)
                                }
                            }
                        )
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = tab.label,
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
                items = activePeople,
                key = { idx, p -> "portrait-${p.personId}-${p.kind}-${p.job}:$idx" }
            ) { index, person ->
                val row = index / cols
                val col = index % cols
                var focused by remember { mutableStateOf(false) }
                val shape = RoundedCornerShape(radius)
                val imgUrl = imageUrlFor(person.profilePath, "w342")

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .blockDpadEdges(
                            left = col == 0,
                            right = col == cols - 1 || index == activePeople.lastIndex,
                            down = row >= lastRow
                        )
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (val move = resolveStrictGridMove(index, activePeople.size, cols, ev.key)) {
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
                                        tabsController.focusRemembered(scope, tabs.size)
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
                            onClick = { onPersonClick(person.personId, person.name) }
                        )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(TvDimens.PosterAspect)
                            .background(MediaHubColors.Elevated),
                        contentAlignment = Alignment.Center
                    ) {
                        if (imgUrl != null) {
                            AsyncImage(
                                model = rememberArtworkRequest(imgUrl, PosterTargetWidth, PosterTargetHeight),
                                contentDescription = person.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text(
                                text = person.name.take(1).uppercase(),
                                color = MediaHubColors.TextDim,
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                        if (person.episodeCount > 0) {
                            Text(
                                text = "${person.episodeCount} ep",
                                color = MediaHubColors.TextPrimary,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(MediaHubColors.Background.copy(alpha = 0.82f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = person.name,
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        val roleText = person.character.ifBlank { person.job }.ifBlank { person.department }
                        if (roleText.isNotBlank()) {
                            Text(
                                text = roleText,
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

/* ----------------------------------------------------------- 2. Split Spotlight */

@Composable
private fun CreditsSplitSpotlightLayout(
    entries: List<CreditEntry>,
    metrics: TvDesignMetricsDto,
    imageUrlFor: (String?, String) -> String?,
    onBindDownFromBack: ((() -> Unit) -> Unit),
    onFocusBack: () -> Unit,
    onPersonClick: (Int, String) -> Unit
) {
    val listState = rememberLazyListState()
    val listController = rememberTvLazyColumnController(listState)
    val scope = rememberCoroutineScope()
    val firstPersonIndex = remember(entries) { entries.indexOfFirst { it is CreditEntry.Person } }
    val lastPersonIndex = remember(entries) { entries.indexOfLast { it is CreditEntry.Person } }
    var focusedPerson by remember(entries) {
        mutableStateOf(
            entries.filterIsInstance<CreditEntry.Person>().firstOrNull()?.person
        )
    }

    LaunchedEffect(firstPersonIndex) {
        if (firstPersonIndex >= 0) {
            onBindDownFromBack {
                listController.focusRemembered(scope, fallbackIndex = firstPersonIndex)
            }
        }
    }
    if (firstPersonIndex >= 0) {
        RequestFocusOnAppear(listController.requesterFor(firstPersonIndex), key = "credits-split-$firstPersonIndex")
    }

    val padH = metrics.safeScreenPaddingH.dp
    val panelRatio = metrics.safePreviewPanelRatio

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = padH, end = padH, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(metrics.safeSectionSpacing.dp)
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f - panelRatio)
                .fillMaxHeight(),
            contentPadding = PaddingValues(top = 4.dp, bottom = 42.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            entries.forEachIndexed { index, entry ->
                item(key = "split-${entry.key}:$index") {
                    when (entry) {
                        is CreditEntry.Section -> CreditSectionHeader(entry)
                        is CreditEntry.Person -> CreditPersonRow(
                            person = entry.person,
                            imageUrl = imageUrlFor(entry.person.profilePath, "w300"),
                            focusRequester = listController.requesterFor(index),
                            modifier = Modifier
                                .blockDpadEdges(left = true, right = true, down = index == lastPersonIndex)
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp && index == firstPersonIndex) {
                                        onFocusBack()
                                        true
                                    } else false
                                }
                                .onFocusChanged { st ->
                                    if (st.hasFocus) {
                                        focusedPerson = entry.person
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

        CinemaPanel(
            cornerRadius = TvDimens.RadiusLarge,
            modifier = Modifier
                .weight(panelRatio)
                .fillMaxHeight()
                .padding(top = 4.dp)
        ) {
            Crossfade(
                targetState = focusedPerson,
                animationSpec = tween(Motion.FastMs),
                label = "creditSpotlight"
            ) { person ->
                if (person != null) {
                    val portraitUrl = imageUrlFor(person.profilePath, "w500")
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(TvDimens.PosterAspect)
                                .clipToShape(RoundedCornerShape(14.dp))
                                .background(MediaHubColors.Elevated)
                                .border(1.dp, MediaHubColors.Border, RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (portraitUrl != null) {
                                AsyncImage(
                                    model = rememberArtworkRequest(portraitUrl, PosterTargetWidth, PosterTargetHeight),
                                    contentDescription = person.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    text = person.name.take(1).uppercase(),
                                    color = MediaHubColors.TextDim,
                                    fontSize = 44.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            0.7f to Color.Transparent,
                                            1f to MediaHubColors.Surface.copy(alpha = 0.65f)
                                        )
                                    )
                            )
                        }
                        Text(
                            text = person.name,
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val dept = person.department.ifBlank {
                                if (person.kind == "cast") "Acting" else "Crew"
                            }
                            CreditMetaBadge(dept, accent = true)
                            if (person.episodeCount > 0) {
                                CreditMetaBadge(
                                    if (person.episodeCount == 1) "1 episode" else "${person.episodeCount} episodes"
                                )
                            }
                        }
                        val role = person.character.ifBlank { person.job }
                        if (role.isNotBlank()) {
                            Text(
                                text = role,
                                color = MediaHubColors.TextMuted,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "Press OK to view filmography",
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

/* ----------------------------------------------------------- 3. Two-Column Directory */

private data class CreditGridSection(
    val title: String,
    val subtitle: String,
    val members: List<CreditPersonDto>
)

@Composable
private fun CreditsTwoColLayout(
    credits: TitleCreditsDto,
    metrics: TvDesignMetricsDto,
    imageUrlFor: (String?, String) -> String?,
    onBindDownFromBack: ((() -> Unit) -> Unit),
    onFocusBack: () -> Unit,
    onPersonClick: (Int, String) -> Unit
) {
    val sections = remember(credits) {
        val out = mutableListOf<CreditGridSection>()
        if (credits.directors.isNotEmpty()) {
            out += CreditGridSection("Director(s)", "${credits.directors.size}", credits.directors)
        }
        if (credits.cast.isNotEmpty()) {
            out += CreditGridSection("Cast", "${credits.cast.size} credited", credits.cast)
        }
        for (dept in credits.departments) {
            val members = credits.crew.filter { it.department == dept }
            if (members.isNotEmpty()) {
                out += CreditGridSection(dept, "${members.size}", members)
            }
        }
        val known = credits.departments.toSet()
        val strays = credits.crew.filter { it.department !in known }
        if (strays.isNotEmpty()) {
            out += CreditGridSection("Other", "${strays.size}", strays)
        }
        out
    }

    val cols = 2
    val gridState = rememberLazyGridState()
    val gridController = rememberTvLazyGridController(gridState)
    val scope = rememberCoroutineScope()

    val sectionStarts = remember(sections) {
        val list = mutableListOf<Int>()
        var idx = 0
        sections.forEach { sec ->
            list += idx
            idx += 1 + sec.members.size
        }
        list
    }
    val firstTargetIndex = remember(sections) {
        sections.indices.firstOrNull { sections[it].members.isNotEmpty() }
            ?.let { sectionStarts[it] + 1 } ?: -1
    }

    LaunchedEffect(firstTargetIndex) {
        if (firstTargetIndex >= 0) {
            onBindDownFromBack {
                gridController.focusRemembered(scope, fallbackLayoutIndex = firstTargetIndex)
            }
        }
    }
    if (firstTargetIndex >= 0) {
        RequestFocusOnAppear(gridController.requesterFor(firstTargetIndex), key = "credits-twocol-$firstTargetIndex")
    }

    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp

    LazyVerticalGrid(
        columns = GridCells.Fixed(cols),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = padH, end = padH, top = 6.dp, bottom = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        sections.forEachIndexed { sIdx, sec ->
            val headerIdx = sectionStarts[sIdx]
            item(
                span = { GridItemSpan(maxLineSpan) },
                key = "twocol-head-$sIdx-${sec.title}"
            ) {
                Row(
                    modifier = Modifier.padding(top = if (sIdx == 0) 4.dp else 14.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = sec.title,
                        color = MediaHubColors.Accent,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    CreditMetaBadge(sec.subtitle)
                }
            }

            val lastRow = (sec.members.lastIndex).coerceAtLeast(0) / cols
            gridItemsIndexed(
                items = sec.members,
                key = { mIdx, p -> "twocol-$sIdx-${p.personId}-${p.job}:$mIdx" }
            ) { mIdx, person ->
                val layoutIndex = headerIdx + 1 + mIdx
                val row = mIdx / cols
                val col = mIdx % cols
                val isTopSecRow = sIdx == 0 && row == 0
                val isVeryLastRow = sIdx == sections.lastIndex && row == lastRow
                val atRightEdge = col == cols - 1 || mIdx == sec.members.lastIndex

                CreditPersonRow(
                    person = person,
                    imageUrl = imageUrlFor(person.profilePath, "w300"),
                    focusRequester = gridController.requesterFor(layoutIndex),
                    modifier = Modifier
                        .blockDpadEdges(left = col == 0, right = atRightEdge, down = isVeryLastRow)
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.key) {
                                Key.DirectionLeft -> if (col == 0) true else {
                                    gridController.focusTarget(scope, layoutIndex - 1, isTopRow = isTopSecRow, isBottomRow = isVeryLastRow)
                                    true
                                }
                                Key.DirectionRight -> if (atRightEdge) true else {
                                    gridController.focusTarget(scope, layoutIndex + 1, isTopRow = isTopSecRow, isBottomRow = isVeryLastRow)
                                    true
                                }
                                Key.DirectionUp -> when {
                                    row > 0 -> {
                                        val targetM = mIdx - cols
                                        gridController.focusTarget(
                                            scope,
                                            headerIdx + 1 + targetM,
                                            isTopRow = sIdx == 0 && targetM < cols
                                        )
                                        true
                                    }
                                    sIdx > 0 -> {
                                        val prevIdx = (sIdx - 1 downTo 0).firstOrNull { sections[it].members.isNotEmpty() }
                                        if (prevIdx != null) {
                                            val prevSec = sections[prevIdx]
                                            val prevLastRowStart = (prevSec.members.lastIndex / cols) * cols
                                            val targetM = (prevLastRowStart + col).coerceAtMost(prevSec.members.lastIndex)
                                            gridController.focusTarget(
                                                scope,
                                                sectionStarts[prevIdx] + 1 + targetM,
                                                isTopRow = prevIdx == 0 && targetM < cols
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
                                    row < lastRow -> {
                                        val targetM = (mIdx + cols).coerceAtMost(sec.members.lastIndex)
                                        gridController.focusTarget(
                                            scope,
                                            headerIdx + 1 + targetM,
                                            isBottomRow = sIdx == sections.lastIndex && targetM / cols == lastRow
                                        )
                                        true
                                    }
                                    else -> {
                                        val nextIdx = (sIdx + 1..sections.lastIndex).firstOrNull { sections[it].members.isNotEmpty() }
                                        if (nextIdx != null) {
                                            val nextSec = sections[nextIdx]
                                            val targetM = col.coerceAtMost(nextSec.members.lastIndex)
                                            gridController.focusTarget(
                                                scope,
                                                sectionStarts[nextIdx] + 1 + targetM,
                                                isBottomRow = nextIdx == sections.lastIndex && nextSec.members.size <= cols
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
                                    isTopRow = isTopSecRow,
                                    isBottomRow = isVeryLastRow,
                                    scope = scope
                                )
                            }
                        },
                    onClick = { onPersonClick(person.personId, person.name) }
                )
            }
        }
    }
}

@Composable
private fun CreditMetaBadge(text: String, accent: Boolean = false) {
    Text(
        text = text,
        color = if (accent) MediaHubColors.TextPrimary else MediaHubColors.TextMuted,
        style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp
        ),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (accent) MediaHubColors.Accent.copy(alpha = 0.22f) else MediaHubColors.Elevated)
            .border(
                1.dp,
                if (accent) MediaHubColors.Accent.copy(alpha = 0.6f) else MediaHubColors.Border,
                RoundedCornerShape(6.dp)
            )
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}
