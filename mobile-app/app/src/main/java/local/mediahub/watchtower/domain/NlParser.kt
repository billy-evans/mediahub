package local.mediahub.watchtower.domain

/**
 * A small, deterministic intent parser for the ops assistant. It works entirely
 * offline — no model, no key, no data leaves the device. Anything it cannot
 * classify is handed back as "unknown" with the raw text.
 */
enum class NlIntent {
    AI_STATUS, AGENTS, DOWNLOADS_STATUS, PAUSE_DOWNLOADS, RESUME_DOWNLOADS,
    STORAGE, WAREHOUSE, CREDIT, ALERTS, SERVICES, WHAT_CHANGED, PAUSE_HYDRATOR, UNKNOWN
}

object NlParser {

    private val rules: List<Pair<NlIntent, List<String>>> = listOf(
        NlIntent.PAUSE_HYDRATOR to listOf("pause hydrator", "pause the hydrator", "stop hydrator", "stop the hydrator", "pause backfill", "stop backfill", "pause the worker"),
        NlIntent.PAUSE_DOWNLOADS to listOf("pause downloads", "pause torrents", "pause all", "stop downloads", "pause the downloads"),
        NlIntent.RESUME_DOWNLOADS to listOf("resume downloads", "resume torrents", "resume all", "start downloads", "resume the downloads"),
        NlIntent.AI_STATUS to listOf("what is the ai doing", "is an ai running", "is ai running", "ai status", "what is the agent doing", "what's the ai doing", "what is running"),
        NlIntent.AGENTS to listOf("show agents", "list agents", "sessions", "which model", "what model"),
        NlIntent.DOWNLOADS_STATUS to listOf("downloads", "what is downloading", "download speed", "queue"),
        NlIntent.STORAGE to listOf("how much space", "space left", "disk", "storage", "free space", "capacity"),
        NlIntent.WAREHOUSE to listOf("warehouse", "hydration", "hydrated", "catalogue", "catalog", "eta"),
        NlIntent.CREDIT to listOf("credit", "credits", "spend", "how much have i spent", "balance", "openrouter"),
        NlIntent.ALERTS to listOf("alerts", "what is broken", "what's broken", "is anything broken", "is anything wrong", "incidents", "problems"),
        NlIntent.SERVICES to listOf("services", "is the server up", "is staging up", "what is running", "containers"),
        NlIntent.WHAT_CHANGED to listOf("what changed", "digest", "what happened", "summary of today")
    )

    fun classify(input: String): NlIntent {
        val t = input.lowercase().trim()
        if (t.isEmpty()) return NlIntent.UNKNOWN
        // Highest score by number of matched keywords, longest rule first for ties.
        var best: NlIntent = NlIntent.UNKNOWN
        var bestScore = 0
        for ((intent, phrases) in rules) {
            for (p in phrases) {
                if (t.contains(p)) {
                    val score = p.length
                    if (score > bestScore) { bestScore = score; best = intent }
                }
            }
        }
        return best
    }

    fun examples(): List<String> = listOf(
        "What is the AI doing?",
        "Is anything broken?",
        "How much space is left?",
        "How much credit is left?",
        "Pause downloads",
        "Resume downloads",
        "Pause the hydrator",
        "Show agents",
        "What changed today?"
    )
}
