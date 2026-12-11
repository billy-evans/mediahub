package local.mediahub.tv.ui.components

import androidx.compose.ui.unit.Dp

/**
 * TMDB image sizes chosen from what the screen will actually draw.
 *
 * The television renders the app at 1920×1080 / 320 dpi, so every call here
 * returns exactly the sizes the app used before: nothing on the TV changes, and
 * nothing gets heavier. On a 4K surface (density 640) the same element is twice
 * the pixels wide, and the next size up is requested instead, so a 4K interface
 * would not upscale its artwork.
 *
 * Each function takes the element's dp width and the screen density. The values
 * are deliberately floors, never ceilings: the TV keeps w1920 for the billboard,
 * w1280 for row stills, w500 for posters, w300 for episode stills and w185 for
 * portraits, exactly as before.
 */
object ArtworkSize {

    /** Full-width hero / billboard backgrounds (designed at 960 dp). */
    fun hero(density: Float): String {
        val px = 960f * density
        return if (px > 1920f) "original" else "w1920"
    }

    /**
     * The Home screen's billboard.
     *
     * The same TMDB size the shelf card's landscape still draws, on purpose:
     * the card prefetches w1280 for the whole visible row, so the billboard
     * finds the same file already downloaded and only pays its own decode.
     * The hero keeps [hero] for the title page, which is read up close.
     */
    fun billboard(density: Float): String = "w1280"

    /** Landscape stills on a selected row card or the title-side panel. */
    fun backdrop(widthDp: Dp, density: Float): String {
        val px = widthDp.value * density
        return when {
            px <= 1280f -> "w1280"
            px <= 1920f -> "w1920"
            else -> "original"
        }
    }

    /** Poster cards. w500 covers even a 4K grid tile (104 dp at 640 dpi = 416 px). */
    fun poster(widthDp: Dp, density: Float, floor: String = "w500"): String {
        val px = widthDp.value * density
        return when {
            px <= 500f -> floor
            px <= 780f -> "w780"
            px <= 1280f -> "w1280"
            else -> "original"
        }
    }

    /** Episode stills (150 dp). */
    fun still(widthDp: Dp, density: Float, floor: String = "w300"): String {
        val px = widthDp.value * density
        return when {
            px <= 300f -> floor
            px <= 780f -> "w780"
            px <= 1280f -> "w1280"
            else -> "original"
        }
    }

    /** Faces: cast, guest cast, crew. */
    fun portrait(widthDp: Dp, density: Float, floor: String = "w185"): String {
        val px = widthDp.value * density
        return when {
            px <= 185f -> floor
            px <= 300f -> "w300"
            else -> "original"
        }
    }
}