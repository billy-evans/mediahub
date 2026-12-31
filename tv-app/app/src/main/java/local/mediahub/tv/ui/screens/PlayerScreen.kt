package local.mediahub.tv.ui.screens

import android.content.Context
import android.os.SystemClock
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.ui.components.TvVerticalScrollController
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.rememberTvVerticalScrollController
import local.mediahub.tv.ui.components.strictRowEdges
import local.mediahub.tv.ui.components.tvVerticalScrollItem
import local.mediahub.tv.ui.components.tvVerticalScrollViewport
import local.mediahub.tv.core.LocalProxy
import local.mediahub.tv.core.MediaHubJson
import local.mediahub.tv.core.ProgressUpdate
import local.mediahub.tv.core.PlaybackSpeedPolicy
import local.mediahub.tv.core.SharedQueueItemDto
import local.mediahub.tv.core.StreamMetaDto
import local.mediahub.tv.core.SubPrefsDto
import local.mediahub.tv.core.captionLines
import local.mediahub.tv.core.SettingsStore
import local.mediahub.tv.core.SubtitleTrackDto
import local.mediahub.tv.ui.AppViewModel
import local.mediahub.tv.ui.ResumePolicy
import local.mediahub.tv.ui.UpNextPolicy
import local.mediahub.tv.ui.UpNextTarget
import local.mediahub.tv.ui.streamErrorMessage
import local.mediahub.tv.ui.Route
import local.mediahub.tv.ui.components.PickerOption
import local.mediahub.tv.ui.components.QrCode
import local.mediahub.tv.ui.components.TvActionMenu
import local.mediahub.tv.ui.components.TvButton
import local.mediahub.tv.ui.components.TvButtonStyle
import local.mediahub.tv.ui.components.CinemaPanel
import local.mediahub.tv.ui.components.LocalFocusGate
import local.mediahub.tv.ui.components.LocalRowFocusMemory
import local.mediahub.tv.ui.components.LocalTvDesignConfig
import local.mediahub.tv.ui.components.MediaLabel
import local.mediahub.tv.ui.components.MediaLabelColors
import local.mediahub.tv.ui.components.TvChip
import local.mediahub.tv.ui.components.rememberRowContainer
import local.mediahub.tv.ui.components.rememberRowFocusMemory
import local.mediahub.tv.ui.components.rememberRowItem
import local.mediahub.tv.ui.components.TvDialogShell
import local.mediahub.tv.ui.components.TvPickerDialog
import local.mediahub.tv.ui.components.keepFullyVisibleOnFocus
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.TvDimens
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class Engine { Exo, Vlc }

private const val OFF_TRACK = "off"
private const val STYLE_ACTION = "__style__"

private data class TextTrackOption(val label: String, val language: String, val selected: Boolean, val group: TrackGroup?, val index: Int)
private data class AudioTrackOption(val label: String, val selected: Boolean, val group: TrackGroup?, val index: Int)

/**
 * Which row of the player controls holds focus.
 *
 * The timeline is the only control on the panel itself; the pills (Next
 * episode, Subtitles, Audio, Audio sync, Stats, Party) sit in a second row
 * underneath it. [None] means the film has the remote, where OK plays and
 * pauses and Left/Right seek.
 */
private enum class BarRow { None, Timeline, Pills }

/**
 * Full-screen player.
 *
 * Playback runs on ExoPlayer with the session cookie attached to every stream
 * request, which is what lets MKV files play directly instead of being remuxed.
 * If ExoPlayer rejects a file, the same URL is handed to libVLC automatically —
 * the user never sees a dead end. Subtitles are fetched once, converted to
 * WebVTT and cached, so scrubbing never re-downloads them.
 */
@Composable
fun PlayerScreen(
    vm: AppViewModel,
    route: Route.Player,
    onClose: () -> Unit,
    onFinished: () -> Unit,
    onEpisode: (season: Int, episode: Int) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val api = vm.api
    val subtitleStore = vm.container.subtitleStore
    val scope = rememberCoroutineScope()
    val proxy = remember { LocalProxy(api) }

    var engine by remember { mutableStateOf(Engine.Exo) }
    var sourceIndex by remember { mutableIntStateOf(0) }
    var exoFailedOnce by remember { mutableStateOf(false) }

    var exoPlayer by remember { mutableStateOf<ExoPlayer?>(null) }
    var vlcPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    // LibVLC is created on first use: most files play on ExoPlayer, and building
    // a second engine eagerly would cost a frame on every play press.
    var libVlc by remember { mutableStateOf<LibVLC?>(null) }

    fun ensureLibVlc(): LibVLC = libVlc ?: LibVLC(
        context,
        mutableListOf("--no-drop-late-frames", "--no-skip-frames")
    ).also { libVlc = it }

    // The HTTP status hiding inside an ExoPlayer failure, if any. A 404 is how
    // the server says a TV episode is not in any source.
    fun httpStatusOf(error: PlaybackException): Int? {
        var cause: Throwable? = error
        while (cause != null) {
            if (cause is HttpDataSource.InvalidResponseCodeException) return cause.responseCode
            cause = cause.cause
        }
        return null
    }

    var isPlaying by remember { mutableStateOf(true) }
    var positionMs by remember { mutableStateOf(route.resumeSec.times(1000).toLong()) }
    var durationMs by remember { mutableStateOf(0L) }
    var controlsVisible by remember { mutableStateOf(true) }
    // Every input bumps this, and the fade-out waits for six seconds after the
    // most recent one. The timer used to run from the moment the controls
    // appeared, so a viewer still pressing keys lost them mid-press (by design).
    var controlsTick by remember { mutableIntStateOf(0) }
    var passiveScrub by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var statusText by remember { mutableStateOf("Preparing stream…") }
    var prepared by remember { mutableStateOf(false) }
    // The last HTTP status ExoPlayer saw. libVLC carries no code, so when it
    // fails straight after an ExoPlayer 404 this is how we still say the truth.
    var lastHttpCode by remember { mutableStateOf<Int?>(null) }
    // Whether this stream is one specific TV episode (not a film or a trailer).
    val isTvEpisode = route.trailerUrl == null && route.mediaType == "tv" && route.episode > 0
    // Mid-playback buffering keeps the last frame up and only adds a spinner.
    var isBuffering by remember { mutableStateOf(false) }
    // The end card stays over the last frame until the viewer chooses.
    var ended by remember { mutableStateOf(false) }
    // Which way a held Left/Right is scrubbing, and where that scrub began.
    var holdDir by remember { mutableStateOf(0) }
    var holdBaseMs by remember { mutableStateOf(0L) }
    var holdStartedAtMs by remember { mutableStateOf(0L) }
    // The neighbouring episodes, worked out across season boundaries. Null
    // means there is no such episode, so the button stays hidden.
    var prevEpisode by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var nextEpisode by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var nextEpisodeChecked by remember(route.mediaType, route.tmdbId, route.season, route.episode) {
        mutableStateOf(route.mediaType != "tv" || route.trailerUrl != null)
    }
    var sharedQueue by remember(route.infoHash, route.season, route.episode) {
        mutableStateOf<List<SharedQueueItemDto>>(emptyList())
    }
    var sharedQueueChecked by remember(route.infoHash, route.season, route.episode) {
        mutableStateOf(false)
    }
    var streamMeta by remember(route.infoHash, route.season, route.episode) {
        mutableStateOf<StreamMetaDto?>(null)
    }
    var upNextCancelled by remember(route.infoHash, route.season, route.episode) {
        mutableStateOf(false)
    }
    var upNextCountdown by remember(route.infoHash, route.season, route.episode) {
        mutableIntStateOf(10)
    }
    var upNextTriggered by remember(route.infoHash, route.season, route.episode) {
        mutableStateOf(false)
    }
    // Which row of the controls the remote is on. None means it is on the film,
    // where the D-pad acts directly on playback. Two rows, in the Disney+
    // order: the timeline sits above the button bar.
    var barRow by remember { mutableStateOf(BarRow.None) }
    // The time the viewer is scrubbing towards. Null when they are not on the
    // timeline, so the bubble only ever describes a live scrub.
    var scrubPreview by remember { mutableStateOf<Long?>(null) }
    var cues by remember { mutableStateOf<List<String>>(emptyList()) }
    var subtitlePickerOpen by remember { mutableStateOf(false) }
    var audioPickerOpen by remember { mutableStateOf(false) }
    var subtitleTracks by remember { mutableStateOf<List<SubtitleTrackDto>>(emptyList()) }
    var textOptions by remember { mutableStateOf<List<TextTrackOption>>(emptyList()) }
    var audioOptions by remember { mutableStateOf<List<AudioTrackOption>>(emptyList()) }
    var subtitlesOff by remember { mutableStateOf(true) }
    // Real format facts taken from the media tracks: resolution, HDR transfer,
    // channel count and whether subtitles exist.
    var mediaBadges by remember { mutableStateOf<List<Pair<String, Color>>>(emptyList()) }
    // The subtitle look is edited from the player itself as well as Settings.
    // `subPrefs` is the live copy the captions read, so a chip press restyles
    // them before the save round-trip finishes.
    var subPrefs by remember { mutableStateOf(vm.me?.user?.subPrefs ?: SubPrefsDto()) }
    var stylePanelOpen by remember { mutableStateOf(false) }
    var saveSubJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    // Caption offset and remembered tracks, per profile. `subtitleDelayMs` is
    // the live value the files are built from; `pendingSeekMs` carries the
    // playhead across the rebuild that a delay change triggers.
    val profileId = vm.profiles?.activeProfileId ?: 0
    val titleKey = remember(route.tmdbId, route.mediaType, route.season, route.episode) {
        SettingsStore.titleKey(route.tmdbId, route.mediaType, route.season, route.episode)
    }
    var subtitleDelayMs by remember { mutableStateOf(0L) }
    // Audio offset against the picture, per title. A change rebuilds the player
    // like a caption offset change does, and the playhead is carried across.
    var audioDelayMs by remember { mutableStateOf(0L) }
    var audioDelayPanelOpen by remember { mutableStateOf(false) }
    var statsPanelOpen by remember { mutableStateOf(false) }
    var playerMenuOpen by remember { mutableStateOf(false) }
    var playbackSpeed by remember { mutableStateOf(PlaybackSpeedPolicy.DEFAULT_SPEED) }
    var sleepRemainingSec by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        playbackSpeed = runCatching { vm.container.settings.playbackSpeedOnce() }
            .getOrDefault(PlaybackSpeedPolicy.DEFAULT_SPEED)
    }

    LaunchedEffect(playbackSpeed, engine, exoPlayer, vlcPlayer, prepared) {
        val clamped = PlaybackSpeedPolicy.clamp(playbackSpeed)
        if (engine == Engine.Exo) {
            exoPlayer?.setPlaybackSpeed(clamped)
        } else {
            vlcPlayer?.rate = clamped
        }
    }

    LaunchedEffect(sleepRemainingSec > 0) {
        if (sleepRemainingSec <= 0) return@LaunchedEffect
        while (sleepRemainingSec > 0) {
            delay(1_000L)
            sleepRemainingSec = (sleepRemainingSec - 1).coerceAtLeast(0)
            if (sleepRemainingSec == 0) {
                if (engine == Engine.Exo) exoPlayer?.pause() else vlcPlayer?.pause()
                isPlaying = false
                vm.toasts.info("Sleep timer finished — playback paused")
                onClose()
                break
            }
        }
    }
    // The remote's mic is heard once, globally, by VoiceSearchHost. The
    // player's part is only this: a voice search pauses the film where it is,
    // and a cancelled one carries on from the same frame.
    var voiceWasPlaying by remember { mutableStateOf(false) }
    var pendingSeekMs by remember { mutableStateOf<Long?>(null) }
    var rememberedSubtitle by remember { mutableStateOf("") }
    var rememberedAudio by remember { mutableStateOf("") }
    var subtitleRestoreDone by remember { mutableStateOf(false) }
    var audioRestoreDone by remember { mutableStateOf(false) }
    var partyId by remember { mutableStateOf(route.partyId) }
    var partyHost by remember { mutableStateOf(route.partyHost) }
    var partyMembers by remember { mutableStateOf<List<String>>(emptyList()) }
    var partyChat by remember { mutableStateOf<List<String>>(emptyList()) }
    var partyPanelOpen by remember { mutableStateOf(false) }
    var partyBusy by remember { mutableStateOf(false) }
    var partyError by remember { mutableStateOf<String?>(null) }
    var resumeApplied by remember { mutableStateOf(false) }
    var pendingResumeMs by remember { mutableStateOf(route.resumeSec.times(1000).toLong()) }
    var vlcView by remember { mutableStateOf<VLCVideoLayout?>(null) }

    val rootFocus = remember { FocusRequester() }
    // The first pill in the row under the timeline (Next episode when there is
    // one, otherwise Subtitles). Down from the timeline lands here.
    val pillsFocus = remember { FocusRequester() }
    val scrubFocus = remember { FocusRequester() }
    val endFocus = remember { FocusRequester() }
    // The control bar and the subtitle rows remember where the remote was.
    val rowMemory = rememberRowFocusMemory()
    val latestPosition by rememberUpdatedState(positionMs)
    val latestDuration by rememberUpdatedState(durationMs)

    val sourceUrls = remember(route.infoHash, route.isLocal, route.trailerUrl, route.season, route.episode, route.mediaType) {
        val trailer = route.trailerUrl
        if (trailer != null) {
            // A trailer is one file the server already cached: no fallbacks.
            listOf(trailer)
        } else {
            // Tell the server WHICH episode this is. Without it the server cannot
            // know which file of a season pack to serve, and used to guess the
            // largest one — the wrong episode. `?season=&episode=` fixes that.
            val epQuery = if (route.mediaType == "tv" && route.episode > 0) "season=${route.season}&episode=${route.episode}" else ""
            val epFirst = if (epQuery.isEmpty()) "" else "?$epQuery"
            val epMore = if (epQuery.isEmpty()) "" else "&$epQuery"
            if (route.isLocal) {
                // Already fetched (or being fetched) by qBittorrent: stream the
                // file it is writing. The old chain also offered the app's own
                // torrent client, which would start a second, independent download
                // of the same film — slower and twice the disk.
                buildList {
                    add(api.absolute("/api/stream/local/${route.infoHash}$epFirst"))
                    add(api.absolute("/api/stream/transcode/${route.infoHash}?start=0$epMore"))
                }
            } else {
                buildList {
                    add(api.absolute("/api/stream/${route.infoHash}$epFirst"))
                    add(api.absolute("/api/stream/transcode/${route.infoHash}?start=0$epMore"))
                }
            }
        }
    }
    val currentUrl = sourceUrls.getOrElse(sourceIndex) { sourceUrls.last() }

    // Streaming URLs are worth logging: a malformed one is the difference
    // between a film and a dead screen, and the cause is never obvious.
    androidx.compose.runtime.LaunchedEffect(currentUrl) {
        android.util.Log.d("MediaHub", "Playing $currentUrl (source $sourceIndex/${sourceUrls.lastIndex})")
    }

    // A TV episode the sources cannot serve must not sit on "Preparing stream…"
    // forever. The server polls ~15s (local) / ~25s (transcode) before it
    // answers, so past that nothing is coming: give the viewer a way out.
    if (isTvEpisode) {
        androidx.compose.runtime.LaunchedEffect(currentUrl, sourceIndex) {
            delay(45_000)
            if (!prepared && errorText == null) {
                errorText = "Still preparing… This source may not have this episode. Press Back to try another source."
            }
        }
    }

    /* ------------------------------------------------------------- progress */

    suspend fun saveProgress() {
        // A trailer never becomes Continue Watching.
        if (route.trailerUrl != null) return
        if (partyId != null && !partyHost) return
        val duration = latestDuration
        val pos = latestPosition
        if (pos < 2000) return
        if (duration > 0 && pos > duration - 20_000) return
        runCatching {
            vm.hub.saveProgress(
                ProgressUpdate(
                    tmdbId = route.tmdbId,
                    mediaType = route.mediaType,
                    seasonNumber = route.season,
                    episodeNumber = route.episode,
                    title = route.title,
                    posterPath = route.posterPath,
                    backdropPath = route.backdropPath,
                    currentTimeSec = pos / 1000.0,
                    totalDurationSec = duration / 1000.0,
                    lastInfoHash = route.infoHash
                )
            )
        }
    }

    /* --------------------------------------------------------- subtitles */

    // Another device may change the shared look while this player is open.
    LaunchedEffect(vm.me?.user?.subPrefs) {
        vm.me?.user?.subPrefs?.let { subPrefs = it }
    }

    // Applies a style change immediately, then persists it in the background.
    // Rapid chip presses cancel the previous save so only the last look is
    // written; a failed save leaves the on-screen change in place (it simply
    // will not follow the viewer to another device).
    fun applySubPrefs(next: SubPrefsDto) {
        subPrefs = next
        saveSubJob?.cancel()
        saveSubJob = scope.launch {
            runCatching { vm.hub.saveSubPrefs(next) }
                .onSuccess { vm.refreshMe() }
        }
    }

    LaunchedEffect(route.infoHash) {
        val response = runCatching {
            vm.hub.subtitles(route.infoHash, route.tmdbId, route.mediaType, route.season, route.episode)
        }.getOrNull() ?: return@LaunchedEffect
        subtitleTracks = response.tracks
    }

    LaunchedEffect(route.infoHash, route.mediaType, route.season, route.episode, route.trailerUrl) {
        if (route.infoHash.isBlank() || route.trailerUrl != null) return@LaunchedEffect
        streamMeta = runCatching {
            vm.hub.streamMeta(
                infoHash = route.infoHash,
                season = if (route.mediaType == "tv") route.season else null,
                episode = if (route.mediaType == "tv") route.episode else null
            )
        }.getOrNull()
    }

    // The viewer's saved offset and last chosen tracks. The title's own
    // override wins over the profile default, so a film with an awkward track
    // behaves the same every time without shifting everything else.
    LaunchedEffect(profileId, titleKey) {
        val settings = vm.container.settings
        val titleDelay = runCatching { settings.titleDelayMs(titleKey) }.getOrNull()
        subtitleDelayMs = titleDelay
            ?: runCatching { settings.subtitleDelayMs(profileId) }.getOrDefault(0L)
        rememberedSubtitle = runCatching { settings.titleSubtitleLabel(titleKey) }
            .getOrDefault("")
            .ifBlank {
                runCatching { settings.lastSubtitleLabel(profileId) }.getOrDefault("")
            }
        rememberedAudio = runCatching { settings.lastAudioLabel(profileId) }.getOrDefault("")
        audioDelayMs = runCatching { settings.titleAudioDelayMs(titleKey) }.getOrNull() ?: 0L
    }

    // Changing the audio offset rebuilds the player through the effect key
    // below. The playhead is remembered first so the viewer lands back exactly
    // where they were, not at the start of the film.
    fun setAudioDelay(next: Long) {
        val clamped = next.coerceIn(-500L, 500L)
        if (clamped == audioDelayMs) return
        if (prepared && positionMs > 0) pendingSeekMs = positionMs
        audioDelayMs = clamped
        scope.launch {
            runCatching { vm.container.settings.setTitleAudioDelayMs(titleKey, clamped) }
        }
    }

    // Changing the offset rebuilds the subtitle files. The rebuild itself is
    // handled by the materialise effect below, which carries the playhead over.
    fun setSubtitleDelay(next: Long) {
        val clamped = next.coerceIn(-10_000L, 10_000L)
        if (clamped == subtitleDelayMs) return
        subtitleDelayMs = clamped
        scope.launch {
            runCatching { vm.container.settings.setTitleDelayMs(titleKey, clamped) }
        }
    }

    /* --------------------------------------------------------------- voice */

    // The remote's mic is heard once, globally, by VoiceSearchHost. The
    // player's part is only this: a voice search pauses the film where it is,
    // and a cancelled one carries on from the same frame. If words arrive the
    // results page takes over, and Back from there returns to this title.
    LaunchedEffect(vm.voiceSessionActive) {
        if (vm.voiceSessionActive) {
            voiceWasPlaying = isPlaying
            when (engine) {
                Engine.Exo -> exoPlayer?.pause()
                Engine.Vlc -> vlcPlayer?.pause()
            }
        } else {
            if (voiceWasPlaying) {
                when (engine) {
                    Engine.Exo -> exoPlayer?.play()
                    Engine.Vlc -> vlcPlayer?.play()
                }
            }
            voiceWasPlaying = false
        }
    }

    val subtitleFiles = remember(subtitleTracks) {
        mutableStateOf<Map<String, File>>(emptyMap())
    }

    // The offset the files on screen were built with. Null until the first
    // build, which is what tells a rebuild apart from the initial load.
    var builtDelayMs by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(subtitleTracks, subtitleDelayMs) {
        if (subtitleTracks.isEmpty()) return@LaunchedEffect
        if (builtDelayMs == subtitleDelayMs && subtitleFiles.value.isNotEmpty()) return@LaunchedEffect
        // A rebuild while the film is running must not throw the viewer back to
        // the start: remember where they are and let the new player seek there.
        // (The first build is left to the normal resume logic.)
        if (builtDelayMs != null && positionMs > 0) pendingSeekMs = positionMs

        val files = mutableMapOf<String, File>()
        subtitleTracks.forEachIndexed { index, track ->
            val key = "${route.infoHash}-${index}-${track.srclang}"
            val file = subtitleStore.materialise(track.url, key, subtitleDelayMs)
            if (file != null) files[track.url] = file
        }
        subtitleFiles.value = files
        builtDelayMs = subtitleDelayMs
    }

    /* ------------------------------------------------------------ ExoPlayer */

    DisposableEffect(engine, sourceIndex, subtitleFiles.value, audioDelayMs) {
        if (engine != Engine.Exo) return@DisposableEffect onDispose { }

        val dataSourceFactory = androidx.media3.datasource.DefaultDataSource.Factory(
            context,
            OkHttpDataSource.Factory(api.http)
        )
        // A custom renderers factory is the only public route to the audio
        // sink's processor chain in media3 1.4. Keeping the stock silence
        // skipper and Sonic means playback speed and silence skipping still
        // work beside the delay.
        val renderers = object : androidx.media3.exoplayer.DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): androidx.media3.exoplayer.audio.AudioSink {
                val chain = androidx.media3.exoplayer.audio.DefaultAudioSink.DefaultAudioProcessorChain(
                    arrayOf(local.mediahub.tv.core.AudioDelayProcessor(audioDelayMs)),
                    androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor(),
                    androidx.media3.common.audio.SonicAudioProcessor()
                )
                return androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context)
                    .setAudioProcessorChain(chain)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .build()
            }
        }
        val player = ExoPlayer.Builder(context, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
            .apply {
                val subtitles = subtitleFiles.value.mapNotNull { (url, file) ->
                    val track = subtitleTracks.firstOrNull { it.url == url } ?: return@mapNotNull null
                    MediaItem.SubtitleConfiguration.Builder(android.net.Uri.fromFile(file))
                        .setMimeType(MimeTypes.TEXT_VTT)
                        .setLanguage(track.srclang.ifBlank { "en" })
                        .setLabel(track.label)
                        .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                        .build()
                }
                val item = MediaItem.Builder()
                    .setUri(currentUrl)
                    .apply { if (subtitles.isNotEmpty()) setSubtitleConfigurations(subtitles) }
                    .build()
                setMediaItem(item)
                prepare()
                playWhenReady = true
            }

        exoPlayer = player

        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> {
                        statusText = "Buffering…"
                        isBuffering = true
                    }
                    Player.STATE_READY -> {
                        prepared = true
                        isBuffering = false
                        ended = false
                        statusText = ""
                        durationMs = player.duration.coerceAtLeast(0)
                        val rebuildSeek = pendingSeekMs
                        if (rebuildSeek != null) {
                            // A subtitle offset change rebuilt the media item;
                            // put the viewer back exactly where they were.
                            pendingSeekMs = null
                            if (rebuildSeek > 0) player.seekTo(rebuildSeek)
                        } else if (!resumeApplied) {
                            // Never resume past the end of the file: a stale
                            // saved point would read as "finished" and bounce
                            // the viewer straight back out.
                            val target = ResumePolicy.startPositionMs(pendingResumeMs, durationMs)
                            if (target > 0) player.seekTo(target)
                            pendingResumeMs = target
                            resumeApplied = true
                        }
                    }
                    Player.STATE_ENDED -> {
                        durationMs = player.duration.coerceAtLeast(0)
                        positionMs = durationMs
                        isBuffering = false
                        ended = true
                    }
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onTracksChanged(tracks: Tracks) {
                textOptions = collectTextTracks(tracks)
                audioOptions = collectAudioTracks(tracks)
                val videoFormat = tracks.groups
                    .firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.length > 0 }
                    ?.getTrackFormat(0)
                val audioFormat = tracks.groups
                    .firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.length > 0 }
                    ?.getTrackFormat(0)
                mediaBadges = buildList {
                    videoFormat?.let { format ->
                        when {
                            format.height >= 1500 || format.width >= 3000 ->
                                add("4K" to MediaLabelColors.Uhd)
                            format.height >= 1000 ->
                                add("1080p" to MediaLabelColors.Hd)
                            format.height >= 700 ->
                                add("720p" to MediaLabelColors.Hd)
                            format.height > 0 ->
                                add("${format.height}p" to MediaLabelColors.Hd)
                        }
                        val codecs = format.codecs.orEmpty().lowercase()
                        val transfer = format.colorInfo?.colorTransfer
                        when {
                            codecs.contains("dvhe") || codecs.contains("dvh1") ||
                                codecs.contains("dav1") ->
                                add("DOLBY VISION" to MediaLabelColors.DolbyVision)
                            transfer == C.COLOR_TRANSFER_ST2084 ->
                                add("HDR10" to MediaLabelColors.Hdr)
                            transfer == C.COLOR_TRANSFER_HLG ->
                                add("HLG" to MediaLabelColors.Hdr)
                            else -> Unit
                        }
                        when {
                            codecs.contains("hvc1") || codecs.contains("hev1") ->
                                add("HEVC" to MediaLabelColors.Codec)
                            codecs.contains("av01") ->
                                add("AV1" to MediaLabelColors.Codec)
                            codecs.contains("avc1") ->
                                add("H.264" to MediaLabelColors.Codec)
                            else -> Unit
                        }
                    }
                    audioFormat?.let { format ->
                        val codecs = format.codecs.orEmpty().lowercase()
                        when {
                            codecs.contains("ec-3") || codecs.contains("eac3") ->
                                add("E-AC-3" to MediaLabelColors.Surround)
                            codecs.contains("ac-3") || codecs.contains("ac3") ->
                                add("AC-3" to MediaLabelColors.Surround)
                            codecs.contains("opus") ->
                                add("OPUS" to MediaLabelColors.Surround)
                            codecs.contains("mp4a") || codecs.contains("aac") ->
                                add("AAC" to MediaLabelColors.Surround)
                            else -> Unit
                        }
                        when {
                            format.channelCount >= 8 -> add("7.1" to MediaLabelColors.Surround)
                            format.channelCount >= 6 -> add("5.1" to MediaLabelColors.Surround)
                            else -> Unit
                        }
                    }
                    if (textOptions.isNotEmpty()) add("CC" to MediaLabelColors.Subtitles)
                }
                // Keep the picker honest: whatever ExoPlayer auto-selected is
                // what "Subtitles" should show as active on first open.
                if (textOptions.isNotEmpty()) {
                    subtitlesOff = textOptions.none { it.selected }
                }
                // Restore the tracks this profile chose last time. Subtitles and
                // audio are restored independently: the two lists can arrive in
                // separate onTracksChanged callbacks, and waiting for both would
                // miss whichever came first. Each is restored once, then the
                // viewer's own presses win.
                if (!subtitleRestoreDone && textOptions.isNotEmpty()) {
                    subtitleRestoreDone = true
                    val want = textOptions.firstOrNull {
                        it.label.equals(rememberedSubtitle, ignoreCase = true)
                    }
                    val policy = subPrefs.defaultOn
                    when {
                        want?.group != null -> {
                            val params = player.trackSelectionParameters.buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .setOverrideForType(TrackSelectionOverride(want.group, want.index))
                                .build()
                            player.trackSelectionParameters = params
                            subtitlesOff = false
                        }
                        // No remembered track: follow the profile's on/off
                        // default rather than the file's own flag.
                        policy == "off" -> {
                            player.trackSelectionParameters =
                                player.trackSelectionParameters.buildUpon()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                    .build()
                            subtitlesOff = true
                        }
                        policy == "on" -> {
                            val first = textOptions.firstOrNull { it.group != null }
                            if (first?.group != null) {
                                player.trackSelectionParameters =
                                    player.trackSelectionParameters.buildUpon()
                                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                        .setOverrideForType(
                                            TrackSelectionOverride(first.group, first.index)
                                        )
                                        .build()
                                subtitlesOff = false
                            }
                        }
                        else -> Unit // "auto": leave ExoPlayer's own choice alone.
                    }
                }
                if (!audioRestoreDone && audioOptions.isNotEmpty()) {
                    audioRestoreDone = true
                    val want = audioOptions.firstOrNull {
                        it.label.equals(rememberedAudio, ignoreCase = true)
                    }
                    if (want?.group != null) {
                        val params = player.trackSelectionParameters.buildUpon()
                            .setOverrideForType(TrackSelectionOverride(want.group, want.index))
                            .build()
                        player.trackSelectionParameters = params
                    }
                }
            }

            @androidx.annotation.OptIn(UnstableApi::class)
            override fun onCues(cueGroup: CueGroup) {
                // The app draws captions itself, so the text arrives here and
                // is rendered as a rounded translucent card over the film.
                cues = cueGroup.cues.mapNotNull { cue ->
                    cue.text.toString()
                        .replace(Regex("<[^>]+>"), "")
                        .trim()
                        .takeIf { it.isNotEmpty() }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                lastHttpCode = httpStatusOf(error) ?: lastHttpCode
                // Try the next URL (local -> swarm -> transcode) before giving up
                // on ExoPlayer and handing the file to libVLC. The playhead is
                // carried across every switch: rebuilding the player for the
                // next URL used to send the viewer back to 0:00, which is what
                // "it crashed and started again" was.
                if (sourceIndex < sourceUrls.lastIndex) {
                    pendingResumeMs = latestPosition
                    // The new player is a fresh one: let it take the resume.
                    resumeApplied = false
                    sourceIndex += 1
                    statusText = "Switching source…"
                } else if (!exoFailedOnce) {
                    pendingResumeMs = latestPosition
                    resumeApplied = false
                    exoFailedOnce = true
                    engine = Engine.Vlc
                    statusText = "Compatibility mode"
                } else {
                    errorText = streamErrorMessage(lastHttpCode, isTvEpisode, error.errorCodeName)
                }
            }
        }
        player.addListener(listener)

        onDispose {
            player.removeListener(listener)
            player.release()
            if (exoPlayer === player) exoPlayer = null
        }
    }

    /* --------------------------------------------------------------- libVLC */

    DisposableEffect(engine, vlcView, currentUrl) {
        val layout = vlcView
        if (engine != Engine.Vlc || layout == null) return@DisposableEffect onDispose { }

        val vlc = ensureLibVlc()
        val player = MediaPlayer(vlc)
        vlcPlayer = player
        // Attach the surface before playback starts: libVLC picks its decoder
        // output from what is available at play time.
        runCatching { player.attachViews(layout, null, false, false) }

        // VLC cannot carry the session cookie, so it talks to the loopback
        // proxy, which adds it and forwards to the real server.
        val vlcUrl = proxy.localUrl(currentUrl)
        android.util.Log.d("MediaHub", "libVLC playing $vlcUrl")
        val media = Media(vlc, android.net.Uri.parse(vlcUrl)).apply {
            setHWDecoderEnabled(true, false)
            subtitleFiles.value.values.firstOrNull()?.let { file ->
                addOption(":sub-file=${file.absolutePath}")
            }
            // libVLC draws its own captions, so restyle them to match the rest
            // of the app: the chosen colour, size and background, and the
            // vertical position. Weight/outline/font are ExoPlayer-only looks;
            // libVLC uses its own defaults for those.
            addOption(":sub-text-scale=${subtitleScale(subPrefs)}")
            addOption(":sub-text-color=${subtitleHexColor(subPrefs)}")
            addOption(":sub-bg-color=${subtitleBackgroundHexColor(subPrefs)}")
            addOption(":sub-bg-opacity=${subtitleBackgroundAlpha(subPrefs)}")
            addOption(":sub-margin=${subtitleVlcMargin(subPrefs)}")
            addOption(":network-caching=1500")
        }
        player.media = media
        media.release()

        player.setEventListener { event ->
            when (event.type) {
                MediaPlayer.Event.Playing -> {
                    isPlaying = true
                    prepared = true
                    isBuffering = false
                    ended = false
                    statusText = ""
                }
                MediaPlayer.Event.Paused -> isPlaying = false
                MediaPlayer.Event.EndReached -> {
                    positionMs = player.length
                    isBuffering = false
                    ended = true
                }
                MediaPlayer.Event.EncounteredError -> {
                    // libVLC has no HTTP code, but the ExoPlayer pass just before
                    // it did: a 404 on a TV episode is the server saying no
                    // source has it, so say exactly that.
                    errorText = streamErrorMessage(lastHttpCode, isTvEpisode, null)
                }
            }
        }

        player.play()
        // Switching engines mid-film must not send the viewer back to the
        // start: resume at the playhead the previous engine left behind, unless
        // that playhead is stale (past the end) or trivially early.
        if (!resumeApplied) {
            val length = runCatching { player.length }.getOrDefault(0L)
            val target = ResumePolicy.startPositionMs(pendingResumeMs, length)
            if (target > 0) runCatching { player.time = target }
            pendingResumeMs = target
            resumeApplied = true
        }
        onDispose {
            runCatching {
                player.setEventListener(null)
                player.stop()
                player.detachViews()
                player.release()
            }
            if (vlcPlayer === player) vlcPlayer = null
        }
    }

    /* ------------------------------------------------------------- ticker */

    LaunchedEffect(engine, prepared) {
        while (true) {
            delay(400)
            when (engine) {
                Engine.Exo -> exoPlayer?.let { player ->
                    if (player.isPlaying) {
                        positionMs = player.currentPosition
                        isPlaying = true
                    } else {
                        positionMs = player.currentPosition
                        isPlaying = false
                    }
                    if (player.duration > 0) durationMs = player.duration
                }
                Engine.Vlc -> vlcPlayer?.let { player ->
                    positionMs = player.time.coerceAtLeast(0)
                    if (player.length > 0) durationMs = player.length
                    isPlaying = player.isPlaying
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(10_000)
            saveProgress()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            // Progress is written from the last known values; never blocks leaving.
            if (partyId == null || partyHost) {
                val pos = positionMs
                val dur = durationMs
                if (pos > 2000 && (dur <= 0 || pos < dur - 20_000)) {
                    val payload = ProgressUpdate(
                        tmdbId = route.tmdbId,
                        mediaType = route.mediaType,
                        seasonNumber = route.season,
                        episodeNumber = route.episode,
                        title = route.title,
                        posterPath = route.posterPath,
                        backdropPath = route.backdropPath,
                        currentTimeSec = pos / 1000.0,
                        totalDurationSec = dur / 1000.0,
                        lastInfoHash = route.infoHash
                    )
                    kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                        runCatching { vm.hub.saveProgress(payload) }
                    }
                }
            }
            runCatching { libVlc?.release() }
            proxy.stop()
            vm.reportPlaybackState("idle", sendImmediately = true)
        }
    }

    /* --------------------------------------------------------------- party */

    // The host is the clock: it pushes its playhead to the room every few
    // seconds and everyone else nudges towards it.
    LaunchedEffect(partyId, partyHost) {
        val room = partyId ?: return@LaunchedEffect
        if (!partyHost) return@LaunchedEffect
        while (true) {
            delay(3000)
            if (prepared) {
                runCatching { vm.hub.partySync(room, positionMs / 1000.0, isPlaying) }
            }
        }
    }

    // Presence, chat and (for guests) the shared playhead, all from one stream.
    LaunchedEffect(partyId) {
        val room = partyId ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            val response = runCatching { vm.api.openEventStream(room) }.getOrNull()
                ?: return@withContext
            response.use {
                val source = it.body?.source() ?: return@use
                while (true) {
                    val line = source.readUtf8Line() ?: break
                    if (!line.startsWith("data:")) continue
                    val payload = line.removePrefix("data:").trim()
                    if (payload.isEmpty() || payload == "{}") continue
                    val obj = runCatching {
                        MediaHubJson.parseToJsonElement(payload) as JsonObject
                    }.getOrNull() ?: continue
                    val type = obj["type"]?.jsonPrimitive?.contentOrNullSafe()

                    val members = (obj["members"] as? kotlinx.serialization.json.JsonArray)
                        ?.mapNotNull { it.jsonPrimitive.contentOrNullSafe() }
                    if (members != null) {
                        withContext(Dispatchers.Main) {
                            partyMembers = members.filter { it.isNotBlank() }
                        }
                    }

                    if (type == "chat") {
                        val sender = obj["sender"]?.jsonPrimitive?.contentOrNullSafe() ?: "Guest"
                        val message = obj["message"]?.jsonPrimitive?.contentOrNullSafe()
                        if (!message.isNullOrBlank()) {
                            withContext(Dispatchers.Main) {
                                partyChat = (partyChat + "$sender: $message").takeLast(6)
                            }
                        }
                    }

                    val remoteSec = obj["currentTimeSec"]?.jsonPrimitive?.contentOrNullSafe()?.toDoubleOrNull()
                    val remotePlaying = obj["isPlaying"]?.jsonPrimitive?.contentOrNullSafe()?.toBooleanStrictOrNull()
                    if ((type == "state" || type == "sync") && !partyHost) {
                        // ExoPlayer may only be touched from the main thread; this
                        // loop runs on IO because the SSE body blocks on read.
                        withContext(Dispatchers.Main) {
                            if (!partyHost && remoteSec != null) {
                                val drift = kotlin.math.abs(remoteSec * 1000 - positionMs)
                                if (drift > 1500) {
                                    if (engine == Engine.Exo) exoPlayer?.seekTo((remoteSec * 1000).toLong())
                                    else vlcPlayer?.time = (remoteSec * 1000).toLong()
                                }
                            }
                            if (!partyHost && remotePlaying != null && remotePlaying != isPlaying) {
                                if (engine == Engine.Exo) {
                                    if (remotePlaying) exoPlayer?.play() else exoPlayer?.pause()
                                } else {
                                    if (remotePlaying) vlcPlayer?.play() else vlcPlayer?.pause()
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Starting a party mid-playback must not restart the film: the room is
    // created from the current position and the host keeps watching.
    fun startParty() {
        if (partyBusy) return
        partyBusy = true
        partyError = null
        partyPanelOpen = true
        scope.launch {
            try {
                val room = vm.hub.createParty(
                    tmdbId = route.tmdbId,
                    mediaType = route.mediaType,
                    season = route.season,
                    episode = route.episode,
                    title = route.title,
                    infoHash = route.infoHash,
                    isLocal = route.isLocal,
                    currentTimeSec = positionMs / 1000.0,
                    isPlaying = isPlaying
                )
                if (room.roomId.isBlank()) {
                    partyError = "The server did not return a room code."
                } else {
                    partyHost = true
                    partyId = room.roomId
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                partyError = e.message ?: "Could not start a Watch Party"
            } finally {
                partyBusy = false
            }
        }
    }

    fun leaveParty() {
        partyPanelOpen = false
        partyError = null
        if (!partyHost) onClose()
        partyId = null
        partyHost = false
        partyMembers = emptyList()
        partyChat = emptyList()
    }

    /* ------------------------------------------------------------- controls */

    fun togglePlayPause() {
        if (engine == Engine.Exo) {
            exoPlayer?.let { if (it.isPlaying) it.pause() else it.play() }
        } else {
            vlcPlayer?.let { if (it.isPlaying) it.pause() else it.play() }
        }
    }

    fun seekBy(deltaMs: Long) {
        val target = (positionMs + deltaMs).coerceIn(0, if (durationMs > 0) durationMs else Long.MAX_VALUE)
        if (engine == Engine.Exo) exoPlayer?.seekTo(target) else vlcPlayer?.time = target
        positionMs = target
        passiveScrub = true
        controlsVisible = true
        controlsTick++
    }

    fun seekTo(target: Long) {
        val bounded = target.coerceIn(0, if (durationMs > 0) durationMs else Long.MAX_VALUE)
        if (engine == Engine.Exo) exoPlayer?.seekTo(bounded) else vlcPlayer?.time = bounded
        positionMs = bounded
    }

    // Report live playback telemetry to the TV Control Plane and execute remote playback commands.
    LaunchedEffect(isPlaying, prepared, isBuffering, route.tmdbId) {
        val state = when {
            !prepared -> "loading"
            isBuffering -> "buffering"
            isPlaying -> "playing"
            else -> "paused"
        }
        val vs = exoPlayer?.videoSize
        val resLabel = if (vs != null && vs.width > 0 && vs.height > 0) "${vs.width}x${vs.height}" else ""
        vm.reportPlaybackState(
            playbackState = state,
            title = route.title,
            tmdbId = route.tmdbId,
            mediaType = route.mediaType,
            positionSec = positionMs / 1000.0,
            durationSec = durationMs / 1000.0,
            isPlaying = isPlaying,
            sendImmediately = true,
            playerEngine = if (engine == Engine.Exo) "ExoPlayer" else "libVLC",
            videoResolution = resLabel
        )
    }

    LaunchedEffect(prepared) {
        while (true) {
            delay(3_000)
            if (prepared) {
                val vs = exoPlayer?.videoSize
                val resLabel = if (vs != null && vs.width > 0 && vs.height > 0) "${vs.width}x${vs.height}" else ""
                vm.reportPlaybackState(
                    playbackState = if (isBuffering) "buffering" else if (isPlaying) "playing" else "paused",
                    title = route.title,
                    tmdbId = route.tmdbId,
                    mediaType = route.mediaType,
                    positionSec = positionMs / 1000.0,
                    durationSec = durationMs / 1000.0,
                    isPlaying = isPlaying,
                    sendImmediately = false,
                    playerEngine = if (engine == Engine.Exo) "ExoPlayer" else "libVLC",
                    videoResolution = resLabel
                )
            }
        }
    }

    LaunchedEffect(vm.remotePlaybackAction) {
        val action = vm.remotePlaybackAction ?: return@LaunchedEffect
        val obj = action.second
        val cmd = obj["command"]?.jsonPrimitive?.contentOrNullSafe()?.trim().orEmpty()
        val payload = (obj["payload"] as? JsonObject) ?: obj
        when (cmd) {
            "pause" -> {
                if (engine == Engine.Exo) exoPlayer?.pause() else vlcPlayer?.pause()
                isPlaying = false
            }
            "resume", "play" -> {
                if (engine == Engine.Exo) exoPlayer?.play() else vlcPlayer?.play()
                isPlaying = true
            }
            "toggle" -> togglePlayPause()
            "seek" -> {
                val posSec = payload["positionSec"]?.jsonPrimitive?.contentOrNullSafe()?.toDoubleOrNull()
                val deltaSec = payload["deltaSec"]?.jsonPrimitive?.contentOrNullSafe()?.toDoubleOrNull()
                when {
                    posSec != null -> seekTo((posSec * 1000.0).toLong())
                    deltaSec != null -> seekBy((deltaSec * 1000.0).toLong())
                }
            }
            "stop" -> {
                saveProgress()
                onClose()
            }
        }
    }

    // A held Left/Right scrubs continuously: the first press is still the
    // familiar 10-second jump, then holding accelerates from 2x to 4x to 8x
    // real time, and letting go lands on the last target shown.
    fun startHold(direction: Int) {
        if (holdDir == direction) return
        holdDir = direction
        seekBy(direction * 10_000L)
        holdBaseMs = positionMs
        holdStartedAtMs = SystemClock.elapsedRealtime()
    }

    fun endHold() {
        if (holdDir == 0) return
        holdDir = 0
        scrubPreview = null
        passiveScrub = true
    }

    fun playEpisode(season: Int, episode: Int) {
        ended = false
        onEpisode(season, episode)
    }

    fun replay() {
        ended = false
        controlsVisible = true
        seekTo(0)
        if (engine == Engine.Exo) exoPlayer?.play() else vlcPlayer?.play()
        isPlaying = true
    }

    // The end card's Replay button takes focus the moment the card appears.
    LaunchedEffect(ended) {
        if (ended) {
            controlsVisible = false
            delay(60)
            runCatching { endFocus.requestFocus() }
        }
    }

    // Neighbouring episodes across the whole title, not just this season.
    // Season 0 (specials) is skipped, exactly as the Episodes tab does.
    LaunchedEffect(route.mediaType, route.tmdbId, route.season, route.episode) {
        if (route.mediaType != "tv" || route.trailerUrl != null) return@LaunchedEffect
        val seasons = runCatching { vm.hub.enriched("tv", route.tmdbId) }
            .getOrNull()?.details?.seasons
            ?.filter { it.seasonNumber > 0 }
            ?.sortedBy { it.seasonNumber }
            .orEmpty()
        val current = runCatching { vm.hub.seasonEpisodes(route.tmdbId, route.season) }
            .getOrNull()?.episodes?.map { it.episodeNumber }?.sorted().orEmpty()
        val seasonIndex = seasons.indexOfFirst { it.seasonNumber == route.season }
        val position = current.indexOf(route.episode)

        val previousInSeason = when {
            position > 0 -> current[position - 1]
            position < 0 && route.episode > 1 -> route.episode - 1
            else -> null
        }
        val nextInSeason = when {
            position in 0 until current.lastIndex -> current[position + 1]
            position < 0 && seasonIndex >= 0 -> {
                val count = seasons[seasonIndex].episodeCount
                if (count > route.episode) route.episode + 1 else null
            }
            else -> null
        }

        prevEpisode = if (previousInSeason != null) {
            route.season to previousInSeason
        } else {
            val earlier = if (seasonIndex > 0) seasons[seasonIndex - 1] else null
            val last = earlier?.let {
                runCatching { vm.hub.seasonEpisodes(route.tmdbId, it.seasonNumber) }
                    .getOrNull()?.episodes?.map { e -> e.episodeNumber }?.maxOrNull()
            }
            if (earlier != null && last != null) earlier.seasonNumber to last else null
        }

        nextEpisode = if (nextInSeason != null) {
            route.season to nextInSeason
        } else {
            val later = if (seasonIndex >= 0 && seasonIndex < seasons.lastIndex) {
                seasons[seasonIndex + 1]
            } else null
            val first = later?.let {
                runCatching { vm.hub.seasonEpisodes(route.tmdbId, it.seasonNumber) }
                    .getOrNull()?.episodes?.map { e -> e.episodeNumber }?.minOrNull()
            }
            if (later != null && first != null) later.seasonNumber to first else null
        }
        nextEpisodeChecked = true
    }

    // Scrubbing on the timeline: 5 s per press, 15 s then 30 s while the key is
    // held down. The target is applied straight away so the picture follows the
    // bubble, just like dragging on a phone.
    fun scrubStep(direction: Int, stepMs: Long) {
        val base = scrubPreview ?: positionMs
        val target = (base + direction * stepMs)
            .coerceIn(0, if (durationMs > 0) durationMs else Long.MAX_VALUE)
        scrubPreview = target
        seekTo(target)
        controlsVisible = true
    }

    // The controls always step out of the way after six seconds, whatever the
    // remote happens to be hovering: nothing is more annoying than a panel that
    // refuses to leave. A key press brings them straight back, a popup holds
    // them open, and a paused film keeps them (there is nothing moving behind
    // them to watch instead).
    val popupOpen = subtitlePickerOpen || audioPickerOpen || stylePanelOpen ||
        audioDelayPanelOpen || statsPanelOpen || partyPanelOpen || playerMenuOpen
    LaunchedEffect(controlsVisible, isPlaying, ended, popupOpen, holdDir, controlsTick) {
        if (controlsVisible && !ended && !popupOpen && isPlaying && holdDir == 0) {
            delay(6_000)
            if (holdDir == 0) {
                controlsVisible = false
                passiveScrub = false
                scrubPreview = null
                barRow = BarRow.None
            }
        }
    }

    // The accelerating scrub itself. The target is computed from elapsed time
    // rather than key repeats, so it moves smoothly on every remote, and the
    // picture is only asked to seek a few times a second.
    LaunchedEffect(holdDir) {
        if (holdDir == 0) return@LaunchedEffect
        val direction = holdDir
        var lastSeekAt = 0L
        while (holdDir == direction) {
            withFrameMillis { }
            val elapsed = (SystemClock.elapsedRealtime() - holdStartedAtMs) / 1000f
            val speed = when {
                elapsed < 1.5f -> 2f
                elapsed < 3f -> 4f
                else -> 8f
            }
            val moved = (elapsed * speed * 1000f).toLong()
            val target = (holdBaseMs + direction * moved)
                .coerceIn(0L, if (durationMs > 0) durationMs else Long.MAX_VALUE)
            scrubPreview = target
            passiveScrub = true
            controlsVisible = true
            val now = SystemClock.elapsedRealtime()
            if (now - lastSeekAt >= 200) {
                seekTo(target)
                lastSeekAt = now
            }
        }
    }

    // Keep focus where the remote expects it: the chosen row of the controls, or
    // the film so Left/Right seek instantly.
    LaunchedEffect(barRow) {
        delay(40)
        when (barRow) {
            BarRow.Pills -> runCatching { pillsFocus.requestFocus() }
            BarRow.Timeline -> runCatching { scrubFocus.requestFocus() }
            BarRow.None -> runCatching { rootFocus.requestFocus() }
        }
    }

    RequestFocusOnAppear(rootFocus)

    BackHandler {
        when {
            // The end card owns Back: it closes the player, never the card.
            ended -> onFinished()
            partyPanelOpen -> partyPanelOpen = false
            // First press brings the controls back, the next one leaves.
            !controlsVisible -> { controlsVisible = true; controlsTick++ }
            barRow != BarRow.None -> { barRow = BarRow.None; scrubPreview = null }
            else -> onClose()
        }
    }

    /* ---------------------------------------------------------------- view */

    androidx.compose.runtime.CompositionLocalProvider(LocalRowFocusMemory provides rowMemory) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                // Releasing a held seek lands where the bubble says it will.
                if (event.type == KeyEventType.KeyUp && holdDir != 0 &&
                    (event.key == Key.DirectionLeft || event.key == Key.DirectionRight)
                ) {
                    endHold()
                    return@onPreviewKeyEvent true
                }
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                // The party panel and the end card own the remote when open.
                if (partyPanelOpen || ended) return@onPreviewKeyEvent false

                // While a controls row owns focus the D-pad moves within it, and
                // Up/Down steps between the timeline, the buttons and the film.
                if (barRow != BarRow.None) {
                    controlsTick++
                    return@onPreviewKeyEvent when (event.key) {
                        // Up: pills -> timeline -> film.
                        Key.DirectionUp -> {
                            controlsVisible = true
                            if (barRow == BarRow.Pills) {
                                barRow = BarRow.Timeline
                                scrubPreview = positionMs
                            } else {
                                barRow = BarRow.None
                                scrubPreview = null
                            }
                            true
                        }
                        // Down: timeline -> pills -> film.
                        Key.DirectionDown -> {
                            controlsVisible = true
                            if (barRow == BarRow.Timeline) {
                                barRow = BarRow.Pills
                            } else {
                                barRow = BarRow.None
                            }
                            scrubPreview = null
                            true
                        }
                        // OK on the timeline is play/pause, the way a phone
                        // player works: the bar is the transport now.
                        Key.DirectionCenter, Key.Enter, Key.Spacebar -> {
                            if (barRow == BarRow.Timeline) {
                                togglePlayPause()
                                true
                            } else {
                                false
                            }
                        }
                        else -> false
                    }
                }

                // With the bar dismissed the D-pad acts directly on the film,
                // so simply watching never has to open anything.
                when (event.key) {
                    Key.DirectionCenter, Key.Enter, Key.MediaPlayPause, Key.Spacebar -> {
                        togglePlayPause()
                        controlsVisible = true
                        controlsTick++
                        true
                    }
                    Key.DirectionLeft -> {
                        startHold(-1)
                        true
                    }
                    Key.DirectionRight -> {
                        startHold(1)
                        true
                    }
                    Key.DirectionUp -> {
                        controlsVisible = true
                        controlsTick++
                        true
                    }
                    Key.DirectionDown -> {
                        // One press brings the controls back with the timeline
                        // selected; a second Down hops to the pills.
                        controlsVisible = true
                        controlsTick++
                        barRow = BarRow.Timeline
                        true
                    }
                    Key.MediaFastForward -> {
                        seekBy(30_000)
                        true
                    }
                    Key.MediaRewind -> {
                        seekBy(-30_000)
                        true
                    }
                    else -> false
                }
            }
    ) {
        when (engine) {
            Engine.Exo -> AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                        // Captions are drawn by the app itself (CaptionOverlay)
                        // so they can look like the web player's rounded pill
                        // instead of PlayerView's hard black bar.
                        subtitleView?.visibility = android.view.View.GONE
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { view -> view.player = exoPlayer },
                modifier = Modifier.fillMaxSize()
            )

            Engine.Vlc -> AndroidView(
                factory = { ctx ->
                    VLCVideoLayout(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { layout -> if (vlcView !== layout) vlcView = layout },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Buffering / preparation state
        if (!prepared && errorText == null) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0x99000000)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = route.title,
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.headlineMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 80.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = statusText,
                        color = MediaHubColors.TextMuted,
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
        }

        if (errorText != null) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0xE6000000)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = errorText.orEmpty(),
                        color = Color.White,
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 100.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PlayerPill(text = "Retry", primary = true) {
                            errorText = null
                            sourceIndex = 0
                            exoFailedOnce = false
                            engine = Engine.Exo
                        }
                        PlayerPill(text = "Back") { onClose() }
                    }
                }
            }
        }

        // Re-buffering mid-film keeps the last frame underneath and adds a
        // quiet spinner, so the picture never cuts to black.
        if (prepared && isBuffering && errorText == null && !ended) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x33000000)),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    color = MediaHubColors.Accent,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(46.dp)
                )
            }
        }

        // The end card: the last frame stays behind it and nothing moves on by
        // itself. Replay, the next episode when there is one, then Back.
        if (ended && errorText == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xC8000000)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = route.title,
                        color = Color.White,
                        style = MaterialTheme.typography.headlineMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 120.dp)
                    )
                    if (route.mediaType == "tv") {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Season ${route.season} · Episode ${route.episode} finished",
                            color = MediaHubColors.TextMuted,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Finished",
                            color = MediaHubColors.TextMuted,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Spacer(Modifier.height(20.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PlayerPill(
                            text = "Replay",
                            primary = true,
                            modifier = Modifier.focusRequester(endFocus)
                        ) { replay() }
                        nextEpisode?.let { next ->
                            PlayerPill(text = "Next episode") {
                                playEpisode(next.first, next.second)
                            }
                        }
                        PlayerPill(text = "Back") { onFinished() }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = controlsVisible && !ended && errorText == null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            val hudLayout = LocalTvDesignConfig.current.playerHudLayout
            val subtitleLine = buildString {
                if (route.trailerUrl != null) append("Trailer")
                else if (route.mediaType == "tv") append("Season ${route.season} · Episode ${route.episode}")
                if (engine == Engine.Vlc) {
                    if (isNotEmpty()) append("  ·  ")
                    append("Compatibility mode")
                }
            }
            val activeAudioLabel = audioOptions.firstOrNull { it.selected }?.label.orEmpty()
            val activeSubLabel = if (subtitlesOff) "Off" else textOptions.firstOrNull { it.selected }?.label ?: "On"

            when (hudLayout) {
                "player-minimal-pill" -> PlayerMinimalPillHud(
                    title = route.title,
                    subtitleLine = subtitleLine,
                    partyId = partyId,
                    partyHost = partyHost,
                    partyMemberCount = partyMembers.size,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    previewMs = scrubPreview,
                    scrubActive = passiveScrub || barRow == BarRow.Timeline || scrubPreview != null,
                    isPlaying = isPlaying,
                    subtitlesOff = subtitlesOff,
                    hasNext = nextEpisode != null,
                    scrubFocus = scrubFocus,
                    pillsFocus = pillsFocus,
                    onStep = { direction, step -> scrubStep(direction, step) },
                    onScrubFocus = {
                        barRow = BarRow.Timeline
                        controlsVisible = true
                        controlsTick++
                    },
                    onScrubBlur = { if (barRow == BarRow.Timeline) barRow = BarRow.None },
                    onNext = { nextEpisode?.let { playEpisode(it.first, it.second) } },
                    onSubtitles = {
                        subtitlesOff = false
                        subtitlePickerOpen = true
                    },
                    onAudio = { audioPickerOpen = true },
                    onMenu = { playerMenuOpen = true }
                )

                "player-split-hud" -> PlayerSplitHud(
                    title = route.title,
                    subtitleLine = subtitleLine,
                    mediaBadges = mediaBadges,
                    activeAudioLabel = activeAudioLabel,
                    activeSubLabel = activeSubLabel,
                    partyId = partyId,
                    partyHost = partyHost,
                    partyMemberCount = partyMembers.size,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    previewMs = scrubPreview,
                    scrubActive = passiveScrub || barRow == BarRow.Timeline || scrubPreview != null,
                    isPlaying = isPlaying,
                    subtitlesOff = subtitlesOff,
                    hasNext = nextEpisode != null,
                    scrubFocus = scrubFocus,
                    pillsFocus = pillsFocus,
                    onStep = { direction, step -> scrubStep(direction, step) },
                    onScrubFocus = {
                        barRow = BarRow.Timeline
                        controlsVisible = true
                        controlsTick++
                    },
                    onScrubBlur = { if (barRow == BarRow.Timeline) barRow = BarRow.None },
                    onNext = { nextEpisode?.let { playEpisode(it.first, it.second) } },
                    onSubtitles = {
                        subtitlesOff = false
                        subtitlePickerOpen = true
                    },
                    onAudio = { audioPickerOpen = true },
                    onMenu = { playerMenuOpen = true }
                )

                "player-theater-deck" -> PlayerTheaterDeckHud(
                    title = route.title,
                    subtitleLine = subtitleLine,
                    mediaBadges = mediaBadges,
                    activeAudioLabel = activeAudioLabel,
                    activeSubLabel = activeSubLabel,
                    partyId = partyId,
                    partyHost = partyHost,
                    partyMemberCount = partyMembers.size,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    previewMs = scrubPreview,
                    scrubActive = passiveScrub || barRow == BarRow.Timeline || scrubPreview != null,
                    isPlaying = isPlaying,
                    subtitlesOff = subtitlesOff,
                    hasNext = nextEpisode != null,
                    scrubFocus = scrubFocus,
                    pillsFocus = pillsFocus,
                    onStep = { direction, step -> scrubStep(direction, step) },
                    onScrubFocus = {
                        barRow = BarRow.Timeline
                        controlsVisible = true
                        controlsTick++
                    },
                    onScrubBlur = { if (barRow == BarRow.Timeline) barRow = BarRow.None },
                    onNext = { nextEpisode?.let { playEpisode(it.first, it.second) } },
                    onSubtitles = {
                        subtitlesOff = false
                        subtitlePickerOpen = true
                    },
                    onAudio = { audioPickerOpen = true },
                    onMenu = { playerMenuOpen = true }
                )

                else -> Box(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color(0xB3000000),
                                    0.26f to Color.Transparent,
                                    0.58f to Color.Transparent,
                                    1f to Color(0xE6000000)
                                )
                            )
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 34.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.Top) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = route.title,
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontSize = 19.sp
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = subtitleLine,
                                    color = MediaHubColors.TextMuted,
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                    modifier = Modifier.padding(top = 1.dp)
                                )
                                if (mediaBadges.isNotEmpty()) {
                                    // Tighter and smaller: the badges are a
                                    // footnote to the title, not a second heading.
                                    Spacer(Modifier.height(3.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        mediaBadges.forEach { (label, color) ->
                                            MediaLabel(text = label, color = color, scale = 0.85f)
                                        }
                                    }
                                }
                            }
                            if (partyId != null) {
                                Text(
                                    text = buildString {
                                        append("WATCH PARTY")
                                        if (partyHost) append(" · HOST")
                                        val count = partyMembers.size
                                        if (count > 1) append(" · $count")
                                    },
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(MediaHubColors.Accent)
                                        .padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Column {
                            // Watched, total and what is left on one line: the
                            // numbers read as a sentence instead of sitting at
                            // opposite ends of a wire.
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = buildString {
                                        append(formatTime(positionMs / 1000.0))
                                        append(" / ")
                                        append(if (durationMs > 0) formatTime(durationMs / 1000.0) else "—")
                                    },
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFeatureSettings = "tnum"
                                    )
                                )
                                Spacer(Modifier.weight(1f))
                                if (durationMs > 0) {
                                    val left = (durationMs - positionMs).coerceAtLeast(0)
                                    Text(
                                        text = "${formatTime(left / 1000.0)} left",
                                        color = MediaHubColors.TextMuted,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontFeatureSettings = "tnum"
                                        )
                                    )
                                }
                            }
                            ScrubBar(
                                positionMs = positionMs,
                                durationMs = durationMs,
                                previewMs = scrubPreview,
                                active = passiveScrub || barRow == BarRow.Timeline || scrubPreview != null,
                                focusRequester = scrubFocus,
                                onStep = { direction, step -> scrubStep(direction, step) },
                                onFocus = {
                                    barRow = BarRow.Timeline
                                    controlsVisible = true
                                    controlsTick++
                                },
                                onBlur = { if (barRow == BarRow.Timeline) barRow = BarRow.None }
                            )
                            Spacer(Modifier.height(8.dp))
                            PlayerControlBar(
                                subtitlesOff = subtitlesOff,
                                partyActive = partyId != null,
                                hasNext = nextEpisode != null,
                                pillsFocus = pillsFocus,
                                upFocus = scrubFocus,
                                onNext = { nextEpisode?.let { playEpisode(it.first, it.second) } },
                                onSubtitles = {
                                    subtitlesOff = false
                                    subtitlePickerOpen = true
                                },
                                onAudio = { audioPickerOpen = true },
                                onMenu = { playerMenuOpen = true }
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (isPlaying) "Playing" else "Paused",
                                color = MediaHubColors.TextMuted,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }

        if (!controlsVisible && !ended && errorText == null) {
            val held = if (holdDir != 0) scrubPreview else null
            if (held == null && !isPlaying) {
                // A short top scrim keeps the title and the pill legible over a
                // bright frame; it is only there while the controls are down.
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(210.dp)
                        .background(
                            Brush.verticalGradient(
                                0f to Color(0xA6000000),
                                0.55f to Color(0x40000000),
                                1f to Color.Transparent
                            )
                        )
                )
            }
            if (held != null) {
                // A held scrub keeps saying where it is going and how far that
                // is from where the viewer started.
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 20.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0xCC000000))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    val delta = held - positionMs
                    Text(
                        text = buildString {
                            append(formatTime(held / 1000.0))
                            if (durationMs > 0) {
                                append(" / ")
                                append(formatTime(durationMs / 1000.0))
                            }
                            if (delta != 0L) {
                                append("   ")
                                append(if (delta > 0) "+" else "−")
                                append(formatTime(kotlin.math.abs(delta) / 1000.0))
                            }
                        },
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFeatureSettings = "tnum"
                        )
                    )
                }
            } else if (!isPlaying) {
                // Paused with the controls down: the title and a small pill are
                // the only things on the last frame, so the pause is never a
                // mystery and never needs a key press to confirm.
                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 34.dp, top = 26.dp)
                ) {
                    Text(
                        text = route.title,
                        color = Color(0xE6FFFFFF),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (route.mediaType == "tv") {
                        Text(
                            text = "Season ${route.season} · Episode ${route.episode}",
                            color = Color(0x99FFFFFF),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xCC000000))
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Pause,
                            contentDescription = null,
                            tint = Color(0xE6FFFFFF),
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Paused",
                            color = Color(0xE6FFFFFF),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                    }
                }
            }
        }

        // App-drawn captions for ExoPlayer: a rounded, translucent card at the
        // bottom centre, lifted clear of the button bar while it is showing.
        // libVLC paints its own captions (styled via the media options above).
        if (engine == Engine.Exo && cues.isNotEmpty()) {
            CaptionOverlay(
                lines = cues,
                prefs = subPrefs,
                bottomPadding = if (controlsVisible) 168.dp else 64.dp
            )
        }

        val overlayBlocked = ended ||
            errorText != null ||
            subtitlePickerOpen ||
            audioPickerOpen ||
            stylePanelOpen ||
            audioDelayPanelOpen ||
            statsPanelOpen ||
            playerMenuOpen ||
            partyPanelOpen

        val meta = streamMeta
        val positionSec = positionMs / 1000.0
        val effectiveDurationSec = if (durationMs > 0L) {
            durationMs / 1000.0
        } else {
            meta?.durationSec ?: 0.0
        }

        val creditsStart = meta?.creditsStartSec
        val creditsThresholdSec = when {
            meta?.hasCreditsChapter == true && creditsStart != null && creditsStart > 0.0 ->
                creditsStart
            effectiveDurationSec > 30.0 -> effectiveDurationSec * 0.92
            else -> Double.MAX_VALUE
        }

        val inCreditsWindow = route.trailerUrl == null &&
            prepared &&
            !upNextCancelled &&
            !overlayBlocked &&
            effectiveDurationSec > 0.0 &&
            positionSec >= creditsThresholdSec

        LaunchedEffect(inCreditsWindow, nextEpisodeChecked, nextEpisode, sharedQueueChecked) {
            if (inCreditsWindow && nextEpisodeChecked && nextEpisode == null && !sharedQueueChecked) {
                sharedQueueChecked = true
                sharedQueue = runCatching { api.getSharedQueue() }.getOrDefault(emptyList())
            }
        }

        val upNextTarget = UpNextPolicy.resolve(
            nextEpisode = if (route.mediaType == "tv") nextEpisode else null,
            sharedQueue = sharedQueue,
            currentTmdbId = route.tmdbId
        )
        val showUpNext = inCreditsWindow && upNextTarget != null

        fun triggerUpNext(target: UpNextTarget) {
            if (upNextTriggered) return
            upNextTriggered = true
            when (target) {
                is UpNextTarget.NextEpisode -> playEpisode(target.season, target.episode)
                is UpNextTarget.SharedQueue -> {
                    val item = target.item
                    val (nextSeason, nextEp) = UpNextPolicy.quickPlaySeasonEpisode(item)
                    scope.launch { runCatching { api.consumeSharedQueueItem(item.id) } }
                    vm.quickPlay(item.mediaType, item.tmdbId, nextSeason, nextEp)
                }
            }
        }

        val latestIsPlaying by rememberUpdatedState(isPlaying)
        LaunchedEffect(showUpNext, upNextCancelled, upNextTarget) {
            if (!showUpNext || upNextCancelled || upNextTarget == null) {
                upNextCountdown = 10
                return@LaunchedEffect
            }
            upNextCountdown = 10
            while (upNextCountdown > 0) {
                delay(1_000L)
                if (latestIsPlaying) {
                    upNextCountdown = (upNextCountdown - 1).coerceAtLeast(0)
                }
            }
            if (!upNextCancelled) {
                triggerUpNext(upNextTarget)
            }
        }

        val introStartSec = streamMeta?.introStartSec ?: 0.0
        val introEndSec = streamMeta?.introEndSec ?: 0.0
        val showSkipIntro = streamMeta?.hasIntroChapter == true &&
            introEndSec > introStartSec &&
            positionSec >= introStartSec &&
            positionSec <= introEndSec - 1.0 &&
            !showUpNext &&
            !overlayBlocked

        val bottomRightOverlayPadding = if (controlsVisible) 168.dp else 48.dp

        AnimatedVisibility(
            visible = showSkipIntro,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 34.dp, bottom = bottomRightOverlayPadding)
        ) {
            TvButton(
                text = "Skip Intro →",
                style = TvButtonStyle.Primary,
                onClick = { seekTo((introEndSec * 1000.0).toLong()) }
            )
        }

        AnimatedVisibility(
            visible = showUpNext && upNextTarget != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 34.dp, bottom = bottomRightOverlayPadding)
        ) {
            upNextTarget?.let { target ->
                val heading = when (target) {
                    is UpNextTarget.NextEpisode -> "Up Next in ${upNextCountdown}s"
                    is UpNextTarget.SharedQueue -> "Up Next (Shared Queue) in ${upNextCountdown}s"
                }
                val subtitle = when (target) {
                    is UpNextTarget.NextEpisode -> "Season ${target.season} · Episode ${target.episode}"
                    is UpNextTarget.SharedQueue -> target.item.title
                }
                val primaryLabel = when (target) {
                    is UpNextTarget.NextEpisode -> "Play Next"
                    is UpNextTarget.SharedQueue -> "Play Now"
                }
                val cardShape = RoundedCornerShape(12.dp)
                Column(
                    modifier = Modifier
                        .widthIn(min = 260.dp, max = 380.dp)
                        .clip(cardShape)
                        .background(MediaHubColors.Surface)
                        .border(1.dp, MediaHubColors.BorderStrong, cardShape)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = heading,
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = subtitle,
                            color = MediaHubColors.TextMuted,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvButton(
                            text = primaryLabel,
                            style = TvButtonStyle.Primary,
                            onClick = { triggerUpNext(target) }
                        )
                        TvButton(
                            text = "Cancel",
                            style = TvButtonStyle.Ghost,
                            onClick = {
                                upNextCancelled = true
                                runCatching { rootFocus.requestFocus() }
                            }
                        )
                    }
                }
            }
        }

    }

    /* --------------------------------------------------------------- menus */

    if (subtitlePickerOpen) {
        // ExoPlayer reports every subtitle (sidecar WebVTT and embedded) in one
        // list, so this picker is built from it rather than duplicating entries.
        val options = listOf(PickerOption(OFF_TRACK, "Off")) +
            textOptions.mapIndexed { index, option ->
                PickerOption(
                    index.toString(),
                    option.label,
                    if (option.language.isNotBlank() && option.label != option.language) option.language else ""
                )
            } +
            PickerOption(STYLE_ACTION, "Style & position…", "Size, colour, edge, font")
        val currentIndex = textOptions.indexOfFirst { it.selected }
        TvPickerDialog(
            title = if (textOptions.isEmpty()) "No subtitles found" else "Subtitles",
            options = options,
            selected = if (subtitlesOff || currentIndex < 0) OFF_TRACK else currentIndex.toString(),
            onSelect = { value ->
                if (value == STYLE_ACTION) {
                    // Opens the style sheet instead of changing the track. The
                    // picker closes itself after this returns.
                    stylePanelOpen = true
                } else {
                    subtitlesOff = value == OFF_TRACK
                    val player = exoPlayer
                    if (engine == Engine.Exo && player != null) {
                        val params = player.trackSelectionParameters.buildUpon()
                        params.clearOverridesOfType(C.TRACK_TYPE_TEXT)
                        if (value == OFF_TRACK) {
                            params.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        } else {
                            params.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                            val option = value.toIntOrNull()?.let { textOptions.getOrNull(it) }
                            if (option?.group != null) {
                                params.setOverrideForType(
                                    TrackSelectionOverride(option.group, option.index)
                                )
                                // Remember the choice for this title and, as a
                                // fallback for titles without their own entry,
                                // for the profile.
                                val label = option.label
                                scope.launch {
                                    runCatching {
                                        vm.container.settings.setTitleSubtitleLabel(titleKey, label)
                                        vm.container.settings.setLastSubtitleLabel(profileId, label)
                                    }
                                }
                            }
                        }
                        player.trackSelectionParameters = params.build()
                    }
                }
            },
            onDismiss = { subtitlePickerOpen = false }
        )
    }

    if (stylePanelOpen) {
        SubtitleStylePanel(
            prefs = subPrefs,
            delayMs = subtitleDelayMs,
            onChange = { applySubPrefs(it) },
            onDelayChange = { setSubtitleDelay(it) },
            onDismiss = { stylePanelOpen = false }
        )
    }

    if (audioPickerOpen) {
        TvPickerDialog(
            title = "Audio track",
            options = audioOptions.map { PickerOption("${it.index}", it.label) },
            selected = null,
            onSelect = { value ->
                val option = audioOptions.firstOrNull { it.index.toString() == value }
                val player = exoPlayer
                if (option?.group != null && player != null) {
                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                        .setOverrideForType(TrackSelectionOverride(option.group, option.index))
                        .build()
                    val label = option.label
                    scope.launch {
                        runCatching {
                            vm.container.settings.setLastAudioLabel(profileId, label)
                        }
                    }
                }
            },
            onDismiss = { audioPickerOpen = false }
        )
    }

    if (playerMenuOpen) {
        val sleepStepsSec = listOf(0, 15 * 60, 30 * 60, 60 * 60)
        TvActionMenu(
            title = "Playback options",
            actions = listOf(
                "Speed: ${if (playbackSpeed == 1.0f) "1.0× (Normal)" else "${playbackSpeed}×"}" to {
                    val nextSpeed = PlaybackSpeedPolicy.nextStep(playbackSpeed)
                    playbackSpeed = nextSpeed
                    if (engine == Engine.Exo) exoPlayer?.setPlaybackSpeed(nextSpeed) else vlcPlayer?.rate = nextSpeed
                    scope.launch { runCatching { vm.container.settings.setPlaybackSpeed(nextSpeed) } }
                    vm.toasts.info("Playback speed: ${nextSpeed}×")
                },
                "Sleep timer: ${if (sleepRemainingSec <= 0) "Off" else "${(sleepRemainingSec + 59) / 60}m left"}" to {
                    val nextSec = sleepStepsSec.firstOrNull { it > sleepRemainingSec } ?: 0
                    sleepRemainingSec = nextSec
                    vm.toasts.info(if (nextSec == 0) "Sleep timer off" else "Sleep timer set for ${nextSec / 60} minutes")
                },
                "Audio sync" to {
                    playerMenuOpen = false
                    audioDelayPanelOpen = true
                },
                "Playback stats" to {
                    playerMenuOpen = false
                    statsPanelOpen = true
                },
                (if (partyId == null) "Start Watch Party" else "Watch Party (Active)") to {
                    playerMenuOpen = false
                    if (partyId == null) startParty() else partyPanelOpen = true
                }
            ),
            onDismiss = { playerMenuOpen = false }
        )
    }

    if (audioDelayPanelOpen) {
        AudioDelayPanel(
            delayMs = audioDelayMs,
            onChange = { setAudioDelay(it) },
            onDismiss = { audioDelayPanelOpen = false }
        )
    }

    if (statsPanelOpen) {
        PlaybackStatsPanel(
            player = exoPlayer,
            durationMs = durationMs,
            positionMs = positionMs,
            onDismiss = { statsPanelOpen = false }
        )
    }

    if (partyPanelOpen) {
        PartyPanel(
            code = partyId.orEmpty(),
            isHost = partyHost,
            joinUrl = api.absolute("/watch.html?party=${partyId.orEmpty()}"),
            members = partyMembers,
            chat = partyChat,
            busy = partyBusy,
            error = partyError,
            onReact = { reaction ->
                val room = partyId
                if (room != null) {
                    scope.launch { runCatching { vm.hub.partyChat(room, reaction) } }
                }
            },
            onLeave = { leaveParty() },
            onClose = { partyPanelOpen = false }
        )
    }
    }
}

/**
 * The Watch Party overlay: code, QR, who is here, reactions and the way out.
 *
 * It lives inside the player rather than as a dialog so the film keeps playing
 * behind it, which is how the web app behaves and what makes "start a party"
 * feel instant.
 */
@Composable
private fun PartyPanel(
    code: String,
    isHost: Boolean,
    joinUrl: String,
    members: List<String>,
    chat: List<String>,
    busy: Boolean,
    error: String?,
    onReact: (String) -> Unit,
    onLeave: () -> Unit,
    onClose: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    val closeFocus = remember { FocusRequester() }
    RequestFocusOnAppear(firstFocus)

    val reactions = listOf("👍", "😂", "😮", "❤️", "👏", "Ready!")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xE007080C)),
        contentAlignment = Alignment.Center
    ) {
        // focusGroup is what stops the remote wandering out of the panel: with
        // it, Left/Right/Up/Down can only move between the things in the box,
        // however sparse the layout is. Without it the selector vanished and
        // only Back brought it home.
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(MediaHubColors.Surface)
                .focusGroup()
                .padding(horizontal = 30.dp, vertical = 26.dp),
            horizontalArrangement = Arrangement.spacedBy(32.dp)
        ) {
            Column(modifier = Modifier.width(560.dp)) {
                Text(
                    text = "Watch Party",
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.headlineMedium
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (busy && code.isBlank()) {
                        "Starting the room…"
                    } else if (isHost) {
                        "You are hosting. Friends can join from their phone or another TV."
                    } else {
                        "You joined this party. The host controls what plays."
                    },
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium
                )

                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = error,
                        color = Color(0xFFFECACA),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                Spacer(Modifier.height(14.dp))
                Text(
                    text = code.ifBlank { "PARTY-••••••" },
                    color = MediaHubColors.Accent,
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontWeight = FontWeight.Black,
                        letterSpacing = 2.sp
                    )
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "On another TV: Party → enter this code",
                    color = MediaHubColors.TextDim,
                    style = MaterialTheme.typography.bodySmall
                )

                Spacer(Modifier.height(18.dp))
                Text(
                    text = "WATCHING NOW",
                    color = MediaHubColors.TextDim,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    val names = members.ifEmpty { listOf("Just you") }
                    names.take(5).forEach { name ->
                        Text(
                            text = name,
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(MediaHubColors.Elevated)
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                    if (names.size > 5) {
                        Text(
                            text = "+${names.size - 5}",
                            color = MediaHubColors.TextMuted,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(MediaHubColors.Elevated)
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))
                Text(
                    text = "CHAT",
                    color = MediaHubColors.TextDim,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                )
                Spacer(Modifier.height(6.dp))
                Column {
                    if (chat.isEmpty()) {
                        Text(
                            text = "Reactions from your friends show up here.",
                            color = MediaHubColors.TextMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        chat.takeLast(4).forEach { line ->
                            Text(
                                text = line,
                                color = MediaHubColors.TextPrimary,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    // Up from the reactions stays on the reactions, so the
                    // selector cannot slip into the empty chrome above them.
                    modifier = Modifier.focusProperties { up = firstFocus }
                ) {
                    reactions.forEachIndexed { index, reaction ->
                        ReactChip(
                            label = reaction,
                            modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                            onClick = { onReact(reaction) }
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.focusProperties { up = firstFocus }
                ) {
                    PlayerPill(
                        text = "Close",
                        modifier = Modifier.focusRequester(closeFocus)
                    ) { onClose() }
                    PlayerPill(text = if (isHost) "End for me" else "Leave party") { onLeave() }
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                QrCode(
                    text = joinUrl,
                    size = 190.dp,
                    caption = "Scan with your phone to join"
                )
            }
        }
    }
}

@Composable
private fun ReactChip(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (focused) MediaHubColors.FocusFill else MediaHubColors.Elevated)
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown &&
                    (event.key == Key.DirectionCenter || event.key == Key.Enter)
                ) {
                    onClick()
                    true
                } else false
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (focused) Color(0xFF07080C) else MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
private fun PlayerPill(
    text: String,
    primary: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(
                when {
                    focused -> MediaHubColors.FocusFill
                    primary -> MediaHubColors.Accent
                    else -> Color(0x33FFFFFF)
                }
            )
            .then(Modifier)
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown &&
                    (event.key == Key.DirectionCenter || event.key == Key.Enter)
                ) {
                    onClick()
                    true
                } else false
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            color = if (focused) Color(0xFF07080C) else Color.White,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Subtitle appearance, shared by the ExoPlayer overlay and the libVLC options so
 * both engines look the same. The saved preferences come from the web app; the
 * defaults are the ones that read well on a TV from across the room.
 */
private const val SUBTITLE_DEFAULT_PX = 24f

private fun subtitleTextSizeSp(prefs: SubPrefsDto?): Float {
    val base = prefs?.fontSize?.removeSuffix("px")?.trim()?.toFloatOrNull() ?: SUBTITLE_DEFAULT_PX
    // A TV is watched from a distance, so the browser-sized presets are nudged
    // up a little. The floor is deliberately low: "Tiny" is 12 px, which becomes
    // about 14 sp — small enough for people who want unobtrusive captions.
    return (base * 1.2f).coerceIn(11f, 46f)
}

private fun subtitleColor(prefs: SubPrefsDto?): Color =
    runCatching { Color(android.graphics.Color.parseColor(prefs?.color ?: "#ffffff")) }
        .getOrDefault(Color.White)

private fun subtitleBackgroundColor(prefs: SubPrefsDto?): Color =
    runCatching { Color(android.graphics.Color.parseColor(prefs?.bgColor ?: "#000000")) }
        .getOrDefault(Color.Black)

private fun subtitleBackgroundAlpha(prefs: SubPrefsDto?): Int =
    (((prefs?.bgOpacity?.toFloatOrNull() ?: 0.72f).coerceIn(0f, 1f)) * 255).toInt()

private fun subtitleHexColor(prefs: SubPrefsDto?): String =
    String.format("#%06X", subtitleColor(prefs).toArgb() and 0xFFFFFF)

private fun subtitleBackgroundHexColor(prefs: SubPrefsDto?): String =
    String.format("#%06X", subtitleBackgroundColor(prefs).toArgb() and 0xFFFFFF)

private fun subtitleScale(prefs: SubPrefsDto?): Float =
    (subtitleTextSizeSp(prefs) / SUBTITLE_DEFAULT_PX).coerceIn(0.7f, 2.0f)

private fun subtitleVlcMargin(prefs: SubPrefsDto?): Int = when (prefs?.position) {
    "low" -> 40
    "high" -> 150
    else -> 70
}

private enum class SubtitleEdge { None, Shadow, Outline }

private fun subtitleEdge(prefs: SubPrefsDto?): SubtitleEdge = when (prefs?.edge) {
    "none" -> SubtitleEdge.None
    "outline" -> SubtitleEdge.Outline
    else -> SubtitleEdge.Shadow
}

private fun subtitleFontWeight(prefs: SubPrefsDto?): FontWeight = when (prefs?.weight) {
    "normal" -> FontWeight.Normal
    "bold" -> FontWeight.Bold
    else -> FontWeight.SemiBold
}

private fun subtitleFontFamily(prefs: SubPrefsDto?): FontFamily = when (prefs?.font) {
    "serif" -> FontFamily.Serif
    "mono" -> FontFamily.Monospace
    else -> FontFamily.SansSerif
}

/** Extra lift off the bottom edge, so captions can sit low, normal or high. */
private fun subtitleBottomLift(prefs: SubPrefsDto?): Dp = when (prefs?.position) {
    "low" -> (-36f).dp
    "high" -> 90.dp
    else -> 0.dp
}

/**
 * The captions themselves: a rounded card matching the web player, centred near
 * the bottom and lifted clear of the control bar while it shows.
 */
@Composable
private fun CaptionOverlay(lines: List<String>, prefs: SubPrefsDto?, bottomPadding: Dp) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = (bottomPadding + subtitleBottomLift(prefs)).coerceAtLeast(8.dp)),
        contentAlignment = Alignment.BottomCenter
    ) {
        CaptionCard(lines = lines, prefs = prefs)
    }
}

/**
 * One caption block, shared by the live overlay and the style panel's preview
 * so what the viewer picks is exactly what appears over the film.
 */
@Composable
private fun CaptionCard(
    lines: List<String>,
    prefs: SubPrefsDto?,
    maxWidthFraction: Float = 0.82f,
    modifier: Modifier = Modifier
) {
    val alpha = subtitleBackgroundAlpha(prefs)
    val size = subtitleTextSizeSp(prefs)
    val color = subtitleColor(prefs)
    val background = subtitleBackgroundColor(prefs)
    val edge = subtitleEdge(prefs)
    val weight = subtitleFontWeight(prefs)
    val family = subtitleFontFamily(prefs)

    val base = TextStyle(
        fontSize = size.sp,
        fontWeight = weight,
        fontFamily = family,
        lineHeight = (size * 1.35f).sp,
        shadow = if (edge == SubtitleEdge.Shadow) {
            Shadow(Color.Black.copy(alpha = 0.9f), Offset(0f, 2f), 12f)
        } else {
            null
        }
    )
    val text = run {
        // Cap the number of lines so a long ASS caption cannot swamp the
        // picture. "0" means unlimited.
        captionLines(lines, prefs?.maxLines).joinToString("\n")
    }

    Box(
        modifier = modifier.fillMaxWidth(maxWidthFraction),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (alpha == 0) Color.Transparent
                    else background.copy(alpha = alpha / 255f)
                )
                .padding(horizontal = 22.dp, vertical = 10.dp)
        ) {
            if (edge == SubtitleEdge.Outline) {
                val outlineWidth = with(LocalDensity.current) { 2.5.dp.toPx() }
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = text,
                        textAlign = TextAlign.Center,
                        style = base.copy(
                            color = Color.Black,
                            drawStyle = Stroke(width = outlineWidth, join = StrokeJoin.Round)
                        )
                    )
                    Text(
                        text = text,
                        color = color,
                        textAlign = TextAlign.Center,
                        style = base
                    )
                }
            } else {
                Text(
                    text = text,
                    color = color,
                    textAlign = TextAlign.Center,
                    style = base
                )
            }
        }
    }
}

private val STYLE_SIZES = listOf(
    "12px" to "Tiny", "14px" to "Small", "18px" to "Medium",
    "22px" to "Large", "28px" to "Huge"
)
private val STYLE_COLOURS = listOf(
    "#ffffff" to "White", "#ffe082" to "Yellow", "#8fd6ff" to "Blue",
    "#a5e6a5" to "Green", "#ffb3d9" to "Rose"
)
private val STYLE_OPACITIES = listOf(
    "0.0" to "Off", "0.45" to "Soft", "0.75" to "Solid", "0.9" to "Heavy"
)
private val STYLE_BACKDROPS = listOf(
    "#000000" to "Black", "#1f232b" to "Graphite", "#0b1e3a" to "Navy", "#3a1010" to "Wine"
)
private val STYLE_WEIGHTS = listOf(
    "normal" to "Normal", "semibold" to "Medium", "bold" to "Bold"
)
private val STYLE_EDGES = listOf(
    "none" to "None", "shadow" to "Shadow", "outline" to "Outline"
)
private val STYLE_POSITIONS = listOf(
    "low" to "Low", "normal" to "Normal", "high" to "High"
)
private val STYLE_FONTS = listOf(
    "sans" to "Sans", "serif" to "Serif", "mono" to "Mono"
)
private val STYLE_START = listOf(
    "off" to "Off", "auto" to "Auto", "on" to "On"
)
private val STYLE_LINES = listOf(
    "1" to "1 line", "2" to "2 lines", "3" to "3 lines", "0" to "Any"
)

/**
 * The in-player subtitle style sheet. Every change applies to the captions
 * immediately; the panel stays open so several choices can be tried together.
 */
@Composable
private fun SubtitleStylePanel(
    prefs: SubPrefsDto,
    delayMs: Long,
    onChange: (SubPrefsDto) -> Unit,
    onDelayChange: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.88f).dp
    TvDialogShell(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                // Wide enough for one line per setting, never wider than it
                // has to be, and shorter than before so it stops eating the
                // picture.
                .widthIn(min = 640.dp, max = 880.dp)
                .heightIn(max = maxHeight * 0.9f)
                .clip(RoundedCornerShape(TvDimens.RadiusLarge))
                .background(MediaHubColors.Surface)
                .border(1.dp, MediaHubColors.Border, RoundedCornerShape(TvDimens.RadiusLarge))
                .padding(horizontal = 22.dp, vertical = 14.dp)
        ) {
            Text(
                text = "Subtitle style",
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.headlineMedium
            )
            Text(
                text = "Changes show over the film straight away and follow you to your other devices.",
                color = MediaHubColors.TextMuted,
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF0B0E14))
                    .padding(bottom = 10.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                // A live preview. The sample caption is lifted by the chosen
                // position, so Low/Normal/High visibly move it.
                val previewLift = when (prefs.position) {
                    "low" -> 2.dp
                    "high" -> 70.dp
                    else -> 26.dp
                }
                CaptionCard(
                    lines = listOf("Your subtitles look like this", "and update as you choose."),
                    prefs = prefs,
                    maxWidthFraction = 0.92f,
                    modifier = Modifier.padding(bottom = previewLift)
                )
            }
            Spacer(Modifier.height(10.dp))
            val styleScrollState = rememberScrollState()
            val styleScrollController = rememberTvVerticalScrollController(styleScrollState)
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .tvVerticalScrollViewport(styleScrollController)
                    .verticalScroll(styleScrollState),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StyleChipRow("Size", STYLE_SIZES, prefs.fontSize, firstFocus, styleScrollController, isTopRow = true) {
                    onChange(prefs.copy(fontSize = it))
                }
                StyleChipRow("Colour", STYLE_COLOURS, prefs.color, scrollController = styleScrollController, onSelect = {
                    onChange(prefs.copy(color = it))
                })
                StyleChipRow("Background", STYLE_OPACITIES, prefs.bgOpacity, scrollController = styleScrollController, onSelect = {
                    onChange(prefs.copy(bgOpacity = it))
                })
                StyleChipRow("Backdrop", STYLE_BACKDROPS, prefs.bgColor, scrollController = styleScrollController, onSelect = {
                    onChange(prefs.copy(bgColor = it))
                })
                StyleChipRow("Weight", STYLE_WEIGHTS, prefs.weight, scrollController = styleScrollController, onSelect = {
                    onChange(prefs.copy(weight = it))
                })
                StyleChipRow("Edge", STYLE_EDGES, prefs.edge, scrollController = styleScrollController, onSelect = {
                    onChange(prefs.copy(edge = it))
                })
                StyleChipRow("Position", STYLE_POSITIONS, prefs.position, scrollController = styleScrollController, onSelect = {
                    onChange(prefs.copy(position = it))
                })
                StyleChipRow("Font", STYLE_FONTS, prefs.font, scrollController = styleScrollController, onSelect = {
                    onChange(prefs.copy(font = it))
                })
                StyleChipRow("Start", STYLE_START, prefs.defaultOn, scrollController = styleScrollController, onSelect = {
                    onChange(prefs.copy(defaultOn = it))
                })
                StyleChipRow("Lines", STYLE_LINES, prefs.maxLines, scrollController = styleScrollController, onSelect = {
                    onChange(prefs.copy(maxLines = it))
                })
                SubtitleSyncRow(delayMs = delayMs, scrollController = styleScrollController, onChange = onDelayChange)
            }
            Spacer(Modifier.height(12.dp))
            TvChip(
                text = "Done",
                selected = true,
                modifier = Modifier.blockDpadEdges(left = true, right = true, down = true),
                onClick = onDismiss
            )
        }
    }
    RequestFocusOnAppear(firstFocus)
}

@Composable
private fun StyleChipRow(
    label: String,
    options: List<Pair<String, String>>,
    selected: String,
    firstFocus: FocusRequester? = null,
    scrollController: TvVerticalScrollController? = null,
    isTopRow: Boolean = false,
    onSelect: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .then(
                if (scrollController != null) {
                    Modifier.tvVerticalScrollItem(scrollController, isTopItem = isTopRow)
                } else {
                    Modifier
                }
            )
            .rememberRowContainer("subtitle-$label"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        StyleLabel(label)
        options.forEachIndexed { index, (value, text) ->
            TvChip(
                text = text,
                selected = value == selected,
                focusRequester = if (index == 0) firstFocus else null,
                modifier = Modifier
                    .strictRowEdges(index = index, count = options.size, blockUp = isTopRow)
                    .rememberRowItem("subtitle-$label", index),
                onClick = { if (value != selected) onSelect(value) }
            )
        }
    }
}

@Composable
private fun StyleLabel(text: String) {
    Text(
        text = text,
        color = MediaHubColors.TextMuted,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.width(104.dp)
    )
}

/**
 * Caption timing. Two chips nudge the offset by a quarter second at a time,
 * which is fine enough to fix a drifting sidecar track without a keypad; the
 * middle line says where the offset currently sits.
 */
@Composable
private fun SubtitleSyncRow(
    delayMs: Long,
    scrollController: TvVerticalScrollController? = null,
    onChange: (Long) -> Unit
) {
    val syncCount = if (delayMs != 0L) 3 else 2
    Row(
        modifier = Modifier
            .then(
                if (scrollController != null) {
                    Modifier.tvVerticalScrollItem(scrollController, isBottomItem = true)
                } else {
                    Modifier
                }
            )
            .rememberRowContainer("subtitle-sync"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        StyleLabel("Sync")
        TvChip(
            text = "−0.25s",
            modifier = Modifier
                .strictRowEdges(0, syncCount)
                .rememberRowItem("subtitle-sync", 0),
            onClick = { onChange(delayMs - 250L) }
        )
        Text(
            text = if (delayMs == 0L) "In sync" else String.format("%+.2fs", delayMs / 1000.0),
            color = if (delayMs == 0L) MediaHubColors.TextDim else MediaHubColors.Accent,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(88.dp)
        )
        TvChip(
            text = "+0.25s",
            modifier = Modifier
                .strictRowEdges(1, syncCount)
                .rememberRowItem("subtitle-sync", 1),
            onClick = { onChange(delayMs + 250L) }
        )
        if (delayMs != 0L) {
            TvChip(
                text = "Reset",
                modifier = Modifier
                    .strictRowEdges(2, syncCount)
                    .rememberRowItem("subtitle-sync", 2),
                onClick = { onChange(0L) }
            )
        }
    }
}

@Composable
private fun PlayerMinimalPillHud(
    title: String,
    subtitleLine: String,
    partyId: String?,
    partyHost: Boolean,
    partyMemberCount: Int,
    positionMs: Long,
    durationMs: Long,
    previewMs: Long?,
    scrubActive: Boolean,
    isPlaying: Boolean,
    subtitlesOff: Boolean,
    hasNext: Boolean,
    scrubFocus: FocusRequester,
    pillsFocus: FocusRequester,
    onStep: (Int, Long) -> Unit,
    onScrubFocus: () -> Unit,
    onScrubBlur: () -> Unit,
    onNext: () -> Unit,
    onSubtitles: () -> Unit,
    onAudio: () -> Unit,
    onMenu: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 22.dp)
    ) {
        // Minimal floating top title pill
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .clip(RoundedCornerShape(TvDimens.RadiusPill))
                .background(MediaHubColors.Background.copy(alpha = 0.78f))
                .border(1.dp, MediaHubColors.Border, RoundedCornerShape(TvDimens.RadiusPill))
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 420.dp)
            )
            if (subtitleLine.isNotBlank()) {
                Text(
                    text = subtitleLine,
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (partyId != null) {
            PlayerHudBadge(
                text = buildString {
                    append("PARTY")
                    if (partyHost) append(" · HOST")
                    if (partyMemberCount > 1) append(" · $partyMemberCount")
                },
                accent = true,
                modifier = Modifier.align(Alignment.TopEnd)
            )
        }

        // Slim edge-to-edge scrubber + centered translucent pill dock
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ScrubBar(
                positionMs = positionMs,
                durationMs = durationMs,
                previewMs = previewMs,
                active = scrubActive,
                focusRequester = scrubFocus,
                onStep = onStep,
                onFocus = onScrubFocus,
                onBlur = onScrubBlur
            )

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(TvDimens.RadiusPill))
                    .background(MediaHubColors.Surface.copy(alpha = 0.88f))
                    .border(1.dp, MediaHubColors.Border, RoundedCornerShape(TvDimens.RadiusPill))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = MediaHubColors.Accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = buildString {
                            append(formatTime(positionMs / 1000.0))
                            append(" / ")
                            append(if (durationMs > 0) formatTime(durationMs / 1000.0) else "—")
                        },
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(modifier = Modifier.widthIn(max = 520.dp)) {
                    PlayerControlBar(
                        subtitlesOff = subtitlesOff,
                        partyActive = partyId != null,
                        hasNext = hasNext,
                        pillsFocus = pillsFocus,
                        upFocus = scrubFocus,
                        onNext = onNext,
                        onSubtitles = onSubtitles,
                        onAudio = onAudio,
                        onMenu = onMenu
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerSplitHud(
    title: String,
    subtitleLine: String,
    mediaBadges: List<Pair<String, Color>>,
    activeAudioLabel: String,
    activeSubLabel: String,
    partyId: String?,
    partyHost: Boolean,
    partyMemberCount: Int,
    positionMs: Long,
    durationMs: Long,
    previewMs: Long?,
    scrubActive: Boolean,
    isPlaying: Boolean,
    subtitlesOff: Boolean,
    hasNext: Boolean,
    scrubFocus: FocusRequester,
    pillsFocus: FocusRequester,
    onStep: (Int, Long) -> Unit,
    onScrubFocus: () -> Unit,
    onScrubBlur: () -> Unit,
    onNext: () -> Unit,
    onSubtitles: () -> Unit,
    onAudio: () -> Unit,
    onMenu: () -> Unit
) {
    val wallClock = remember {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
    }
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to MediaHubColors.Background.copy(alpha = 0.72f),
                        0.22f to Color.Transparent,
                        0.68f to Color.Transparent,
                        1f to MediaHubColors.Background.copy(alpha = 0.90f)
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 34.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Crisp top header bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(TvDimens.RadiusLarge))
                    .background(MediaHubColors.Surface.copy(alpha = 0.86f))
                    .border(1.dp, MediaHubColors.Border, RoundedCornerShape(TvDimens.RadiusLarge))
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (subtitleLine.isNotBlank()) {
                        Text(
                            text = subtitleLine,
                            color = MediaHubColors.TextMuted,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    mediaBadges.take(3).forEach { (label, color) ->
                        MediaLabel(text = label, color = color, scale = 0.85f)
                    }
                    if (activeAudioLabel.isNotBlank()) {
                        PlayerHudBadge("AUD: $activeAudioLabel")
                    }
                    PlayerHudBadge("SUB: $activeSubLabel", accent = !subtitlesOff)
                    if (partyId != null) {
                        PlayerHudBadge(
                            text = buildString {
                                append("PARTY")
                                if (partyHost) append(" · HOST")
                                if (partyMemberCount > 1) append(" · $partyMemberCount")
                            },
                            accent = true
                        )
                    }
                    PlayerHudBadge(wallClock)
                }
            }

            // Sleek low-profile bottom scrubber & transport dock
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PlayerHudBadge(if (isPlaying) "PLAYING" else "PAUSED", accent = !isPlaying)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = buildString {
                            append(formatTime(positionMs / 1000.0))
                            append(" / ")
                            append(if (durationMs > 0) formatTime(durationMs / 1000.0) else "—")
                        },
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.weight(1f))
                    if (durationMs > 0) {
                        val left = (durationMs - positionMs).coerceAtLeast(0)
                        Text(
                            text = "${formatTime(left / 1000.0)} left",
                            color = MediaHubColors.TextMuted,
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                ScrubBar(
                    positionMs = positionMs,
                    durationMs = durationMs,
                    previewMs = previewMs,
                    active = scrubActive,
                    focusRequester = scrubFocus,
                    onStep = onStep,
                    onFocus = onScrubFocus,
                    onBlur = onScrubBlur
                )
                PlayerControlBar(
                    subtitlesOff = subtitlesOff,
                    partyActive = partyId != null,
                    hasNext = hasNext,
                    pillsFocus = pillsFocus,
                    upFocus = scrubFocus,
                    onNext = onNext,
                    onSubtitles = onSubtitles,
                    onAudio = onAudio,
                    onMenu = onMenu
                )
            }
        }
    }
}

@Composable
private fun PlayerTheaterDeckHud(
    title: String,
    subtitleLine: String,
    mediaBadges: List<Pair<String, Color>>,
    activeAudioLabel: String,
    activeSubLabel: String,
    partyId: String?,
    partyHost: Boolean,
    partyMemberCount: Int,
    positionMs: Long,
    durationMs: Long,
    previewMs: Long?,
    scrubActive: Boolean,
    isPlaying: Boolean,
    subtitlesOff: Boolean,
    hasNext: Boolean,
    scrubFocus: FocusRequester,
    pillsFocus: FocusRequester,
    onStep: (Int, Long) -> Unit,
    onScrubFocus: () -> Unit,
    onScrubBlur: () -> Unit,
    onNext: () -> Unit,
    onSubtitles: () -> Unit,
    onAudio: () -> Unit,
    onMenu: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 34.dp, vertical = 20.dp)
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CinemaPanel(cornerRadius = TvDimens.Radius) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = title,
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Black),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 460.dp)
                    )
                    if (subtitleLine.isNotBlank()) {
                        PlayerHudBadge(subtitleLine)
                    }
                    mediaBadges.take(3).forEach { (label, color) ->
                        MediaLabel(text = label, color = color, scale = 0.85f)
                    }
                }
            }
            if (partyId != null) {
                PlayerHudBadge(
                    text = buildString {
                        append("WATCH PARTY")
                        if (partyHost) append(" · HOST")
                        if (partyMemberCount > 1) append(" · $partyMemberCount")
                    },
                    accent = true
                )
            }
        }

        CinemaPanel(
            cornerRadius = TvDimens.RadiusLarge,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = MediaHubColors.Accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (isPlaying) "Playing" else "Paused",
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(formatTime(positionMs / 1000.0))
                            append(" / ")
                            append(if (durationMs > 0) formatTime(durationMs / 1000.0) else "—")
                        },
                        color = MediaHubColors.TextMuted,
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.weight(1f))
                    if (activeAudioLabel.isNotBlank()) {
                        PlayerHudBadge("Audio: $activeAudioLabel")
                    }
                    PlayerHudBadge("Subtitles: $activeSubLabel", accent = !subtitlesOff)
                    if (durationMs > 0) {
                        val left = (durationMs - positionMs).coerceAtLeast(0)
                        PlayerHudBadge("${formatTime(left / 1000.0)} left")
                    }
                }

                ScrubBar(
                    positionMs = positionMs,
                    durationMs = durationMs,
                    previewMs = previewMs,
                    active = scrubActive,
                    focusRequester = scrubFocus,
                    onStep = onStep,
                    onFocus = onScrubFocus,
                    onBlur = onScrubBlur
                )

                PlayerControlBar(
                    subtitlesOff = subtitlesOff,
                    partyActive = partyId != null,
                    hasNext = hasNext,
                    pillsFocus = pillsFocus,
                    upFocus = scrubFocus,
                    onNext = onNext,
                    onSubtitles = onSubtitles,
                    onAudio = onAudio,
                    onMenu = onMenu
                )
            }
        }
    }
}

@Composable
private fun PlayerHudBadge(
    text: String,
    accent: Boolean = false,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(6.dp)
    Text(
        text = text,
        color = MediaHubColors.TextPrimary,
        style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp
        ),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(shape)
            .background(if (accent) MediaHubColors.Accent.copy(alpha = 0.28f) else MediaHubColors.Elevated)
            .border(
                1.dp,
                if (accent) MediaHubColors.Accent.copy(alpha = 0.7f) else MediaHubColors.Border,
                shape
            )
            .padding(horizontal = 8.dp, vertical = 4.dp)
    )
}

/**
 * The row of pills under the timeline.
 *
 * The transport itself is the timeline now: OK on the bar plays and pauses and
 * Left/Right seeks, so the panel below it carries only the things that cannot
 * be done from the picture — the next episode, the captions, the audio track,
 * the audio offset, the playback stats and the watch party.
 */
@Composable
private fun PlayerControlBar(
    subtitlesOff: Boolean,
    partyActive: Boolean,
    hasNext: Boolean,
    pillsFocus: FocusRequester,
    upFocus: FocusRequester? = null,
    onNext: () -> Unit,
    onSubtitles: () -> Unit,
    onAudio: () -> Unit,
    onMenu: () -> Unit
) {
    Row(
        modifier = Modifier
            .rememberRowContainer("player-pills")
            .fillMaxWidth()
            // The bottom of the two places: Down stays on the pills, Up returns
            // to the timeline. Nothing else in the controls takes focus.
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) {
                    false
                } else when (event.key) {
                    Key.DirectionDown -> true
                    Key.DirectionUp -> {
                        upFocus?.let { runCatching { it.requestFocus() } }
                        true
                    }
                    else -> false
                }
            },
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (hasNext) {
            SecondaryControl(
                icon = Icons.Rounded.SkipNext,
                label = "Next episode",
                focusRequester = pillsFocus,
                modifier = Modifier
                    .blockDpadEdges(left = true, down = true)
                    .rememberRowItem("player-pills", 0),
                onClick = onNext
            )
        }
        SecondaryControl(
            icon = Icons.Rounded.ClosedCaption,
            label = if (subtitlesOff) "Subtitles" else "Subtitles · On",
            active = !subtitlesOff,
            focusRequester = if (!hasNext) pillsFocus else null,
            modifier = Modifier
                .blockDpadEdges(left = !hasNext, down = true)
                .rememberRowItem("player-pills", 1),
            onClick = onSubtitles
        )
        SecondaryControl(
            icon = Icons.AutoMirrored.Rounded.VolumeUp,
            label = "Audio",
            modifier = Modifier
                .blockDpadEdges(down = true)
                .rememberRowItem("player-pills", 2),
            onClick = onAudio
        )
        SecondaryControl(
            icon = Icons.Rounded.Tune,
            label = if (partyActive) "Menu · Party" else "Menu",
            active = partyActive,
            modifier = Modifier
                .blockDpadEdges(right = true, down = true)
                .rememberRowItem("player-pills", 3),
            onClick = onMenu
        )
    }
}

/** Subtitles, Audio, Menu: quiet pills that step back from the transport. */
@Composable
private fun SecondaryControl(
    icon: ImageVector,
    label: String,
    active: Boolean = false,
    focusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val focusGate = LocalFocusGate.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(
                when {
                    focused -> MediaHubColors.FocusFill
                    active -> Color(0x2EFFFFFF)
                    else -> Color(0x1FFFFFFF)
                }
            )
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .focusProperties { canFocus = focusGate.value }
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown &&
                    (event.key == Key.DirectionCenter || event.key == Key.Enter)
                ) {
                    onClick()
                    true
                } else false
            }
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (focused) Color(0xFF07080C) else Color.White,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = label,
            color = if (focused) Color(0xFF07080C) else Color.White,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * The timeline. Not a progress indicator any more: it takes focus, steps 5 s a
 * press (15 s then 30 s while held) and shows the target in a bubble above the
 * playhead so the eyes never leave the track.
 */
@Composable
private fun ScrubBar(
    positionMs: Long,
    durationMs: Long,
    previewMs: Long?,
    active: Boolean,
    focusRequester: FocusRequester,
    onStep: (Int, Long) -> Unit,
    onFocus: () -> Unit,
    onBlur: () -> Unit
) {
    val shown = previewMs ?: positionMs
    val fraction = if (durationMs > 0) (shown.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    var focused by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .focusRequester(focusRequester)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus() else onBlur()
            }
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                // A held remote repeats KeyDown. The longer it is held, the
                // further each repeat moves, so crossing a long film is a few
                // seconds of holding rather than a hundred presses.
                val repeat = event.nativeKeyEvent.repeatCount
                val step = when {
                    repeat > 8 -> 30_000L
                    repeat > 3 -> 15_000L
                    else -> 5_000L
                }
                when (event.key) {
                    Key.DirectionLeft -> { onStep(-1, step); true }
                    Key.DirectionRight -> { onStep(1, step); true }
                    // The controls have exactly two places vertically: this
                    // timeline and the pills under it. Up from the top one
                    // stays here instead of walking into the title (by design).
                    Key.DirectionUp -> true
                    else -> false
                }
            }
    ) {
        val width = maxWidth
        // The bubble lives in the top of this box and the track sits under it,
        // so showing the target never pushes the page around.
        val lineY = 34.dp
        // Track
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(y = lineY)
                .fillMaxWidth()
                .height(if (active) 6.dp else 5.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color(0x4DFFFFFF))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(if (active) 6.dp else 5.dp)
                    .background(MediaHubColors.Accent)
            )
        }
        // Thumb and bubble only while the viewer is on the timeline.
        if (active) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = ((width - 12.dp) * fraction).coerceIn(0.dp, width - 12.dp), y = lineY - 3.dp)
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
            val bubbleWidth = 108.dp
            val bubbleX = ((width - bubbleWidth) * fraction).coerceIn(0.dp, width - bubbleWidth)
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = bubbleX)
                    .clip(RoundedCornerShape(7.dp))
                    .background(Color(0xE6000000))
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                val delta = shown - positionMs
                val sign = if (delta >= 0) "+" else "−"
                val deltaText = formatTime(kotlin.math.abs(delta) / 1000.0)
                Text(
                    text = buildString {
                        append(formatTime(shown / 1000.0))
                        if (previewMs != null && delta != 0L) append("   $sign$deltaText")
                    },
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum"
                    )
                )
            }
        }
    }
}

private fun collectTextTracks(tracks: Tracks): List<TextTrackOption> {    val result = mutableListOf<TextTrackOption>()
    tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }.forEach { group ->
        for (i in 0 until group.length) {
            if (!group.isTrackSupported(i)) continue
            val format = group.getTrackFormat(i)
            val label = format.label
                ?: format.language
                ?: "Track ${result.size + 1}"
            result += TextTrackOption(
                label = label,
                language = format.language ?: "",
                selected = group.isTrackSelected(i),
                group = group.mediaTrackGroup,
                index = i
            )
        }
    }
    return result
}

private fun collectAudioTracks(tracks: Tracks): List<AudioTrackOption> {
    val result = mutableListOf<AudioTrackOption>()
    tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }.forEach { group ->
        for (i in 0 until group.length) {
            if (!group.isTrackSupported(i)) continue
            val format = group.getTrackFormat(i)
            val label = format.label
                ?: listOfNotNull(format.language, format.codecs).joinToString(" · ").ifBlank { "Track ${result.size + 1}" }
            result += AudioTrackOption(
                label = label,
                selected = group.isTrackSelected(i),
                group = group.mediaTrackGroup,
                index = i
            )
        }
    }
    return result
}

private fun kotlinx.serialization.json.JsonPrimitive.contentOrNullSafe(): String? =
    if (this is kotlinx.serialization.json.JsonNull) null else content

/**
 * Audio against picture, in 10 ms steps, remembered for this exact title.
 *
 * Each adjustment rebuilds the player's audio sink and seeks back to the same
 * frame, so the change is audible immediately; the panel waits for a short
 * pause in presses so holding the button does not restart playback repeatedly.
 */
@Composable
private fun AudioDelayPanel(
    delayMs: Long,
    onChange: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    var draft by remember { mutableStateOf(delayMs) }
    // Presses move the draft instantly; the audible change follows once the
    // viewer stops pressing. 450 ms is long enough for a run of steps and short
    // enough to feel immediate.
    LaunchedEffect(draft) {
        if (draft == delayMs) return@LaunchedEffect
        delay(450)
        onChange(draft)
    }
    TvDialogShell(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                // As wide as its own content: one panel, one line, nothing
                // squashed and no empty half-box.
                .width(IntrinsicSize.Max)
                .clip(RoundedCornerShape(TvDimens.RadiusLarge))
                .background(MediaHubColors.Surface)
                .border(1.dp, MediaHubColors.Border, RoundedCornerShape(TvDimens.RadiusLarge))
                .padding(horizontal = 22.dp, vertical = 16.dp)
        ) {
            Text(
                text = "Audio sync",
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                text = "Move the sound until the lips match.",
                color = MediaHubColors.TextMuted,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1
            )
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.rememberRowContainer("audio-sync"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TvChip(
                    text = "−10 ms",
                    modifier = Modifier
                        .keepFullyVisibleOnFocus()
                        .focusRequester(firstFocus)
                        .rememberRowItem("audio-sync", 0),
                    onClick = { draft = (draft - 10L).coerceAtLeast(-500L) }
                )
                Text(
                    text = when {
                        draft == 0L -> "In sync"
                        draft > 0 -> "+${draft} ms later"
                        else -> "${draft} ms earlier"
                    },
                    color = if (draft == 0L) MediaHubColors.TextDim else MediaHubColors.Accent,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.width(140.dp)
                )
                TvChip(
                    text = "+10 ms",
                    modifier = Modifier
                        .keepFullyVisibleOnFocus()
                        .rememberRowItem("audio-sync", 1),
                    onClick = { draft = (draft + 10L).coerceAtMost(500L) }
                )
                if (draft != 0L) {
                    TvChip(
                        text = "Reset",
                        modifier = Modifier
                            .keepFullyVisibleOnFocus()
                            .rememberRowItem("audio-sync", 2),
                        onClick = { draft = 0L }
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            // A plain single-line chip instead of a tall primary button.
            TvChip(
                text = "Done",
                selected = true,
                onClick = {
                    if (draft != delayMs) onChange(draft)
                    onDismiss()
                }
            )
        }
    }
    RequestFocusOnAppear(firstFocus)
}

/**
 * Live playback facts for a file that is misbehaving: what is being decoded,
 * how big it is and whether frames are being dropped. Reads the player itself
 * rather than a cached report, so the numbers move while it is open.
 */
@Composable
private fun PlaybackStatsPanel(
    player: ExoPlayer?,
    durationMs: Long,
    positionMs: Long,
    onDismiss: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    var videoWidth by remember { mutableStateOf(0) }
    var videoHeight by remember { mutableStateOf(0) }
    var videoCodec by remember { mutableStateOf("") }
    var videoBitrate by remember { mutableStateOf(0) }
    var frameRate by remember { mutableStateOf(0f) }
    var droppedFrames by remember { mutableStateOf(0) }
    var renderedFrames by remember { mutableStateOf(0) }
    var audioCodec by remember { mutableStateOf("") }
    var audioChannels by remember { mutableStateOf(0) }
    var audioRate by remember { mutableStateOf(0) }
    var audioBitrate by remember { mutableStateOf(0) }

    LaunchedEffect(player) {
        if (player == null) return@LaunchedEffect
        while (true) {
            val video = player.videoFormat
            videoWidth = video?.width ?: 0
            videoHeight = video?.height ?: 0
            videoCodec = video?.codecs.orEmpty()
            videoBitrate = video?.bitrate ?: 0
            frameRate = video?.frameRate ?: 0f
            val counters = player.videoDecoderCounters
            droppedFrames = counters?.droppedBufferCount ?: 0
            renderedFrames = counters?.renderedOutputBufferCount ?: 0
            val audio = player.audioFormat
            audioCodec = audio?.codecs.orEmpty()
            audioChannels = audio?.channelCount ?: 0
            audioRate = audio?.sampleRate ?: 0
            audioBitrate = audio?.bitrate ?: 0
            delay(500)
        }
    }

    fun stat(label: String, value: String): List<Pair<String, String>> =
        if (value.isBlank()) emptyList() else listOf(label to value)

    val rows = buildList {
        addAll(stat("Picture", if (videoWidth > 0) "$videoWidth × $videoHeight" else "—"))
        addAll(stat("Video codec", videoCodec))
        addAll(stat("Frame rate", if (frameRate > 0f) String.format("%.3f fps", frameRate) else ""))
        addAll(stat("Video bitrate", if (videoBitrate > 0) "${videoBitrate / 1000} kbps" else ""))
        addAll(stat("Frames drawn", renderedFrames.toString()))
        addAll(stat("Frames dropped", droppedFrames.toString()))
        addAll(stat("Audio codec", audioCodec))
        addAll(stat("Channels", if (audioChannels > 0) audioChannels.toString() else ""))
        addAll(stat("Sample rate", if (audioRate > 0) "$audioRate Hz" else ""))
        addAll(stat("Audio bitrate", if (audioBitrate > 0) "${audioBitrate / 1000} kbps" else ""))
        addAll(stat("Runtime", if (durationMs > 0) formatTime(durationMs / 1000.0) else ""))
        addAll(stat("Playhead", formatTime(positionMs / 1000.0)))
    }

    TvDialogShell(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .widthIn(min = 560.dp, max = 720.dp)
                .clip(RoundedCornerShape(TvDimens.RadiusLarge))
                .background(MediaHubColors.Surface)
                .border(1.dp, MediaHubColors.Border, RoundedCornerShape(TvDimens.RadiusLarge))
                .padding(horizontal = 26.dp, vertical = 20.dp)
        ) {
            Text(
                text = "Playback stats",
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.headlineMedium
            )
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                rows.forEach { (label, value) ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = label,
                            color = MediaHubColors.TextMuted,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.width(200.dp)
                        )
                        Text(
                            text = value,
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFeatureSettings = "tnum"
                            )
                        )
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Row {
                TvButton(
                text = "Done",
                style = TvButtonStyle.Primary,
                focusRequester = firstFocus,
                onClick = onDismiss
            )
            }
        }
    }
    RequestFocusOnAppear(firstFocus)
}
