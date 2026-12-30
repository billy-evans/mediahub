package local.mediahub.tv.core

import java.util.Locale

/**
 * Pure formatting helpers for the TV Settings image cache size indicator and
 * Clear Image Cache button label.
 */
object CacheFormat {

    fun formatCacheBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B"
            safe < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
            safe < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
        }
    }

    fun clearCacheButtonLabel(bytes: Long): String =
        "Clear Image Cache (${formatCacheBytes(bytes)})"
}
