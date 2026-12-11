package local.mediahub.tv.ui.screens

import androidx.compose.animation.Crossfade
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.size.Scale
import kotlinx.coroutines.launch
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
import local.mediahub.tv.ui.components.CoverPage
import local.mediahub.tv.ui.components.LogoBitmapCache
import local.mediahub.tv.ui.components.PosterCard
import local.mediahub.tv.ui.components.PosterTargetHeight
import local.mediahub.tv.ui.components.PosterTargetWidth
import local.mediahub.tv.ui.components.TvButton
import local.mediahub.tv.ui.components.TvButtonStyle
import local.mediahub.tv.ui.components.TvChip
import local.mediahub.tv.ui.components.TvLazyColumnController
import local.mediahub.tv.ui.components.TvLazyRowController
import local.mediahub.tv.ui.components.artworkRequest
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.detailLogoDrawSize
import local.mediahub.tv.ui.components.rememberArtworkRequest
import local.mediahub.tv.ui.components.rememberTvLazyColumnController
import local.mediahub.tv.ui.components.strictRowEdges
import local.mediahub.tv.ui.components.tvLazyRowItem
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
    val onSources: () -> Unit,
    val onTrailer: () -> Unit,
    val onSelectSeason: (Int) -> Unit,
    val onOpenAllEpisodes: () -> Unit,
    val onFocusEpisode: (EpisodeDto) -> Unit,
    val onEpisodeClick: (EpisodeDto) -> Unit,
    val onEpisodeLongClick: (EpisodeDto) -> Unit,
    val onFocusSimilar: (MediaItemDto) -> Unit,
    val onOpenItem: (MediaItemDto) -> Unit,
    val onPersonClick: (Int, String) -> Unit,
    val onSeeAllCredits: () -> Unit,
    val onOpenStudio: (StudioDto) -> Unit
)

@Composable
internal fun AdaptiveDetailLayout(
    layoutId: String,
    model: DetailLayoutModel,
    callbacks: DetailLayoutCallbacks
) {
    when (layoutId) {
        "split-dossier" -> SplitDossierDetailLayout(model, callbacks)
        "compact-actions-first" -> CompactActionsFirstDetailLayout(model, callbacks)
        "tabbed-deck" -> TabbedDeckDetailLayout(model, callbacks)
        "floating-glass-card" -> FloatingGlassCardDetailLayout(model, callbacks)
    }
}

/* ----------------------------------------------------------- 1. Split Dossier */

private enum class DetailRailKind { Episodes, Cast, Similar, Collection, Studios }

@Composable
private fun SplitDossierDetailLayout(
    model: DetailLayoutModel,
    callbacks: DetailLayoutCallbacks
) {
    val colState = rememberLazyListState()
    val colController = rememberTvLazyColumnController(colState)
    val scope = rememberCoroutineScope()
    val artDensity = LocalDensity.current.density

    val railOrder = remember(
        model.isSeries,
        model.seasons.size,
        model.people.size,
        model.similar.size,
        model.collectionParts.size,
        model.studios.size
    ) {
        buildList {
            if (model.isSeries && model.seasons.isNotEmpty()) add(DetailRailKind.Episodes)
            if (model.people.isNotEmpty()) add(DetailRailKind.Cast)
            if (model.similar.isNotEmpty()) add(DetailRailKind.Similar)
            if (model.collectionParts.size > 1) add(DetailRailKind.Collection)
            if (model.studios.isNotEmpty()) add(DetailRailKind.Studios)
        }
    }

    fun focusRail(kind: DetailRailKind, layoutIndex: Int) {
        colController.centerItem(
            layoutIndex = layoutIndex,
            isTopItem = false,
            isBottomItem = layoutIndex == railOrder.size,
            scope = scope
        )
        when (kind) {
            DetailRailKind.Episodes -> model.seasonsController.focusRemembered(scope, model.seasons.size + 1)
            DetailRailKind.Cast -> model.castController.focusRemembered(scope, model.people.size + 1)
            DetailRailKind.Similar -> model.suggestedController.focusRemembered(scope, model.similar.size)
            DetailRailKind.Collection -> model.collectionController.focusRemembered(scope, model.collectionParts.size)
            DetailRailKind.Studios -> model.studiosController.focusRemembered(scope, model.studios.size)
        }
    }

    fun focusAboveRail(railIdx: Int) {
        if (railIdx <= 0) {
            colController.centerItem(0, isTopItem = true, isBottomItem = false, scope = scope)
            runCatching { model.playFocus.requestFocus() }
        } else {
            focusRail(railOrder[railIdx - 1], railIdx)
        }
    }

    fun focusBelowRail(railIdx: Int) {
        if (railIdx + 1 < railOrder.size) {
            focusRail(railOrder[railIdx + 1], railIdx + 2)
        }
    }

    LazyColumn(
        state = colState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 20.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        // Item 0: Back bar + 2:3 Poster left + Complete Title Dossier right
        item(key = "dossier-header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TvDimens.ScreenPaddingH)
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
                    val posterUrl = model.vm.api.imageUrl(
                        model.details?.posterPath ?: model.route.posterPath,
                        ArtworkSize.poster(196.dp, artDensity)
                    )
                    val posterShape = RoundedCornerShape(TvDimens.RadiusLarge)
                    Box(
                        modifier = Modifier
                            .width(196.dp)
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
                            onSources = callbacks.onSources,
                            onTrailer = callbacks.onTrailer,
                            onDownFromActions = {
                                railOrder.firstOrNull()?.let { focusRail(it, 1) }
                            }
                        )
                    }
                }
            }
        }

        railOrder.forEachIndexed { railIdx, kind ->
            val layoutIndex = railIdx + 1
            val isBottom = railIdx == railOrder.lastIndex
            item(key = "dossier-${kind.name}") {
                DetailVerticalRailItem(
                    kind = kind,
                    layoutIndex = layoutIndex,
                    isBottom = isBottom,
                    colController = colController,
                    model = model,
                    callbacks = callbacks,
                    onUp = { focusAboveRail(railIdx) },
                    onDown = { if (!isBottom) focusBelowRail(railIdx) }
                )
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
    val colState = rememberLazyListState()
    val colController = rememberTvLazyColumnController(colState)
    val scope = rememberCoroutineScope()

    val railOrder = remember(
        model.isSeries,
        model.seasons.size,
        model.people.size,
        model.similar.size,
        model.collectionParts.size,
        model.studios.size
    ) {
        buildList {
            if (model.isSeries && model.seasons.isNotEmpty()) add(DetailRailKind.Episodes)
            if (model.people.isNotEmpty()) add(DetailRailKind.Cast)
            if (model.similar.isNotEmpty()) add(DetailRailKind.Similar)
            if (model.collectionParts.size > 1) add(DetailRailKind.Collection)
            if (model.studios.isNotEmpty()) add(DetailRailKind.Studios)
        }
    }

    fun focusRail(kind: DetailRailKind, layoutIndex: Int) {
        colController.centerItem(
            layoutIndex = layoutIndex,
            isTopItem = false,
            isBottomItem = layoutIndex == railOrder.size,
            scope = scope
        )
        when (kind) {
            DetailRailKind.Episodes -> model.seasonsController.focusRemembered(scope, model.seasons.size + 1)
            DetailRailKind.Cast -> model.castController.focusRemembered(scope, model.people.size + 1)
            DetailRailKind.Similar -> model.suggestedController.focusRemembered(scope, model.similar.size)
            DetailRailKind.Collection -> model.collectionController.focusRemembered(scope, model.collectionParts.size)
            DetailRailKind.Studios -> model.studiosController.focusRemembered(scope, model.studios.size)
        }
    }

    fun focusAboveRail(railIdx: Int) {
        if (railIdx <= 0) {
            colController.centerItem(0, isTopItem = true, isBottomItem = false, scope = scope)
            runCatching { model.playFocus.requestFocus() }
        } else {
            focusRail(railOrder[railIdx - 1], railIdx)
        }
    }

    fun focusBelowRail(railIdx: Int) {
        if (railIdx + 1 < railOrder.size) {
            focusRail(railOrder[railIdx + 1], railIdx + 2)
        }
    }

    LazyColumn(
        state = colState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 16.dp, bottom = 44.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Tighter 36% upper backdrop banner putting full action bar immediately above the fold
        item(key = "compact-banner") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 186.dp)
                    .padding(horizontal = TvDimens.ScreenPaddingH),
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
                    onSources = callbacks.onSources,
                    onTrailer = callbacks.onTrailer,
                    onDownFromActions = {
                        railOrder.firstOrNull()?.let { focusRail(it, 1) }
                    }
                )
            }
        }

        railOrder.forEachIndexed { railIdx, kind ->
            val layoutIndex = railIdx + 1
            val isBottom = railIdx == railOrder.lastIndex
            item(key = "compact-${kind.name}") {
                DetailVerticalRailItem(
                    kind = kind,
                    layoutIndex = layoutIndex,
                    isBottom = isBottom,
                    colController = colController,
                    model = model,
                    callbacks = callbacks,
                    onUp = { focusAboveRail(railIdx) },
                    onDown = { if (!isBottom) focusBelowRail(railIdx) }
                )
            }
        }
    }
}

/* ----------------------------------------------------------- 3. Tabbed Deck */

@Composable
private fun TabbedDeckDetailLayout(
    model: DetailLayoutModel,
    callbacks: DetailLayoutCallbacks
) {
    val scope = rememberCoroutineScope()
    val artDensity = LocalDensity.current.density

    val tabs = remember(model.isSeries, model.seasons.size, model.people.size, model.similar.size) {
        buildList {
            add("Overview")
            if (model.isSeries && model.seasons.isNotEmpty()) add("Episodes")
            if (model.people.isNotEmpty()) add("Cast & Crew")
            if (model.similar.isNotEmpty() || model.collectionParts.size > 1) add("More Like This")
        }
    }
    var selectedTab by remember(model.route.key) { mutableStateOf("Overview") }
    val activeTab = selectedTab.takeIf { it in tabs } ?: "Overview"

    Column(modifier = Modifier.fillMaxSize()) {
        // Sleek upper hero banner
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TvDimens.ScreenPaddingH, vertical = 18.dp),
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
                onSources = callbacks.onSources,
                onTrailer = callbacks.onTrailer
            )
        }

        val enterTabPanel: () -> Unit = {
            when (activeTab) {
                "Episodes" -> model.seasonsController.focusRemembered(scope, model.seasons.size + 1)
                "Cast & Crew" -> model.castController.focusRemembered(scope, model.people.size + 1)
                "More Like This" -> {
                    if (model.similar.isNotEmpty()) {
                        model.suggestedController.focusRemembered(scope, model.similar.size)
                    } else if (model.collectionParts.size > 1) {
                        model.collectionController.focusRemembered(scope, model.collectionParts.size)
                    }
                }
                else -> if (model.studios.isNotEmpty()) {
                    model.studiosController.focusRemembered(scope, model.studios.size)
                }
            }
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
                when (tab) {
                    "Episodes" -> EpisodesSection(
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
                        onFocusEpisode = callbacks.onFocusEpisode,
                        onFocusSeason = {},
                        onEpisodeClick = callbacks.onEpisodeClick,
                        onEpisodeLongClick = callbacks.onEpisodeLongClick
                    )
                    "Cast & Crew" -> CastAndCrewSection(
                        people = model.people,
                        castCount = model.castCount,
                        totalCredits = model.totalCredits,
                        castController = model.castController,
                        tabsFocus = model.tabsFocus,
                        artDensity = artDensity,
                        imageUrlFor = { path, size -> model.vm.api.imageUrl(path, size) },
                        onFocusPerson = {},
                        onPersonClick = callbacks.onPersonClick,
                        onSeeAll = callbacks.onSeeAllCredits
                    )
                    "More Like This" -> {
                        if (model.similar.isNotEmpty()) {
                            SuggestedSection(
                                similar = model.similar,
                                focusedItem = model.focusedSimilar ?: model.similar.firstOrNull(),
                                suggestedController = model.suggestedController,
                                tabsFocus = model.tabsFocus,
                                artDensity = artDensity,
                                resolveItem = model.vm::hoverDetailsFor,
                                imageUrlFor = { path, size -> model.vm.api.imageUrl(path, size) },
                                onFocusItem = callbacks.onFocusSimilar,
                                onOpenItem = callbacks.onOpenItem
                            )
                        } else {
                            CollectionSection(
                                collectionName = model.collectionName,
                                parts = model.collectionParts,
                                currentTmdbId = model.route.tmdbId,
                                collectionController = model.collectionController,
                                tabsFocus = model.tabsFocus,
                                imageUrlFor = { path, size -> model.vm.api.imageUrl(path, size) },
                                onFocusItem = {},
                                onOpenItem = callbacks.onOpenItem
                            )
                        }
                    }
                    else -> DetailsSection(
                        title = model.title,
                        details = model.details,
                        omdb = model.omdb,
                        directors = model.directors,
                        studios = model.studios,
                        studiosController = model.studiosController,
                        tabsFocus = model.tabsFocus,
                        imageUrlFor = { path, size -> model.vm.api.imageUrl(path, size) },
                        onFocusStudio = {},
                        onOpenStudio = callbacks.onOpenStudio
                    )
                }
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
    val scope = rememberCoroutineScope()
    val artDensity = LocalDensity.current.density
    val hasExtras = (model.isSeries && model.seasonEpisodes.isNotEmpty()) ||
        model.people.isNotEmpty() || model.similar.isNotEmpty()

    val focusBottomExtras: () -> Unit = {
        when {
            model.isSeries && model.seasonEpisodes.isNotEmpty() ->
                model.episodesController.focusRemembered(scope, model.seasonEpisodes.size)
            model.people.isNotEmpty() ->
                model.castController.focusRemembered(scope, model.people.size + 1)
            model.similar.isNotEmpty() ->
                model.suggestedController.focusRemembered(scope, model.similar.size)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = TvDimens.ScreenPaddingH, vertical = 18.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        DetailTopNavRow(
            localOnServer = model.localOnServer,
            localBadges = model.localBadges,
            backFocus = model.backFocus,
            playFocus = model.playFocus,
            onClose = callbacks.onClose
        )

        // Left-anchored floating CinemaPanel dossier leaving right 54% unobstructed backdrop
        CinemaPanel(
            cornerRadius = TvDimens.RadiusLarge,
            modifier = Modifier
                .fillMaxWidth(0.46f)
                .padding(vertical = 8.dp)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DetailWordmarkOrTitle(
                    title = model.title,
                    logoUrl = model.titleLogoUrl,
                    onLogoError = callbacks.onClearLogo,
                    maxLogoHeight = 52.dp,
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

                // Vertical action stack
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
                            label = if (model.localOnServer) "Sources · Ready" else "Sources",
                            icon = Icons.Rounded.Storage,
                            style = TvButtonStyle.Secondary,
                            onClick = callbacks.onSources
                        )
                    )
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

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                                .blockDpadEdges(left = true, right = true, down = isLast && !hasExtras)
                                .onPreviewKeyEvent { event ->
                                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when {
                                        isFirst && event.key == Key.DirectionUp -> {
                                            runCatching { model.backFocus.requestFocus() }
                                            true
                                        }
                                        isLast && hasExtras && event.key == Key.DirectionDown -> {
                                            focusBottomExtras()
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

        // Extras neatly below
        when {
            model.isSeries && model.seasonEpisodes.isNotEmpty() -> {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Season ${model.selectedSeason} · Episodes",
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                    LazyRow(
                        state = model.episodesController.listState,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                                    runCatching { model.playFocus.requestFocus() }
                                    true
                                } else false
                            }
                    ) {
                        itemsIndexed(
                            model.seasonEpisodes,
                            key = { idx, ep -> "fgc-ep-${ep.id}:$idx" }
                        ) { idx, ep ->
                            val saved = model.episodeProgress[model.selectedSeason to ep.episodeNumber]
                            val total = saved?.totalDurationSec ?: 0.0
                            val fraction = if (total > 0) ((saved?.currentTimeSec ?: 0.0) / total).toFloat().coerceIn(0f, 1f) else 0f
                            val watched = total > 0 && fraction >= 0.95f
                            EpisodeRailCard(
                                episode = ep,
                                imageUrl = model.vm.api.imageUrl(
                                    ep.stillPath,
                                    ArtworkSize.still(176.dp, artDensity)
                                ),
                                progressFraction = if (watched) 0f else fraction,
                                watched = watched,
                                width = 176.dp,
                                focusRequester = model.episodesController.requesterFor(idx),
                                modifier = Modifier.tvLazyRowItem(
                                    controller = model.episodesController,
                                    index = idx,
                                    totalCount = model.seasonEpisodes.size,
                                    blockDown = true,
                                    onFocused = { callbacks.onFocusEpisode(ep) }
                                ),
                                onLongClick = { callbacks.onEpisodeLongClick(ep) },
                                onClick = { callbacks.onEpisodeClick(ep) }
                            )
                        }
                    }
                }
            }
            model.people.isNotEmpty() -> {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Cast & Crew",
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                    LazyRow(
                        state = model.castController.listState,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                                    runCatching { model.playFocus.requestFocus() }
                                    true
                                } else false
                            }
                    ) {
                        itemsIndexed(
                            model.people,
                            key = { idx, (p, role) -> "fgc-cast-${p.personId}-$role-$idx" }
                        ) { idx, (person, role) ->
                            PersonCard(
                                name = person.name,
                                role = role,
                                imageUrl = model.vm.api.imageUrl(
                                    person.profilePath,
                                    ArtworkSize.portrait(92.dp, artDensity)
                                ),
                                width = 92.dp,
                                focusRequester = model.castController.requesterFor(idx),
                                modifier = Modifier.tvLazyRowItem(
                                    controller = model.castController,
                                    index = idx,
                                    totalCount = model.people.size,
                                    blockDown = true
                                ),
                                onClick = { callbacks.onPersonClick(person.personId, person.name) }
                            )
                        }
                    }
                }
            }
            model.similar.isNotEmpty() -> {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "More Like This",
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                    LazyRow(
                        state = model.suggestedController.listState,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                                    runCatching { model.playFocus.requestFocus() }
                                    true
                                } else false
                            }
                    ) {
                        itemsIndexed(
                            model.similar,
                            key = { idx, item -> "fgc-sim-${item.mediaType}-${item.id}-$idx" }
                        ) { idx, item ->
                            val resolved = model.vm.hoverDetailsFor(item)
                            SuggestedCard(
                                item = resolved,
                                imageUrl = model.vm.api.imageUrl(
                                    resolved.backdropPath ?: item.backdropPath ?: item.posterPath,
                                    ArtworkSize.backdrop(196.dp, artDensity)
                                ),
                                width = 196.dp,
                                focusRequester = model.suggestedController.requesterFor(idx),
                                modifier = Modifier.tvLazyRowItem(
                                    controller = model.suggestedController,
                                    index = idx,
                                    totalCount = model.similar.size,
                                    blockDown = true,
                                    onFocused = { callbacks.onFocusSimilar(item) }
                                ),
                                onClick = { callbacks.onOpenItem(item) }
                            )
                        }
                    }
                }
            }
            else -> Spacer(Modifier.height(4.dp))
        }
    }
}

/* ----------------------------------------------------------- Shared Vertical Rails & Helpers */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun DetailTopNavRow(
    localOnServer: Boolean,
    localBadges: List<String>,
    backFocus: FocusRequester,
    playFocus: FocusRequester,
    onClose: () -> Unit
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

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun DetailVerticalRailItem(
    kind: DetailRailKind,
    layoutIndex: Int,
    isBottom: Boolean,
    colController: TvLazyColumnController,
    model: DetailLayoutModel,
    callbacks: DetailLayoutCallbacks,
    onUp: () -> Unit,
    onDown: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val artDensity = LocalDensity.current.density

    fun centerSelf() {
        colController.centerItem(
            layoutIndex = layoutIndex,
            isTopItem = false,
            isBottomItem = isBottom,
            scope = scope
        )
    }

    when (kind) {
        DetailRailKind.Episodes -> {
            val totalSeasonChips = model.seasons.size + 1
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = TvDimens.ScreenPaddingH),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LazyRow(
                        state = model.seasonsController.listState,
                        modifier = Modifier
                            .weight(1f)
                            .focusProperties {
                                up = FocusRequester.Cancel
                                down = FocusRequester.Cancel
                            }
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (event.key) {
                                    Key.DirectionUp -> {
                                        onUp()
                                        true
                                    }
                                    Key.DirectionDown -> {
                                        if (model.seasonEpisodes.isNotEmpty()) {
                                            model.episodesController.focusRemembered(scope, model.seasonEpisodes.size)
                                        } else {
                                            onDown()
                                        }
                                        true
                                    }
                                    else -> false
                                }
                            },
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        itemsIndexed(model.seasons, key = { _, s -> "v-season-${s.seasonNumber}" }) { idx, season ->
                            TvChip(
                                text = season.name.ifBlank { "Season ${season.seasonNumber}" },
                                selected = season.seasonNumber == model.selectedSeason,
                                focusRequester = model.seasonsController.requesterFor(idx),
                                modifier = Modifier.tvLazyRowItem(
                                    controller = model.seasonsController,
                                    index = idx,
                                    totalCount = totalSeasonChips,
                                    onFocused = { centerSelf() }
                                ),
                                onClick = { callbacks.onSelectSeason(season.seasonNumber) }
                            )
                        }
                        item(key = "v-all-episodes") {
                            TvChip(
                                text = "All episodes ›",
                                focusRequester = model.seasonsController.requesterFor(model.seasons.size),
                                modifier = Modifier.tvLazyRowItem(
                                    controller = model.seasonsController,
                                    index = model.seasons.size,
                                    totalCount = totalSeasonChips,
                                    onFocused = { centerSelf() }
                                ),
                                onClick = callbacks.onOpenAllEpisodes
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = if (model.loadingEpisodes) "Loading…" else "${model.seasonEpisodes.size} episodes",
                        color = MediaHubColors.TextDim,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                if (model.seasonEpisodes.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    LazyRow(
                        state = model.episodesController.listState,
                        contentPadding = PaddingValues(horizontal = TvDimens.ScreenPaddingH),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusProperties {
                                up = FocusRequester.Cancel
                                down = FocusRequester.Cancel
                            }
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (event.key) {
                                    Key.DirectionUp -> {
                                        model.seasonsController.focusRemembered(scope, totalSeasonChips)
                                        true
                                    }
                                    Key.DirectionDown -> {
                                        if (!isBottom) onDown()
                                        true
                                    }
                                    else -> false
                                }
                            }
                    ) {
                        itemsIndexed(
                            model.seasonEpisodes,
                            key = { idx, ep -> "v-ep-${model.selectedSeason}-${ep.id}-$idx" }
                        ) { idx, ep ->
                            val saved = model.episodeProgress[model.selectedSeason to ep.episodeNumber]
                            val total = saved?.totalDurationSec ?: 0.0
                            val fraction = if (total > 0) ((saved?.currentTimeSec ?: 0.0) / total).toFloat().coerceIn(0f, 1f) else 0f
                            val watched = total > 0 && fraction >= 0.95f
                            EpisodeRailCard(
                                episode = ep,
                                imageUrl = model.vm.api.imageUrl(
                                    ep.stillPath,
                                    ArtworkSize.still(EpisodeCardWidth, artDensity)
                                ),
                                progressFraction = if (watched) 0f else fraction,
                                watched = watched,
                                width = EpisodeCardWidth,
                                focusRequester = model.episodesController.requesterFor(idx),
                                modifier = Modifier.tvLazyRowItem(
                                    controller = model.episodesController,
                                    index = idx,
                                    totalCount = model.seasonEpisodes.size,
                                    blockDown = isBottom,
                                    onFocused = {
                                        centerSelf()
                                        callbacks.onFocusEpisode(ep)
                                    }
                                ),
                                onLongClick = { callbacks.onEpisodeLongClick(ep) },
                                onClick = { callbacks.onEpisodeClick(ep) }
                            )
                        }
                    }
                }
            }
        }

        DetailRailKind.Cast -> {
            val totalItems = model.people.size + 1
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Cast & Crew",
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = TvDimens.ScreenPaddingH)
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(
                    state = model.castController.listState,
                    contentPadding = PaddingValues(horizontal = TvDimens.ScreenPaddingH),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusProperties {
                            up = FocusRequester.Cancel
                            down = FocusRequester.Cancel
                        }
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionUp -> { onUp(); true }
                                Key.DirectionDown -> { if (!isBottom) onDown(); true }
                                else -> false
                            }
                        }
                ) {
                    itemsIndexed(
                        model.people,
                        key = { idx, (p, role) -> "v-cast-${p.personId}-$role-$idx" }
                    ) { idx, (person, role) ->
                        PersonCard(
                            name = person.name,
                            role = role,
                            imageUrl = model.vm.api.imageUrl(
                                person.profilePath,
                                ArtworkSize.portrait(PersonCardWidth, artDensity)
                            ),
                            width = PersonCardWidth,
                            focusRequester = model.castController.requesterFor(idx),
                            modifier = Modifier.tvLazyRowItem(
                                controller = model.castController,
                                index = idx,
                                totalCount = totalItems,
                                blockDown = isBottom,
                                onFocused = { centerSelf() }
                            ),
                            onClick = { callbacks.onPersonClick(person.personId, person.name) }
                        )
                    }
                    item(key = "v-see-all-credits") {
                        SeeAllCreditsCard(
                            total = model.totalCredits,
                            width = PersonCardWidth,
                            focusRequester = model.castController.requesterFor(model.people.size),
                            modifier = Modifier.tvLazyRowItem(
                                controller = model.castController,
                                index = model.people.size,
                                totalCount = totalItems,
                                blockDown = isBottom,
                                onFocused = { centerSelf() }
                            ),
                            onClick = callbacks.onSeeAllCredits
                        )
                    }
                }
            }
        }

        DetailRailKind.Similar -> {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "More like this",
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = TvDimens.ScreenPaddingH)
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(
                    state = model.suggestedController.listState,
                    contentPadding = PaddingValues(horizontal = TvDimens.ScreenPaddingH),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusProperties {
                            up = FocusRequester.Cancel
                            down = FocusRequester.Cancel
                        }
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionUp -> { onUp(); true }
                                Key.DirectionDown -> { if (!isBottom) onDown(); true }
                                else -> false
                            }
                        }
                ) {
                    itemsIndexed(
                        model.similar,
                        key = { idx, item -> "v-sim-${item.mediaType}-${item.id}-$idx" }
                    ) { idx, item ->
                        val resolved = model.vm.hoverDetailsFor(item)
                        val backdrop = resolved.backdropPath ?: item.backdropPath ?: item.posterPath
                        SuggestedCard(
                            item = resolved,
                            imageUrl = model.vm.api.imageUrl(
                                backdrop,
                                ArtworkSize.backdrop(SuggestedCardWidth, artDensity)
                            ),
                            width = SuggestedCardWidth,
                            focusRequester = model.suggestedController.requesterFor(idx),
                            modifier = Modifier.tvLazyRowItem(
                                controller = model.suggestedController,
                                index = idx,
                                totalCount = model.similar.size,
                                blockDown = isBottom,
                                onFocused = {
                                    centerSelf()
                                    callbacks.onFocusSimilar(item)
                                }
                            ),
                            onClick = { callbacks.onOpenItem(item) }
                        )
                    }
                }
            }
        }

        DetailRailKind.Collection -> {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = model.collectionName.ifBlank { "Collection" },
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = TvDimens.ScreenPaddingH)
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(
                    state = model.collectionController.listState,
                    contentPadding = PaddingValues(horizontal = TvDimens.ScreenPaddingH),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusProperties {
                            up = FocusRequester.Cancel
                            down = FocusRequester.Cancel
                        }
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionUp -> { onUp(); true }
                                Key.DirectionDown -> { if (!isBottom) onDown(); true }
                                else -> false
                            }
                        }
                ) {
                    itemsIndexed(
                        model.collectionParts,
                        key = { idx, item -> "v-col-${item.mediaType}-${item.id}-$idx" }
                    ) { idx, item ->
                        PosterCard(
                            item = item,
                            imageUrl = model.vm.api.imageUrl(item.posterPath, "w500"),
                            width = CollectionCardWidth,
                            page = CoverPage.Title,
                            focusRequester = model.collectionController.requesterFor(idx),
                            modifier = Modifier.tvLazyRowItem(
                                controller = model.collectionController,
                                index = idx,
                                totalCount = model.collectionParts.size,
                                blockDown = isBottom,
                                onFocused = { centerSelf() }
                            ),
                            onClick = { callbacks.onOpenItem(item) }
                        )
                    }
                }
            }
        }

        DetailRailKind.Studios -> {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Studios & Networks",
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = TvDimens.ScreenPaddingH)
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(
                    state = model.studiosController.listState,
                    contentPadding = PaddingValues(horizontal = TvDimens.ScreenPaddingH),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusProperties {
                            up = FocusRequester.Cancel
                            down = FocusRequester.Cancel
                        }
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionUp -> { onUp(); true }
                                Key.DirectionDown -> { if (!isBottom) onDown(); true }
                                else -> false
                            }
                        }
                ) {
                    itemsIndexed(
                        model.studios,
                        key = { idx, st -> "v-st-${st.kind}-${st.id}-$idx" }
                    ) { idx, studio ->
                        CompactStudioCard(
                            studio = studio,
                            imageUrl = model.vm.api.imageUrl(studio.logoPath, "w300"),
                            focusRequester = model.studiosController.requesterFor(idx),
                            modifier = Modifier.tvLazyRowItem(
                                controller = model.studiosController,
                                index = idx,
                                totalCount = model.studios.size,
                                blockDown = isBottom,
                                onFocused = { centerSelf() }
                            ),
                            onClick = { callbacks.onOpenStudio(studio) }
                        )
                    }
                }
            }
        }
    }
}
