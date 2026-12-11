package local.mediahub.watchtower.domain

/**
 * Client-side redaction — the last line of defence. The server already redacts,
 * but the app must never render a credential even if one slips through (or a
 * user pastes one into the search box).
 */
object Redactor {
    private const val MASK = "••••"
    private val patterns = listOf(
        // Authorization headers first: masking the whole credential is safer
        // than letting the key patterns leave a head/tail behind.
        Regex("\\b(Bearer|Basic)\\s+[A-Za-z0-9._~+/-]{8,}=*"),
        Regex("sk-or-(?:v1-|mg-)?[A-Za-z0-9_-]{8,}"),
        Regex("\\bsk-[A-Za-z0-9_-]{12,}"),
        Regex("\\b(ghp|gho|ghu|ghs|ghr)_[A-Za-z0-9]{20,}"),
        Regex("\\bgithub_pat_[A-Za-z0-9_]{20,}"),
        Regex("(discord\\.com/api/webhooks/\\d+/)[A-Za-z0-9_-]+"),
        Regex("(?i)((?:password|passwd|pwd|secret|token|api[_-]?key|authorization)\\s*[\"'=:]\\s*)(?!Bearer\\b|Basic\\b)([^\\s\"'&,;]{4,})"),
        Regex("-----BEGIN [^-]+-----[\\s\\S]*?-----END [^-]+-----"),
        Regex("\\b[A-Fa-f0-9]{40,}\\b"),
        Regex("\\b[A-Za-z0-9+/]{48,}={0,2}\\b")
    )

    fun mask(value: String?): String {
        val s = value ?: return MASK
        if (s.length <= 8) return MASK
        return s.take(7) + "…" + s.takeLast(4)
    }

    fun redact(input: String?): String {
        val source = input ?: return ""
        if (source.isEmpty()) return ""
        var s = source
        for (p in patterns) {
            s = p.replace(s) { m ->
                val whole = m.value
                if (whole.startsWith("-----BEGIN")) "-----BEGIN REDACTED-----"
                else if (whole.startsWith("Bearer") || whole.startsWith("Basic")) whole.substringBefore(' ') + " $MASK"
                else if (whole.startsWith("discord.com/api/webhooks/")) whole.substringBeforeLast('/') + "/$MASK"
                else {
                    // "key=value" style patterns capture the key in group 1 and the
                    // secret in group 2 — mask only the secret, keep the label.
                    val secret = if (m.groups.size > 2) m.groups[2] else null
                    val label = if (m.groups.size > 1) m.groups[1] else null
                    if (secret != null && label != null) label.value + mask(secret.value)
                    else mask(whole)
                }
            }
        }
        return s
    }

    fun containsSecret(input: String?): Boolean {
        if (input.isNullOrEmpty()) return false
        return patterns.any { it.containsMatchIn(input) }
    }
}
