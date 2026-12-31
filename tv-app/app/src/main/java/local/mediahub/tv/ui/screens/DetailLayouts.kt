package local.mediahub.tv.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.size.Scale
import kotlinx.coroutines.delay
import local.mediahub.tv.core.CreditPersonDto
import local.mediahub.tv.core.EpisodeDto
import local.mediahub.tv.core.MediaDetailsDto
import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.core.OmdbDto
import local.mediahub.tv.core.ProgressDto
import local.mediahub.tv.core.SeasonDto
import local.mediahub.tv.core.StudioDto
import local.mediahub.tv.ui.AppViewModel
import local.mediahub.tv.ui.DetailPlayTarget
import local.mediahub.tv.ui.Route
import local.mediahub.tv.ui.components.ArtworkSize
import local.mediahub.tv.ui.components.CinemaPanel
import local.mediahub.tv.ui.components.LogoBitmapCache
import local.mediahub.tv.ui.components.PosterTargetHeight
import local.mediahub.tv.ui.components.PosterTargetWidth
import local.mediahub.tv.ui.components.ProvideScreenMetrics
import local.mediahub.tv.ui.components.TvButton
import local.mediahub.tv.ui.components.TvButtonStyle
import local.mediahub.tv.ui.components.TvLazyColumnController
import local.mediahub.tv.ui.components.TvLazyRowController
import local.mediahub.tv.ui.components.artworkRequest
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.currentDesignMetrics
import local.mediahub.tv.ui.components.detailLogoDrawSize
import local.mediahub.tv.ui.components.rememberArtworkRequest
import local.mediahub.tv.ui.components.rememberTvLazyColumnController
import local.mediahub.tv.ui.formatDetailPlayLabel
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.Motion
import local.mediahub.tv.ui.theme.TvDimens

internal data class DetailLayoutModel(
    val vm: AppViewModel,
    val route: Route.Detail,
    val title: String,
    val details: MediaDetailsDto?,
    val omdb: OmdbDto?,
    val isSeries: Boolean,
    val seasons: List<SeasonDto>,
    val seasonEpisodes: List<EpisodeDto>,
    val selectedSeason: Int,
    val loadingEpisodes: Boolean,
    val episodeProgress: Map<Pair<Int, Int>, ProgressDto>,
    val focusedEpisode: EpisodeDto?,
    val focusedSimilar: MediaItemDto?,
    val playTarget: DetailPlayTarget,
    val resolving: Boolean,
    val inWatchlist: Boolean,
    val busyWatchlist: Boolean,
    val trailerKey: String,
    val trailerPreparing: Boolean,
    val localOnServer: Boolean,
    val localBadges: List<String>,
    val titleLogoUrl: String?,
    val directors: List<CreditPersonDto>,
    val crew: List<CreditPersonDto>,
    val creditsLoaded: Boolean,
    val people: List<Pair<CreditPersonDto, String>>,
    val castCount: Int,
    val totalCredits: Int,
    val studios: List<StudioDto>,
    val similar: List<MediaItemDto>,
    val collectionName: String,
    val collectionParts: List<MediaItemDto>,
    val playFocus: FocusRequester,
    val backFocus: FocusRequester,
    val tabsFocus: FocusRequester,
    val seasonsController: TvLazyRowController,
    val episodesController: TvLazyRowController,
    val suggestedController: TvLazyRowController,
    val castController: TvLazyRowController,
    val collectionController: TvLazyRowController,
    val studiosController: TvLazyRowController
)

internal data class DetailLayoutCallbacks(
    val onClose: () -> Unit,
    val onClearLogo: () -> Unit,
    val onPlay: () -> Unit,
    val onStartOver: () -> Unit,
    val onToggleWatchlist: () -> Unit,
    val onAddToQueue: () -> Unit = {},
    val onSources: () -> Unit,
    val onTrailer: () -> Unit,
    val onSelectSeason: (Int) -> Unit,
    val onOpenAllEpisodes: () -> Unit,
    val onFocusEpisode: (EpisodeDto) -> Unit,
    val onEpisodeClick: (EpisodeDto) -> Unit,
    val onEpisodeLongClick: (EpisodeDto) -> Unit,
    val onToggleEpisodeWatched: (EpisodeDto, Boolean) -> Unit,
    val onFocusSimilar: (MediaItemDto) -> Unit,
    val onOpenItem: (MediaItemDto) -> Unit,
    val onPersonClick: (Int, String) -> Unit,
    val onSeeAllCredits: () -> Unit,
    val onOpenStudio: (StudioDto) -> Unit
)

internal enum class DetailSectionKind(val tabLabel: String) {
    Episodes("Episodes"),
    Suggested("Suggested"),
    Cast("Cast & Crew"),
    Details("Details"),
    Collection("Collection")
}

internal fun mapPendingDetailTab(raw: String, availableTabs: List<String>): String? {
    val key = raw.trim().lowercase()
    val candidates = when (key) {
        "episodes", "episode" -> listOf("Episodes")
        "suggested", "similar", "more like this", "more" -> listOf("Suggested", "More Like This")
        "cast", "crew", "cast & crew", "credits" -> listOf("Cast & Crew")
        "details", "info", "overview" -> listOf("Details", "Overview")
        "collection" -> listOf("Collection")
        else -> listOf(raw.trim())
    }
    return candidates.firstNotNullOfOrNull { cand ->
        availableTabs.firstOrNull { it.equals(cand, ignoreCase = true) }
    }
}

@Composable
internal fun AdaptiveDetailLayout(
    layoutId: String,
    model: DetailLayoutModel,
    callbacks: DetailLayoutCallbacks
) {
    ProvideScreenMetrics("detailLayout") {
        when (layoutId) {
            "split-dossier" -> SplitDossierDetailLayout(model, callbacks)
            "compact-actions-first" -> CompactActionsFirstDetailLayout(model, callbacks)
            "tabbed-deck" -> TabbedDeckDetailLayout(model, callbacks)
            "floating-glass-card" -> FloatingGlassCardDetailLayout(model, callbacks)
        }
    }
}

/* ----------------------------------------------------------- Shared Section Slot & Stack Helper */

@Composable
private fun rememberSectionOrder(model: DetailLayoutModel): List<DetailSectionKind> =
    remember(
        model.isSeries,
        model.seasons.size,
        model.similar.size,
        model.people.size,
        model.collectionParts.size
    ) {
        buildList {
            if (model.isSeries && model.seasons.isNotEmpty()) add(DetailSectionKind.Episodes)
            if (model.similar.isNotEmpty()) add(DetailSectionKind.Suggested)
            if (model.people.isNotEmpty()) add(DetailSectionKind.Cast)
            add(DetailSectionKind.Details)
            if (model.collectionParts.size > 1) add(DetailSectionKind.Collection)
        }
    }

@Composable
private fun AdaptiveDetailSectionSlot(
    kind: DetailSectionKind,
    model: DetailLayoutModel,
    callbacks: DetailLayoutCallbacks,
    artDensity: Float,
    focusHandle: SectionFocusHandle,
    onNavigateUp: () -> Unit,
    onNavigateDown: (() -> Unit)?,
    onEnterSectionMode: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    when (kind) {
        DetailSectionKind.Episodes -> AdaptiveEpisodesSection(
            seasons = model.seasons,
            selectedSeason = model.selectedSeason,
            seasonEpisodes = model.seasonEpisodes,
            loadingEpisodes = model.loadingEpisodes,
            episodeProgress = model.episodeProgress,
            focusedEpisode = model.focusedEpisode ?: model.seasonEpisodes.firstOrNull(),
            seasonsController = model.seasonsController,
            episodesController = model.episodesController,
            tabsFocus = model.tabsFocus,
            artDensity = artDensity,
            imageUrlFor = { path, size -> model.vm.api.imageUrl(path, size) },
            onSelectSeason = callbacks.onSelectSeason,
            onOpenAllEpisodes = callbacks.onOpenAllEpisodes,
            onFocusEpisode = { ep ->
                onEnterSectionMode()
                callbacks.onFocusEpisode(ep)
            },
            onFocusSeason = onEnterSectionMode,
            onEpisodeClick = callbacks.onEpisodeClick,
            onEpisodeLongClick = callbacks.onEpisodeLongClick,
            onToggleWatched = callbacks.onToggleEpisodeWatched,
            onNavigateUp = onNavigateUp,
            onNavigateDown = onNavigateDown,
            focusHandle = focusHandle,
            modifier = modifier
        )

        DetailSectionKind.Suggested -> AdaptiveSuggestedSection(
            similar = model.similar,
            focusedItem = model.focusedSimilar ?: model.similar.firstOrNull(),
            suggestedController = model.suggestedController,
            tabsFocus = model.tabsFocus,
            artDensity = artDensity,
            resolveItem = model.vm::hoverDetailsFor,
            imageUrlFor = { path, size -> model.vm.api.imageUrl(path, size) },
            onFocusItem = { item ->
                onEnterSectionMode()
                callbacks.onFocusSimilar(item)
            },
            onOpenItem = callbacks.onOpenItem,
            onNavigateUp = onNavigateUp,
            onNavigateDown = onNavigateDown,
            focusHandle = focusHandle,
            modifier = modifier
        )

        DetailSectionKind.Cast -> AdaptiveCastAndCrewSection(
            people = model.people,
            castCount = model.castCount,
            totalCredits = model.totalCredits,
            directors = model.directors,
            crew = model.crew,
            castController = model.castController,
            tabsFocus = model.tabsFocus,
            artDensity = artDensity,
            imageUrlFor = { path, size -> model.vm.api.imageUrl(path, size) },
            onFocusPerson = onEnterSectionMode,
            onPersonClick = callbacks.onPersonClick,
            onSeeAll = callbacks.onSeeAllCredits,
            onNavigateUp = onNavigateUp,
            onNavigateDown = onNavigateDown,
            focusHandle = focusHandle,
            modifier = modifier
        )

        DetailSectionKind.Collection -> {
            focusHandle.onEnter = {
                model.collectionController.focusRemembered(scope, model.collectionParts.size)
            }
            CollectionSection(
                collectionName = model.collectionName,
                parts = model.collectionParts,
                currentTmdbId = model.route.tmdbId,
                collectionController = model.collectionController,
                tabsFocus = model.tabsFocus,
                imageUrlFor = { path, size -> model.vm.api.imageUrl(path, size) },
                onFocusItem = onEnterSectionMode,
                onOpenItem = callbacks.onOpenItem,
                onNavigateUp = onNavigateUp,
                onNavigateDown = onNavigateDown
            )
        }

        DetailSectionKind.Details -> AdaptiveDetailsSection(
            title = model.title,
            details = model.details,
            omdb = model.omdb,
            directors = model.directors,
            studios = model.studios,
            studiosController = model.studiosController,
            tabsFocus = model.tabsFocus,
            artDensity = artDensity,
            imageUrlFor = { path, size -> model.vm.api.imageUrl(path, size) },
            onFocusStudio = onEnterSectionMode,
            onOpenStudio = callbacks.onOpenStudio,
            onNavigateUp = onNavigateUp,
            onNavigateDown = onNavigateDown,
            focusHandle = focusHandle,
            modifier = modifier
        )
    }
}

private fun verticalSectionHeight(kind: DetailSectionKind): Dp = when (kind) {
    DetailSectionKind.Episodes -> 376.dp
    DetailSectionKind.Suggested -> 368.dp
    DetailSectionKind.Cast -> 352.dp
    DetailSectionKind.Details -> 338.dp
    DetailSectionKind.Collection -> 272.dp
}

@Composable
private fun VerticalStackedDetailShell(
    model: DetailLayoutModel,
    callbacks: DetailLayoutCallbacks,
    topPadding: Dp,
    bottomPadding: Dp,
    sectionSpacing: Dp,
    headerItemKey: String,
    sectionItemKeyPrefix: String,
    headerContent: @Composable (
        colController: TvLazyColumnController,
        onDownFromActions: () -> Unit
    ) -> Unit
) {
    val colState = rememberLazyListState()
    val colController = rememberTvLazyColumnController(colState)
    val scope = rememberCoroutineScope()
    val artDensity = LocalDensity.current.density
    val sectionOrder = rememberSectionOrder(model)
    val focusHandles = remember(model.route.key) {
        DetailSectionKind.entries.associateWith { SectionFocusHandle() }
    }

    fun isSectionFocusable(kind: DetailSectionKind): Boolean = when (kind) {
        DetailSectionKind.Details -> model.studios.isNotEmpty()
        else -> true
    }

    fun focusSectionAt(targetIdx: Int) {
        if (targetIdx !in sectionOrder.indices) return
        val layoutIndex = targetIdx + 1
        colController.centerItem(
            layoutIndex = layoutIndex,
            isTopItem = false,
            isBottomItem = targetIdx == sectionOrder.lastIndex,
            scope = scope
        )
        val kind = sectionOrder[targetIdx]
        val entered = focusHandles[kind]?.requestEnter() ?: false
        if (!entered && !isSectionFocusable(kind)) {
            val nextIdx = (targetIdx + 1 until sectionOrder.size).firstOrNull { isSectionFocusable(sectionOrder[it]) }
            if (nextIdx != null) focusSectionAt(nextIdx)
        }
    }

    fun focusAboveSection(sectionIdx: Int) {
        val prevIdx = (sectionIdx - 1 downTo 0).firstOrNull { isSectionFocusable(sectionOrder[it]) }
        if (prevIdx == null) {
            colController.centerItem(0, isTopItem = true, isBottomItem = false, scope = scope)
            runCatching { model.playFocus.requestFocus() }
        } else {
            focusSectionAt(prevIdx)
        }
    }

    fun focusBelowSection(sectionIdx: Int) {
        val nextIdx = (sectionIdx + 1 until sectionOrder.size).firstOrNull { isSectionFocusable(sectionOrder[it]) }
        if (nextIdx != null) {
            focusSectionAt(nextIdx)
        }
    }

    // Observe remote Control Panel deep-link tab selection
    val pendingTab = model.vm.pendingDetailTab
    LaunchedEffect(pendingTab, model.route.key, sectionOrder, model.creditsLoaded) {
        val raw = pendingTab ?: return@LaunchedEffect
        val mapped = mapPendingDetailTab(raw, sectionOrder.map { it.tabLabel })
        if (mapped != null) {
            val idx = sectionOrder.indexOfFirst { it.tabLabel == mapped }
            if (idx >= 0) {
                model.vm.consumePendingDetailTab()
                delay(140)
                colController.centerItem(
                    layoutIndex = idx + 1,
                    isTopItem = false,
                    isBottomItem = idx == sectionOrder.lastIndex,
                    scope = scope
                )
                delay(80)
                focusHandles[sectionOrder[idx]]?.requestEnter()
            }
        } else if (model.creditsLoaded) {
            model.vm.consumePendingDetailTab()
        }
    }

    LazyColumn(
        state = colState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(sectionSpacing)
    ) {
        item(key = headerItemKey) {
            headerContent(colController) {
                val firstIdx = sectionOrder.indexOfFirst { isSectionFocusable(it) }
                if (firstIdx >= 0) focusSectionAt(firstIdx)
            }
        }

        sectionOrder.forEachIndexed { idx, kind ->
            val layoutIndex = idx + 1
            val hasNextFocusable = (idx + 1 until sectionOrder.size).any { isSectionFocusable(sectionOrder[it]) }
            item(key = "$sectionItemKeyPrefix-${kind.name}") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(verticalSectionHeight(kind))
                ) {
                    AdaptiveDetailSectionSlot(
                        kind = kind,
                        model = model,
                        callbacks = callbacks,
                        artDensity = artDensity,
                        focusHandle = focusHandles[kind]!!,
                        onNavigateUp = { focusAboveSection(idx) },
                        onNavigateDown = if (hasNextFocusable) ({ focusBelowSection(idx) }) else null,
                        onEnterSectionMode = {
                            colController.centerItem(
                                layoutIndex = layoutIndex,
                                isTopItem = false,
                                isBottomItem = idx == sectionOrder.lastIndex,
                                scope = scope
                            )
                        }
                    )
                }
            }
        }
    }
}

/* ----------------------------------------------------------- 1. Split Dossier */

@Composable
private fun SplitDossierDetailLayout(
    model: DetailLayoutModel,
    callbacks: DetailLayoutCallbacks
) {
    val metrics = currentDesignMetrics("detailLayout")
    val padH = metrics.safeScreenPaddingH.dp
    val corner = metrics.safeCardCornerRadius.dp
    val sectionGap = metrics.safeSectionSpacing.dp.coerceAtLeast(14.dp)
    val artDensity = LocalDensity.current.density
    val scope = rememberCoroutineScope()

    VerticalStackedDetailShell(
        model = model,
        callbacks = callbacks,
        topPadding = 20.dp,
        bottomPadding = 48.dp,
        sectionSpacing = sectionGap,
        headerItemKey = "dossier-header",
        sectionItemKeyPrefix = "dossier"
    ) { colController, onDownFromActions ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = padH)
        ) {
            DetailTopNavRow(
                localOnServer = model.localOnServer,
                localBadges = model.localBadges,
                backFocus = model.backFocus,
                playFocus = model.playFocus,
                onClose = callbacks.onClose
            )
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(26.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val posterWidth = (196.dp * metrics.safeCardScale).coerceIn(136.dp, 260.dp)
                val posterUrl = model.vm.api.imageUrl(
                    model.details?.posterPath ?: model.route.posterPath,
                    ArtworkSize.poster(posterWidth, artDensity)
                )
                val posterShape = RoundedCornerShape(corner)
                Box(
                    modifier = Modifier
                        .width(posterWidth)
                        .aspectRatio(TvDimens.PosterAspect)
                        .clip(posterShape)
                        .background(MediaHubColors.Elevated)
                        .border(1.dp, MediaHubColors.BorderStrong, posterShape)
                ) {
                    if (posterUrl != null) {
                        AsyncImage(
                            model = rememberArtworkRequest(posterUrl, PosterTargetWidth, PosterTargetHeight),
                            contentDescription = model.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DetailWordmarkOrTitle(
                        title = model.title,
                        logoUrl = model.titleLogoUrl,
                        onLogoError = callbacks.onClearLogo,
                        maxLogoHeight = 68.dp,
                        maxTitleSize = 30.sp
                    )
                    DisneyMetaBar(details = model.details, omdb = model.omdb, route = model.route)
                    if (model.details?.tagline?.isNotBlank() == true) {
                        Text(
                            text = model.details.tagline,
                            color = MediaHubColors.TextPrimary.copy(alpha = 0.80f),
                            style = MaterialTheme.typography.labelLarge.copy(fontStyle = FontStyle.Italic),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val overview = model.details?.overview.orEmpty()
                    if (overview.isNotBlank()) {
                        Text(
                            text = overview,
                            color = MediaHubColors.TextMuted,
                            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 19.sp),
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    DetailActionRow(
                        mediaType = model.route.mediaType,
                        playTarget = model.playTarget,
                        resolving = model.resolving,
                        inWatchlist = model.inWatchlist,
                        busyWatchlist = model.busyWatchlist,
                        trailerKey = model.trailerKey,
                        trailerPreparing = model.trailerPreparing,
                        localOnServer = model.localOnServer,
                        playFocus = model.playFocus,
                        backFocus = model.backFocus,
                        tabsFocus = model.tabsFocus,
                        onHeroFocus = {
                            colController.centerItem(0, isTopItem = true, isBottomItem = false, scope = scope)
                        },
                        onPlay = callbacks.onPlay,
                        onStartOver = callbacks.onStartOver,
                        onToggleWatchlist = callbacks.onToggleWatchlist,
                        onAddToQueue = callbacks.onAddToQueue,
                        onSources = callbacks.onSources,
                        onTrailer = callbacks.onTrailer,
                        onDownFromActions = onDownFromActions
                    )
                }
            }
        }
    }
}

/* ----------------------------------------------------------- 2. Compact Actions First */

@Composable
private fun CompactActionsFirstDetailLayout(
    model: DetailLayoutModel,
    callbacks: DetailLayoutCallbacks
) {
    val metrics = currentDesignMetrics("detailLayout")
    val padH = metrics.safeScreenPaddingH.dp
    val sectionGap = metrics.safeSectionSpacing.dp.coerceAtLeast(12.dp)
    val scope = rememberCoroutineScope()

    VerticalStackedDetailShell(
        model = model,
        callbacks = callbacks,
        topPadding = 16.dp,
        bottomPadding = 44.dp,
        sectionSpacing = sectionGap,
        headerItemKey = "compact-banner",
        sectionItemKeyPrefix = "compact"
    ) { colController, onDownFromActions ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 186.dp)
                .padding(horizontal = padH),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DetailTopNavRow(
                localOnServer = model.localOnServer,
                localBadges = model.localBadges,
                backFocus = model.backFocus,
                playFocus = model.playFocus,
                onClose = callbacks.onClose
            )
            Spacer(Modifier.height(4.dp))
            DetailWordmarkOrTitle(
                title = model.title,
                logoUrl = model.titleLogoUrl,
                onLogoError = callbacks.onClearLogo,
                maxLogoHeight = 48.dp,
                maxTitleSize = 28.sp
            )
            DisneyMetaBar(details = model.details, omdb = model.omdb, route = model.route)
            val overview = model.details?.overview.orEmpty()
            if (overview.isNotBlank()) {
                Text(
                    text = overview,
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(0.72f)
                )
            }
            Spacer(Modifier.height(2.dp))
            DetailActionRow(
                mediaType = model.route.mediaType,
                playTarget = model.playTarget,
                resolving = model.resolving,
                inWatchlist = model.inWatchlist,
                busyWatchlist = model.busyWatchlist,
                trailerKey = model.trailerKey,
                trailerPreparing = model.trailerPreparing,
                localOnServer = model.localOnServer,
                playFocus = model.playFocus,
                backFocus = model.backFocus,
                tabsFocus = model.tabsFocus,
                onHeroFocus = {
                    colController.centerItem(0, isTopItem = true, isBottomItem = false, scope = scope)
                },
                onPlay = callbacks.onPlay,
                onStartOver = callbacks.onStartOver,
                onToggleWatchlist = callbacks.onToggleWatchlist,
                onAddToQueue = callbacks.onAddToQueue,
                onSources = callbacks.onSources,
                onTrailer = callbacks.onTrailer,
                onDownFromActions = onDownFromActions
            )
        }
    }
}

/* ----------------------------------------------------------- 3. Tabbed Deck */

@Composable
private fun TabbedDeckDetailLayout(
    model: DetailLayoutModel,
    callbacks: DetailLayoutCallbacks
) {
    val metrics = currentDesignMetrics("detailLayout")
    val padH = metrics.safeScreenPaddingH.dp
    val artDensity = LocalDensity.current.density

    val tabs = remember(
        model.isSeries,
        model.seasons.size,
        model.people.size,
        model.similar.size,
        model.collectionParts.size
    ) {
        buildList {
            add("Overview")
            if (model.isSeries && model.seasons.isNotEmpty()) add("Episodes")
            if (model.people.isNotEmpty()) add("Cast & Crew")
            if (model.similar.isNotEmpty()) add("More Like This")
            if (model.collectionParts.size > 1) add("Collection")
        }
    }
    var selectedTab by remember(model.route.key) { mutableStateOf("Overview") }
    val activeTab = selectedTab.takeIf { it in tabs } ?: "Overview"

    val focusHandles = remember(model.route.key) {
        DetailSectionKind.entries.associateWith { SectionFocusHandle() }
    }

    fun kindForTab(tab: String): DetailSectionKind = when (tab) {
        "Episodes" -> DetailSectionKind.Episodes
        "Cast & Crew" -> DetailSectionKind.Cast
        "More Like This" -> DetailSectionKind.Suggested
        "Collection" -> DetailSectionKind.Collection
        else -> DetailSectionKind.Details
    }

    val pendingTab = model.vm.pendingDetailTab
    LaunchedEffect(pendingTab, model.route.key, tabs, model.creditsLoaded) {
        val raw = pendingTab ?: return@LaunchedEffect
        val mapped = mapPendingDetailTab(raw, tabs)
        if (mapped != null) {
            selectedTab = mapped
            model.vm.consumePendingDetailTab()
            delay(140)
            runCatching { model.tabsFocus.requestFocus() }
        } else if (model.creditsLoaded) {
            model.vm.consumePendingDetailTab()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = padH, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DetailTopNavRow(
                localOnServer = model.localOnServer,
                localBadges = model.localBadges,
                backFocus = model.backFocus,
                playFocus = model.playFocus,
                onClose = callbacks.onClose
            )
            Spacer(Modifier.height(6.dp))
            DetailWordmarkOrTitle(
                title = model.title,
                logoUrl = model.titleLogoUrl,
                onLogoError = callbacks.onClearLogo,
                maxLogoHeight = 60.dp,
                maxTitleSize = 30.sp
            )
            DisneyMetaBar(details = model.details, omdb = model.omdb, route = model.route)
            Spacer(Modifier.height(4.dp))
            DetailActionRow(
                mediaType = model.route.mediaType,
                playTarget = model.playTarget,
                resolving = model.resolving,
                inWatchlist = model.inWatchlist,
                busyWatchlist = model.busyWatchlist,
                trailerKey = model.trailerKey,
                trailerPreparing = model.trailerPreparing,
                localOnServer = model.localOnServer,
                playFocus = model.playFocus,
                backFocus = model.backFocus,
                tabsFocus = model.tabsFocus,
                onHeroFocus = {},
                onPlay = callbacks.onPlay,
                onStartOver = callbacks.onStartOver,
                onToggleWatchlist = callbacks.onToggleWatchlist,
                onAddToQueue = callbacks.onAddToQueue,
                onSources = callbacks.onSources,
                onTrailer = callbacks.onTrailer
            )
        }

        val enterTabPanel: () -> Unit = {
            focusHandles[kindForTab(activeTab)]?.requestEnter()
        }

        DetailTabs(
            selected = activeTab,
            tabs = tabs,
            activeTabFocus = model.tabsFocus,
            onReturnToHero = { runCatching { model.playFocus.requestFocus() } },
            onEnterSection = { enterTabPanel() },
            onFocusedTab = { selectedTab = it },
            onActivateTab = {
                selectedTab = it
                enterTabPanel()
            }
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(MediaHubColors.Background.copy(alpha = 0.72f))
        ) {
            Crossfade(
                targetState = activeTab,
                animationSpec = tween(180, easing = Motion.EaseStandard),
                label = "tabbedDeckSection"
            ) { tab ->
                val kind = kindForTab(tab)
                AdaptiveDetailSectionSlot(
                    kind = kind,
                    model = model,
                    callbacks = callbacks,
                    artDensity = artDensity,
                    focusHandle = focusHandles[kind]!!,
                    onNavigateUp = { runCatching { model.tabsFocus.requestFocus() } },
                    onNavigateDown = null
                )
            }
        }
    }
}

/* ----------------------------------------------------------- 4. Floating Glass Card */

@Composable
private fun FloatingGlassCardDetailLayout(
    model: DetailLayoutModel,
    callbacks: DetailLayoutCallbacks
) {
    val metrics = currentDesignMetrics("detailLayout")
    val padH = metrics.safeScreenPaddingH.dp
    val corner = metrics.safeCardCornerRadius.dp
    val artDensity = LocalDensity.current.density
    val sectionOrder = rememberSectionOrder(model)
    val tabs = remember(sectionOrder) { sectionOrder.map { it.tabLabel } }
    var selectedTab by remember(model.route.key) { mutableStateOf<String?>(null) }
    val activeTab = selectedTab?.takeIf { it in tabs } ?: tabs.firstOrNull() ?: "Details"
    var inSectionMode by remember(model.route.key) { mutableStateOf(false) }

    val focusHandles = remember(model.route.key) {
        DetailSectionKind.entries.associateWith { SectionFocusHandle() }
    }

    val pendingTab = model.vm.pendingDetailTab
    LaunchedEffect(pendingTab, model.route.key, tabs, model.creditsLoaded) {
        val raw = pendingTab ?: return@LaunchedEffect
        val mapped = mapPendingDetailTab(raw, tabs)
        if (mapped != null) {
            selectedTab = mapped
            inSectionMode = true
            model.vm.consumePendingDetailTab()
            delay(160)
            runCatching { model.tabsFocus.requestFocus() }
        } else if (model.creditsLoaded) {
            model.vm.consumePendingDetailTab()
        }
    }

    val stage by animateFloatAsState(
        targetValue = if (inSectionMode) 1f else 0f,
        animationSpec = tween(240, easing = Motion.EaseOut),
        label = "glassStage"
    )
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val glassFullHeight = (screenHeight - 96.dp).coerceAtLeast(360.dp)
    val compactHeaderHeight = 62.dp
    val dockTop = lerp(glassFullHeight, compactHeaderHeight, stage)

    Box(modifier = Modifier.fillMaxSize()) {
        // Stage 0: Left-anchored Floating Glass CinemaPanel leaving right ~54% unobstructed backdrop
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(glassFullHeight)
                .graphicsLayer {
                    translationY = -stage * (glassFullHeight - compactHeaderHeight).toPx()
                    alpha = (1f - stage * 1.45f).coerceIn(0f, 1f)
                }
                .padding(horizontal = padH, vertical = 18.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            DetailTopNavRow(
                localOnServer = model.localOnServer,
                localBadges = model.localBadges,
                backFocus = model.backFocus,
                playFocus = model.playFocus,
                onClose = callbacks.onClose,
                onHeroFocus = { inSectionMode = false }
            )

            CinemaPanel(
                cornerRadius = corner,
                modifier = Modifier
                    .fillMaxWidth(0.46f)
                    .padding(vertical = 4.dp)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DetailWordmarkOrTitle(
                        title = model.title,
                        logoUrl = model.titleLogoUrl,
                        onLogoError = callbacks.onClearLogo,
                        maxLogoHeight = 48.dp,
                        maxTitleSize = 24.sp
                    )
                    DisneyMetaBar(details = model.details, omdb = model.omdb, route = model.route)
                    val overview = model.details?.overview.orEmpty()
                    if (overview.isNotBlank()) {
                        Text(
                            text = overview,
                            color = MediaHubColors.TextMuted,
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 16.sp),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.height(2.dp))

                    data class GlassAction(
                        val label: String,
                        val icon: androidx.compose.ui.graphics.vector.ImageVector,
                        val style: TvButtonStyle,
                        val enabled: Boolean = true,
                        val onClick: () -> Unit
                    )
                    val actions = buildList {
                        add(
                            GlassAction(
                                label = formatDetailPlayLabel(model.playTarget, model.route.mediaType, model.resolving),
                                icon = Icons.Rounded.PlayArrow,
                                style = TvButtonStyle.Primary,
                                enabled = !model.resolving,
                                onClick = callbacks.onPlay
                            )
                        )
                        if (model.playTarget.canResume) {
                            add(
                                GlassAction(
                                    label = "Start over",
                                    icon = Icons.Rounded.Replay,
                                    style = TvButtonStyle.Secondary,
                                    enabled = !model.resolving,
                                    onClick = callbacks.onStartOver
                                )
                            )
                        }
                        add(
                            GlassAction(
                                label = if (model.inWatchlist) "In My List" else "Add to My List",
                                icon = if (model.inWatchlist) Icons.Rounded.Check else Icons.Rounded.Add,
                                style = if (model.inWatchlist) TvButtonStyle.Blue else TvButtonStyle.Secondary,
                                enabled = !model.busyWatchlist,
                                onClick = callbacks.onToggleWatchlist
                            )
                        )
                        add(
                            GlassAction(
                                label = "+ Queue",
                                icon = Icons.Rounded.QueuePlayNext,
                                style = TvButtonStyle.Secondary,
                                onClick = callbacks.onAddToQueue
                            )
                        )
                        if (!local.mediahub.tv.BuildConfig.IS_PLAY_STORE) {
                            add(
                                GlassAction(
                                    label = if (model.localOnServer) "Sources · Ready" else "Sources",
                                    icon = Icons.Rounded.Storage,
                                    style = TvButtonStyle.Secondary,
                                    onClick = callbacks.onSources
                                )
                            )
                        }
                        if (model.trailerKey.isNotBlank()) {
                            add(
                                GlassAction(
                                    label = if (model.trailerPreparing) "Preparing…" else "Trailer",
                                    icon = Icons.Rounded.SmartDisplay,
                                    style = TvButtonStyle.Secondary,
                                    enabled = !model.trailerPreparing,
                                    onClick = callbacks.onTrailer
                                )
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        actions.forEachIndexed { idx, action ->
                            val isFirst = idx == 0
                            val isLast = idx == actions.lastIndex
                            TvButton(
                                text = action.label,
                                icon = action.icon,
                                style = action.style,
                                enabled = action.enabled,
                                focusRequester = if (isFirst) model.playFocus else null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .blockDpadEdges(left = true, right = true)
                                    .onPreviewKeyEvent { event ->
                                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                        when {
                                            isFirst && event.key == Key.DirectionUp -> {
                                                runCatching { model.backFocus.requestFocus() }
                                                true
                                            }
                                            isLast && event.key == Key.DirectionDown -> {
                                                inSectionMode = true
                                                runCatching { model.tabsFocus.requestFocus() }
                                                true
                                            }
                                            else -> false
                                        }
                                    },
                                onClick = action.onClick
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(2.dp))
        }

        // Stage 1: Compact glass sticky header when browsing sections
        if (stage > 0.05f) {
            val headerAlpha = ((stage - 0.2f) / 0.8f).coerceIn(0f, 1f)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(compactHeaderHeight)
                    .graphicsLayer { alpha = headerAlpha }
                    .background(MediaHubColors.Surface.copy(alpha = 0.86f))
                    .padding(horizontal = padH),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = model.title,
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (model.localOnServer) OnServerPill(badges = model.localBadges)
                Text(
                    text = formatDetailPlayLabel(model.playTarget, model.route.mediaType, resolving = false),
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Bottom dock: Glass Section Tabs + Full-width Adaptive Section Canvas
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = dockTop)
                .background(
                    if (inSectionMode) MediaHubColors.Background.copy(alpha = 0.84f)
                    else MediaHubColors.Background.copy(alpha = 0.55f)
                )
        ) {
            val activeKind = sectionOrder.firstOrNull { it.tabLabel == activeTab } ?: DetailSectionKind.Details
            DetailTabs(
                selected = activeTab,
                tabs = tabs,
                activeTabFocus = model.tabsFocus,
                onReturnToHero = {
                    inSectionMode = false
                    runCatching { model.playFocus.requestFocus() }
                },
                onEnterSection = {
                    inSectionMode = true
                    focusHandles[activeKind]?.requestEnter()
                },
                onFocusedTab = {
                    inSectionMode = true
                    selectedTab = it
                },
                onActivateTab = { tab ->
                    selectedTab = tab
                    inSectionMode = true
                    val k = sectionOrder.firstOrNull { it.tabLabel == tab } ?: DetailSectionKind.Details
                    focusHandles[k]?.requestEnter()
                }
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Crossfade(
                    targetState = activeKind,
                    animationSpec = tween(180, easing = Motion.EaseStandard),
                    label = "glassSection"
                ) { kind ->
                    AdaptiveDetailSectionSlot(
                        kind = kind,
                        model = model,
                        callbacks = callbacks,
                        artDensity = artDensity,
                        focusHandle = focusHandles[kind]!!,
                        onNavigateUp = { runCatching { model.tabsFocus.requestFocus() } },
                        onNavigateDown = null,
                        onEnterSectionMode = { inSectionMode = true }
                    )
                }
            }
        }
    }
}

/* ----------------------------------------------------------- Shared Hero Helpers */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun DetailTopNavRow(
    localOnServer: Boolean,
    localBadges: List<String>,
    backFocus: FocusRequester,
    playFocus: FocusRequester,
    onClose: () -> Unit,
    onHeroFocus: () -> Unit = {}
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .blockDpadEdges(left = true, right = true, up = true)
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                        onHeroFocus()
                        runCatching { playFocus.requestFocus() }
                        true
                    } else false
                }
        ) {
            BackButton(onClick = onClose, focusRequester = backFocus)
        }
        if (localOnServer) OnServerPill(badges = localBadges)
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun DetailWordmarkOrTitle(
    title: String,
    logoUrl: String?,
    onLogoError: () -> Unit,
    maxLogoHeight: Dp,
    maxTitleSize: androidx.compose.ui.unit.TextUnit
) {
    val artContext = LocalContext.current
    val artDensity = LocalDensity.current.density
    val cachedLogo = LogoBitmapCache.get(logoUrl)
    when {
        logoUrl != null && cachedLogo != null -> Image(
            bitmap = cachedLogo,
            contentDescription = title,
            contentScale = ContentScale.Fit,
            alignment = Alignment.CenterStart,
            modifier = Modifier.heightIn(max = maxLogoHeight).widthIn(max = 460.dp)
        )
        logoUrl != null -> {
            val (logoW, logoH) = detailLogoDrawSize(artDensity)
            AsyncImage(
                model = remember(logoUrl, logoW, logoH) {
                    artworkRequest(artContext, logoUrl, logoW, logoH, Scale.FIT)
                },
                contentDescription = title,
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
                modifier = Modifier.heightIn(max = maxLogoHeight).widthIn(max = 460.dp),
                onSuccess = { LogoBitmapCache.putDrawable(logoUrl, it.result.drawable) },
                onError = { onLogoError() }
            )
        }
        else -> Text(
            text = title,
            color = MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.displayLarge.copy(
                fontSize = maxTitleSize,
                lineHeight = maxTitleSize * 1.12f
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
