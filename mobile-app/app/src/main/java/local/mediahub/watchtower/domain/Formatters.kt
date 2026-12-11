package local.mediahub.watchtower.domain

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow

/** Human formatting for every number the console shows. */
object Fmt {

    fun bytes(b: Long?): String {
        val v = b ?: return "—"
        if (v == 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB", "PB")
        val i = (log10(v.toDouble().coerceAtLeast(1.0)) / log10(1024.0)).toInt().coerceIn(0, units.size - 1)
        val scaled = v / 1024.0.pow(i.toDouble())
        val decimals = if (i > 1) 2 else 0
        return String.format(Locale.UK, "%.${decimals}f %s", scaled, units[i])
    }

    fun speed(bps: Long?): String = if (bps == null || bps <= 0) "0 B/s" else "${bytes(bps)}/s"

    fun num(n: Number?): String = if (n == null) "—" else NumberFormat.getIntegerInstance(Locale.UK).format(n.toLong())

    fun compact(n: Long?): String {
        val v = n ?: return "—"
        return when {
            abs(v) >= 1_000_000_000 -> String.format(Locale.UK, "%.1fB", v / 1e9)
            abs(v) >= 1_000_000 -> String.format(Locale.UK, "%.1fM", v / 1e6)
            abs(v) >= 10_000 -> String.format(Locale.UK, "%.1fk", v / 1e3)
            abs(v) >= 1_000 -> String.format(Locale.UK, "%.1fk", v / 1e3)
            else -> v.toString()
        }
    }

    fun pct(p: Double?, decimals: Int = 1): String = if (p == null) "—" else String.format(Locale.UK, "%.${decimals}f%%", p)

    fun usd(v: Double?): String = if (v == null) "—" else String.format(Locale.UK, "$%.2f", v)

    /** "12s", "4m 20s", "2h 5m", "3d 4h" */
    fun duration(sec: Long?): String {
        val s = (sec ?: return "—").coerceAtLeast(0)
        if (s < 60) return "${s}s"
        val m = s / 60
        if (m < 60) return "${m}m ${s % 60}s"
        val h = m / 60
        if (h < 24) return "${h}h ${m % 60}m"
        val d = h / 24
        return "${d}d ${h % 24}h"
    }

    fun eta(sec: Long?): String {
        if (sec == null || sec < 0) return "—"
        if (sec == 0L) return "Complete"
        return duration(sec)
    }

    /** "2s ago", "7 min ago", "3 h ago", "2 d ago" */
    fun ago(atEpochMs: Long?, now: Long = System.currentTimeMillis()): String {
        if (atEpochMs == null || atEpochMs <= 0) return "never"
        val sec = ((now - atEpochMs) / 1000).coerceAtLeast(0)
        return when {
            sec < 5 -> "just now"
            sec < 60 -> "${sec}s ago"
            sec < 3600 -> "${sec / 60}m ago"
            sec < 86400 -> "${sec / 3600}h ago"
            else -> "${sec / 86400}d ago"
        }
    }

    fun agoFromSec(sec: Long?, now: Long = System.currentTimeMillis()): String =
        if (sec == null) "—" else ago(now - sec * 1000, now)

    fun epochToIso(ms: Long?): String = if (ms == null) "—" else java.time.Instant.ofEpochMilli(ms).toString()

    fun shortTime(ms: Long?): String =
        if (ms == null) "—" else java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault())
            .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss"))

    fun titleCase(s: String?): String =
        s?.replace('_', ' ')?.split(' ')?.joinToString(" ") { it.replaceFirstChar(Char::uppercase) } ?: "—"
}
