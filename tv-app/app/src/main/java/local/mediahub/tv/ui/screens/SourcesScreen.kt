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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import local.mediahub.tv.ui.components.CountPill
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.core.QbitTorrentDto
import local.mediahub.tv.core.StreamDto
import local.mediahub.tv.ui.AppViewModel
import local.mediahub.tv.ui.Route
import local.mediahub.tv.ui.components.ScreenAtmosphere
import local.mediahub.tv.ui.components.TvButton
import local.mediahub.tv.ui.components.TvButtonStyle
import local.mediahub.tv.ui.components.LocalRowFocusMemory
import local.mediahub.tv.ui.components.TvChip
import local.mediahub.tv.ui.components.MediaLabel
import local.mediahub.tv.ui.components.MediaLabelColors
import local.mediahub.tv.ui.components.TvActionMenu
import local.mediahub.tv.ui.components.TvDialogShell
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.rememberTvLazyColumnController
import local.mediahub.tv.ui.components.rememberTvLazyRowController
import local.mediahub.tv.ui.components.strictRowEdges
import local.mediahub.tv.ui.components.tvLazyRowItem
import local.mediahub.tv.ui.components.cinemaPanel
import local.mediahub.tv.ui.components.rememberRowContainer
import local.mediahub.tv.ui.components.rememberRowFocusMemory
import local.mediahub.tv.ui.components.rememberRowItem
import local.mediahub.tv.ui.isReady
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.TvDimens

/**
 * Sources lists every torrent the indexers know about for a title.
 *
 * The download button is deliberately on every row rather than hidden behind a
 * menu: saving a torrent to the server is the action that makes it instantly
 * playable on every TV in the house, so it should be one press away.
 */
@Composable
fun SourcesScreen(
    vm: AppViewModel,
    route: Route.Sources,
    onClose: () -> Unit,
    onPlay: (Route.Player) -> Unit
) {
    var streams by remember { mutableStateOf<List<StreamDto>>(emptyList()) }
    var torrents by remember { mutableStateOf<Map<String, QbitTorrentDto>>(emptyMap()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var liveMode by remember { mutableStateOf(false) }
    var onlyLocal by remember { mutableStateOf(false) }
    var savingHashes by remember { mutableStateOf<Set<String>>(emptySet()) }
    // the default pick: format chips that narrow the list. They add up — 4K + HDR
    // means "4K and HDR", not either — and they hold until cleared.
    var formatFilters by remember { mutableStateOf<Set<String>>(emptySet()) }
    // The source being buffered for playback right now (its hash), if any.
    var preparingHash by remember { mutableStateOf<String?>(null) }
    // The row whose action menu or details sheet is open.
    var menuStream by remember { mutableStateOf<StreamDto?>(null) }
    var detailsStream by remember { mutableStateOf<StreamDto?>(null) }
    // A save is only "done" when qBittorrent has the torrent and it is ready.
    // Keeping this until then is what keeps the progress bar alive after the
    // first refresh; the old code stopped polling the moment the torrent was
    // not yet visible, so the bar vanished and only came back on re-entry.
    var pendingHashes by remember { mutableStateOf<Set<String>>(emptySet()) }
    val scope = rememberCoroutineScope()
    val backFocus = remember { FocusRequester() }
    val chipsListState = rememberLazyListState()
    val chipsController = rememberTvLazyRowController(chipsListState)
    val sourcesListState = rememberLazyListState()
    val sourcesController = rememberTvLazyColumnController(sourcesListState)
    val rowButtonRequesters = remember { mutableMapOf<Pair<Int, Int>, FocusRequester>() }
    fun rowBtnRequester(row: Int, col: Int): FocusRequester =
        rowButtonRequesters.getOrPut(row to col) { FocusRequester() }
    var activeRowIndex by remember { mutableIntStateOf(0) }
    var activeRowCol by remember { mutableIntStateOf(0) }
    val totalChips = FORMAT_CHIPS.size + 3
    // Where the remote was in the filter chips and in the list of sources.
    val rowMemory = rememberRowFocusMemory()

    suspend fun refreshQbit(): Map<String, QbitTorrentDto> {
        val map = runCatching { vm.hub.qbitStatus() }
            .getOrDefault(emptyList())
            .associateBy { it.hash.lowercase() }
        torrents = map
        return map
    }

    suspend fun load(live: Boolean) {
        loading = true
        error = null
        try {
            val payload = vm.hub.sources(
                route.mediaType, route.tmdbId, route.season, route.episode, live, route.title
            )
            streams = payload.streams.sortedWith(
                compareByDescending<StreamDto> { it.infoHash.lowercase() in torrents.keys }
                    .thenByDescending { it.seeders }
                    .thenByDescending { it.sizeGb }
            )
            if (payload.streams.isEmpty() && !live) {
                // A cached miss is common for new releases; go straight to the indexers.
                load(live = true)
                liveMode = true
                return
            }
            liveMode = live
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Could not load sources"
        } finally {
            loading = false
        }
    }

    LaunchedEffect(route.tmdbId, route.mediaType, route.season, route.episode) {
        refreshQbit()
        load(live = false)
    }

    // Live progress while anything is downloading or remuxing. A freshly saved
    // torrent is polled even before qBittorrent lists it (progress is still 0),
    // because that first gap is exactly when the bar used to disappear.
    LaunchedEffect(Unit) {
        while (true) {
            delay(2500)
            val waiting = pendingHashes.isNotEmpty() ||
                torrents.values.any { !it.isReady() && it.progress > 0.0 }
            if (waiting) {
                val map = runCatching { refreshQbit() }.getOrDefault(torrents)
                pendingHashes = pendingHashes.filterNot { map[it]?.isReady() == true }.toSet()
            }
        }
    }

    fun saveToServer(stream: StreamDto) {
        val hash = stream.infoHash.lowercase()
        if (hash in savingHashes || hash in pendingHashes) return
        savingHashes = savingHashes + hash
        pendingHashes = pendingHashes + hash
        scope.launch {
            try {
                vm.hub.saveToServer(
                    magnetUrl = stream.magnetUrl,
                    infoHash = stream.infoHash,
                    tmdbId = route.tmdbId,
                    mediaType = route.mediaType,
                    title = route.title
                )
                vm.toasts.show("Saving to the server — it will appear here when ready")
                delay(1200)
                refreshQbit()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                pendingHashes = pendingHashes - hash
                vm.toasts.error(e.message ?: "Could not save that torrent")
            } finally {
                savingHashes = savingHashes - hash
            }
        }
    }

    fun togglePin(stream: StreamDto) {
        val current = torrents[stream.infoHash.lowercase()]?.isPermanent == true
        scope.launch {
            try {
                vm.hub.setPermanent(
                    infoHash = stream.infoHash,
                    tmdbId = route.tmdbId,
                    mediaType = route.mediaType,
                    title = route.title,
                    permanent = !current
                )
                vm.toasts.show(if (current) "Unpinned" else "Pinned — it will not be deleted")
                refreshQbit()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                vm.toasts.error(e.message ?: "Could not update the pin")
            }
        }
    }

    fun play(stream: StreamDto, local: Boolean = false) {
        val torrent = torrents[stream.infoHash.lowercase()]
        onPlay(
            Route.Player(
                mediaType = route.mediaType,
                tmdbId = route.tmdbId,
                title = route.title,
                season = route.season,
                episode = route.episode,
                infoHash = stream.infoHash,
                isLocal = local || torrent?.isReady() == true,
                posterPath = route.posterPath,
                backdropPath = route.backdropPath
            )
        )
    }

    /**
     * Play always plays (the default fix).
     *
     * Streaming used to hand the magnet to the app's own in-process torrent
     * client, which stalled on most swarms — downloads were fine, playback was
     * not. Now a source that is not on the server is handed to qBittorrent in
     * sequential order and playback starts as soon as the front of the file is
     * buffered; the download keeps running underneath and stays ahead of the
     * film.
     */
    fun playOrPrepare(stream: StreamDto) {
        val hash = stream.infoHash.lowercase()
        val torrent = torrents[hash]
        if (torrent?.isReady() == true) {
            play(stream)
            return
        }
        if (preparingHash == hash) return
        preparingHash = hash
        pendingHashes = pendingHashes + hash
        scope.launch {
            // A no-op when qBittorrent already has the torrent.
            runCatching {
                vm.hub.saveToServer(
                    magnetUrl = stream.magnetUrl,
                    infoHash = stream.infoHash,
                    tmdbId = route.tmdbId,
                    mediaType = route.mediaType,
                    title = route.title
                )
            }
            val startedAt = android.os.SystemClock.elapsedRealtime()
            var played = false
            while (!played && android.os.SystemClock.elapsedRealtime() - startedAt < 240_000) {
                delay(2000)
                val map = runCatching { vm.hub.qbitStatus() }.getOrNull() ?: continue
                torrents = map.associateBy { it.hash.lowercase() }
                val info = map.firstOrNull { it.hash.equals(stream.infoHash, ignoreCase = true) }
                    ?: continue
                // Streaming means immediate (by design): start as soon as the
                // front of the file exists, and let the player's own buffer
                // ride the download from there. It used to wait for 250 MB,
                // which is a minute of staring at "Preparing…".
                val bufferedGb = info.progress * (info.size / 1_073_741_824.0)
                val target = 0.012
                if (info.isReady() || bufferedGb >= target) {
                    played = true
                    preparingHash = null
                    pendingHashes = pendingHashes - hash
                    play(stream, local = true)
                }
            }
            if (!played) {
                preparingHash = null
                pendingHashes = pendingHashes - hash
                vm.toasts.show("Still downloading — press Play again when it has a head start")
            }
        }
    }

    // The release Play itself would choose, by the resolver's own rules:
    // anything already on the server first, then picture quality, then the
    // healthiest swarm. the default pick: it is lifted to the top and marked.
    // The server's pick, once, for every client — the marker and Play can
    // never disagree. The local score is only a fallback for an older server.
    val bestStream: StreamDto? = streams.firstOrNull { it.best }
        ?: streams.sortedWith(
            compareByDescending<StreamDto> { torrents[it.infoHash.lowercase()]?.isReady() == true }
                .thenByDescending { sourceQualityRank(it) }
                .thenByDescending { it.seeders }
                .thenByDescending { it.sizeGb }
        ).firstOrNull()

    val visible = streams
        .filter { stream ->
            if (!onlyLocal) true
            else torrents[stream.infoHash.lowercase()]?.isReady() == true
        }
        .filter { stream ->
            if (formatFilters.isEmpty()) true
            else {
                val badges = sourceBadgeKeys(stream)
                formatFilters.all { filter -> matchesFormat(badges, filter) }
            }
        }
        .let { list ->
            val best = bestStream
            if (best == null || best !in list) list
            else listOf(best) + list.filter { it.infoHash != best.infoHash }
        }

    // Which level the remote is on: false = the source list, true = the filter
    // bar (or the Back button). Back climbs one level and only leaves the page
    // from the top (the default spec).
    var onFilterBar by remember { mutableStateOf(false) }

    fun focusSourceCell(row: Int, col: Int) {
        if (visible.isEmpty()) return
        val clampedRow = row.coerceIn(0, visible.lastIndex)
        val clampedCol = col.coerceIn(0, 2)
        activeRowIndex = clampedRow
        activeRowCol = clampedCol
        val immediate = runCatching { rowBtnRequester(clampedRow, clampedCol).requestFocus() }.isSuccess
        if (immediate) {
            sourcesController.centerItem(
                layoutIndex = clampedRow,
                isTopItem = clampedRow == 0,
                isBottomItem = clampedRow == visible.lastIndex,
                scope = scope
            )
            return
        }
        scope.launch {
            runCatching { sourcesListState.animateScrollToItem(clampedRow, 0) }
            repeat(12) {
                if (runCatching { rowBtnRequester(clampedRow, clampedCol).requestFocus() }.isSuccess) {
                    sourcesController.centerItem(
                        layoutIndex = clampedRow,
                        isTopItem = clampedRow == 0,
                        isBottomItem = clampedRow == visible.lastIndex,
                        scope = scope
                    )
                    return@launch
                }
                delay(16)
            }
        }
    }

    androidx.activity.compose.BackHandler {
        if (onFilterBar) {
            onClose()
        } else {
            onFilterBar = true
            chipsController.focusRemembered(scope, totalChips)
        }
    }

    if (!loading && visible.isNotEmpty()) {
        RequestFocusOnAppear(rowBtnRequester(0, 0), visible.size)
    } else {
        // Loading, empty or failed: Back is the one control that always works,
        // so it holds the remote instead of leaving focus nowhere.
        RequestFocusOnAppear(backFocus, "sources-back")
    }

    androidx.compose.runtime.CompositionLocalProvider(LocalRowFocusMemory provides rowMemory) {
    ScreenAtmosphere(backdropUrl = vm.api.imageUrl(route.backdropPath, "w780")) {
    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 28.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = TvDimens.ScreenPaddingH)
            ) {
                // Back is part of the focus path, not just a label. Down from
                // it enters the filter chips; Up from the chips comes back.
                Box(
                    modifier = Modifier
                        .onFocusChanged { if (it.hasFocus) onFilterBar = true }
                        .blockDpadEdges(left = true, right = true, up = true)
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                                chipsController.focusRemembered(scope, totalChips)
                                true
                            } else {
                                false
                            }
                        }
                ) {
                    BackButton(onClick = onClose, focusRequester = backFocus)
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = route.title,
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.headlineLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (!loading) {
                            CountPill(text = "${visible.size} sources")
                        }
                    }
                    Text(
                        text = buildString {
                            if (route.mediaType == "tv") append("S${route.season} E${route.episode} · ")
                            append(if (liveMode) "Live indexer results" else "Cached indexer results")
                        },
                        color = MediaHubColors.TextMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            LazyRow(
                state = chipsListState,
                // contentPadding, never an inset viewport: the chips must slide
                // off the screen's edge, not be cut at the header's margin.
                contentPadding = PaddingValues(horizontal = TvDimens.ScreenPaddingH),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                // Up from the chips reaches the Back button; Down enters the source list.
                modifier = Modifier
                    .onFocusChanged { if (it.hasFocus) onFilterBar = true }
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionUp -> {
                                runCatching { backFocus.requestFocus() }
                                true
                            }
                            Key.DirectionDown -> {
                                if (visible.isNotEmpty()) {
                                    focusSourceCell(activeRowIndex, activeRowCol)
                                }
                                true
                            }
                            else -> false
                        }
                    }
            ) {
                item {
                    TvChip(
                        text = "Only on server",
                        selected = onlyLocal,
                        focusRequester = chipsController.requesterFor(0),
                        modifier = Modifier.tvLazyRowItem(
                            controller = chipsController,
                            index = 0,
                            totalCount = totalChips
                        ),
                        onClick = { onlyLocal = !onlyLocal }
                    )
                }
                itemsIndexed(FORMAT_CHIPS) { index, chip ->
                    TvChip(
                        text = chip,
                        selected = chip in formatFilters,
                        focusRequester = chipsController.requesterFor(index + 1),
                        modifier = Modifier.tvLazyRowItem(
                            controller = chipsController,
                            index = index + 1,
                            totalCount = totalChips
                        ),
                        onClick = {
                            formatFilters = if (chip in formatFilters) formatFilters - chip
                            else formatFilters + chip
                        }
                    )
                }
                item {
                    TvChip(
                        text = if (liveMode) "Search indexers" else "Refresh cache",
                        focusRequester = chipsController.requesterFor(FORMAT_CHIPS.size + 1),
                        modifier = Modifier.tvLazyRowItem(
                            controller = chipsController,
                            index = FORMAT_CHIPS.size + 1,
                            totalCount = totalChips
                        ),
                        onClick = { scope.launch { load(live = true) } }
                    )
                }
                item {
                    TvChip(
                        text = "Refresh progress",
                        focusRequester = chipsController.requesterFor(FORMAT_CHIPS.size + 2),
                        modifier = Modifier.tvLazyRowItem(
                            controller = chipsController,
                            index = FORMAT_CHIPS.size + 2,
                            totalCount = totalChips
                        ),
                        onClick = { scope.launch { refreshQbit() } }
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        when {
            loading && streams.isEmpty() -> LoadingState("Finding sources…")
            error != null && streams.isEmpty() -> ErrorState(error.orEmpty()) {
                scope.launch { load(live = true) }
            }
            visible.isEmpty() -> EmptyState(
                if (onlyLocal) "Nothing on your server yet" else "No sources found",
                if (onlyLocal) "Turn off the filter to see torrents you can save."
                else "Try Search indexers, or refresh later."
            )
            else -> LazyColumn(
                state = sourcesListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = TvDimens.ScreenPaddingH,
                    end = TvDimens.ScreenPaddingH,
                    top = 6.dp,
                    bottom = 48.dp
                ),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                itemsIndexed(visible, key = { index, it -> "source-${it.infoHash}:$index" }) { index, stream ->
                    val torrent = torrents[stream.infoHash.lowercase()]
                    SourceRow(
                        stream = stream,
                        torrent = torrent,
                        saving = stream.infoHash.lowercase() in savingHashes,
                        pending = stream.infoHash.lowercase() in pendingHashes,
                        isBest = stream.infoHash == bestStream?.infoHash,
                        preparing = preparingHash == stream.infoHash.lowercase(),
                        isLastRow = index == visible.lastIndex,
                        playFocus = rowBtnRequester(index, 0),
                        actionFocus = rowBtnRequester(index, 1),
                        menuFocus = rowBtnRequester(index, 2),
                        onPlay = { playOrPrepare(stream) },
                        onSave = { saveToServer(stream) },
                        onPin = { togglePin(stream) },
                        onMenu = { menuStream = stream },
                        onNavigateUp = { col ->
                            if (index == 0) {
                                onFilterBar = true
                                chipsController.focusRemembered(scope, totalChips)
                            } else {
                                focusSourceCell(index - 1, col)
                            }
                        },
                        onNavigateDown = { col ->
                            if (index < visible.lastIndex) {
                                focusSourceCell(index + 1, col)
                            }
                        },
                        onFocusColumn = { col ->
                            onFilterBar = false
                            activeRowIndex = index
                            activeRowCol = col
                            sourcesController.centerItem(
                                layoutIndex = index,
                                isTopItem = index == 0,
                                isBottomItem = index == visible.lastIndex,
                                scope = scope
                            )
                        }
                    )
                }
            }
        }
    }
    }
    }

    // The overflow menu (the default pick): the two buttons stay, and the rest of
    // a source's actions live behind one press.
    menuStream?.let { stream ->
        val hash = stream.infoHash.lowercase()
        val torrent = torrents[hash]
        val ready = torrent?.isReady() == true
        val actions = buildList {
            add("Source details" to { detailsStream = stream; menuStream = null })
            if (ready) {
                add(
                    (if (torrent?.isPermanent == true) "Unpin (allow cleanup)" else "Pin (keep for ever)") to {
                        togglePin(stream)
                        menuStream = null
                    }
                )
            }
            add("Play from the start" to {
                menuStream = null
                playOrPrepare(stream)
            })
        }
        TvActionMenu(
            title = stream.releaseTitle.ifBlank { stream.infoHash },
            actions = actions,
            onDismiss = { menuStream = null }
        )
    }

    // Everything about the chosen release that the row has no space for.
    detailsStream?.let { stream ->
        val closeFocus = remember { androidx.compose.ui.focus.FocusRequester() }
        local.mediahub.tv.ui.components.RequestFocusOnAppear(closeFocus, key = stream.infoHash)
        TvDialogShell(onDismiss = { detailsStream = null }) {
            Column(
                modifier = Modifier
                    .widthIn(min = 460.dp, max = 640.dp)
                    .cinemaPanel(cornerRadius = TvDimens.RadiusLarge, shadow = 24f)
                    .padding(horizontal = 26.dp, vertical = 22.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(42.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(100.dp))
                        .background(MediaHubColors.Accent)
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Source details",
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.headlineMedium
                )
                Spacer(Modifier.height(12.dp))
                listOf(
                    "Release" to stream.releaseTitle.ifBlank { stream.infoHash },
                    "Quality" to stream.quality.ifBlank { "—" },
                    "Size" to String.format("%.1f GB", stream.sizeGb),
                    "Seeders" to "${stream.seeders}",
                    "Source" to if (stream.isSeasonPack) "Season pack" else "Single episode",
                    "Info hash" to stream.infoHash
                ).forEach { (label, value) ->
                    Row(modifier = Modifier.padding(vertical = 3.dp)) {
                        Text(
                            text = label,
                            modifier = Modifier.width(110.dp),
                            color = MediaHubColors.TextDim,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = value,
                            color = MediaHubColors.TextMuted,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvButton(
                        text = "Play",
                        icon = Icons.Rounded.PlayArrow,
                        style = TvButtonStyle.Primary,
                        focusRequester = closeFocus,
                        modifier = Modifier.strictRowEdges(0, 2, blockUp = true, blockDown = true),
                        onClick = {
                            detailsStream = null
                            playOrPrepare(stream)
                        }
                    )
                    TvButton(
                        text = "Close",
                        style = TvButtonStyle.Secondary,
                        modifier = Modifier.strictRowEdges(1, 2, blockUp = true, blockDown = true),
                        onClick = { detailsStream = null }
                    )
                }
            }
        }
    }
}

@Composable
private fun SourceRow(
    stream: StreamDto,
    torrent: QbitTorrentDto?,
    saving: Boolean,
    pending: Boolean,
    isBest: Boolean = false,
    preparing: Boolean = false,
    isLastRow: Boolean = false,
    playFocus: FocusRequester,
    actionFocus: FocusRequester,
    menuFocus: FocusRequester,
    modifier: Modifier = Modifier,
    onPlay: () -> Unit,
    onSave: () -> Unit,
    onPin: () -> Unit,
    onMenu: () -> Unit,
    onNavigateUp: (Int) -> Unit,
    onNavigateDown: (Int) -> Unit,
    onFocusColumn: (Int) -> Unit
) {
    val ready = torrent?.isReady() == true
    val progress = torrent?.progress ?: 0.0
    // "Pending" covers the gap between pressing Download and qBittorrent
    // reporting the torrent. Without it the row looked idle and the bar
    // vanished until the page was reopened.
    val downloading = !ready && (pending || preparing || (torrent != null && progress > 0.0))
    val shape = RoundedCornerShape(TvDimens.Radius)

    fun btnNav(col: Int): Modifier = Modifier
        .strictRowEdges(index = col, count = 3, blockDown = isLastRow)
        .onFocusChanged { if (it.hasFocus) onFocusColumn(col) }
        .onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (event.key) {
                Key.DirectionUp -> {
                    onNavigateUp(col)
                    true
                }
                Key.DirectionDown -> {
                    if (!isLastRow) onNavigateDown(col)
                    true
                }
                else -> false
            }
        }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (isBest) MediaHubColors.Success.copy(alpha = 0.06f) else MediaHubColors.Surface)
            .border(
                if (isBest) 1.5.dp else 1.dp,
                if (isBest) MediaHubColors.Success.copy(alpha = 0.55f) else MediaHubColors.Border,
                shape
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(52.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(
                    when {
                        ready -> MediaHubColors.Success.copy(alpha = 0.16f)
                        downloading -> MediaHubColors.Warning.copy(alpha = 0.16f)
                        else -> MediaHubColors.ElevatedHigh
                    }
                )
                .padding(vertical = 3.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stream.quality.ifBlank { "—" },
                color = when {
                    ready -> MediaHubColors.Success
                    downloading -> MediaHubColors.Warning
                    else -> MediaHubColors.TextPrimary
                },
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
            )
        }

        Spacer(Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stream.releaseTitle.ifBlank { stream.infoHash },
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The format chips (the default pick): DV · HDR · Atmos · REMUX ·
                // HEVC at a glance, so the good releases do not have to be
                // spelled out of the filename.
                sourceBadges(stream).forEach { (text, color) ->
                    MediaLabel(text = text, color = color, scale = 0.8f)
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = String.format("%.1f GB", stream.sizeGb),
                    color = MediaHubColors.TextDim,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "  ·  ${stream.seeders} seeders",
                    color = when {
                        stream.seeders >= 20 -> MediaHubColors.Success
                        stream.seeders >= 3 -> MediaHubColors.Warning
                        else -> MediaHubColors.TextDim
                    },
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = when {
                        ready -> "  ·  On server"
                        preparing -> "  ·  Preparing to play — ${(progress * 100).toInt()}%"
                        saving -> "  ·  Sending to server…"
                        downloading && progress > 0.0 -> "  ·  Downloading ${(progress * 100).toInt()}%"
                        downloading -> "  ·  Starting download…"
                        else -> "  ·  Torrent"
                    },
                    color = when {
                        ready -> MediaHubColors.Success
                        downloading || saving -> MediaHubColors.Warning
                        else -> MediaHubColors.TextDim
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
                )
            }

            if (downloading) {
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.6f)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0x33FFFFFF))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.toFloat().coerceIn(0f, 1f))
                            .height(3.dp)
                            .background(MediaHubColors.Warning)
                    )
                }
            }
        }

        Spacer(Modifier.width(10.dp))

        if (isBest) {
            Text(
                text = "Best pick",
                color = MediaHubColors.Success,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(MediaHubColors.Success.copy(alpha = 0.16f))
                    .border(1.dp, MediaHubColors.Success.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
            Spacer(Modifier.width(8.dp))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            TvButton(
                text = if (preparing) "Preparing…" else "Play",
                icon = Icons.Rounded.PlayArrow,
                style = if (ready) TvButtonStyle.Primary else TvButtonStyle.Secondary,
                enabled = !saving,
                focusRequester = playFocus,
                modifier = btnNav(0),
                onClick = onPlay
            )
            // One button that changes job, not two buttons in an if/else.
            // Replacing the Download button with a Pin button destroyed the
            // focused element the moment the torrent became ready, which is
            // why the selector jumped away. The same slot keeps focus.
            TvButton(
                text = when {
                    ready -> if (torrent?.isPermanent == true) "Pinned" else "Pin"
                    saving -> "Saving…"
                    downloading && progress > 0.0 -> "Downloading"
                    downloading -> "Starting…"
                    else -> "Download"
                },
                icon = if (ready) Icons.Rounded.PushPin else Icons.Rounded.CloudDownload,
                style = when {
                    ready && torrent?.isPermanent == true -> TvButtonStyle.Primary
                    ready -> TvButtonStyle.Ghost
                    else -> TvButtonStyle.Blue
                },
                // Never disable it: a disabled button is not focusable, and
                // that is exactly how the selector was being lost. The click
                // handlers ignore repeats while a save or download is running.
                enabled = true,
                focusRequester = actionFocus,
                modifier = btnNav(1),
                onClick = { if (ready) onPin() else onSave() }
            )
            // the default pick: the two buttons stay, and everything else lives
            // behind one overflow button rather than being lost.
            TvButton(
                text = "…",
                icon = null,
                style = TvButtonStyle.Ghost,
                focusRequester = menuFocus,
                modifier = Modifier.width(52.dp).then(btnNav(2)),
                onClick = onMenu
            )
        }
    }
}

/* ---------------------------------------------------------- source facts */

private val FORMAT_CHIPS = listOf("4K", "1080p", "HDR", "Atmos", "REMUX")

private fun sourceQualityRank(stream: StreamDto): Int =
    local.mediahub.tv.ui.releaseScore(stream.quality, stream.releaseTitle, stream.sizeGb)

/** The chips a release earns, in the order they matter. */
private fun sourceBadges(stream: StreamDto): List<Pair<String, Color>> {
    val r = (stream.releaseTitle + " " + stream.quality).lowercase()
    val out = mutableListOf<Pair<String, Color>>()
    when {
        r.contains("2160") || r.contains("4k") -> out += "4K" to MediaLabelColors.Uhd
        r.contains("1080") -> out += "1080p" to MediaLabelColors.Hd
        r.contains("720") -> out += "720p" to MediaLabelColors.Hd
    }
    when {
        r.contains("dolby vision") || r.contains("dovi") || r.contains(" dv ") ||
            r.contains(".dv.") || r.contains("dvh1") || r.contains("dvhe") ->
            out += "DV" to MediaLabelColors.DolbyVision
        r.contains("hdr10+") -> out += "HDR10+" to MediaLabelColors.Hdr
        r.contains("hdr") || r.contains("hlg") -> out += "HDR" to MediaLabelColors.Hdr
    }
    if (r.contains("remux")) out += "REMUX" to MediaLabelColors.Remux
    when {
        r.contains("atmos") -> out += "Atmos" to MediaLabelColors.Surround
        r.contains("7.1") -> out += "7.1" to MediaLabelColors.Surround
        r.contains("5.1") -> out += "5.1" to MediaLabelColors.Surround
    }
    when {
        r.contains("hevc") || r.contains("x265") || r.contains("h.265") -> out += "HEVC" to MediaLabelColors.Codec
        r.contains("av1") -> out += "AV1" to MediaLabelColors.Codec
        r.contains("x264") || r.contains("h.264") -> out += "H.264" to MediaLabelColors.Codec
    }
    return out.take(6)
}

private fun sourceBadgeKeys(stream: StreamDto): List<String> = sourceBadges(stream).map { it.first }

private fun matchesFormat(keys: List<String>, filter: String): Boolean = when (filter) {
    // Dolby Vision is HDR; the filter should catch it.
    "HDR" -> keys.any { it == "HDR" || it == "DV" || it == "HDR10+" }
    else -> keys.contains(filter)
}
