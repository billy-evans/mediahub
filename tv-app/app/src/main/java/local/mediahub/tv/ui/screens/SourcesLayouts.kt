package local.mediahub.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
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
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import local.mediahub.tv.core.QbitTorrentDto
import local.mediahub.tv.core.StreamDto
import local.mediahub.tv.core.TvDesignMetricsDto
import local.mediahub.tv.ui.components.CinemaPanel
import local.mediahub.tv.ui.components.CountPill
import local.mediahub.tv.ui.components.GridKeyAction
import local.mediahub.tv.ui.components.GridMoveResult
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.ui.components.TvButton
import local.mediahub.tv.ui.components.TvButtonStyle
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.currentDesignMetrics
import local.mediahub.tv.ui.components.rememberTvLazyColumnController
import local.mediahub.tv.ui.components.rememberTvLazyGridController
import local.mediahub.tv.ui.components.resolveStrictGridMove
import local.mediahub.tv.ui.components.strictRowEdges
import local.mediahub.tv.ui.components.tvClickable
import local.mediahub.tv.ui.isReady
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.TvDimens

/**
 * Rich parsed technical release flags extracted from a [StreamDto] and optional [QbitTorrentDto].
 */
data class ParsedReleaseTags(
    val resolution: String,
    val hdr: String,
    val videoCodec: String,
    val audio: String,
    val audioChannels: String,
    val sourceType: String,
    val sizeLabel: String,
    val seeders: Int,
    val leechers: Int,
    val indexer: String,
    val onDrive: Boolean,
    val remuxed: Boolean,
    val is10Bit: Boolean,
    val isSeasonPack: Boolean
) {
    val seederColor: Color
        get() = when {
            seeders >= 20 -> MediaHubColors.Success
            seeders >= 3 -> MediaHubColors.Warning
            else -> MediaHubColors.Danger
        }

    fun compactCodecAudio(): String =
        listOf(videoCodec, audio.ifBlank { audioChannels })
            .filter { it.isNotBlank() }
            .joinToString(" · ")
            .ifBlank { "Standard" }

    fun qualityTierGroup(): String = when {
        onDrive -> "On Drive (Instant Play)"
        resolution == "4K UHD" -> "4K UHD"
        resolution == "1080p" -> "1080p Full HD"
        else -> "720p & Other"
    }
}

fun parseReleaseTags(stream: StreamDto, torrent: QbitTorrentDto?): ParsedReleaseTags {
    val raw = "${stream.releaseTitle} ${stream.quality}".lowercase()

    val resolution = when {
        raw.contains("2160") || raw.contains("4k") || raw.contains("uhd") -> "4K UHD"
        raw.contains("1080") -> "1080p"
        raw.contains("720") -> "720p"
        raw.contains("480") || raw.contains("dvd") -> "SD"
        else -> stream.quality.uppercase().takeIf { it.isNotBlank() } ?: ""
    }

    val hdr = when {
        raw.contains("dolby vision") || raw.contains("dovi") || raw.contains(" dv ") ||
            raw.contains(".dv.") || raw.contains("dvh1") || raw.contains("dvhe") -> "Dolby Vision"
        raw.contains("hdr10+") || raw.contains("hdr10plus") -> "HDR10+"
        raw.contains("hdr10") -> "HDR10"
        raw.contains("hdr") || raw.contains("hlg") -> "HDR"
        else -> ""
    }

    val videoCodec = when {
        raw.contains("hevc") || raw.contains("x265") || raw.contains("h.265") || raw.contains("h265") -> "HEVC / x265"
        raw.contains("av1") -> "AV1"
        raw.contains("x264") || raw.contains("h.264") || raw.contains("h264") || raw.contains("avc") -> "H.264 / x264"
        else -> ""
    }

    val audio = when {
        raw.contains("atmos") -> "Atmos"
        raw.contains("truehd") || raw.contains("true-hd") -> "TrueHD"
        raw.contains("dts-hd ma") || raw.contains("dts-hd.ma") || raw.contains("dtshd") -> "DTS-HD MA"
        raw.contains("dts") -> "DTS"
        raw.contains("ddp") || raw.contains("dd+") || raw.contains("eac3") || raw.contains("e-ac3") -> "DD+ 5.1"
        raw.contains("ac3") || raw.contains("dd5.1") -> "AC3 5.1"
        raw.contains("aac") -> "AAC"
        else -> ""
    }

    val audioChannels = when {
        raw.contains("7.1") -> "7.1"
        raw.contains("5.1") -> "5.1"
        raw.contains("2.0") -> "2.0"
        else -> ""
    }

    val sourceType = when {
        raw.contains("remux") -> "REMUX"
        raw.contains("bluray") || raw.contains("blu-ray") || raw.contains("bdrip") -> "BluRay"
        raw.contains("web-dl") || raw.contains("webdl") -> "WEB-DL"
        raw.contains("webrip") || raw.contains("web-rip") -> "WEBRip"
        raw.contains("hdtv") -> "HDTV"
        else -> ""
    }

    val sizeLabel = when {
        stream.sizeGb <= 0.0 -> "—"
        stream.sizeGb < 1.0 -> String.format("%.2f GB", stream.sizeGb)
        else -> String.format("%.1f GB", stream.sizeGb)
    }

    val indexer = stream.sourceIndexer.trim().ifBlank { "Indexer" }
    val onDrive = torrent?.isReady() == true || stream.isLocal
    val remuxed = torrent?.remuxStatus == "ready" ||
        torrent?.name?.contains(".mh-ready", ignoreCase = true) == true
    val is10Bit = raw.contains("10bit") || raw.contains("10-bit")

    return ParsedReleaseTags(
        resolution = resolution,
        hdr = hdr,
        videoCodec = videoCodec,
        audio = audio,
        audioChannels = audioChannels,
        sourceType = sourceType,
        sizeLabel = sizeLabel,
        seeders = stream.seeders,
        leechers = stream.leechers,
        indexer = indexer,
        onDrive = onDrive,
        remuxed = remuxed,
        is10Bit = is10Bit,
        isSeasonPack = stream.isSeasonPack
    )
}

internal data class SourcesLayoutState(
    val visible: List<StreamDto>,
    val torrents: Map<String, QbitTorrentDto>,
    val savingHashes: Set<String>,
    val pendingHashes: Set<String>,
    val bestInfoHash: String?,
    val preparingHash: String?,
    val layoutId: String,
    val focusEntryTick: Int
)

internal data class SourcesLayoutCallbacks(
    val onPlay: (StreamDto) -> Unit,
    val onSave: (StreamDto) -> Unit,
    val onPin: (StreamDto) -> Unit,
    val onMenu: (StreamDto) -> Unit,
    val onExitToFilterBar: () -> Unit,
    val onEnteredList: () -> Unit
)

@Composable
internal fun AdaptiveSourcesContent(
    state: SourcesLayoutState,
    callbacks: SourcesLayoutCallbacks,
    modifier: Modifier = Modifier
) {
    val metrics = currentDesignMetrics("sourcesLayout")
    when (state.layoutId) {
        "split-inspector" -> SplitInspectorSourcesLayout(state, callbacks, metrics, modifier)
        "compact-table" -> CompactTableSourcesLayout(state, callbacks, metrics, modifier)
        "quality-grouped" -> QualityGroupedSourcesLayout(state, callbacks, metrics, modifier)
        "sources-cards-grid" -> CardsGridSourcesLayout(state, callbacks, metrics, modifier)
        else -> EnhancedListSourcesLayout(state, callbacks, metrics, modifier)
    }
}

/* ----------------------------------------------------------- 1. Enhanced List (Default) */

@Composable
private fun EnhancedListSourcesLayout(
    state: SourcesLayoutState,
    callbacks: SourcesLayoutCallbacks,
    metrics: TvDesignMetricsDto,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val controller = rememberTvLazyColumnController(listState)
    val scope = rememberCoroutineScope()
    val rowBtnRequesters = remember { mutableMapOf<Pair<Int, Int>, FocusRequester>() }
    fun btnReq(row: Int, col: Int): FocusRequester =
        rowBtnRequesters.getOrPut(row to col) { FocusRequester() }

    val screenPadH = metrics.safeScreenPaddingH.dp
    val cardGap = (metrics.safeCardGap * 0.65f).dp.coerceAtLeast(4.dp)
    val cornerRadius = metrics.safeCardCornerRadius.dp.coerceAtLeast(4.dp)

    var activeRow by remember { mutableIntStateOf(0) }
    var activeCol by remember { mutableIntStateOf(0) }

    fun focusCell(row: Int, col: Int) {
        if (state.visible.isEmpty()) return
        val clampedRow = row.coerceIn(0, state.visible.lastIndex)
        val clampedCol = col.coerceIn(0, 2)
        activeRow = clampedRow
        activeCol = clampedCol
        val immediate = runCatching { btnReq(clampedRow, clampedCol).requestFocus() }.isSuccess
        if (immediate) {
            controller.centerItem(
                layoutIndex = clampedRow,
                isTopItem = clampedRow == 0,
                isBottomItem = clampedRow == state.visible.lastIndex,
                scope = scope
            )
            return
        }
        scope.launch {
            runCatching { listState.animateScrollToItem(clampedRow, 0) }
            repeat(12) {
                if (runCatching { btnReq(clampedRow, clampedCol).requestFocus() }.isSuccess) {
                    controller.centerItem(
                        layoutIndex = clampedRow,
                        isTopItem = clampedRow == 0,
                        isBottomItem = clampedRow == state.visible.lastIndex,
                        scope = scope
                    )
                    return@launch
                }
                delay(16)
            }
        }
    }

    LaunchedEffect(state.focusEntryTick) {
        if (state.focusEntryTick > 0 && state.visible.isNotEmpty()) {
            focusCell(activeRow, activeCol)
        }
    }

    if (state.visible.isNotEmpty()) {
        RequestFocusOnAppear(btnReq(0, 0), key = "enhanced-${state.visible.size}")
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = screenPadH,
            end = screenPadH,
            top = 6.dp,
            bottom = 48.dp
        ),
        verticalArrangement = Arrangement.spacedBy(cardGap)
    ) {
        itemsIndexed(
            state.visible,
            key = { index, it -> "enh-${it.infoHash}:$index" }
        ) { index, stream ->
            val hash = stream.infoHash.lowercase()
            val torrent = state.torrents[hash]
            val tags = remember(stream, torrent) { parseReleaseTags(stream, torrent) }
            EnhancedSourceCard(
                stream = stream,
                tags = tags,
                torrent = torrent,
                saving = hash in state.savingHashes,
                pending = hash in state.pendingHashes,
                isBest = stream.infoHash == state.bestInfoHash,
                preparing = state.preparingHash == hash,
                isLastRow = index == state.visible.lastIndex,
                cornerRadiusDp = cornerRadius.value,
                playFocus = btnReq(index, 0),
                actionFocus = btnReq(index, 1),
                menuFocus = btnReq(index, 2),
                onPlay = { callbacks.onPlay(stream) },
                onSave = { callbacks.onSave(stream) },
                onPin = { callbacks.onPin(stream) },
                onMenu = { callbacks.onMenu(stream) },
                onNavigateUp = { col ->
                    if (index == 0) {
                        callbacks.onExitToFilterBar()
                    } else {
                        focusCell(index - 1, col)
                    }
                },
                onNavigateDown = { col ->
                    if (index < state.visible.lastIndex) {
                        focusCell(index + 1, col)
                    }
                },
                onFocusColumn = { col ->
                    callbacks.onEnteredList()
                    activeRow = index
                    activeCol = col
                    controller.centerItem(
                        layoutIndex = index,
                        isTopItem = index == 0,
                        isBottomItem = index == state.visible.lastIndex,
                        scope = scope
                    )
                }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EnhancedSourceCard(
    stream: StreamDto,
    tags: ParsedReleaseTags,
    torrent: QbitTorrentDto?,
    saving: Boolean,
    pending: Boolean,
    isBest: Boolean,
    preparing: Boolean,
    isLastRow: Boolean,
    cornerRadiusDp: Float = TvDimens.Radius.value,
    playFocus: FocusRequester,
    actionFocus: FocusRequester,
    menuFocus: FocusRequester,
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
    val downloading = !ready && (pending || preparing || (torrent != null && progress > 0.0))
    val shape = RoundedCornerShape(cornerRadiusDp.dp)

    var rowFocused by remember { mutableStateOf(false) }

    fun btnNav(col: Int): Modifier = Modifier
        .strictRowEdges(index = col, count = 3, blockDown = isLastRow)
        .onFocusChanged {
            rowFocused = it.hasFocus
            if (it.hasFocus) onFocusColumn(col)
        }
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

    val containerBg = when {
        tags.onDrive -> MediaHubColors.LocalBlue.copy(alpha = 0.09f)
        isBest -> MediaHubColors.Success.copy(alpha = 0.06f)
        else -> MediaHubColors.Surface
    }
    val containerBorder = when {
        rowFocused -> MediaHubColors.BorderStrong
        tags.onDrive -> MediaHubColors.LocalBlue.copy(alpha = 0.55f)
        isBest -> MediaHubColors.Success.copy(alpha = 0.50f)
        else -> MediaHubColors.Border
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(containerBg)
            .border(if (tags.onDrive || isBest || rowFocused) 1.5.dp else 1.dp, containerBorder, shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left resolution & instant status column
        Column(
            modifier = Modifier
                .width(74.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(
                    when {
                        tags.onDrive -> MediaHubColors.LocalBlue.copy(alpha = 0.22f)
                        downloading -> MediaHubColors.Warning.copy(alpha = 0.16f)
                        tags.resolution == "4K UHD" -> MediaHubColors.ElevatedHigh
                        else -> MediaHubColors.Elevated
                    }
                )
                .border(
                    1.dp,
                    if (tags.onDrive) MediaHubColors.LocalBlue.copy(alpha = 0.55f) else MediaHubColors.Border,
                    RoundedCornerShape(7.dp)
                )
                .padding(horizontal = 6.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = tags.resolution.ifBlank { "—" },
                color = when {
                    tags.onDrive -> MediaHubColors.TextPrimary
                    downloading -> MediaHubColors.Warning
                    else -> MediaHubColors.TextPrimary
                },
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Black,
                    fontSize = 11.sp
                ),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            if (tags.sourceType.isNotBlank()) {
                Text(
                    text = tags.sourceType,
                    color = if (tags.onDrive) MediaHubColors.LocalBlue else MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 9.sp),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stream.releaseTitle.ifBlank { stream.infoHash },
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (isBest) {
                    SourcePill(
                        text = "BEST PICK",
                        bg = MediaHubColors.Success.copy(alpha = 0.18f),
                        border = MediaHubColors.Success.copy(alpha = 0.55f),
                        fg = MediaHubColors.Success
                    )
                }
            }

            Spacer(Modifier.height(5.dp))

            // Structured technical pill strip
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (tags.onDrive) {
                    SourcePill(
                        text = "ON DRIVE",
                        bg = MediaHubColors.LocalBlue.copy(alpha = 0.24f),
                        border = MediaHubColors.LocalBlue.copy(alpha = 0.70f),
                        fg = MediaHubColors.TextPrimary
                    )
                }
                if (tags.remuxed) {
                    SourcePill(
                        text = "REMUXED",
                        bg = MediaHubColors.Success.copy(alpha = 0.20f),
                        border = MediaHubColors.Success.copy(alpha = 0.60f),
                        fg = MediaHubColors.Success
                    )
                }
                if (tags.hdr.isNotBlank()) {
                    SourcePill(
                        text = tags.hdr,
                        bg = MediaHubColors.ElevatedHigh,
                        border = MediaHubColors.BorderStrong,
                        fg = MediaHubColors.TextPrimary
                    )
                }
                if (tags.videoCodec.isNotBlank()) {
                    SourcePill(
                        text = tags.videoCodec,
                        bg = MediaHubColors.Elevated,
                        border = MediaHubColors.Border,
                        fg = MediaHubColors.TextMuted
                    )
                }
                if (tags.audio.isNotBlank()) {
                    SourcePill(
                        text = tags.audio,
                        bg = MediaHubColors.Elevated,
                        border = MediaHubColors.Border,
                        fg = MediaHubColors.TextMuted
                    )
                } else if (tags.audioChannels.isNotBlank()) {
                    SourcePill(
                        text = tags.audioChannels,
                        bg = MediaHubColors.Elevated,
                        border = MediaHubColors.Border,
                        fg = MediaHubColors.TextMuted
                    )
                }
                if (tags.isSeasonPack) {
                    SourcePill(
                        text = "SEASON PACK",
                        bg = MediaHubColors.Elevated,
                        border = MediaHubColors.Border,
                        fg = MediaHubColors.TextMuted
                    )
                }
            }

            Spacer(Modifier.height(5.dp))

            // Telemetry line: size, seeder health dot + count, tracker, status
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = tags.sizeLabel,
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum"
                    )
                )
                Text("·", color = MediaHubColors.TextDim, style = MaterialTheme.typography.bodySmall)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(tags.seederColor)
                    )
                    Text(
                        text = "${tags.seeders} seeders",
                        color = tags.seederColor,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum"
                        )
                    )
                }
                Text("·", color = MediaHubColors.TextDim, style = MaterialTheme.typography.bodySmall)
                Text(
                    text = tags.indexer,
                    color = MediaHubColors.TextDim,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text("·", color = MediaHubColors.TextDim, style = MaterialTheme.typography.bodySmall)
                Text(
                    text = when {
                        ready -> "Instant play"
                        preparing -> "Preparing — ${(progress * 100).toInt()}%"
                        saving -> "Sending to server…"
                        downloading && progress > 0.0 -> "Downloading ${(progress * 100).toInt()}%"
                        downloading -> "Starting download…"
                        else -> "Torrent"
                    },
                    color = when {
                        ready -> MediaHubColors.LocalBlue
                        downloading || saving -> MediaHubColors.Warning
                        else -> MediaHubColors.TextDim
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
                )
            }

            if (downloading) {
                Spacer(Modifier.height(5.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.65f)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MediaHubColors.BorderStrong)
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

        Spacer(Modifier.width(12.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvButton(
                text = if (preparing) "Preparing…" else "Play",
                icon = Icons.Rounded.PlayArrow,
                style = when {
                    tags.onDrive -> TvButtonStyle.Blue
                    isBest -> TvButtonStyle.Primary
                    else -> TvButtonStyle.Secondary
                },
                enabled = !saving,
                focusRequester = playFocus,
                modifier = btnNav(0),
                onClick = onPlay
            )
            TvButton(
                text = when {
                    ready -> if (torrent?.isPermanent == true) "Pinned" else "Pin"
                    saving -> "Saving…"
                    downloading && progress > 0.0 -> "${(progress * 100).toInt()}%"
                    downloading -> "Starting…"
                    else -> "Save"
                },
                icon = if (ready) Icons.Rounded.PushPin else Icons.Rounded.CloudDownload,
                style = when {
                    ready && torrent?.isPermanent == true -> TvButtonStyle.Primary
                    ready -> TvButtonStyle.Ghost
                    else -> TvButtonStyle.Secondary
                },
                enabled = true,
                focusRequester = actionFocus,
                modifier = btnNav(1),
                onClick = { if (ready) onPin() else onSave() }
            )
            TvButton(
                text = "…",
                style = TvButtonStyle.Ghost,
                focusRequester = menuFocus,
                modifier = Modifier.width(50.dp).then(btnNav(2)),
                onClick = onMenu
            )
        }
    }
}

/* ----------------------------------------------------------- 2. Split Inspector */

@OptIn(ExperimentalComposeUiApi::class, ExperimentalLayoutApi::class)
@Composable
private fun SplitInspectorSourcesLayout(
    state: SourcesLayoutState,
    callbacks: SourcesLayoutCallbacks,
    metrics: TvDesignMetricsDto,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val controller = rememberTvLazyColumnController(listState)
    val scope = rememberCoroutineScope()
    val screenPadH = metrics.safeScreenPaddingH.dp
    val cornerRadius = metrics.safeCardCornerRadius.dp.coerceAtLeast(4.dp)
    val inspectorWeight = metrics.safePreviewPanelRatio.coerceIn(0.30f, 0.65f)
    val listWeight = (1f - inspectorWeight).coerceAtLeast(0.32f)
    val itemGap = (metrics.safeCardGap * 0.55f).dp.coerceAtLeast(4.dp)

    var selectedIndex by remember(state.visible.size) { mutableIntStateOf(0) }
    val clampedIndex = selectedIndex.coerceIn(0, (state.visible.size - 1).coerceAtLeast(0))
    val selectedStream = state.visible.getOrNull(clampedIndex)

    val inspectorPlayFocus = remember { FocusRequester() }
    val inspectorActionFocus = remember { FocusRequester() }
    val inspectorMenuFocus = remember { FocusRequester() }
    var inspectorCol by remember { mutableIntStateOf(0) }

    LaunchedEffect(state.focusEntryTick) {
        if (state.focusEntryTick > 0 && state.visible.isNotEmpty()) {
            controller.focusRemembered(scope, fallbackIndex = clampedIndex)
        }
    }

    if (state.visible.isNotEmpty()) {
        RequestFocusOnAppear(controller.requesterFor(0), key = "split-${state.visible.size}")
    }

    Row(
        modifier = modifier
            .fillMaxSize()
            .padding(
                start = screenPadH,
                end = screenPadH,
                top = 4.dp,
                bottom = 24.dp
            ),
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Left: Compact selectable release list
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(listWeight)
                .fillMaxHeight(),
            contentPadding = PaddingValues(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(itemGap)
        ) {
            itemsIndexed(
                state.visible,
                key = { index, s -> "split-${s.infoHash}:$index" }
            ) { index, stream ->
                val hash = stream.infoHash.lowercase()
                val torrent = state.torrents[hash]
                val tags = remember(stream, torrent) { parseReleaseTags(stream, torrent) }
                val isSelected = index == clampedIndex
                var focused by remember { mutableStateOf(false) }
                val shape = RoundedCornerShape(cornerRadius)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(
                            when {
                                focused -> MediaHubColors.FocusFill
                                tags.onDrive -> MediaHubColors.LocalBlue.copy(alpha = 0.12f)
                                isSelected -> MediaHubColors.ElevatedHigh
                                else -> MediaHubColors.Surface
                            }
                        )
                        .border(
                            1.dp,
                            when {
                                focused -> MediaHubColors.FocusFill
                                isSelected -> MediaHubColors.BorderStrong
                                tags.onDrive -> MediaHubColors.LocalBlue.copy(alpha = 0.50f)
                                else -> MediaHubColors.Border
                            },
                            shape
                        )
                        .blockDpadEdges(left = true, down = index == state.visible.lastIndex)
                        .focusProperties {
                            up = FocusRequester.Cancel
                            right = FocusRequester.Cancel
                        }
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionUp -> if (index == 0) {
                                    callbacks.onExitToFilterBar()
                                    true
                                } else {
                                    false
                                }
                                Key.DirectionRight -> {
                                    val target = when (inspectorCol) {
                                        1 -> inspectorActionFocus
                                        2 -> inspectorMenuFocus
                                        else -> inspectorPlayFocus
                                    }
                                    runCatching { target.requestFocus() }
                                    true
                                }
                                else -> false
                            }
                        }
                        .tvClickable(
                            focusRequester = controller.requesterFor(index),
                            onFocusChanged = { isNow ->
                                focused = isNow
                                if (isNow) {
                                    callbacks.onEnteredList()
                                    selectedIndex = index
                                    controller.noteFocused(
                                        layoutIndex = index,
                                        isTopItem = index == 0,
                                        isBottomItem = index == state.visible.lastIndex,
                                        scope = scope
                                    )
                                }
                            },
                            onClick = {
                                selectedIndex = index
                                runCatching { inspectorPlayFocus.requestFocus() }
                            }
                        )
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(54.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(
                                when {
                                    focused -> MediaHubColors.Background
                                    tags.onDrive -> MediaHubColors.LocalBlue.copy(alpha = 0.24f)
                                    else -> MediaHubColors.Elevated
                                }
                            )
                            .padding(vertical = 3.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tags.resolution.ifBlank { "—" },
                            color = when {
                                focused -> MediaHubColors.TextPrimary
                                tags.onDrive -> MediaHubColors.LocalBlue
                                else -> MediaHubColors.TextPrimary
                            },
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stream.releaseTitle.ifBlank { stream.infoHash },
                            color = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = tags.sizeLabel,
                                color = if (focused) MediaHubColors.Background.copy(alpha = 0.78f) else MediaHubColors.TextDim,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = "${tags.seeders} seeds",
                                color = if (focused) MediaHubColors.Background else tags.seederColor,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
                            )
                            if (tags.onDrive) {
                                Text(
                                    text = "ON DRIVE",
                                    color = if (focused) MediaHubColors.Background else MediaHubColors.LocalBlue,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Right: Always-live detailed technical breakdown inspector
        CinemaPanel(
            cornerRadius = cornerRadius,
            highlighted = selectedStream != null && (state.torrents[selectedStream.infoHash.lowercase()]?.isReady() == true),
            accentBorder = MediaHubColors.LocalBlue,
            modifier = Modifier
                .weight(inspectorWeight)
                .fillMaxHeight()
        ) {
            if (selectedStream != null) {
                val hash = selectedStream.infoHash.lowercase()
                val torrent = state.torrents[hash]
                val tags = remember(selectedStream, torrent) { parseReleaseTags(selectedStream, torrent) }
                val ready = torrent?.isReady() == true
                val progress = torrent?.progress ?: 0.0
                val saving = hash in state.savingHashes
                val pending = hash in state.pendingHashes
                val preparing = state.preparingHash == hash
                val downloading = !ready && (pending || preparing || (torrent != null && progress > 0.0))

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "RELEASE INSPECTOR",
                                color = MediaHubColors.TextDim,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp
                                )
                            )
                            if (tags.onDrive) {
                                SourcePill(
                                    text = "ON DRIVE",
                                    bg = MediaHubColors.LocalBlue.copy(alpha = 0.24f),
                                    border = MediaHubColors.LocalBlue.copy(alpha = 0.70f),
                                    fg = MediaHubColors.TextPrimary
                                )
                            }
                            if (tags.remuxed) {
                                SourcePill(
                                    text = "REMUXED",
                                    bg = MediaHubColors.Success.copy(alpha = 0.20f),
                                    border = MediaHubColors.Success.copy(alpha = 0.60f),
                                    fg = MediaHubColors.Success
                                )
                            }
                            if (selectedStream.infoHash == state.bestInfoHash) {
                                SourcePill(
                                    text = "BEST PICK",
                                    bg = MediaHubColors.Success.copy(alpha = 0.18f),
                                    border = MediaHubColors.Success.copy(alpha = 0.55f),
                                    fg = MediaHubColors.Success
                                )
                            }
                        }

                        Spacer(Modifier.height(8.dp))

                        Text(
                            text = selectedStream.releaseTitle.ifBlank { selectedStream.infoHash },
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(Modifier.height(10.dp))

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOfNotNull(
                                tags.resolution.takeIf { it.isNotBlank() },
                                tags.hdr.takeIf { it.isNotBlank() },
                                tags.sourceType.takeIf { it.isNotBlank() },
                                tags.videoCodec.takeIf { it.isNotBlank() },
                                tags.audio.takeIf { it.isNotBlank() },
                                tags.audioChannels.takeIf { it.isNotBlank() },
                                if (tags.is10Bit) "10-bit" else null,
                                if (tags.isSeasonPack) "Season Pack" else null
                            ).forEach { flag ->
                                SourcePill(
                                    text = flag,
                                    bg = MediaHubColors.ElevatedHigh,
                                    border = MediaHubColors.BorderStrong,
                                    fg = MediaHubColors.TextPrimary
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        // Key/Value technical matrix
                        val rows = listOf(
                            "Size" to tags.sizeLabel,
                            "Swarm" to "${tags.seeders} seeders · ${tags.leechers} leechers",
                            "Tracker" to tags.indexer,
                            "Status" to when {
                                ready -> "On drive — instant play"
                                preparing -> "Buffering front of file (${(progress * 100).toInt()}%)"
                                saving -> "Sending magnet to server…"
                                downloading -> "Downloading (${(progress * 100).toInt()}%)"
                                else -> "Remote torrent"
                            },
                            "InfoHash" to selectedStream.infoHash.take(24) + if (selectedStream.infoHash.length > 24) "…" else ""
                        )
                        rows.forEach { (k, v) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = k,
                                    color = MediaHubColors.TextDim,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.width(86.dp)
                                )
                                Text(
                                    text = v,
                                    color = if (k == "Swarm") tags.seederColor else MediaHubColors.TextPrimary,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (downloading) {
                            Spacer(Modifier.height(8.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(MediaHubColors.BorderStrong)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(progress.toFloat().coerceIn(0f, 1f))
                                        .height(4.dp)
                                        .background(MediaHubColors.Warning)
                                )
                            }
                        }
                    }

                    fun inspectorBtnMod(col: Int): Modifier = Modifier
                        .strictRowEdges(index = col, count = 3, blockUp = true, blockDown = true)
                        .onFocusChanged { if (it.hasFocus) inspectorCol = col }
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when {
                                event.key == Key.DirectionUp -> {
                                    callbacks.onExitToFilterBar()
                                    true
                                }
                                col == 0 && event.key == Key.DirectionLeft -> {
                                    controller.focusRemembered(scope, fallbackIndex = clampedIndex)
                                    true
                                }
                                else -> false
                            }
                        }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TvButton(
                            text = if (preparing) "Preparing…" else "Play",
                            icon = Icons.Rounded.PlayArrow,
                            style = if (tags.onDrive) TvButtonStyle.Blue else TvButtonStyle.Primary,
                            enabled = !saving,
                            focusRequester = inspectorPlayFocus,
                            modifier = inspectorBtnMod(0),
                            onClick = { callbacks.onPlay(selectedStream) }
                        )
                        TvButton(
                            text = when {
                                ready -> if (torrent?.isPermanent == true) "Pinned" else "Pin"
                                saving -> "Saving…"
                                downloading -> "Downloading"
                                else -> "Save to Server"
                            },
                            icon = if (ready) Icons.Rounded.PushPin else Icons.Rounded.CloudDownload,
                            style = if (ready && torrent?.isPermanent == true) TvButtonStyle.Primary else TvButtonStyle.Secondary,
                            focusRequester = inspectorActionFocus,
                            modifier = inspectorBtnMod(1),
                            onClick = { if (ready) callbacks.onPin(selectedStream) else callbacks.onSave(selectedStream) }
                        )
                        TvButton(
                            text = "…",
                            style = TvButtonStyle.Ghost,
                            focusRequester = inspectorMenuFocus,
                            modifier = Modifier.width(50.dp).then(inspectorBtnMod(2)),
                            onClick = { callbacks.onMenu(selectedStream) }
                        )
                    }
                }
            }
        }
    }
}

/* ----------------------------------------------------------- 3. Compact Table */

@Composable
private fun CompactTableSourcesLayout(
    state: SourcesLayoutState,
    callbacks: SourcesLayoutCallbacks,
    metrics: TvDesignMetricsDto,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val controller = rememberTvLazyColumnController(listState)
    val scope = rememberCoroutineScope()
    val screenPadH = metrics.safeScreenPaddingH.dp
    val rowGap = (metrics.safeCardGap * 0.4f).dp.coerceAtLeast(3.dp)
    val cornerRadius = metrics.safeCardCornerRadius.dp.coerceAtLeast(4.dp)
    val rowBtnRequesters = remember { mutableMapOf<Pair<Int, Int>, FocusRequester>() }
    fun btnReq(row: Int, col: Int): FocusRequester =
        rowBtnRequesters.getOrPut(row to col) { FocusRequester() }

    var activeRow by remember { mutableIntStateOf(0) }
    var activeCol by remember { mutableIntStateOf(0) }

    fun focusCell(row: Int, col: Int) {
        if (state.visible.isEmpty()) return
        val clampedRow = row.coerceIn(0, state.visible.lastIndex)
        val clampedCol = col.coerceIn(0, 2)
        activeRow = clampedRow
        activeCol = clampedCol
        val immediate = runCatching { btnReq(clampedRow, clampedCol).requestFocus() }.isSuccess
        if (immediate) {
            controller.centerItem(
                layoutIndex = clampedRow,
                isTopItem = clampedRow == 0,
                isBottomItem = clampedRow == state.visible.lastIndex,
                scope = scope
            )
            return
        }
        scope.launch {
            runCatching { listState.animateScrollToItem(clampedRow, 0) }
            repeat(12) {
                if (runCatching { btnReq(clampedRow, clampedCol).requestFocus() }.isSuccess) {
                    controller.centerItem(
                        layoutIndex = clampedRow,
                        isTopItem = clampedRow == 0,
                        isBottomItem = clampedRow == state.visible.lastIndex,
                        scope = scope
                    )
                    return@launch
                }
                delay(16)
            }
        }
    }

    LaunchedEffect(state.focusEntryTick) {
        if (state.focusEntryTick > 0 && state.visible.isNotEmpty()) {
            focusCell(activeRow, activeCol)
        }
    }

    if (state.visible.isNotEmpty()) {
        RequestFocusOnAppear(btnReq(0, 0), key = "table-${state.visible.size}")
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = screenPadH)
    ) {
        // Table Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = cornerRadius, topEnd = cornerRadius))
                .background(MediaHubColors.Elevated)
                .border(1.dp, MediaHubColors.Border, RoundedCornerShape(topStart = cornerRadius, topEnd = cornerRadius))
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("QUALITY", color = MediaHubColors.TextDim, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(104.dp))
            Text("CODEC / AUDIO", color = MediaHubColors.TextDim, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(128.dp))
            Text("SIZE", color = MediaHubColors.TextDim, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(62.dp))
            Text("SEEDS", color = MediaHubColors.TextDim, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(54.dp))
            Text("RELEASE NAME", color = MediaHubColors.TextDim, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text("STATUS", color = MediaHubColors.TextDim, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(92.dp))
            Text("ACTIONS", color = MediaHubColors.TextDim, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(184.dp))
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 4.dp, bottom = 44.dp),
            verticalArrangement = Arrangement.spacedBy(rowGap)
        ) {
            itemsIndexed(
                state.visible,
                key = { index, it -> "tbl-${it.infoHash}:$index" }
            ) { index, stream ->
                val hash = stream.infoHash.lowercase()
                val torrent = state.torrents[hash]
                val tags = remember(stream, torrent) { parseReleaseTags(stream, torrent) }
                val ready = torrent?.isReady() == true
                val progress = torrent?.progress ?: 0.0
                val saving = hash in state.savingHashes
                val pending = hash in state.pendingHashes
                val preparing = state.preparingHash == hash
                val downloading = !ready && (pending || preparing || (torrent != null && progress > 0.0))
                val isBest = stream.infoHash == state.bestInfoHash

                fun btnNav(col: Int): Modifier = Modifier
                    .strictRowEdges(index = col, count = 3, blockDown = index == state.visible.lastIndex)
                    .onFocusChanged {
                        if (it.hasFocus) {
                            callbacks.onEnteredList()
                            activeRow = index
                            activeCol = col
                            controller.centerItem(
                                layoutIndex = index,
                                isTopItem = index == 0,
                                isBottomItem = index == state.visible.lastIndex,
                                scope = scope
                            )
                        }
                    }
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionUp -> {
                                if (index == 0) callbacks.onExitToFilterBar() else focusCell(index - 1, col)
                                true
                            }
                            Key.DirectionDown -> {
                                if (index < state.visible.lastIndex) focusCell(index + 1, col)
                                true
                            }
                            else -> false
                        }
                    }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            when {
                                tags.onDrive -> MediaHubColors.LocalBlue.copy(alpha = 0.09f)
                                index % 2 == 0 -> MediaHubColors.Surface
                                else -> MediaHubColors.Elevated.copy(alpha = 0.45f)
                            }
                        )
                        .border(
                            1.dp,
                            if (tags.onDrive) MediaHubColors.LocalBlue.copy(alpha = 0.45f) else MediaHubColors.Border,
                            RoundedCornerShape(6.dp)
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = listOf(tags.resolution, tags.hdr).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "—" },
                        color = if (tags.onDrive) MediaHubColors.LocalBlue else MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(104.dp).padding(end = 6.dp)
                    )
                    Text(
                        text = tags.compactCodecAudio(),
                        color = MediaHubColors.TextMuted,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(128.dp).padding(end = 6.dp)
                    )
                    Text(
                        text = tags.sizeLabel,
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        maxLines = 1,
                        modifier = Modifier.width(62.dp)
                    )
                    Text(
                        text = "${tags.seeders}",
                        color = tags.seederColor,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        maxLines = 1,
                        modifier = Modifier.width(54.dp)
                    )
                    Row(
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isBest) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = null,
                                tint = MediaHubColors.Success,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                        Text(
                            text = stream.releaseTitle.ifBlank { stream.infoHash },
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = when {
                            tags.remuxed -> "REMUXED"
                            tags.onDrive -> "ON DRIVE"
                            downloading -> "${(progress * 100).toInt()}%"
                            else -> tags.indexer
                        },
                        color = when {
                            tags.remuxed -> MediaHubColors.Success
                            tags.onDrive -> MediaHubColors.LocalBlue
                            downloading -> MediaHubColors.Warning
                            else -> MediaHubColors.TextDim
                        },
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(92.dp).padding(end = 6.dp)
                    )
                    Row(
                        modifier = Modifier.width(184.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TvButton(
                            text = if (preparing) "…" else "Play",
                            style = if (tags.onDrive) TvButtonStyle.Blue else TvButtonStyle.Primary,
                            enabled = !saving,
                            focusRequester = btnReq(index, 0),
                            modifier = btnNav(0),
                            onClick = { callbacks.onPlay(stream) }
                        )
                        TvButton(
                            text = if (ready) (if (torrent?.isPermanent == true) "Pinned" else "Pin") else "Save",
                            style = if (ready && torrent?.isPermanent == true) TvButtonStyle.Primary else TvButtonStyle.Secondary,
                            focusRequester = btnReq(index, 1),
                            modifier = btnNav(1),
                            onClick = { if (ready) callbacks.onPin(stream) else callbacks.onSave(stream) }
                        )
                        TvButton(
                            text = "…",
                            style = TvButtonStyle.Ghost,
                            focusRequester = btnReq(index, 2),
                            modifier = Modifier.width(42.dp).then(btnNav(2)),
                            onClick = { callbacks.onMenu(stream) }
                        )
                    }
                }
            }
        }
    }
}

/* ----------------------------------------------------------- 4. Quality-Tier Grouped */

private sealed class QualityGroupedRow {
    data class SectionHeader(val title: String, val count: Int, val isLocal: Boolean) : QualityGroupedRow()
    data class StreamItem(
        val stream: StreamDto,
        val tags: ParsedReleaseTags,
        val flatIndex: Int,
        val layoutIndex: Int
    ) : QualityGroupedRow()
}

@Composable
private fun QualityGroupedSourcesLayout(
    state: SourcesLayoutState,
    callbacks: SourcesLayoutCallbacks,
    metrics: TvDesignMetricsDto,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val controller = rememberTvLazyColumnController(listState)
    val scope = rememberCoroutineScope()
    val screenPadH = metrics.safeScreenPaddingH.dp
    val cardGap = (metrics.safeCardGap * 0.55f).dp.coerceAtLeast(4.dp)
    val cornerRadius = metrics.safeCardCornerRadius.dp.coerceAtLeast(4.dp)

    val rows = remember(state.visible, state.torrents) {
        val tierOrder = listOf("On Drive (Instant Play)", "4K UHD", "1080p Full HD", "720p & Other")
        val grouped = state.visible.groupBy { stream ->
            parseReleaseTags(stream, state.torrents[stream.infoHash.lowercase()]).qualityTierGroup()
        }
        val out = mutableListOf<QualityGroupedRow>()
        var flat = 0
        tierOrder.forEach { tier ->
            val tierStreams = grouped[tier].orEmpty()
            if (tierStreams.isNotEmpty()) {
                out += QualityGroupedRow.SectionHeader(
                    title = tier,
                    count = tierStreams.size,
                    isLocal = tier == "On Drive (Instant Play)"
                )
                tierStreams.forEach { s ->
                    val tags = parseReleaseTags(s, state.torrents[s.infoHash.lowercase()])
                    out += QualityGroupedRow.StreamItem(
                        stream = s,
                        tags = tags,
                        flatIndex = flat++,
                        layoutIndex = out.size
                    )
                }
            }
        }
        out
    }

    val entryItems = remember(rows) { rows.filterIsInstance<QualityGroupedRow.StreamItem>() }
    val rowBtnRequesters = remember { mutableMapOf<Pair<Int, Int>, FocusRequester>() }
    fun btnReq(flatRow: Int, col: Int): FocusRequester =
        rowBtnRequesters.getOrPut(flatRow to col) { FocusRequester() }

    var activeFlatRow by remember { mutableIntStateOf(0) }
    var activeCol by remember { mutableIntStateOf(0) }

    fun focusGroupedCell(flatRow: Int, col: Int) {
        if (entryItems.isEmpty()) return
        val clampedFlat = flatRow.coerceIn(0, entryItems.lastIndex)
        val clampedCol = col.coerceIn(0, 2)
        val targetLayoutIdx = entryItems[clampedFlat].layoutIndex
        activeFlatRow = clampedFlat
        activeCol = clampedCol

        val immediate = runCatching { btnReq(clampedFlat, clampedCol).requestFocus() }.isSuccess
        if (immediate) {
            controller.centerItem(
                layoutIndex = targetLayoutIdx,
                isTopItem = clampedFlat == 0,
                isBottomItem = clampedFlat == entryItems.lastIndex,
                scope = scope
            )
            return
        }
        scope.launch {
            runCatching { listState.animateScrollToItem((targetLayoutIdx - 1).coerceAtLeast(0), 0) }
            repeat(12) {
                if (runCatching { btnReq(clampedFlat, clampedCol).requestFocus() }.isSuccess) {
                    controller.centerItem(
                        layoutIndex = targetLayoutIdx,
                        isTopItem = clampedFlat == 0,
                        isBottomItem = clampedFlat == entryItems.lastIndex,
                        scope = scope
                    )
                    return@launch
                }
                delay(16)
            }
        }
    }

    LaunchedEffect(state.focusEntryTick) {
        if (state.focusEntryTick > 0 && entryItems.isNotEmpty()) {
            focusGroupedCell(activeFlatRow, activeCol)
        }
    }

    if (entryItems.isNotEmpty()) {
        RequestFocusOnAppear(btnReq(0, 0), key = "grouped-${entryItems.size}")
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = screenPadH,
            end = screenPadH,
            top = 6.dp,
            bottom = 48.dp
        ),
        verticalArrangement = Arrangement.spacedBy(cardGap)
    ) {
        itemsIndexed(
            rows,
            key = { index, item ->
                when (item) {
                    is QualityGroupedRow.SectionHeader -> "hdr-${item.title}"
                    is QualityGroupedRow.StreamItem -> "grp-${item.stream.infoHash}:$index"
                }
            }
        ) { layoutIndex, item ->
            when (item) {
                is QualityGroupedRow.SectionHeader -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = if (layoutIndex == 0) 2.dp else 10.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(4.dp)
                                .height(18.dp)
                                .clip(RoundedCornerShape(100.dp))
                                .background(if (item.isLocal) MediaHubColors.LocalBlue else MediaHubColors.Accent)
                        )
                        if (item.isLocal) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = MediaHubColors.LocalBlue,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = item.title,
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        CountPill(text = "${item.count}")
                    }
                }

                is QualityGroupedRow.StreamItem -> {
                    val stream = item.stream
                    val hash = stream.infoHash.lowercase()
                    val torrent = state.torrents[hash]
                    EnhancedSourceCard(
                        stream = stream,
                        tags = item.tags,
                        torrent = torrent,
                        saving = hash in state.savingHashes,
                        pending = hash in state.pendingHashes,
                        isBest = stream.infoHash == state.bestInfoHash,
                        preparing = state.preparingHash == hash,
                        isLastRow = item.flatIndex == entryItems.lastIndex,
                        cornerRadiusDp = cornerRadius.value,
                        playFocus = btnReq(item.flatIndex, 0),
                        actionFocus = btnReq(item.flatIndex, 1),
                        menuFocus = btnReq(item.flatIndex, 2),
                        onPlay = { callbacks.onPlay(stream) },
                        onSave = { callbacks.onSave(stream) },
                        onPin = { callbacks.onPin(stream) },
                        onMenu = { callbacks.onMenu(stream) },
                        onNavigateUp = { col ->
                            if (item.flatIndex == 0) {
                                callbacks.onExitToFilterBar()
                            } else {
                                focusGroupedCell(item.flatIndex - 1, col)
                            }
                        },
                        onNavigateDown = { col ->
                            if (item.flatIndex < entryItems.lastIndex) {
                                focusGroupedCell(item.flatIndex + 1, col)
                            }
                        },
                        onFocusColumn = { col ->
                            callbacks.onEnteredList()
                            activeFlatRow = item.flatIndex
                            activeCol = col
                            controller.centerItem(
                                layoutIndex = layoutIndex,
                                isTopItem = item.flatIndex == 0,
                                isBottomItem = item.flatIndex == entryItems.lastIndex,
                                scope = scope
                            )
                        }
                    )
                }
            }
        }
    }
}

/* ----------------------------------------------------------- 5. Cards Grid (2-column Technical Release Cards) */

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardsGridSourcesLayout(
    state: SourcesLayoutState,
    callbacks: SourcesLayoutCallbacks,
    metrics: TvDesignMetricsDto,
    modifier: Modifier = Modifier
) {
    val gridState = rememberLazyGridState()
    val controller = rememberTvLazyGridController(gridState)
    val scope = rememberCoroutineScope()
    val cols = metrics.safeGridColumns.takeIf { it > 0 } ?: 2
    val lastRow = ((state.visible.size - 1).coerceAtLeast(0)) / cols
    val screenPadH = metrics.safeScreenPaddingH.dp
    val cardGap = metrics.safeCardGap.dp.coerceAtLeast(8.dp)
    val cornerRadius = metrics.safeCardCornerRadius.dp.coerceAtLeast(6.dp)

    val cardBtnRequesters = remember { mutableMapOf<Pair<Int, Int>, FocusRequester>() }
    fun btnReq(cardIdx: Int, btnCol: Int): FocusRequester =
        cardBtnRequesters.getOrPut(cardIdx to btnCol) { FocusRequester() }

    var activeCard by remember { mutableIntStateOf(0) }
    var activeBtnCol by remember { mutableIntStateOf(0) }

    fun focusGridButton(cardIdx: Int, btnCol: Int) {
        if (state.visible.isEmpty()) return
        val clampedCard = cardIdx.coerceIn(0, state.visible.lastIndex)
        val clampedBtn = btnCol.coerceIn(0, 2)
        val row = clampedCard / cols
        activeCard = clampedCard
        activeBtnCol = clampedBtn

        val immediate = runCatching { btnReq(clampedCard, clampedBtn).requestFocus() }.isSuccess
        if (immediate) {
            controller.centerItem(
                layoutIndex = clampedCard,
                isTopRow = row == 0,
                isBottomRow = row >= lastRow,
                scope = scope
            )
            return
        }
        scope.launch {
            runCatching { gridState.animateScrollToItem(clampedCard, 0) }
            repeat(15) {
                if (runCatching { btnReq(clampedCard, clampedBtn).requestFocus() }.isSuccess) {
                    controller.centerItem(
                        layoutIndex = clampedCard,
                        isTopRow = row == 0,
                        isBottomRow = row >= lastRow,
                        scope = scope
                    )
                    return@launch
                }
                delay(16)
            }
        }
    }

    LaunchedEffect(state.focusEntryTick) {
        if (state.focusEntryTick > 0 && state.visible.isNotEmpty()) {
            focusGridButton(activeCard, activeBtnCol)
        }
    }

    if (state.visible.isNotEmpty()) {
        RequestFocusOnAppear(btnReq(0, 0), key = "cgrid-${state.visible.size}")
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(cols),
        state = gridState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = screenPadH,
            end = screenPadH,
            top = 6.dp,
            bottom = 48.dp
        ),
        horizontalArrangement = Arrangement.spacedBy(cardGap),
        verticalArrangement = Arrangement.spacedBy(cardGap)
    ) {
        gridItemsIndexed(
            state.visible,
            key = { index, s -> "scg-${s.infoHash}:$index" }
        ) { index, stream ->
            val row = index / cols
            val col = index % cols
            val hash = stream.infoHash.lowercase()
            val torrent = state.torrents[hash]
            val tags = remember(stream, torrent) { parseReleaseTags(stream, torrent) }
            val ready = torrent?.isReady() == true
            val progress = torrent?.progress ?: 0.0
            val saving = hash in state.savingHashes
            val pending = hash in state.pendingHashes
            val preparing = state.preparingHash == hash
            val downloading = !ready && (pending || preparing || (torrent != null && progress > 0.0))
            val isBest = stream.infoHash == state.bestInfoHash
            val shape = RoundedCornerShape(cornerRadius)
            var cardFocused by remember { mutableStateOf(false) }

            val containerBg = when {
                tags.onDrive -> MediaHubColors.LocalBlue.copy(alpha = 0.09f)
                isBest -> MediaHubColors.Success.copy(alpha = 0.06f)
                else -> MediaHubColors.Surface
            }
            val containerBorder = when {
                cardFocused -> MediaHubColors.BorderStrong
                tags.onDrive -> MediaHubColors.LocalBlue.copy(alpha = 0.55f)
                isBest -> MediaHubColors.Success.copy(alpha = 0.50f)
                else -> MediaHubColors.Border
            }

            fun gridBtnMod(btnCol: Int): Modifier = Modifier
                .blockDpadEdges(
                    left = col == 0 && btnCol == 0,
                    right = (col == cols - 1 || index >= state.visible.lastIndex) && btnCol == 2,
                    down = row >= lastRow
                )
                .onFocusChanged {
                    cardFocused = it.hasFocus
                    if (it.hasFocus) {
                        callbacks.onEnteredList()
                        activeCard = index
                        activeBtnCol = btnCol
                        controller.noteFocused(
                            layoutIndex = index,
                            isTopRow = row == 0,
                            isBottomRow = row >= lastRow,
                            scope = scope
                        )
                    }
                }
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionLeft -> {
                            if (btnCol > 0) {
                                focusGridButton(index, btnCol - 1)
                            } else if (col > 0) {
                                focusGridButton(index - 1, 2)
                            }
                            true
                        }
                        Key.DirectionRight -> {
                            if (btnCol < 2) {
                                focusGridButton(index, btnCol + 1)
                            } else if (col < cols - 1 && index < state.visible.lastIndex) {
                                focusGridButton(index + 1, 0)
                            }
                            true
                        }
                        Key.DirectionUp, Key.DirectionDown -> {
                            when (val move = resolveStrictGridMove(index, state.visible.size, cols, event.key)) {
                                is GridMoveResult.Action -> when (move.action) {
                                    GridKeyAction.EdgeUp -> {
                                        callbacks.onExitToFilterBar()
                                        true
                                    }
                                    GridKeyAction.EdgeLeft, GridKeyAction.Stay -> true
                                }
                                is GridMoveResult.MoveTo -> {
                                    focusGridButton(move.index, btnCol)
                                    true
                                }
                                null -> false
                            }
                        }
                        else -> false
                    }
                }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(containerBg)
                    .border(if (tags.onDrive || isBest || cardFocused) 1.5.dp else 1.dp, containerBorder, shape)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SourcePill(
                        text = tags.resolution.ifBlank { "—" },
                        bg = if (tags.onDrive) MediaHubColors.LocalBlue.copy(alpha = 0.24f) else MediaHubColors.ElevatedHigh,
                        border = if (tags.onDrive) MediaHubColors.LocalBlue.copy(alpha = 0.70f) else MediaHubColors.BorderStrong,
                        fg = MediaHubColors.TextPrimary
                    )
                    if (tags.sourceType.isNotBlank()) {
                        SourcePill(
                            text = tags.sourceType,
                            bg = MediaHubColors.Elevated,
                            border = MediaHubColors.Border,
                            fg = MediaHubColors.TextMuted
                        )
                    }
                    if (tags.onDrive) {
                        SourcePill(
                            text = "ON DRIVE",
                            bg = MediaHubColors.LocalBlue.copy(alpha = 0.24f),
                            border = MediaHubColors.LocalBlue.copy(alpha = 0.70f),
                            fg = MediaHubColors.TextPrimary
                        )
                    }
                    if (tags.remuxed) {
                        SourcePill(
                            text = "REMUXED",
                            bg = MediaHubColors.Success.copy(alpha = 0.20f),
                            border = MediaHubColors.Success.copy(alpha = 0.60f),
                            fg = MediaHubColors.Success
                        )
                    }
                    if (isBest) {
                        SourcePill(
                            text = "BEST PICK",
                            bg = MediaHubColors.Success.copy(alpha = 0.18f),
                            border = MediaHubColors.Success.copy(alpha = 0.55f),
                            fg = MediaHubColors.Success
                        )
                    }
                }

                Text(
                    text = stream.releaseTitle.ifBlank { stream.infoHash },
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (tags.hdr.isNotBlank()) {
                        SourcePill(
                            text = tags.hdr,
                            bg = MediaHubColors.ElevatedHigh,
                            border = MediaHubColors.BorderStrong,
                            fg = MediaHubColors.TextPrimary
                        )
                    }
                    if (tags.videoCodec.isNotBlank()) {
                        SourcePill(
                            text = tags.videoCodec,
                            bg = MediaHubColors.Elevated,
                            border = MediaHubColors.Border,
                            fg = MediaHubColors.TextMuted
                        )
                    }
                    if (tags.audio.isNotBlank()) {
                        SourcePill(
                            text = tags.audio,
                            bg = MediaHubColors.Elevated,
                            border = MediaHubColors.Border,
                            fg = MediaHubColors.TextMuted
                        )
                    } else if (tags.audioChannels.isNotBlank()) {
                        SourcePill(
                            text = tags.audioChannels,
                            bg = MediaHubColors.Elevated,
                            border = MediaHubColors.Border,
                            fg = MediaHubColors.TextMuted
                        )
                    }
                    SourcePill(
                        text = tags.sizeLabel,
                        bg = MediaHubColors.Elevated,
                        border = MediaHubColors.Border,
                        fg = MediaHubColors.TextPrimary
                    )
                    SourcePill(
                        text = "${tags.seeders} seeders",
                        bg = MediaHubColors.Elevated,
                        border = tags.seederColor.copy(alpha = 0.45f),
                        fg = tags.seederColor
                    )
                    if (tags.isSeasonPack) {
                        SourcePill(
                            text = "SEASON PACK",
                            bg = MediaHubColors.Elevated,
                            border = MediaHubColors.Border,
                            fg = MediaHubColors.TextMuted
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = tags.indexer,
                        color = MediaHubColors.TextDim,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text("·", color = MediaHubColors.TextDim, style = MaterialTheme.typography.bodySmall)
                    Text(
                        text = when {
                            ready -> "Instant play"
                            preparing -> "Preparing ${(progress * 100).toInt()}%"
                            saving -> "Sending…"
                            downloading && progress > 0.0 -> "Downloading ${(progress * 100).toInt()}%"
                            downloading -> "Starting…"
                            else -> "Torrent"
                        },
                        color = when {
                            ready -> MediaHubColors.LocalBlue
                            downloading || saving -> MediaHubColors.Warning
                            else -> MediaHubColors.TextDim
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (downloading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MediaHubColors.BorderStrong)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress.toFloat().coerceIn(0f, 1f))
                                .height(3.dp)
                                .background(MediaHubColors.Warning)
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TvButton(
                        text = if (preparing) "Preparing…" else "Play",
                        icon = Icons.Rounded.PlayArrow,
                        style = when {
                            tags.onDrive -> TvButtonStyle.Blue
                            isBest -> TvButtonStyle.Primary
                            else -> TvButtonStyle.Secondary
                        },
                        enabled = !saving,
                        focusRequester = btnReq(index, 0),
                        modifier = gridBtnMod(0),
                        onClick = { callbacks.onPlay(stream) }
                    )
                    TvButton(
                        text = when {
                            ready -> if (torrent?.isPermanent == true) "Pinned" else "Pin"
                            saving -> "Saving…"
                            downloading && progress > 0.0 -> "${(progress * 100).toInt()}%"
                            downloading -> "Starting…"
                            else -> "Save"
                        },
                        icon = if (ready) Icons.Rounded.PushPin else Icons.Rounded.CloudDownload,
                        style = when {
                            ready && torrent?.isPermanent == true -> TvButtonStyle.Primary
                            ready -> TvButtonStyle.Ghost
                            else -> TvButtonStyle.Secondary
                        },
                        focusRequester = btnReq(index, 1),
                        modifier = gridBtnMod(1),
                        onClick = { if (ready) callbacks.onPin(stream) else callbacks.onSave(stream) }
                    )
                    TvButton(
                        text = "…",
                        style = TvButtonStyle.Ghost,
                        focusRequester = btnReq(index, 2),
                        modifier = Modifier.width(50.dp).then(gridBtnMod(2)),
                        onClick = { callbacks.onMenu(stream) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SourcePill(
    text: String,
    bg: Color,
    border: Color,
    fg: Color
) {
    val shape = RoundedCornerShape(5.dp)
    Text(
        text = text,
        color = fg,
        style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.Bold,
            fontSize = 9.sp,
            letterSpacing = 0.4.sp
        ),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}
