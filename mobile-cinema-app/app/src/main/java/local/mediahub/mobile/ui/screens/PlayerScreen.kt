package local.mediahub.mobile.ui.screens

import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import local.mediahub.mobile.core.ProgressUpdate
import local.mediahub.mobile.core.StreamMetaDto
import local.mediahub.mobile.ui.MobileViewModel
import local.mediahub.mobile.ui.PlayerLaunch
import local.mediahub.mobile.ui.theme.MediaHubColors

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(vm: MobileViewModel, launch: PlayerLaunch) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var quality by remember { mutableStateOf(vm.qualityPref) }
    var speed by remember { mutableStateOf(vm.speedPref) }
    var controlsVisible by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(true) }
    var positionMs by remember { mutableStateOf(0L) }
    var durationMs by remember { mutableStateOf(0L) }
    var streamMeta by remember(launch.infoHash) { mutableStateOf<StreamMetaDto?>(null) }

    val qualities = listOf("orig", "1080", "720", "480")
    val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(vm.api.videoDataSourceFactory()))
            .build()
    }

    LaunchedEffect(launch.infoHash, launch.directUrl, quality) {
        val resumeSec = (positionMs / 1000.0).coerceAtLeast(0.0)
        val url = if (launch.directUrl.isNotBlank()) {
            launch.directUrl
        } else {
            vm.api.streamUrl(
                infoHash = launch.infoHash,
                isLocal = launch.isLocal,
                quality = quality,
                season = launch.season,
                episode = launch.episode,
                startSec = if (quality == "orig") 0.0 else resumeSec
            )
        }
        exoPlayer.setMediaItem(MediaItem.fromUri(url))
        exoPlayer.prepare()
        if ((launch.directUrl.isNotBlank() || quality == "orig") && positionMs > 1000L) {
            exoPlayer.seekTo(positionMs)
        }
        exoPlayer.setPlaybackSpeed(speed)
        exoPlayer.playWhenReady = true
    }

    LaunchedEffect(launch.infoHash, launch.season, launch.episode, vm.demoMode) {
        if (!vm.demoMode && launch.directUrl.isBlank()) {
            streamMeta = runCatching {
                vm.api.streamMeta(launch.infoHash, launch.season, launch.episode)
            }.getOrNull()
        }
    }

    LaunchedEffect(exoPlayer, vm.demoMode) {
        var tick = 0
        while (true) {
            isPlaying = exoPlayer.isPlaying
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.takeIf { it > 0L } ?: ((streamMeta?.durationSec ?: 0.0) * 1000.0).toLong()
            if (!vm.demoMode && tick % 10 == 0 && positionMs > 5_000L && durationMs > 0L) {
                scope.launch {
                    runCatching {
                        vm.api.saveProgress(
                            ProgressUpdate(
                                tmdbId = launch.tmdbId,
                                mediaType = launch.mediaType,
                                season = launch.season,
                                episode = launch.episode,
                                currentTime = positionMs / 1000.0,
                                duration = durationMs / 1000.0,
                                title = launch.title,
                                posterPath = launch.posterPath
                            )
                        )
                    }
                }
            }
            tick++
            delay(1_000L)
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose { exoPlayer.release() }
    }

    val posSec = positionMs / 1000.0
    val introStart = streamMeta?.introStartSec ?: 0.0
    val introEnd = streamMeta?.introEndSec ?: 0.0
    val showSkipIntro = streamMeta?.hasIntroChapter == true && introEnd > introStart && posSec in introStart..(introEnd - 1.0)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MediaHubColors.Background)
            .clickable { controlsVisible = !controlsVisible }
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        if (showSkipIntro) {
            Button(
                onClick = { exoPlayer.seekTo((introEnd * 1000.0).toLong()) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MediaHubColors.Accent,
                    contentColor = MediaHubColors.TextPrimary
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = 96.dp)
            ) {
                Text("Skip Intro →", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
        }

        if (controlsVisible) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MediaHubColors.Scrim.copy(alpha = 0.55f))
                    .padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = { vm.navigateBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MediaHubColors.TextPrimary)
                    }
                    Text(
                        launch.title,
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = {
                            val next = qualities[(qualities.indexOf(quality) + 1) % qualities.size]
                            quality = next
                            vm.updateQuality(next)
                        },
                        border = BorderStroke(1.dp, MediaHubColors.BorderStrong),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text(
                            if (quality == "orig") "Orig" else "${quality}p",
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            val idx = speeds.indexOfFirst { kotlin.math.abs(it - speed) < 0.01f }.coerceAtLeast(1)
                            val next = speeds[(idx + 1) % speeds.size]
                            speed = next
                            exoPlayer.setPlaybackSpeed(next)
                            vm.updateSpeed(next)
                        },
                        border = BorderStroke(1.dp, MediaHubColors.BorderStrong),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text(
                            "${speed}×",
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                // Center Transport
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)) }) {
                        Icon(Icons.Filled.Replay10, "-10s", tint = MediaHubColors.TextPrimary, modifier = Modifier.size(36.dp))
                    }
                    IconButton(
                        onClick = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                        modifier = Modifier.size(56.dp)
                    ) {
                        Icon(
                            if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            "Play/Pause",
                            tint = MediaHubColors.TextPrimary,
                            modifier = Modifier.size(48.dp)
                        )
                    }
                    IconButton(onClick = { exoPlayer.seekTo(exoPlayer.currentPosition + 10_000L) }) {
                        Icon(Icons.Filled.Forward10, "+10s", tint = MediaHubColors.TextPrimary, modifier = Modifier.size(36.dp))
                    }
                }

                // Bottom Scrubber
                Column(Modifier.fillMaxWidth()) {
                    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                    Slider(
                        value = progress,
                        onValueChange = { frac ->
                            if (durationMs > 0L) exoPlayer.seekTo((frac * durationMs).toLong())
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = MediaHubColors.Accent,
                            activeTrackColor = MediaHubColors.Accent,
                            inactiveTrackColor = MediaHubColors.BorderStrong
                        )
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatTime(positionMs), color = MediaHubColors.TextMuted, style = MaterialTheme.typography.labelSmall)
                        Text(formatTime(durationMs), color = MediaHubColors.TextMuted, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
