package local.mediahub.tv.ui

import local.mediahub.tv.intro.IntroTiming
import kotlin.math.PI
import kotlin.math.sin

/**
 * The pure timeline behind the launch intro.
 *
 * Everything the intro draws comes from one elapsed-milliseconds value, and that
 * derivation lives here — away from Compose — so it can be tested without an
 * Android runtime. [at] returns each layer's phase; the screen only turns those
 * numbers into pixels.
 *
 * The intro is built around whatever it is playing. A beat of quiet leads in, the
 * spark ignites exactly as the audio starts, the wordmark assembles over the
 * first part of it, the mark is held until the audio ends, and then it fades. So
 * a two-second chime and a ten-second piece both land their beats on the music
 * rather than on a fixed stopwatch.
 */
object IntroTimeline {

    /** A beat of quiet before the audio, so the screen is settled when it hits. */
    const val LEAD_MS = 900

    /** How long the assembled mark is held after the audio ends before it fades. */
    const val TAIL_MS = 1200

    /** The sting that ships inside the app, used when no track is available. */
    const val BUNDLED_TRACK_MS = 2600

    /** The exit fade. */
    const val EXIT_MS = 420

    fun totalMs(trackMs: Int, timing: IntroTiming = IntroTiming()): Int =
        timing.leadMs + trackMs.coerceAtLeast(timing.minTrackMs) + timing.tailMs

    /** Per-layer progress at a point in the intro, each in 0..1. */
    data class Phases(
        val glow: Float,
        val streaks: Float,
        val rings: Float,
        val burst: Float,
        val logo: Float,
        val wordmark: Float,
        val rule: Float,
        val exit: Float,
        val flash: Float
    )

    fun at(
        elapsedMs: Int,
        trackMs: Int,
        timing: IntroTiming = IntroTiming()
    ): Phases {
        val total = totalMs(trackMs, timing)
        val e = elapsedMs.coerceIn(0, total).toFloat()
        val audio = timing.leadMs.toFloat()
        val scale = (trackMs.toFloat() / timing.fullBuildMs).coerceAtMost(1f)

        return Phases(
            glow = easeOutCubic(seg(e, 0f, audio + 260f * scale)),
            streaks = seg(e, audio - 320f * scale, audio + 620f * scale),
            rings = seg(e, audio - 160f * scale, audio + 820f * scale),
            burst = seg(e, audio - 120f * scale, audio + 300f * scale),
            logo = seg(e, audio + 60f * scale, audio + 720f * scale),
            wordmark = seg(e, audio + 240f * scale, audio + 1180f * scale),
            rule = seg(e, audio + 620f * scale, audio + 1520f * scale),
            exit = seg(e, (total - timing.exitMs).toFloat(), total.toFloat()),
            flash = flash(e, audio)
        )
    }

    /** Progress of [t] through the window [a]..[b], clamped to 0..1. */
    fun seg(t: Float, a: Float, b: Float): Float =
        if (b <= a) 0f else ((t - a) / (b - a)).coerceIn(0f, 1f)

    fun easeOutCubic(x: Float): Float {
        val p = 1f - x
        return 1f - p * p * p
    }

    /** Eases past 1 and settles back, which is what gives the mark its pop. */
    fun backOut(x: Float): Float {
        val c1 = 1.70158f
        val c3 = c1 + 1f
        val p = x - 1f
        return 1f + c3 * p * p * p + c1 * p * p
    }

    fun lerp(a: Float, b: Float, x: Float): Float = a + (b - a) * x

    /**
     * The flash at the moment of ignition: a single narrow spike centred on the
     * audio starting, zero everywhere else. Drawn radially by the screen, so it
     * lands as a burst of light from the mark rather than a flat screen wash.
     */
    fun flash(t: Float, centre: Float, halfWidth: Float = 190f): Float {
        if (t < centre - halfWidth || t > centre + halfWidth) return 0f
        val x = (t - (centre - halfWidth)) / (2f * halfWidth)
        return sin(PI * x).toFloat() * 0.45f
    }
}
