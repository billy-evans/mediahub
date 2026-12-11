package local.mediahub.tv.intro

import local.mediahub.tv.core.IntroManifestEntryDto
import local.mediahub.tv.core.IntroTrackDto
import kotlin.random.Random

/** A playlist row matched to a track that is actually on the server. */
data class IntroChoice(
    val entry: IntroManifestEntryDto,
    val track: IntroTrackDto
)

/**
 * The playlist rules, kept away from Android so they can be tested.
 *
 * The behaviour is deliberately forgiving, because a launch intro that cannot
 * choose anything must still launch:
 *
 *  - a row only counts when it is enabled, has a weight above zero, and its
 *    file is actually in the folder;
 *  - if no row counts, the caller rotates every track in the folder;
 *  - if the folder is empty, the app plays the bundled sting.
 *
 * [IntroChoice.entry.weight] is a relative weight, which is the same thing as
 * "odds": with weights 2 and 1 the first plays two times in three.
 */
object IntroPlaylist {

    /** Finds [file] among [tracks], accepting either a path or a bare filename. */
    fun match(file: String, tracks: List<IntroTrackDto>): IntroTrackDto? {
        val wanted = file.trim()
        if (wanted.isEmpty()) return null
        return tracks.firstOrNull { it.name.equals(wanted, ignoreCase = true) }
            ?: tracks.firstOrNull {
                it.name.substringAfterLast('/').equals(wanted, ignoreCase = true)
            }
    }

    /** The rows that can actually play right now, in playlist order. */
    fun usable(
        entries: List<IntroManifestEntryDto>,
        tracks: List<IntroTrackDto>
    ): List<IntroChoice> = entries
        .filter { it.enabled && it.weight > 0 }
        .mapNotNull { entry -> match(entry.file, tracks)?.let { IntroChoice(entry, it) } }

    /**
     * Picks one row by weight, or null when the playlist has nothing usable —
     * the caller then falls back to rotating the folder.
     */
    fun choose(
        entries: List<IntroManifestEntryDto>,
        tracks: List<IntroTrackDto>,
        random: Random
    ): IntroChoice? {
        val usable = usable(entries, tracks)
        if (usable.isEmpty()) return null
        val total = usable.sumOf { it.entry.weight }
        if (total <= 0) return usable.first()

        var roll = random.nextInt(total)
        for (choice in usable) {
            roll -= choice.entry.weight
            if (roll < 0) return choice
        }
        return usable.last()
    }

    /**
     * The spec to draw for a chosen row: the playlist's visuals when it names
     * one, otherwise [fallback] (what Settings picked), with any per-row
     * overrides applied on top.
     */
    fun specFor(entry: IntroManifestEntryDto?, fallback: IntroSpec = IntroCatalogue.default): IntroSpec {
        if (entry == null) return fallback
        val base = if (entry.visuals.isBlank()) {
            fallback
        } else {
            IntroCatalogue.byId(entry.visuals)
        }
        return base.withOverrides(entry)
    }

    /**
     * Which sound this launch plays.
     *
     * The playlist decides the *sound*; Settings decides the *visuals*. They are
     * separate choices, and a row naming a visual must not change which audio
     * plays — tying the two together is what made the editor's audio dropdown
     * look broken for every visual except the classic one. Those specs carry
     * their own bundled sting, so the server folder was never opened and the
     * file chosen in the editor could not be reached at all.
     *
     * A row that applies always means the server file. With no row, the spec's
     * own source stands: the classic spec rotates the folder, the quieter ones
     * keep their bundled sting.
     */
    fun audioSourceFor(entry: IntroManifestEntryDto?, spec: IntroSpec): IntroAudioSource =
        if (entry != null) IntroAudioSource.ServerFolder else spec.audio.source

    /** The playlist's volume for a row, or the spec's own when unset. */
    fun volumeFor(entry: IntroManifestEntryDto?, spec: IntroSpec): Float {
        val wanted = entry?.volume ?: -1f
        return if (wanted < 0f) spec.audio.volume else wanted.coerceIn(0f, 1f)
    }
}

/**
 * Applies a playlist row's visual overrides. Every unset field (null, empty or a
 * negative sentinel) keeps the value it already had, so a row only has to name
 * what it changes.
 */
fun IntroSpec.withOverrides(entry: IntroManifestEntryDto): IntroSpec {
    fun text(value: String, fallback: String) = value.ifBlank { fallback }
    fun number(value: Float, fallback: Float) = if (value < 0f) fallback else value
    fun count(value: Int, fallback: Int) = if (value < 0) fallback else value
    fun flag(value: Boolean?, fallback: Boolean) = value ?: fallback

    val v = visuals
    val visuals = v.copy(
        accent = text(entry.accent, v.accent),
        highlight = text(entry.highlight, v.highlight),
        backdrop = text(entry.backdrop, v.backdrop),
        wordmark = text(entry.wordmark, v.wordmark),
        logoScale = number(entry.logoScale, v.logoScale),
        logoSizeDp = number(entry.logoSizeDp, v.logoSizeDp),
        wordmarkSizeSp = number(entry.wordmarkSizeSp, v.wordmarkSizeSp),
        letterGapDp = number(entry.letterGapDp, v.letterGapDp),
        ruleWidthDp = number(entry.ruleWidthDp, v.ruleWidthDp),
        streakCount = count(entry.streakCount, v.streakCount),
        burstRays = count(entry.burstRays, v.burstRays),
        ringCount = count(entry.ringCount, v.ringCount),
        showLogo = flag(entry.showLogo, v.showLogo),
        showWordmark = flag(entry.showWordmark, v.showWordmark),
        showRule = flag(entry.showRule, v.showRule),
        showStreaks = flag(entry.showStreaks, v.showStreaks),
        showBurst = flag(entry.showBurst, v.showBurst),
        showRings = flag(entry.showRings, v.showRings),
        showGlow = flag(entry.showGlow, v.showGlow),
        artAsset = text(entry.artAsset, v.artAsset),
        artOpacity = number(entry.artOpacity, v.artOpacity),
        pulseToSound = flag(entry.pulseToSound, v.pulseToSound)
    )
    val t = timing
    val timing = t.copy(
        leadMs = count(entry.leadMs, t.leadMs),
        tailMs = count(entry.tailMs, t.tailMs),
        exitMs = count(entry.exitMs, t.exitMs),
        fullBuildMs = number(entry.fullBuildMs, t.fullBuildMs),
        bundledTrackMs = count(entry.bundledTrackMs, t.bundledTrackMs),
        minTrackMs = count(entry.minTrackMs, t.minTrackMs)
    )
    return copy(visuals = visuals, timing = timing)
}