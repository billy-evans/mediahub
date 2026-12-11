package local.mediahub.tv.intro

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Sound-reactive visuals are only as good as this lookup: an off-by-one here
 * makes a pulse land a beat late, which reads as broken rather than musical.
 */
class IntroEnvelopeTest {

    private val eps = 0.0001f

    @Test
    fun `an empty envelope is silent`() {
        assertEquals(0f, IntroEnvelope.levelAt(emptyList(), 500), eps)
        assertEquals(0f, IntroEnvelope.smoothedLevelAt(emptyList(), 500), eps)
    }

    @Test
    fun `the level follows the window`() {
        val envelope = listOf(0, 50, 100)
        assertEquals(0f, IntroEnvelope.levelAt(envelope, 0), eps)
        assertEquals(0.5f, IntroEnvelope.levelAt(envelope, 20), eps)
        assertEquals(1f, IntroEnvelope.levelAt(envelope, 40), eps)
    }

    @Test
    fun `times before the start use the first window`() {
        assertEquals(0.5f, IntroEnvelope.levelAt(listOf(50, 100), -300), eps)
    }

    @Test
    fun `times past the end hold the last window`() {
        assertEquals(1f, IntroEnvelope.levelAt(listOf(0, 100), 900_000), eps)
    }

    @Test
    fun `values outside the scale are clamped`() {
        assertEquals(1f, IntroEnvelope.levelAt(listOf(400), 0), eps)
        assertEquals(0f, IntroEnvelope.levelAt(listOf(-50), 0), eps)
    }

    @Test
    fun `the smoothed level averages recent windows`() {
        // 120 ms window = 6 windows; all silent then one loud.
        val envelope = List(10) { if (it == 9) 100 else 0 }
        val smoothed = IntroEnvelope.smoothedLevelAt(envelope, 180)
        assertEquals(1f / 6f, smoothed, 0.02f)
    }

    @Test
    fun `smoothing a flat envelope stays flat`() {
        val envelope = List(20) { 40 }
        assertEquals(0.4f, IntroEnvelope.smoothedLevelAt(envelope, 200), 0.001f)
    }
}