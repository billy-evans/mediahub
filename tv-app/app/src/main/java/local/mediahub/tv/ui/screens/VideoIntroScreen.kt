package local.mediahub.tv.ui.screens

import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.withTimeoutOrNull
import local.mediahub.tv.data.MediaHubApi
import local.mediahub.tv.intro.IntroAudioSource
import local.mediahub.tv.intro.IntroPlaylist
import local.mediahub.tv.intro.IntroSpec
import local.mediahub.tv.ui.IntroTracks
import local.mediahub.tv.ui.theme.MediaHubColors

/**
 * A video intro: the mp4 is muted, the chosen audio track plays over it, and the
 * loading screen takes over when it ends. Every video intro ends with the shared
 * one-second hand-off clip, which lands on the loading screen's own frame.
 */
@androidx.media3.common.util.UnstableApi
@Composable
fun VideoIntroScreen(
    hub: MediaHubApi,
    spec: IntroSpec,
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    var finished by remember { mutableStateOf(false) }
    fun finish() {
        if (!finished) {
            finished = true
            onFinished()
        }
    }

    val player = remember {
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(hub.videoDataSourceFactory()))
            .build()
            .apply {
                volume = 0f
                repeatMode = Player.REPEAT_MODE_OFF
            }
    }

    // The chosen track, resolved exactly as the drawn intro resolves it.
    LaunchedEffect(spec.id) {
        val resolved = withTimeoutOrNull(3500) {
            IntroTracks.resolve(context, hub, fallbackSpec = spec)
        }
        val source = IntroPlaylist.audioSourceFor(resolved?.entry, spec)
        val playable = if (source is IntroAudioSource.ServerFolder) resolved else null
        IntroSound.play(
            context = context,
            source = source,
            volume = if (playable != null && playable.volume >= 0f) {
                playable.volume
            } else {
                spec.audio.volume
            },
            serverFile = playable?.file
        )
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) finish()
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                // A missing or unreadable video must not trap the launch.
                finish()
            }
        }
        player.addListener(listener)
        val url = spec.videoUrl?.let { hub.absoluteUrl(it) }
        if (url != null) {
            player.setMediaItem(MediaItem.fromUri(url))
            player.prepare()
            player.playWhenReady = true
        } else {
            finish()
        }
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(9000)
        finish()
    }

    Box(modifier = Modifier.fillMaxSize().background(MediaHubColors.Background)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setPlayer(player)
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}