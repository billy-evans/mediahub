package local.mediahub.tv.ui.theme

import androidx.compose.animation.core.CubicBezierEasing

/**
 * Motion tokens for the whole app, sized to Netflix's TV feel.
 *
 * Netflix's published timings are 300 ms for a tile expanding and 150 ms for a
 * button/pill, with ease-out entering and ease-in leaving. Keeping every
 * animation on these few curves is what makes a UI feel intentional rather than
 * a pile of separate effects — the same reason their carousels all behave the
 * same way.
 */
object Motion {
    /** Button hover/press, nav colour changes, focus ring fades. */
    const val FastMs = 150

    /** A title card expanding or collapsing. The signature gesture. */
    const val CardMs = 300

    /** Rows paging, panels, dialogs, tab content. */
    const val StandardMs = 420

    /** Hero artwork cross-fade and text reveal. */
    const val BillboardMs = 300

    /** Things appearing: card expand, modal in, text reveal. */
    val EaseOut = CubicBezierEasing(0.0f, 0.0f, 0.2f, 1f)

    /** Things leaving: card collapse, modal out. */
    val EaseIn = CubicBezierEasing(0.4f, 0.0f, 1f, 1f)

    /** Two-way moves: nav fades, panel slides. */
    val EaseStandard = CubicBezierEasing(0.4f, 0.0f, 0.2f, 1f)

    /** Horizontal carousel paging. */
    val EaseScroll = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
}
