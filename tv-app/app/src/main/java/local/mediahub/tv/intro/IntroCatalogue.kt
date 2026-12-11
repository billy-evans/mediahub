package local.mediahub.tv.intro

/**
 * Every intro the app knows about.
 *
 * To add one: append an [IntroSpec] here. That is the whole job — the player
 * reads these, Settings lists them, and anything unknown or broken falls back to
 * [CLASSIC_ID], which is the original spark intro with the bundled sting.
 *
 * Keep [CLASSIC_ID]'s visuals and audio untouched: it is the backup the app
 * relies on when a newer intro is missing, fails to load, or is removed.
 */
object IntroCatalogue {

    const val CLASSIC_ID = "classic-spark"

    /** The original intro: streaks, burst, rings, igniting mark, assembling wordmark. */
    val Classic = IntroSpec(
        id = CLASSIC_ID,
        name = "Spark",
        description = "The original: speed lines, a burst of light, shockwave rings, " +
            "then the mark ignites and MEDIAHUB assembles."
    )

    /**
     * A quieter cut of the same drawing, with the bundled sting and no streaks.
     * Useful as a template for "same idea, calmer" variants.
     */
    val Clean = IntroSpec(
        id = "clean-rings",
        name = "Clean",
        description = "The mark and wordmark with rings and a burst, no speed lines, " +
            "on the built-in sting.",
        visuals = IntroVisuals(
            showStreaks = false,
            ringCount = 3,
            letterGapDp = 5f
        ),
        audio = IntroAudio(
            source = IntroAudioSource.BundledSting,
            fallback = null
        )
    )

    /**
     * The shortest of the three: the mark, the rule, and nothing else.
     * Useful as a template for a title-card style intro.
     */
    val Mark = IntroSpec(
        id = "just-mark",
        name = "Mark",
        description = "Just the mark and the accent rule, on the built-in sting. " +
            "The shortest option.",
        visuals = IntroVisuals(
            showStreaks = false,
            showBurst = false,
            showRings = false,
            showWordmark = false
        ),
        audio = IntroAudio(
            source = IntroAudioSource.BundledSting,
            fallback = null
        )
    )

    /**
     * A video intro: the five-second spark, ending on the shared one-second
     * hand-off clip, then the loading screen.
     */
    val ClassicVideo = IntroSpec(
        id = "classic-video",
        name = "Spark (video)",
        description = "A five-second spark that ends on the shared one-second " +
            "hand-off clip, then the loading screen.",
        audio = IntroAudio(source = IntroAudioSource.ServerFolder),
        videoUrl = "/api/intro/video/classic-spark.mp4"
    )

    /** Everything the viewer can pick from, in the order Settings shows them. */
    val all: List<IntroSpec> = listOf(Classic, Clean, Mark, ClassicVideo)

    val default: IntroSpec = Classic

    /** The spec for [id], or the classic backup when it is unknown or removed. */
    fun byId(id: String?): IntroSpec {
        val wanted = id?.trim().orEmpty()
        return all.firstOrNull { it.id == wanted } ?: default
    }

    /** True when [id] names a spec that exists. */
    fun contains(id: String?): Boolean = all.any { it.id == id?.trim() }
}