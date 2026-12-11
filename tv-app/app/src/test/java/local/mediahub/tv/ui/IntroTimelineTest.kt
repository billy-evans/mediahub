package local.mediahub.tv.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import local.mediahub.tv.intro.IntroTiming

/**
 * The intro is one animation driven entirely by [IntroTimeline]. If a beat is
 * wrong the result is a mark that never lights up, a wordmark that never lands,
 * or a flash stuck on screen — none of which a screenshot during development
 * reliably catches. So the arithmetic is pinned here instead.
 *
 * The timeline is anchored to the audio it is playing, so these tests check the
 * beats land on the music for a short chime, the bundled sting, and a long piece
 * alike.
 */
class IntroTimelineTest {

    private val eps = 0.0001f
    private val bundled = IntroTimeline.BUNDLED_TRACK_MS

    @Test
    fun `seg interpolates and clamps`() {
        assertEquals(0f, IntroTimeline.seg(0f, 20f, 60f), eps)
        assertEquals(0.5f, IntroTimeline.seg(40f, 20f, 60f), eps)
        assertEquals(1f, IntroTimeline.seg(100f, 20f, 60f), eps)
        assertEquals(0f, IntroTimeline.seg(10f, 20f, 60f), eps)
        assertEquals(0f, IntroTimeline.seg(-5f, 20f, 60f), eps)
    }

    @Test
    fun `an empty or inverted window is flat`() {
        assertEquals(0f, IntroTimeline.seg(50f, 60f, 20f), eps)
        assertEquals(0f, IntroTimeline.seg(50f, 40f, 40f), eps)
    }

    @Test
    fun `the total is a lead, the track, and a tail`() {
        assertEquals(2000, IntroTimeline.totalMs(2000) - IntroTimeline.LEAD_MS - IntroTimeline.TAIL_MS)
        assertEquals(IntroTimeline.LEAD_MS + 200 + IntroTimeline.TAIL_MS, IntroTimeline.totalMs(0))
    }

    @Test
    fun `a custom timing moves the total`() {
        val slow = IntroTiming(leadMs = 2000, tailMs = 300, exitMs = 100)
        assertEquals(2000 + 2600 + 300, IntroTimeline.totalMs(2600, slow))
        assertEquals(IntroTimeline.LEAD_MS + 2600 + IntroTimeline.TAIL_MS, IntroTimeline.totalMs(2600))
    }

    @Test
    fun `a custom timing still ends fully revealed`() {
        val timing = IntroTiming(leadMs = 300, tailMs = 500, exitMs = 200)
        val end = IntroTimeline.at(IntroTimeline.totalMs(1800, timing), 1800, timing)
        assertEquals(1f, end.glow, eps)
        assertEquals(1f, end.logo, eps)
        assertEquals(1f, end.exit, eps)
        assertEquals(0f, end.flash, eps)
    }

    @Test
    fun `a very short track is clamped to a sane minimum`() {
        val timing = IntroTiming(minTrackMs = 400)
        assertEquals(
            timing.leadMs + 400 + timing.tailMs,
            IntroTimeline.totalMs(0, timing)
        )
    }

    @Test
    fun `the intro starts dark and silent of light`() {
        val start = IntroTimeline.at(0, bundled)
        assertEquals(0f, start.glow, eps)
        assertEquals(0f, start.logo, eps)
        assertEquals(0f, start.wordmark, eps)
        assertEquals(0f, start.exit, eps)
        assertEquals(0f, start.flash, eps)
    }

    @Test
    fun `the intro ends fully revealed with the flash gone`() {
        val end = IntroTimeline.at(IntroTimeline.totalMs(bundled), bundled)
        assertEquals(1f, end.glow, eps)
        assertEquals(1f, end.logo, eps)
        assertEquals(1f, end.wordmark, eps)
        assertEquals(1f, end.rule, eps)
        assertEquals(1f, end.exit, eps)
        assertEquals(0f, end.flash, eps)
    }

    @Test
    fun `out-of-range elapsed is clamped to the ends`() {
        assertEquals(IntroTimeline.at(0, bundled), IntroTimeline.at(-500, bundled))
        assertEquals(
            IntroTimeline.at(IntroTimeline.totalMs(bundled), bundled),
            IntroTimeline.at(999_999, bundled)
        )
    }

    @Test
    fun `the spark ignites exactly as the audio starts`() {
        // The burst is the visible ignition, and it must be mid-flight at the
        // moment the first sample plays or the whole thing feels dubbed.
        val atAudioStart = IntroTimeline.at(IntroTimeline.LEAD_MS, bundled)
        assertTrue("the burst should be under way", atAudioStart.burst > 0.2f)
        assertTrue("but not finished", atAudioStart.burst < 1f)
        assertEquals("the flash peaks on the hit", 0.45f, atAudioStart.flash, eps)
    }

    @Test
    fun `the wordmark has landed before the audio ends`() {
        // However long the track is, the mark must be assembled and held while
        // the music is still playing, never assembled into the fade-out.
        for (trackMs in listOf(400, 900, 1500, 2600, 5000, 10_000)) {
            val audioEnds = IntroTimeline.LEAD_MS + trackMs
            val wordmarkDone = IntroTimeline.at(audioEnds, trackMs).wordmark
            assertEquals("wordmark should be up by the end of a ${trackMs}ms track", 1f, wordmarkDone, eps)
        }
    }

    @Test
    fun `a longer track simply holds the finished mark for longer`() {
        val short = IntroTimeline.at(IntroTimeline.LEAD_MS + 2600, 2600)
        val long = IntroTimeline.at(IntroTimeline.LEAD_MS + 2600, 8000)
        assertEquals(1f, short.rule, eps)
        assertEquals(1f, long.rule, eps)
        // Neither has begun to fade yet: the exit is measured from the end.
        assertEquals(0f, short.exit, eps)
        assertEquals(0f, long.exit, eps)
    }

    @Test
    fun `a very short track still fits its build before the exit`() {
        val trackMs = 350
        val total = IntroTimeline.totalMs(trackMs)
        val audioEnds = IntroTimeline.LEAD_MS + trackMs
        val ruleDone = IntroTimeline.at(audioEnds, trackMs).rule
        assertEquals(1f, ruleDone, eps)
        assertTrue("the exit must not have started", IntroTimeline.at(audioEnds, trackMs).exit == 0f)
        assertEquals(1f, IntroTimeline.at(total, trackMs).exit, eps)
    }

    @Test
    fun `the exit fade begins exactly at the end window`() {
        val total = IntroTimeline.totalMs(bundled)
        val before = total - IntroTimeline.EXIT_MS - 10
        assertEquals(0f, IntroTimeline.at(before, bundled).exit, eps)
        assertTrue(IntroTimeline.at(before + 20, bundled).exit > 0f)
    }

    @Test
    fun `the layers only move forward`() {
        val layers = listOf<(IntroTimeline.Phases) -> Float>(
            { it.glow }, { it.streaks }, { it.rings }, { it.burst },
            { it.logo }, { it.wordmark }, { it.rule }, { it.exit }
        )
        val total = IntroTimeline.totalMs(bundled)
        var previous = IntroTimeline.at(0, bundled)
        var elapsed = 0
        while (elapsed <= total) {
            val current = IntroTimeline.at(elapsed, bundled)
            layers.forEach { read ->
                assertTrue(
                    "layer went backwards at ${elapsed}ms",
                    read(current) + eps >= read(previous)
                )
            }
            previous = current
            elapsed += 10
        }
    }

    @Test
    fun `the flash is a single bounded spike at the ignition`() {
        assertEquals(0f, IntroTimeline.flash(0f, IntroTimeline.LEAD_MS.toFloat()), eps)
        assertEquals(0f, IntroTimeline.flash(IntroTimeline.LEAD_MS - 400f, IntroTimeline.LEAD_MS.toFloat()), eps)
        assertEquals(0f, IntroTimeline.flash(IntroTimeline.LEAD_MS + 400f, IntroTimeline.LEAD_MS.toFloat()), eps)

        var elapsed = 0
        while (elapsed <= IntroTimeline.totalMs(bundled)) {
            val v = IntroTimeline.at(elapsed, bundled).flash
            assertTrue("flash out of range at ${elapsed}ms: $v", v in 0f..(0.45f + eps))
            elapsed += 5
        }
    }

    @Test
    fun `backOut overshoots then settles`() {
        assertEquals(0f, IntroTimeline.backOut(0f), eps)
        assertEquals(1f, IntroTimeline.backOut(1f), eps)
        assertTrue("expected an overshoot", IntroTimeline.backOut(0.6f) > 1f)
    }

    @Test
    fun `easeOutCubic is pinned at both ends`() {
        assertEquals(0f, IntroTimeline.easeOutCubic(0f), eps)
        assertEquals(1f, IntroTimeline.easeOutCubic(1f), eps)
        assertEquals(0.875f, IntroTimeline.easeOutCubic(0.5f), eps)
    }
}
