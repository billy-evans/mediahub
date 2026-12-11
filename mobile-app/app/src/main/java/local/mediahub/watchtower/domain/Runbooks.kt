package local.mediahub.watchtower.domain

/** Short, practical "if X, do Y" pages attached to alerts and services. */
object Runbooks {
    private val pages = mapOf(
        "ai-stalled" to
            "A session claims to be busy but has produced nothing for a while.\n\n1. Open the agent and look at the last tool and how long it has run.\n2. If it is a long shell command, wait — but watch the elapsed time.\n3. If it is genuinely stuck, the session can be interrupted from the OpenCode side.\n4. Watchtower never writes to the OpenCode database, so this is read-only here.",
        "ai-failed" to
            "A session ended with a failed or interrupted outcome.\n\n1. Open the agent and read the last step.\n2. Check the Log explorer for the matching service.\n3. If the failure was transient (network, 429), the automation will retry.\n4. If it repeats, look at the prompt summary for a blocked dependency.",
        "automation-failed" to
            "A scheduled agent run recorded an error.\n\n1. Open the automation and read the last output.\n2. Open its target session for the failing step.\n3. Automations retry; check the failure count for a pattern.\n4. Pausing is done from OpenCode, not here.",
        "credit-low" to
            "OpenRouter credit is running out.\n\n1. Open Spend for the per-account breakdown.\n2. Top models show where the spend is going.\n3. Top up the account, or lower the hydrator rate to reduce usage.",
        "disk-full" to
            "A drive is above 90% used.\n\n1. Open Storage for the forecast and the biggest folders.\n2. Delete completed torrents you no longer need (Downloads).\n3. Permanent torrents are excluded from cleanup by design.",
        "cpu-high" to
            "CPU load is sustained above 90%.\n\n1. Open Services to see what is busy.\n2. PostgreSQL and a Gradle build together will saturate this box.\n3. Pause the hydrator if the load is not wanted right now.",
        "warehouse-stopped" to
            "The metadata warehouse import is not running.\n\n1. Open Warehouse and check the phase.\n2. If it is paused, resume it.\n3. If it is stopped after finishing, this is normal — check the percentage.",
        "service-down" to
            "A service is not running.\n\n1. Open Services and find the unit.\n2. Read its last log lines.\n3. Restart it if it is in the safe allow-list (staging and the dashboard are).\n4. Production and shared containers are restarted deliberately, by hand."
    )

    fun forAlert(id: String): String = pages[id] ?: pages.entries.firstOrNull { id.contains(it.key) }?.value
        ?: "No specific runbook. Check the component's screen and the Log explorer."

    fun all(): List<Pair<String, String>> = pages.entries.map { it.key to it.value }
}
