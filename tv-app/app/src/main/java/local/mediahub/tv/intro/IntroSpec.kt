package local.mediahub.tv.intro

/**
 * Everything that can differ between one MediaHub launch intro and another.
 *
 * The point of this file is that a new intro is *data*, not new playback code:
 * add an [IntroSpec] to [IntroCatalogue] and the existing player will draw and
 * sound it. The current spark intro is spec `classic-spark`, and it is also the
 * fallback for every unknown or broken choice, so the app always has something
 * to play.
 *
 * Rules the player guarantees, whatever the spec says:
 *  - it never gates the app: any key skips, and it always calls `onFinished`;
 *  - a missing or unusable sound falls back to the bundled sting;
 *  - a missing or unusable visual falls back to `classic-spark`.
 */
data class IntroSpec(
    val id: String,
    val name: String,
    val description: String,
    val visuals: IntroVisuals = IntroVisuals(),
    val audio: IntroAudio = IntroAudio(),
    val timing: IntroTiming = IntroTiming(),
    /**
     * When set, this intro is a video: it is played muted with the chosen audio
     * track, then hands off to the loading screen. The video must end with the
     * shared one-second hand-off clip.
     */
    val videoUrl: String? = null
) {
    /** True when this spec is the built-in backup. */
    val isFallback: Boolean get() = id == IntroCatalogue.CLASSIC_ID
}

/** Which layer set the player draws. Add a value here for a new visual family. */
enum class IntroVisualStyle {
    /** The original: streaks, burst, shockwave rings, igniting mark, assembling wordmark. */
    Spark
}

/**
 * Visual parameters. Every default is the value the original intro used, so a
 * spec with no overrides reproduces the shipped look exactly.
 */
data class IntroVisuals(
    val style: IntroVisualStyle = IntroVisualStyle.Spark,
    /** Mark, rule and burst colour, as `#RRGGBB`. */
    val accent: String = "#E50914",
    /** The mark's colour at the instant it ignites. */
    val highlight: String = "#FFFFFF",
    /** Page colour behind everything. */
    val backdrop: String = "#07080C",
    /** The word revealed under the mark. Empty hides the wordmark. */
    val wordmark: String = "MEDIAHUB",
    val logoScale: Float = 1f,
    val logoSizeDp: Float = 112f,
    val wordmarkSizeSp: Float = 42f,
    val letterGapDp: Float = 3f,
    val streakCount: Int = 16,
    val burstRays: Int = 24,
    val ringCount: Int = 2,
    val ruleWidthDp: Float = 172f,
    val showLogo: Boolean = true,
    val showWordmark: Boolean = true,
    val showRule: Boolean = true,
    val showStreaks: Boolean = true,
    val showBurst: Boolean = true,
    val showRings: Boolean = true,
    val showGlow: Boolean = true,
    /**
     * Scales the glow with the music's loudness. Off by default so the shipped
     * intro is unchanged; any new family can read the same level.
     */
    val pulseToSound: Boolean = false,
    /**
     * A PNG/JPG in `assets/` drawn behind the mark, e.g. `intros/art/nebula.png`.
     * Empty means no artwork.
     */
    val artAsset: String = "",
    val artOpacity: Float = 0.35f
) {
    val hasWordmark: Boolean get() = showWordmark && wordmark.isNotBlank()
}

/** Where the launch sound comes from. */
sealed interface IntroAudioSource {
    /** Whatever is in the server's `intro-tracks` folder, chosen by its rules. */
    data object ServerFolder : IntroAudioSource

    /** The sting that ships inside the APK (`res/raw/mediahub_intro`). */
    data object BundledSting : IntroAudioSource

    /** A file in `res/raw/`, by resource name without the extension. */
    data class Raw(val name: String) : IntroAudioSource

    /** A file in `assets/`, e.g. `intros/rise.wav`. */
    data class Asset(val path: String) : IntroAudioSource

    /** No sound at all. The visuals still run their full length. */
    data object Silent : IntroAudioSource
}

data class IntroAudio(
    val source: IntroAudioSource = IntroAudioSource.ServerFolder,
    /** Tried when [source] cannot be played. `null` means go straight to the sting. */
    val fallback: IntroAudioSource? = IntroAudioSource.BundledSting,
    val volume: Float = 0.9f
)

/**
 * Pacing, in milliseconds. Defaults are the shipped values.
 *
 * The intro is built around the length of the audio it ends up with, so a short
 * sting and a long track both land their beats on the sound rather than on a
 * fixed stopwatch.
 */
data class IntroTiming(
    /** Quiet beat before the audio starts. */
    val leadMs: Int = 900,
    /** How long the finished mark is held after the audio ends. */
    val tailMs: Int = 1200,
    /** The exit fade. */
    val exitMs: Int = 420,
    /** The build-up is written for roughly this much audio. */
    val fullBuildMs: Float = 2400f,
    /** Length assumed when the bundled sting is playing. */
    val bundledTrackMs: Int = 2600,
    /** Shortest audio worth calling an intro. */
    val minTrackMs: Int = 200
)