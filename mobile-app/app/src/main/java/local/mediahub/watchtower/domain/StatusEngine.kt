package local.mediahub.watchtower.domain

/** The stable AI state machine, shared by the app (offline) and the server. */
enum class AiState { WORKING, WAITING, IDLE, STALLED, FAILED, UNKNOWN;

    val label: String
        get() = when (this) {
            WORKING -> "Working"; WAITING -> "Waiting"; IDLE -> "Idle"
            STALLED -> "Stalled"; FAILED -> "Failed"; UNKNOWN -> "Unknown"
        }

    companion object {
        fun from(s: String?): AiState = when (s?.lowercase()) {
            "working" -> WORKING; "waiting" -> WAITING; "idle" -> IDLE
            "stalled" -> STALLED; "failed" -> FAILED; else -> UNKNOWN
        }
    }
}

data class StateVerdict(val state: AiState, val reason: String)

/**
 * Derives the state from a session's timestamps and last activity. Identical
 * rules to the server's `lib/mobile.js`, so an offline app agrees with it.
 */
object StatusEngine {
    const val WORKING_MS = 90_000L
    const val STALL_MS = 5 * 60_000L
    const val STALL_TOOL_MS = 10 * 60_000L
    const val WAITING_MS = 10 * 60_000L

    fun derive(
        lastActivityAt: Long?,
        timeBusy: Long?,
        timeIdle: Long?,
        outcome: String?,
        runningTool: String?,
        lastToolError: Boolean,
        nextAutomationInSec: Long?,
        now: Long = System.currentTimeMillis()
    ): StateVerdict {
        val since = now - (lastActivityAt ?: 0L)
        val busy = (timeBusy ?: 0L) > (timeIdle ?: 0L)
        if (runningTool != null) {
            return if (since > STALL_TOOL_MS) StateVerdict(AiState.STALLED, "tool $runningTool running, no activity for ${Fmt.duration(since / 1000)}")
            else StateVerdict(AiState.WORKING, "tool $runningTool running")
        }
        if (busy) {
            return if (since > STALL_MS) StateVerdict(AiState.STALLED, "no activity for ${Fmt.duration(since / 1000)}")
            else StateVerdict(AiState.WORKING, "active ${Fmt.duration(since / 1000)} ago")
        }
        if (outcome == "failed" && since < 30 * 60_000L) return StateVerdict(AiState.FAILED, "last run failed")
        if (lastToolError && since < 10 * 60_000L) return StateVerdict(AiState.FAILED, "last tool errored")
        if (nextAutomationInSec != null && nextAutomationInSec in 0..(WAITING_MS / 1000)) {
            return StateVerdict(AiState.WAITING, "next run in ${Fmt.duration(nextAutomationInSec)}")
        }
        return StateVerdict(AiState.IDLE, if (timeIdle != null) "finished ${Fmt.duration(since / 1000)} ago" else "idle")
    }
}

/**
 * Hysteresis: a state only replaces the previous one once it has held for two
 * consecutive samples, so a two-second gap cannot flicker the hero card.
 */
class StateHysteresis(private val requiredTicks: Int = 2) {
    private val counts = mutableMapOf<String, Pair<AiState, Int>>()

    fun settle(key: String, candidate: AiState): AiState {
        val (current, count) = counts[key] ?: (candidate to requiredTicks)
        if (current == candidate) { counts[key] = candidate to requiredTicks; return candidate }
        val next = count - 1
        return if (next <= 0) { counts[key] = candidate to requiredTicks; candidate }
        else { counts[key] = current to next; current }
    }
}
