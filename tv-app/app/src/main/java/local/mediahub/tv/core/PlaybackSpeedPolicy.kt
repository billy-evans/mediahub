package local.mediahub.tv.core

import kotlin.math.abs

/**
 * Pure clamping, parsing, and step-cycling policy for persistent TV player
 * playback speed (`0.75x`–`2.0x`, default `1.0x`).
 */
object PlaybackSpeedPolicy {
    const val DEFAULT_SPEED = 1.0f
    const val MIN_SPEED = 0.75f
    const val MAX_SPEED = 2.0f
    val STEPS: List<Float> = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

    fun clamp(raw: Float): Float {
        if (raw.isNaN() || raw.isInfinite()) return DEFAULT_SPEED
        return raw.coerceIn(MIN_SPEED, MAX_SPEED)
    }

    fun parse(raw: String?): Float =
        raw?.trim()?.toFloatOrNull()?.let { clamp(it) } ?: DEFAULT_SPEED

    fun nextStep(current: Float): Float {
        val clamped = clamp(current)
        val curIdx = STEPS.indexOfFirst { abs(it - clamped) < 0.01f }.let { if (it >= 0) it else 1 }
        return STEPS[(curIdx + 1) % STEPS.size]
    }
}
