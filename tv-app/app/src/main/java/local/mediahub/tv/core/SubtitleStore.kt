package local.mediahub.tv.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Turns every text subtitle the server can offer into a single canonical
 * WebVTT file on disk.
 *
 * Media3 renders WebVTT natively with frame-accurate timing, so one format
 * means one code path for cue styling, size and offset. ASS/SSA is flattened
 * to readable text (styling tags removed, line breaks preserved) because the
 * TV is watched from three metres away and ASS fonts/effects are unreadable at
 * that distance.
 *
 * Embedded SubRip/ASS tracks inside an MKV are read straight from the
 * container by Media3 and are not touched here — they are already in sync.
 */
class SubtitleStore(private val context: Context, private val api: ApiClient) {

    private val directory: File by lazy {
        File(context.cacheDir, "subtitles").apply { mkdirs() }
    }

    /**
     * Downloads [url], converts it to WebVTT and returns a local file Media3
     * can attach to the media item. Returns null when the track cannot be
     * parsed rather than failing playback.
     *
     * [shiftMs] moves every cue later (positive) or earlier (negative). The
     * unshifted file is always written first, so changing the offset only
     * re-reads a cached file rather than downloading again, and returning to
     * 0 ms costs nothing.
     */
    suspend fun materialise(
        url: String,
        cacheKey: String,
        shiftMs: Long = 0L
    ): File? = withContext(Dispatchers.IO) {
        try {
            val baseKey = cacheKey.sanitised()
            val base = File(directory, "$baseKey.vtt")

            suspend fun ensureBase(): String? {
                if (base.exists() && base.length() > 0) return base.readText()
                val raw = fetch(url) ?: return null
                val vtt = toWebVtt(raw)
                if (vtt.isBlank()) return null
                base.writeText(vtt)
                return vtt
            }

            if (shiftMs == 0L) {
                ensureBase() ?: return@withContext null
                return@withContext base.takeIf { it.exists() && it.length() > 0 }
            }

            val shifted = File(directory, "${baseKey}_s$shiftMs.vtt")
            if (shifted.exists() && shifted.length() > 0) return@withContext shifted

            val source = ensureBase() ?: return@withContext null
            val vtt = shiftWebVtt(source, shiftMs)
            if (vtt.isBlank()) return@withContext null
            shifted.writeText(vtt)
            shifted
        } catch (_: Exception) {
            null
        }
    }

    /** Writes pre-fetched text (used when the caller already has the payload). */
    fun write(raw: String, cacheKey: String): File? = try {
        val target = File(directory, "${cacheKey.sanitised()}.vtt")
        val vtt = toWebVtt(raw)
        if (vtt.isBlank()) null else {
            target.writeText(vtt)
            target
        }
    } catch (_: Exception) {
        null
    }

    private suspend fun fetch(url: String): String? = try {
        api.getRaw(url, timeoutSeconds = 30)
    } catch (_: Exception) {
        null
    }
}

private fun String.sanitised(): String = replace(Regex("[^A-Za-z0-9._-]"), "_").take(90)

/**
 * Caps a caption at the viewer's line limit. `"0"` (or anything unparseable)
 * means no cap. Long ASS captions can run to six lines and swallow the picture,
 * so the default is two.
 */
fun captionLines(lines: List<String>, maxLines: String?): List<String> {
    val limit = maxLines?.toIntOrNull() ?: 2
    return if (limit > 0) lines.take(limit) else lines
}

/* ------------------------------------------------------------ time shifting */

/**
 * One WebVTT cue timing line: `[HH:]MM:SS.mmm --> [HH:]MM:SS.mmm [settings]`.
 * The settings tail (align, line, position…) is preserved verbatim.
 */
private val VTT_TIMESTAMP = Regex("""^(?:(\d{1,3}):)?(\d{1,2}):(\d{1,2})[.,](\d{1,3})$""")

private fun parseVttTimestamp(token: String): Long? {
    val match = VTT_TIMESTAMP.matchEntire(token.trim()) ?: return null
    val (hours, minutes, seconds, millis) = match.destructured
    val h = hours.toLongOrNull() ?: 0L
    val m = minutes.toLongOrNull() ?: return null
    val s = seconds.toLongOrNull() ?: return null
    val ms = millis.padEnd(3, '0').toLongOrNull() ?: return null
    return h * 3_600_000L + m * 60_000L + s * 1_000L + ms
}

private fun formatVttTimestamp(totalMs: Long): String {
    val ms = totalMs.coerceAtLeast(0L)
    val hours = ms / 3_600_000L
    val minutes = (ms % 3_600_000L) / 60_000L
    val seconds = (ms % 60_000L) / 1_000L
    val millis = ms % 1_000L
    return "%02d:%02d:%02d.%03d".format(hours, minutes, seconds, millis)
}

/**
 * Moves every cue in [vtt] by [deltaMs]: positive makes subtitles appear later
 * (the usual fix for captions that run ahead of the audio), negative makes them
 * appear earlier.
 *
 * A cue that would start before zero is clamped to zero, and one that would end
 * before zero is dropped — a caption that is over before the film starts has
 * nothing to say. Lines that are not cue timings (the `WEBVTT` header, cue
 * identifiers, the caption text itself) pass through untouched.
 *
 * Pure function: unit-tested in `SubtitleConversionTest`.
 */
fun shiftWebVtt(vtt: String, deltaMs: Long): String {
    if (deltaMs == 0L || vtt.isEmpty()) return vtt
    // WebVTT cues are separated by blank lines, so shifting whole blocks means a
    // cue that has moved before the start can be dropped along with its text
    // instead of leaving an orphaned caption behind.
    val blocks = vtt.split(Regex("\n{2,}"))
    val kept = mutableListOf<String>()
    for (block in blocks) {
        if (block.isBlank()) continue
        val shifted = shiftCueBlock(block, deltaMs) ?: continue
        kept += shifted
    }
    return kept.joinToString("\n\n") + "\n"
}

/**
 * Shifts one cue block. Returns null when the cue should be dropped, or the
 * block unchanged when it carries no cue timing (the `WEBVTT` header).
 */
private fun shiftCueBlock(block: String, deltaMs: Long): String? {
    val lines = block.split('\n')
    val timingIndex = lines.indexOfFirst { line ->
        line.contains("-->") && shiftCueLine(line, deltaMs) != null
    }
    if (timingIndex < 0) return block

    val shifted = shiftCueLine(lines[timingIndex], deltaMs)
    if (shifted.isNullOrEmpty()) return null

    return lines.toMutableList().also { it[timingIndex] = shifted }.joinToString("\n")
}

/**
 * Returns the shifted timing line, `""` when the cue should be dropped, or null
 * when the line is not a cue timing.
 */
private fun shiftCueLine(line: String, deltaMs: Long): String? {
    val arrow = line.indexOf("-->")
    if (arrow <= 0) return null

    val startToken = line.substring(0, arrow).trim()
    val startMs = parseVttTimestamp(startToken) ?: return null

    val afterArrow = line.substring(arrow + 3).trim()
    if (afterArrow.isEmpty()) return null
    val split = afterArrow.indexOfFirst { it.isWhitespace() }
    val endToken = if (split < 0) afterArrow else afterArrow.substring(0, split)
    val settings = if (split < 0) "" else afterArrow.substring(split).trim()
    val endMs = parseVttTimestamp(endToken) ?: return null

    val newStart = startMs + deltaMs
    val newEnd = endMs + deltaMs
    // Entirely before the start of the film: nothing to show.
    if (newEnd <= 0L) return ""
    val clampedStart = newStart.coerceAtLeast(0L)
    val clampedEnd = newEnd.coerceAtLeast(clampedStart + 1L)

    val timing = "${formatVttTimestamp(clampedStart)} --> ${formatVttTimestamp(clampedEnd)}"
    return if (settings.isEmpty()) timing else "$timing $settings"
}

/**
 * Normalises SubRip, ASS/SSA and WebVTT input into WebVTT.
 * Pure function: unit-tested in `SubtitleConversionTest`.
 */
fun toWebVtt(raw: String): String {
    val text = raw.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').trim()
    if (text.isEmpty()) return ""
    return when {
        text.startsWith("WEBVTT", ignoreCase = true) -> normaliseVttTimestamps(text)
        text.contains("[Script Info]") || text.contains("[Events]") -> assToVtt(text)
        else -> srtToVtt(text)
    }
}

private val SRT_TIMESTAMP = Regex("(\\d{1,2}):(\\d{2}):(\\d{2})[,.](\\d{1,3})")

private fun srtToVtt(text: String): String {
    val body = text
        .replace(SRT_TIMESTAMP) { match ->
            val (h, m, s, ms) = match.destructured
            val millis = ms.padEnd(3, '0')
            "%s:%s:%s.%s".format(h.padStart(2, '0'), m, s, millis)
        }
    return buildString {
        append("WEBVTT\n\n")
        append(body)
        append('\n')
    }
}

private fun normaliseVttTimestamps(text: String): String {
    val body = text.replace(SRT_TIMESTAMP) { match ->
        val (h, m, s, ms) = match.destructured
        "%s:%s:%s.%s".format(h.padStart(2, '0'), m, s, ms.padEnd(3, '0'))
    }
    return body
}

private val ASS_TIME = Regex("(\\d+):(\\d{2}):(\\d{2})[.:](\\d{1,3})")
private val ASS_TAG = Regex("\\{[^}]*\\}")
private val ASS_DRAWING_BLOCK = Regex("""\{\\p\d+\}.*?\{\\p0\}""", RegexOption.DOT_MATCHES_ALL)
private val ASS_DRAWING = Regex("\\\\p\\d+")

/**
 * Converts an ASS/SSA script into plain WebVTT cues.
 *
 * Only the dialogue layer survives: positioning, fonts and karaoke effects are
 * discarded. `\N` becomes a real line break so two-line subtitles still read
 * correctly.
 */
private fun assToVtt(text: String): String {
    val lines = text.split('\n')
    var inEvents = false
    var format = listOf("Layer", "Start", "End", "Style", "Name", "MarginL", "MarginR", "MarginV", "Effect", "Text")
    val cues = mutableListOf<String>()

    for (rawLine in lines) {
        val line = rawLine.trim()
        if (line.startsWith("[")) {
            inEvents = line.equals("[Events]", ignoreCase = true)
            continue
        }
        if (!inEvents) continue
        if (line.startsWith("Format:", ignoreCase = true)) {
            format = line.substringAfter(':').split(',').map { it.trim() }
            continue
        }
        if (!line.startsWith("Dialogue:", ignoreCase = true)) continue

        val payload = line.substringAfter(':').trim()
        val fields = payload.split(',', limit = format.size)
        if (fields.size < format.size) continue

        val startIndex = format.indexOfFirst { it.equals("Start", true) }
        val endIndex = format.indexOfFirst { it.equals("End", true) }
        val textIndex = format.indexOfFirst { it.equals("Text", true) }
        if (startIndex < 0 || endIndex < 0 || textIndex < 0) continue

        val start = assTimestampToVtt(fields[startIndex].trim()) ?: continue
        val end = assTimestampToVtt(fields[endIndex].trim()) ?: continue
        var body = fields[textIndex]
        body = ASS_DRAWING_BLOCK.replace(body, "")
        body = ASS_DRAWING.replace(body, "")
        body = body.replace("\\N", "\n").replace("\\n", "\n").replace("\\h", " ")
        body = ASS_TAG.replace(body, "")
        body = body.replace(Regex("<[^>]+>"), "")
        body = body.replace("&nbsp;", " ")
        body = body.trim()
        if (body.isEmpty()) continue

        cues += "$start --> $end\n$body"
    }

    if (cues.isEmpty()) return ""
    return buildString {
        append("WEBVTT\n\n")
        cues.forEach {
            append(it)
            append("\n\n")
        }
    }
}

private fun assTimestampToVtt(value: String): String? {
    val match = ASS_TIME.matchEntire(value) ?: return null
    val (h, m, s, cs) = match.destructured
    return "%s:%s:%s.%s".format(h.padStart(2, '0'), m, s, cs.padEnd(3, '0'))
}
