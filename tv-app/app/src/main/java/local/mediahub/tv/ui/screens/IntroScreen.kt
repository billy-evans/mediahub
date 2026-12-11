package local.mediahub.tv.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import local.mediahub.tv.data.MediaHubApi
import local.mediahub.tv.intro.IntroAudioSource
import local.mediahub.tv.intro.IntroCatalogue
import local.mediahub.tv.intro.IntroPlaylist
import local.mediahub.tv.intro.IntroSpec
import local.mediahub.tv.ui.IntroTimeline
import local.mediahub.tv.ui.IntroTracks
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * How long to wait for the tracks folder before falling back to the sting.
 *
 * The list and the download together are a few hundred kB over the LAN, so this
 * is generous for a healthy server and short enough that a launch against a dead
 * one still starts promptly. The intro's own lead-in covers the wait: the first
 * frames are a dark screen either way.
 */
private const val RESOLVE_TIMEOUT_MS = 2200L

/**
 * Extra time after the expected end before the intro force-finishes.
 *
 * The intro can no longer be skipped, so the only way it could trap the app is
 * if its own completion never ran. This is the last line of defence: generous
 * enough to never fire in normal use, short enough to be invisible if it does.
 */
private const val SAFETY_TIMEOUT_MS = 2500L

/**
 * The cold-start intro, drawn from whichever [IntroSpec] the viewer chose.
 *
 * The spec is data — colours, counts, wordmark, pacing and which sound to use —
 * so adding an intro means adding a spec, not touching playback. Anything
 * unknown or broken is played as [IntroCatalogue.Classic], and the sound falls
 * back to the bundled sting, so the app always has both.
 *
 * It is a greeting, never a gate: the app is already loading underneath, the
 * intro ends on its own timeline, and [onFinished] is called exactly once.
 * Keys are swallowed while it plays, so the screen behind cannot act on them,
 * but nothing dismisses the intro early. A safety timeout guarantees the app is
 * released even if the animation clock or the audio never cooperate.
 */
@Composable
fun IntroScreen(
    hub: MediaHubApi,
    onFinished: () -> Unit,
    spec: IntroSpec = IntroCatalogue.default
) {
    val context = LocalContext.current
    // A playlist row can bring its own visuals for this launch, so the spec is
    // state: it starts as the app's choice and is replaced once the track (and
    // therefore its row) is known.
    var active by remember(spec.id) { mutableStateOf(spec) }
    val visuals = active.visuals
    val timing = active.timing

    // Elapsed milliseconds rather than progress: the intro is built around the
    // length of whatever it is playing, which is not known until the server
    // answers (or until we decide not to ask).
    val elapsed = remember { Animatable(0f) }
    val focus = remember { FocusRequester() }
    var trackMs by remember { mutableIntStateOf(timing.bundledTrackMs) }

    // `onFinished` must run exactly once, whichever path gets there first: the
    // timeline finishing, or the safety timeout below.
    var finished by remember { mutableStateOf(false) }
    val currentOnFinished by rememberUpdatedState(onFinished)

    fun finish() {
        if (finished) return
        finished = true
        currentOnFinished()
    }

    LaunchedEffect(spec.id) {
        // The playlist is the authority on the sound, so it is always worth
        // asking for — the app's own choice only decides the visuals. This used
        // to be skipped unless the chosen spec asked for the server folder,
        // which meant the editor's audio dropdown did nothing for any visual
        // that shipped its own bundled sting.
        val resolved = withTimeoutOrNull(RESOLVE_TIMEOUT_MS) {
            IntroTracks.resolve(context, hub, fallbackSpec = spec)
        }

        // A row that applies means the server file is the sound; with no row,
        // the spec's own source stands.
        val source = IntroPlaylist.audioSourceFor(resolved?.entry, spec)
        // The file actually played, or null when the spec's own sound is used.
        val playable = if (source is IntroAudioSource.ServerFolder) resolved else null

        trackMs = playable?.durationMs?.coerceAtLeast(timing.minTrackMs)
            ?: timing.bundledTrackMs

        if (resolved?.spec != null) active = resolved.spec

        IntroSound.play(
            context = context,
            source = source,
            volume = if (playable != null && playable.volume >= 0f) {
                playable.volume
            } else {
                active.audio.volume
            },
            serverFile = playable?.file
        )

        val total = IntroTimeline.totalMs(trackMs, active.timing)

        // Belt and braces: if the frame clock stalls or the audio wedges, the
        // app still gets control back. Normal completion is the animateTo below.
        val guard = launch {
            delay(total + SAFETY_TIMEOUT_MS)
            finish()
        }

        runCatching {
            elapsed.animateTo(total.toFloat(), tween(total, easing = LinearEasing))
        }
        guard.cancel()
        finish()
    }

    RequestFocusOnAppear(focus)

    val phases = IntroTimeline.at(elapsed.value.toInt(), trackMs, active.timing)
    val backdrop = parseColor(visuals.backdrop, Color(0xFF07080C))
    val accent = parseColor(visuals.accent, MediaHubColorsAccent)
    val highlight = parseColor(visuals.highlight, Color.White)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backdrop)
            .focusRequester(focus)
            .focusable()
            .onPreviewKeyEvent {
                // Swallow every key so the screen behind cannot react, but
                // never dismiss: the intro always runs its full timeline.
                true
            }
            .graphicsLayer { alpha = 1f - phases.exit },
        contentAlignment = Alignment.Center
    ) {
        // The bloom that grows behind the mark.
        if (visuals.showGlow) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                accent.copy(alpha = 0.26f * phases.glow),
                                Color.Transparent
                            ),
                            radius = 820f
                        )
                    )
            )
        }

        Canvas(Modifier.fillMaxSize()) {
            if (visuals.showStreaks) {
                drawStreaks(phases.streaks, visuals.streakCount)
            }
            if (visuals.showBurst) {
                drawBurst(phases.burst, visuals.burstRays, accent)
            }
            if (visuals.showRings) {
                drawRings(phases.rings, visuals.ringCount, accent)
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (visuals.showLogo) {
                LogoMark(
                    phase = phases.logo,
                    accent = accent,
                    highlight = highlight,
                    sizeDp = visuals.logoSizeDp,
                    scale = visuals.logoScale
                )
            }
            if (visuals.hasWordmark) {
                Spacer(Modifier.height(28.dp))
                Wordmark(
                    phase = phases.wordmark,
                    word = visuals.wordmark,
                    sizeSp = visuals.wordmarkSizeSp,
                    gapDp = visuals.letterGapDp
                )
            }
            if (visuals.showRule) {
                Spacer(Modifier.height(14.dp))
                AccentRule(phases.rule, accent, visuals.ruleWidthDp)
            }
        }

        // The burst of light at the instant the mark ignites. Radial, so the
        // punch lands on the mark and the edges stay black.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            highlight.copy(alpha = phases.flash),
                            Color.Transparent
                        ),
                        radius = 560f
                    )
                )
        )
    }
}

/** The accent used when a spec's colour cannot be parsed. */
private val MediaHubColorsAccent = Color(0xFFE50914)

private fun parseColor(value: String, fallback: Color): Color =
    runCatching { Color(android.graphics.Color.parseColor(value)) }.getOrDefault(fallback)

@Composable
private fun LogoMark(
    phase: Float,
    accent: Color,
    highlight: Color,
    sizeDp: Float,
    scale: Float
) {
    if (phase <= 0f) return
    val pop = IntroTimeline.lerp(0.60f, 1f, IntroTimeline.backOut(phase)) * scale
    val cooled = IntroTimeline.easeOutCubic(IntroTimeline.seg(phase, 0.12f, 1f))
    val tint = lerp(highlight, accent, cooled)
    val halo = 0.30f + 0.35f * (1f - phase)

    Box(contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size((sizeDp * 2.32f).dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.30f * halo),
                            Color.Transparent
                        )
                    )
                )
        )
        Icon(
            imageVector = Icons.Rounded.PlayArrow,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .size(sizeDp.dp)
                .graphicsLayer {
                    scaleX = pop
                    scaleY = pop
                }
        )
    }
}

/**
 * The wordmark, revealed a letter at a time. Each glyph starts spread out from
 * the centre and converges into place, so the word assembles rather than just
 * fading.
 */
@Composable
private fun Wordmark(phase: Float, word: String, sizeSp: Float, gapDp: Float) {
    if (phase <= 0f) return
    val letters = word.toList()
    val middle = (letters.size - 1) / 2f

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(gapDp.dp)
    ) {
        letters.forEachIndexed { index, letter ->
            val lp = IntroTimeline.seg(phase * 1.35f, index * 0.055f, index * 0.055f + 0.65f)
            val spread = (index - middle) * 48f * (1f - lp)
            Text(
                text = letter.toString(),
                color = Color.White,
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontWeight = FontWeight.Black,
                    fontSize = sizeSp.sp
                ),
                modifier = Modifier.graphicsLayer {
                    alpha = lp
                    translationX = spread
                    translationY = (1f - lp) * 24f
                }
            )
        }
    }
}

@Composable
private fun AccentRule(phase: Float, accent: Color, widthDp: Float) {
    if (phase <= 0f) return
    Box(
        modifier = Modifier
            .width((IntroTimeline.easeOutCubic(phase) * widthDp).dp)
            .height(3.dp)
            .background(
                Brush.horizontalGradient(listOf(Color.Transparent, accent, Color.Transparent))
            )
    )
}

/** Thin speed lines sweeping across, sold as motion before the hit. */
private fun DrawScope.drawStreaks(phase: Float, count: Int) {
    if (phase <= 0f || phase >= 1f || count <= 0) return
    val width = size.width
    val fade = sin(PI * phase).toFloat()
    val base = 1.6.dp.toPx()

    for (i in 0 until count) {
        val seed = ((i * 37) % 100) / 100f
        val y = (i + 0.5f) / count * size.height + (seed - 0.5f) * 26f
        val length = width * (0.10f + 0.18f * seed)
        val x = -length + phase * (width * 1.5f) + seed * width * 0.22f
        val alpha = fade * (0.05f + 0.16f * seed)
        drawLine(
            color = Color.White.copy(alpha = alpha),
            start = Offset(x, y),
            end = Offset(x + length, y - length * 0.16f),
            strokeWidth = base * (0.6f + seed)
        )
    }
}

/** A short radial burst, as if the mark threw light outward when it lit. */
private fun DrawScope.drawBurst(phase: Float, rays: Int, accent: Color) {
    if (phase <= 0f || phase >= 1f || rays <= 0) return
    val cx = size.width / 2f
    val cy = size.height / 2f
    val fade = sin(PI * phase).toFloat()
    val inner = 72f + 92f * phase
    val outer = inner + size.minDimension * 0.34f * IntroTimeline.easeOutCubic(phase)

    for (i in 0 until rays) {
        val angle = (i / rays.toFloat()) * 2f * PI.toFloat()
        val dx = cos(angle)
        val dy = sin(angle)
        drawLine(
            color = accent.copy(alpha = fade * 0.28f),
            start = Offset(cx + dx * inner, cy + dy * inner),
            end = Offset(cx + dx * outer, cy + dy * outer),
            strokeWidth = 2f
        )
    }
}

/** Two expanding shockwave rings that trail the burst. */
private fun DrawScope.drawRings(phase: Float, count: Int, accent: Color) {
    if (phase <= 0f || phase >= 1f || count <= 0) return
    val maxRadius = size.minDimension * 0.52f

    for (k in 0 until count) {
        val ph = IntroTimeline.seg(phase, k * 0.22f, 1f)
        if (ph <= 0f || ph >= 1f) continue
        drawCircle(
            color = accent.copy(alpha = (1f - ph) * 0.45f),
            radius = IntroTimeline.easeOutCubic(ph) * maxRadius,
            style = Stroke(width = 2f + 7f * (1f - ph))
        )
    }
}