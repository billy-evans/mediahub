package local.mediahub.tv.ui.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import local.mediahub.tv.ui.theme.TvDimens

/**
 * The measurements a catalogue grid uses, computed once so every grid on every
 * page agrees. Search's Cast & Crew and Studios grids must be 1:1 with Titles.
 */
class GridMetrics(
    val columns: Int,
    val cardWidth: Dp,
    val horizontalGap: Dp,
    val rowGap: Dp
)

fun gridMetrics(
    availableWidth: Dp,
    availableHeight: Dp,
    horizontalPadding: Dp,
    minColumns: Int = 5
): GridMetrics {
    val width = (availableWidth - horizontalPadding).coerceAtLeast(1.dp)
    val rowGap = 10.dp
    val textBlock = TvDimens.GridCaptionHeight
    val budget = availableHeight.coerceAtLeast(TvDimens.GridReferenceHeight)
    val cardHeight = (((budget - TvDimens.GridTopPadding - rowGap) / 2) - textBlock)
        .coerceAtLeast(1.dp)
    val widthFromHeight = (cardHeight * TvDimens.PosterAspect).coerceAtLeast(1.dp)
    var cols = minColumns
    while (cols < 8) {
        val natural = (width - TvDimens.CardGap * (cols - 1)) / cols
        val cardWidth = minOf(natural, widthFromHeight)
        val gap = if (cols > 1) (width - cardWidth * cols) / (cols - 1) else 0.dp
        if (natural <= widthFromHeight || gap <= TvDimens.CardGap * 2.2f) break
        cols++
    }
    val cardWidth = minOf(
        (width - TvDimens.CardGap * (cols - 1)) / cols,
        widthFromHeight
    ).coerceAtLeast(1.dp)
    val horizontalGap = if (cols > 1) {
        maxOf(TvDimens.CardGap, (width - cardWidth * cols) / (cols - 1))
    } else {
        TvDimens.CardGap
    }
    return GridMetrics(cols, cardWidth, horizontalGap, rowGap)
}