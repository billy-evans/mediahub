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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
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
import local.mediahub.tv.ui.components.LocalTvDesignConfig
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
import local.mediahub.tv.ui.components.TvActionMenu
import local.mediahub.tv.ui.components.TvDialogShell
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.rememberTvLazyRowController
import local.mediahub.tv.ui.components.strictRowEdges
import local.mediahub.tv.ui.components.tvLazyRowItem
import local.mediahub.tv.ui.components.cinemaPanel
import local.mediahub.tv.ui.components.rememberRowFocusMemory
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
    var focusEntryTick by remember { mutableIntStateOf(0) }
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

    androidx.activity.compose.BackHandler {
        if (onFilterBar) {
            onClose()
        } else {
            onFilterBar = true
            chipsController.focusRemembered(scope, totalChips)
        }
    }

    if (loading || visible.isEmpty()) {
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
                                    onFilterBar = false
                                    focusEntryTick++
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
            else -> AdaptiveSourcesContent(
                state = SourcesLayoutState(
                    visible = visible,
                    torrents = torrents,
                    savingHashes = savingHashes,
                    pendingHashes = pendingHashes,
                    bestInfoHash = bestStream?.infoHash,
                    preparingHash = preparingHash,
                    layoutId = LocalTvDesignConfig.current.sourcesLayout,
                    focusEntryTick = focusEntryTick
                ),
                callbacks = SourcesLayoutCallbacks(
                    onPlay = { playOrPrepare(it) },
                    onSave = { saveToServer(it) },
                    onPin = { togglePin(it) },
                    onMenu = { menuStream = it },
                    onExitToFilterBar = {
                        onFilterBar = true
                        chipsController.focusRemembered(scope, totalChips)
                    },
                    onEnteredList = { onFilterBar = false }
                ),
                modifier = Modifier.weight(1f)
            )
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
        val tags = remember(stream, torrents) { parseReleaseTags(stream, torrents[stream.infoHash.lowercase()]) }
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
                listOfNotNull(
                    "Release" to stream.releaseTitle.ifBlank { stream.infoHash },
                    "Resolution" to tags.resolution.ifBlank { stream.quality.ifBlank { "—" } },
                    tags.hdr.takeIf { it.isNotBlank() }?.let { "Dynamic range" to it },
                    tags.videoCodec.takeIf { it.isNotBlank() }?.let { "Video codec" to it },
                    tags.audio.takeIf { it.isNotBlank() }?.let { "Audio" to it },
                    tags.sourceType.takeIf { it.isNotBlank() }?.let { "Source tier" to it },
                    "Size" to tags.sizeLabel,
                    "Swarm" to "${tags.seeders} seeders · ${tags.leechers} leechers",
                    "Tracker" to tags.indexer,
                    "Pack" to if (stream.isSeasonPack) "Season pack" else "Single release",
                    "Status" to when {
                        tags.remuxed -> "On drive (Remuxed MP4)"
                        tags.onDrive -> "On drive (Instant play)"
                        else -> "Remote torrent"
                    },
                    "Info hash" to stream.infoHash
                ).forEach { (label, value) ->
                    Row(modifier = Modifier.padding(vertical = 3.dp)) {
                        Text(
                            text = label,
                            modifier = Modifier.width(120.dp),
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
                        style = if (tags.onDrive) TvButtonStyle.Blue else TvButtonStyle.Primary,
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

/* ---------------------------------------------------------- source facts */

private val FORMAT_CHIPS = listOf("4K", "1080p", "HDR", "Atmos", "REMUX")

private fun sourceQualityRank(stream: StreamDto): Int =
    local.mediahub.tv.ui.releaseScore(stream.quality, stream.releaseTitle, stream.sizeGb)

private fun sourceBadgeKeys(stream: StreamDto): List<String> {
    val tags = parseReleaseTags(stream, null)
    return buildList {
        when (tags.resolution) {
            "4K UHD" -> add("4K")
            "1080p" -> add("1080p")
            "720p" -> add("720p")
        }
        if (tags.hdr.isNotBlank()) add("HDR")
        if (tags.sourceType == "REMUX") add("REMUX")
        if (tags.audio == "Atmos") add("Atmos")
    }
}

private fun matchesFormat(keys: List<String>, filter: String): Boolean = keys.contains(filter)
