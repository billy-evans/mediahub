package local.mediahub.tv.ui.theme

import androidx.compose.ui.unit.dp

/**
 * Layout constants for a 960x540dp TV canvas (a 1080p screen at density 2,
 * which is what Android TV reports). Values are the web layout halved, then
 * nudged up slightly so text stays legible from a sofa.
 */
object TvDimens {
    val ScreenPaddingH = 40.dp
    val ScreenPaddingTop = 22.dp
    val ScreenPaddingBottom = 28.dp

    val TopBarHeight = 58.dp

    val CardWidthSmall = 88.dp
    val CardWidthMedium = 104.dp
    val CardWidthLarge = 128.dp

    // On focus a row tile becomes a wide 16:9 card, the way Netflix's TV UI
    // balloons the focused item. The widened card is what pushes its neighbours
    // along the row.
    val CardWidthExpanded = 300.dp

    // Height reserved for a row tile. It fits the expanded 16:9 card so the
    // LazyRow never has to clip the panel; resting posters are centred in it.
    val CardSlotHeight = 178.dp

    /**
     * The grid's own measurements, taken from the device at density 320.
     *
     * A grid must be exactly two titles tall — from the top of the first row's
     * poster to the bottom of the second row's title and meta line — and these
     * three numbers are what that costs. They are written down rather than
     * estimated because every one of them has been the reason a row was clipped:
     * the grid's top padding was forgotten for months, which cut eight pixels off
     * the bottom row's meta line on every page.
     *
     * Poster height + [GridCaptionHeight] is one title; two of those and the gap
     * between them, plus [GridTopPadding], is the whole grid.
     */
    val GridCaptionHeight = 40.dp

    /**
     * The grid's top content padding. Every grid uses this, so they agree.
     *
     * 16 dp, not 8: a focused tile lifts by 4.5 % and grows a 2 dp ring, so the
     * first row's top edge was being clipped by the viewport until this gave the
     * lift room to breathe.
     */
    val GridTopPadding = 34.dp

    /**
     * The space a full-height page (Browse, My List) gives its grid.
     *
     * Pages with less room — Search has a field and a suggestion row above it —
     * size their tiles from this too, so all three grids show the same tiles. The
     * shorter page simply scrolls.
     */
    val GridReferenceHeight = 411.dp

    val CardGap = 12.dp
    val RowSpacing = 6.dp
    val RowHeaderSpacing = 8.dp

    // A shelf's own height: its name, the gap under it, and the card slot. The
    // row viewport below is built from this, so keep them in step.
    val RowHeaderHeight = 22.dp
    val RowBlockHeight = RowHeaderHeight + RowHeaderSpacing + CardSlotHeight

    // The sliver of the *next* shelf that stays visible under the focused one:
    // enough for its name and the tops of its posters, which is how the eye
    // knows there is more below without any chrome saying so.
    val RowPeek = 62.dp

    // Height of the shelf area at the bottom of Home. One full shelf plus the
    // peek; the billboard above takes whatever is left.
    val RowsViewport = RowBlockHeight + RowSpacing + RowPeek


    val Radius = 10.dp
    val RadiusLarge = 16.dp
    val RadiusPill = 100.dp

    val FocusRingWidth = 3.dp
    val FocusScale = 1.06f

    const val PosterAspect = 2f / 3f
    const val StillAspect = 16f / 9f
}
