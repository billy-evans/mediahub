package local.mediahub.tv.ui

/**
 * When to greet the viewer with the welcome-back boot screen, and how to say
 * how long it has been.
 *
 * Kept pure so the decision can be tested without an Android runtime — the
 * same reason [ResumePolicy] lives here rather than in the screen.
 */
object WelcomePolicy {

    /**
     * How long the app must go unused before the welcome screen appears. Six
     * hours covers "the next morning" while leaving a quick input switch or a
     * cup of tea uninterrupted.
     */
    const val WELCOME_AFTER_MS = 6L * 60L * 60L * 1000L

    /**
     * True when there is a previous launch and at least [thresholdMs] has
     * passed since it.
     *
     * A first run (no stored timestamp) never welcomes: "Welcome back" would
     * be wrong for someone who has never been here. A clock that moved
     * backwards also never welcomes, so a timezone or NTP correction cannot
     * produce a spurious greeting.
     */
    fun shouldWelcome(
        previousOpenMs: Long,
        nowMs: Long,
        thresholdMs: Long = WELCOME_AFTER_MS
    ): Boolean {
        if (previousOpenMs <= 0L) return false
        val elapsed = nowMs - previousOpenMs
        return elapsed >= thresholdMs
    }

    /** "It's been 3 days." from the previous launch time, or "" when unknown. */
    fun timeSince(previousMs: Long, nowMs: Long): String {
        if (previousMs <= 0L) return ""
        val elapsed = (nowMs - previousMs).coerceAtLeast(0L)
        val minutes = elapsed / 60_000L
        return when {
            minutes >= 24 * 60 -> {
                val days = minutes / (24 * 60)
                if (days == 1L) "It's been a day." else "It's been $days days."
            }
            minutes >= 120 -> "It's been ${minutes / 60} hours."
            minutes >= 60 -> "It's been an hour."
            minutes >= 2 -> "It's been $minutes minutes."
            else -> "It's been a moment."
        }
    }
}
