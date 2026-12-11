package local.mediahub.tv.intro

/**
 * Reads the server's loudness envelope.
 *
 * The envelope is RMS per 20 ms, 0..100, computed once by the media server. Any
 * intro that should move with its music reads it through here, so a new visual
 * family never has to decode audio on the TV.
 *
 * Pure: unit-tested in `IntroEnvelopeTest`.
 */
object IntroEnvelope {

    const val WINDOW_MS = 20

    /** Loudness at [elapsedMs] as 0..1, or 0 when there is no envelope. */
    fun levelAt(envelope: List<Int>, elapsedMs: Int): Float {
        if (envelope.isEmpty()) return 0f
        val index = (elapsedMs.coerceAtLeast(0) / WINDOW_MS)
            .coerceIn(0, envelope.lastIndex)
        return (envelope[index] / 100f).coerceIn(0f, 1f)
    }

    /** A smoothed level, so a visual does not flicker on every window. */
    fun smoothedLevelAt(
        envelope: List<Int>,
        elapsedMs: Int,
        windowMs: Int = 120
    ): Float {
        if (envelope.isEmpty()) return 0f
        val end = (elapsedMs.coerceAtLeast(0) / WINDOW_MS).coerceIn(0, envelope.lastIndex)
        // A 120 ms window is six samples, ending at `end`.
        val span = (windowMs / WINDOW_MS).coerceAtLeast(1)
        val start = (end - span + 1).coerceAtLeast(0)
        var total = 0
        for (i in start..end) total += envelope[i]
        val count = (end - start + 1).coerceAtLeast(1)
        return (total.toFloat() / count / 100f).coerceIn(0f, 1f)
    }
}