package local.mediahub.mobile.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import local.mediahub.mobile.core.DemoCatalog
import local.mediahub.mobile.core.EpisodeDto
import local.mediahub.mobile.core.MediaDetailsDto
import local.mediahub.mobile.core.MediaItemDto
import local.mediahub.mobile.core.StreamPicker
import local.mediahub.mobile.ui.MobileViewModel
import local.mediahub.mobile.ui.PlayerLaunch
import local.mediahub.mobile.ui.theme.MediaHubColors

@Composable
fun DetailScreen(vm: MobileViewModel, item: MediaItemDto) {
    val scope = rememberCoroutineScope()
    var details by remember(item.resolvedId) { mutableStateOf<MediaDetailsDto?>(null) }
    var inWatchlist by remember(item.resolvedId) { mutableStateOf(false) }
    var busyWatchlist by remember { mutableStateOf(false) }
    var resolving by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var selectedSeason by remember(item.resolvedId) { mutableStateOf(1) }
    var episodes by remember(item.resolvedId) { mutableStateOf<List<EpisodeDto>>(emptyList()) }

    val mediaType = item.resolvedMediaType
    val title = details?.resolvedTitle?.ifBlank { item.resolvedTitle } ?: item.resolvedTitle
    val seasons = remember(details) {
        details?.seasons?.filter { it.seasonNumber > 0 }?.sortedBy { it.seasonNumber }.orEmpty()
    }

    LaunchedEffect(item.resolvedId, mediaType, vm.demoMode) {
        if (vm.demoMode) {
            details = DemoCatalog.entryFor(item.resolvedId)?.details
            inWatchlist = vm.watchlist.any { it.resolvedId == item.resolvedId }
            return@LaunchedEffect
        }
        runCatching { vm.api.enriched(mediaType, item.resolvedId) }.onSuccess { resp ->
            details = resp.details
            inWatchlist = resp.inWatchlist
            val firstSeason = resp.details?.seasons?.firstOrNull { it.seasonNumber > 0 }?.seasonNumber
            if (firstSeason != null) selectedSeason = firstSeason
        }
    }

    LaunchedEffect(item.resolvedId, mediaType, selectedSeason, vm.demoMode) {
        if (mediaType == "tv" && !vm.demoMode) {
            episodes = runCatching { vm.api.seasonEpisodes(item.resolvedId, selectedSeason) }
                .getOrDefault(emptyList())
        }
    }

    fun startPlay(season: Int = 0, episode: Int = 0) {
        if (resolving) return
        if (vm.demoMode) {
            val demoEntry = DemoCatalog.entryFor(item.resolvedId)
            if (demoEntry != null) {
                vm.openPlayer(
                    PlayerLaunch(
                        mediaType = "movie",
                        tmdbId = item.resolvedId,
                        title = demoEntry.details.resolvedTitle,
                        infoHash = "demo-${item.resolvedId}",
                        isLocal = true,
                        posterPath = demoEntry.details.posterPath,
                        directUrl = demoEntry.streamUrl
                    )
                )
            }
            return
        }
        scope.launch {
            resolving = true
            statusText = "Finding best stream…"
            try {
                val cached = runCatching {
                    vm.api.sources(mediaType, item.resolvedId, title, season, episode, live = false)
                }.getOrDefault(emptyList())
                val streams = cached.ifEmpty {
                    runCatching {
                        vm.api.sources(mediaType, item.resolvedId, title, season, episode, live = true)
                    }.getOrDefault(emptyList())
                }
                val best = StreamPicker.pickBest(streams)
                if (best == null) {
                    statusText = "No playable sources found yet."
                } else {
                    statusText = null
                    vm.openPlayer(
                        PlayerLaunch(
                            mediaType = mediaType,
                            tmdbId = item.resolvedId,
                            title = if (mediaType == "tv" && season > 0 && episode > 0) "$title · S%02dE%02d".format(season, episode) else title,
                            infoHash = best.infoHash,
                            isLocal = best.isLocal,
                            season = season,
                            episode = episode,
                            posterPath = details?.posterPath ?: item.resolvedPosterPath,
                            directUrl = best.directUrl
                        )
                    )
                }
            } catch (e: Exception) {
                statusText = e.message ?: "Could not start playback."
            } finally {
                resolving = false
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MediaHubColors.Background),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Box(Modifier.fillMaxWidth().height(250.dp).background(MediaHubColors.Surface)) {
                val bg = vm.api.imageUrl(details?.backdropPath ?: item.resolvedBackdropPath ?: item.resolvedPosterPath, "w780")
                if (bg != null) {
                    AsyncImage(
                        model = bg,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(listOf(MediaHubColors.Background.copy(alpha = 0.25f), MediaHubColors.Background))
                    )
                )
                IconButton(
                    onClick = { vm.navigateBack() },
                    modifier = Modifier.align(Alignment.TopStart).padding(10.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MediaHubColors.TextPrimary)
                }
                Column(
                    modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        title,
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = buildList {
                        val yr = details?.year?.ifBlank { item.year } ?: item.year
                        if (yr.isNotBlank()) add(yr)
                        add(if (mediaType == "tv") "Series" else "Movie")
                        details?.runtime?.takeIf { it > 0 }?.let { add("${it}m") }
                        val rating = details?.voteAverage ?: item.voteAverage
                        if (rating > 0.0) add("★ %.1f".format(rating))
                    }.joinToString(" · ")
                    Text(meta, color = MediaHubColors.TextMuted, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { startPlay(if (mediaType == "tv") selectedSeason else 0, if (mediaType == "tv") 1 else 0) },
                    enabled = !resolving,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MediaHubColors.Accent,
                        contentColor = MediaHubColors.TextPrimary
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Icon(Icons.Filled.PlayArrow, null)
                    Spacer(Modifier.width(4.dp))
                    Text(if (resolving) "Preparing…" else "Play", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = {
                        if (busyWatchlist) return@OutlinedButton
                        if (vm.demoMode) {
                            inWatchlist = vm.toggleDemoWatchlist(item)
                            return@OutlinedButton
                        }
                        scope.launch {
                            busyWatchlist = true
                            runCatching {
                                if (inWatchlist) {
                                    vm.api.removeWatchlist(item.resolvedId, mediaType)
                                    inWatchlist = false
                                } else {
                                    vm.api.addWatchlist(item)
                                    inWatchlist = true
                                }
                                vm.refreshWatchlist()
                            }
                            busyWatchlist = false
                        }
                    },
                    enabled = !busyWatchlist,
                    border = BorderStroke(1.dp, if (inWatchlist) MediaHubColors.LocalBlue else MediaHubColors.BorderStrong),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(46.dp)
                ) {
                    Icon(
                        if (inWatchlist) Icons.Filled.Check else Icons.Filled.Add,
                        null,
                        tint = if (inWatchlist) MediaHubColors.LocalBlue else MediaHubColors.TextPrimary
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (inWatchlist) "In My List" else "My List",
                        color = if (inWatchlist) MediaHubColors.LocalBlue else MediaHubColors.TextPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        statusText?.let { msg ->
            item {
                Text(
                    msg,
                    color = MediaHubColors.Warning,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }

        val overview = details?.overview?.ifBlank { item.overview } ?: item.overview
        if (overview.isNotBlank()) {
            item {
                Text(
                    overview,
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }

        if (mediaType == "tv" && seasons.isNotEmpty()) {
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(seasons, key = { it.seasonNumber }) { s ->
                        val active = s.seasonNumber == selectedSeason
                        OutlinedButton(
                            onClick = { selectedSeason = s.seasonNumber },
                            border = BorderStroke(1.dp, if (active) MediaHubColors.Accent else MediaHubColors.BorderStrong),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (active) MediaHubColors.Elevated else MediaHubColors.Surface,
                                contentColor = MediaHubColors.TextPrimary
                            ),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text("Season ${s.seasonNumber}", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            items(episodes, key = { it.episodeNumber }) { ep ->
                Surface(
                    color = MediaHubColors.Surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MediaHubColors.Border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clickable { startPlay(selectedSeason, ep.episodeNumber) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                "E%02d · %s".format(ep.episodeNumber, ep.name.ifBlank { "Episode ${ep.episodeNumber}" }),
                                color = MediaHubColors.TextPrimary,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (ep.overview.isNotBlank()) {
                                Text(
                                    ep.overview,
                                    color = MediaHubColors.TextMuted,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Icon(Icons.Filled.PlayArrow, "Play", tint = MediaHubColors.Accent)
                    }
                }
            }
        }
    }
}
