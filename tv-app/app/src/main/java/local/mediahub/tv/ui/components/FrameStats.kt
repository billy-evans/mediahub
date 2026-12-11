package local.mediahub.tv.ui.components

import android.util.Log
import java.util.concurrent.atomic.AtomicInteger
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import local.mediahub.tv.BuildConfig

/**
 * Recompose counters, for attributing UI-thread time to a specific list.
 *
 * "The shelf is slow" is not actionable; "every press re-executes 13 cards" is.
 * Debug/instrumented builds only — the increments are two atomic adds, so
 * leaving them in a measured build does not distort what it measures.
 */
object RecomposeCounters {
    val mediaRow = AtomicInteger()
    val mediaRowCard = AtomicInteger()
    val grid = AtomicInteger()
    val gridCard = AtomicInteger()
}

/**
 * Frame-time telemetry for whatever is on screen.
 *
 * The frame-rate complaints this answers ("the TV cannot keep up") were never
 * measured, so every change was a guess. This accumulates the interval between
 * frames and, once every [windowMs], logs the distribution — median, 90th,
 * 99th, worst and average frames per second — with the screen it was measured
 * on. `Log.i` is used on purpose: R8 strips `Log.d` from a release build.
 *
 * Off in shipped builds, on in debug builds and in release builds made with
 * `-PframeStats=true`. `withFrameNanos` keeps the frame clock running while it
 * waits, so leaving it on everywhere would stop the app from ever going idle —
 * a power cost for a diagnostic nobody is reading.
 *
 * Read it with:
 *   adb logcat -s MediaHubFrames:I        (emulator)
 *   tools/tv.sh logcat -s MediaHubFrames:I  (television)
 *
 * [label] is evaluated when a window closes, so a line always names the screen
 * it belongs to (a tab id, a route key) rather than whichever screen happened
 * to be showing when the effect started.
 */
@Composable
fun FrameStats(
    tag: String = "MediaHubFrames",
    windowMs: Long = 10_000L,
    label: () -> String = { "" }
) {
    if (!BuildConfig.DEBUG && !BuildConfig.FRAME_STATS) return

    LaunchedEffect(Unit) {
        val intervals = ArrayList<Long>(1024)
        var previous = 0L
        var windowStart = 0L

        while (true) {
            val now = withFrameNanos { it }
            if (previous != 0L) intervals.add(now - previous)
            previous = now
            if (windowStart == 0L) windowStart = now

            val elapsedNs = now - windowStart
            if (elapsedNs < windowMs * 1_000_000L) continue

            if (intervals.isNotEmpty()) {
                val sorted = intervals.sorted()
                val ms = { nanos: Long -> nanos / 1_000_000.0 }
                val p50 = ms(sorted[sorted.size / 2])
                val p90 = ms(sorted[(sorted.size * 9) / 10])
                val p99 = ms(sorted[(sorted.size * 99) / 100])
                val worst = ms(sorted.last())
                val fps = intervals.size / (elapsedNs / 1_000_000_000.0)
                val rowRuns = RecomposeCounters.mediaRow.getAndSet(0)
                val cardRuns = RecomposeCounters.mediaRowCard.getAndSet(0)
                val gridRuns = RecomposeCounters.grid.getAndSet(0)
                val gridCardRuns = RecomposeCounters.gridCard.getAndSet(0)
                // The parentheses matter: without them Kotlin binds .format to
                // the second half of the concatenation, and the whole argument
                // list lands on a format string with four specifiers — an
                // IllegalFormatConversionException on the first window, which
                // killed the app. Diagnostics must never be able to do that, so
                // the logging is wrapped as well.
                val message = (
                    "screen=%s frames=%d fps=%.0f p50=%.1fms p90=%.1fms p99=%.1fms max=%.1fms " +
                        "recompose(rows=%d cards=%d grid=%d gridCards=%d)"
                    ).format(
                        label(), intervals.size, fps, p50, p90, p99, worst,
                        rowRuns, cardRuns, gridRuns, gridCardRuns
                    )
                runCatching { Log.i(tag, message) }
            }

            intervals.clear()
            windowStart = now
        }
    }
}
