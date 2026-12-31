package local.mediahub.tv.core

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackSpeedPolicyTest {

    @Test
    fun `clamp bounds values to 0_75-2_0 and defaults invalid floats`() {
        assertEquals(0.75f, PlaybackSpeedPolicy.clamp(0.25f), 0.001f)
        assertEquals(0.75f, PlaybackSpeedPolicy.clamp(0.75f), 0.001f)
        assertEquals(1.25f, PlaybackSpeedPolicy.clamp(1.25f), 0.001f)
        assertEquals(2.0f, PlaybackSpeedPolicy.clamp(2.0f), 0.001f)
        assertEquals(2.0f, PlaybackSpeedPolicy.clamp(4.0f), 0.001f)
        assertEquals(1.0f, PlaybackSpeedPolicy.clamp(Float.NaN), 0.001f)
        assertEquals(1.0f, PlaybackSpeedPolicy.clamp(Float.POSITIVE_INFINITY), 0.001f)
    }

    @Test
    fun `parse handles null, blank, malformed, valid, and out-of-range strings`() {
        assertEquals(1.0f, PlaybackSpeedPolicy.parse(null), 0.001f)
        assertEquals(1.0f, PlaybackSpeedPolicy.parse("   "), 0.001f)
        assertEquals(1.0f, PlaybackSpeedPolicy.parse("fast"), 0.001f)
        assertEquals(1.5f, PlaybackSpeedPolicy.parse("1.5"), 0.001f)
        assertEquals(0.75f, PlaybackSpeedPolicy.parse("0.1"), 0.001f)
        assertEquals(2.0f, PlaybackSpeedPolicy.parse("3.5"), 0.001f)
    }

    @Test
    fun `nextStep cycles cleanly through standard speeds`() {
        assertEquals(1.25f, PlaybackSpeedPolicy.nextStep(1.0f), 0.001f)
        assertEquals(1.5f, PlaybackSpeedPolicy.nextStep(1.25f), 0.001f)
        assertEquals(2.0f, PlaybackSpeedPolicy.nextStep(1.5f), 0.001f)
        assertEquals(0.75f, PlaybackSpeedPolicy.nextStep(2.0f), 0.001f)
        assertEquals(1.0f, PlaybackSpeedPolicy.nextStep(0.75f), 0.001f)
        // Unknown speed falls back to normal index (1.0f) -> 1.25f
        assertEquals(1.25f, PlaybackSpeedPolicy.nextStep(1.13f), 0.001f)
    }
}
