package local.mediahub.tv.ui

sealed interface Route {

    /**
     * Identity of the page, used to collapse back-stack loops.
     *
     * If a route is pushed that is already on the stack, everything from that
     * earlier visit onwards is replaced, so Back walks c → b → a instead of
     * repeating c → b → c → b → a. Two views of the same title are the same
     * page even if they were reached by different paths.
     */
    val key: String

    data class Detail(
        val mediaType: String,
        val tmdbId: Int,
        val title: String,
        val posterPath: String? = null,
        val backdropPath: String? = null,
        // The card's logo path, so the page draws the title's artwork on its
        // first frame instead of showing text until the details arrive.
        val logoPath: String? = null,
        val season: Int = 1,
        val episode: Int = 1,
        val partyId: String? = null,
        val partyHost: Boolean = false
    ) : Route {
        override val key: String get() = "detail:$mediaType:$tmdbId"
    }

    data class Sources(
        val mediaType: String,
        val tmdbId: Int,
        val title: String,
        val season: Int = 1,
        val episode: Int = 1,
        val posterPath: String? = null,
        val backdropPath: String? = null,
        val partyId: String? = null,
        val partyHost: Boolean = false
    ) : Route {
        override val key: String get() = "sources:$mediaType:$tmdbId:$season:$episode"
    }

    data class Player(
        val mediaType: String,
        val tmdbId: Int,
        val title: String,
        val season: Int = 1,
        val episode: Int = 1,
        val infoHash: String,
        val isLocal: Boolean = false,
        val posterPath: String? = null,
        val backdropPath: String? = null,
        val resumeSec: Double = 0.0,
        val partyId: String? = null,
        val partyHost: Boolean = false,
        /**
         * Set for a trailer: the player streams this URL and nothing else.
         * A trailer is not a title, so progress, neighbours and party are all
         * left out of the page.
         */
        val trailerUrl: String? = null
    ) : Route {
        override val key: String get() = "player:$infoHash"
    }

    /** Everyone who worked on a title, grouped into its three sections. */
    data class FullCredits(
        val mediaType: String,
        val tmdbId: Int,
        val title: String,
        val posterPath: String? = null
    ) : Route {
        override val key: String get() = "credits:$mediaType:$tmdbId"
    }

    data class SeasonEpisodes(
        val tmdbId: Int,
        val title: String,
        val season: Int,
        val posterPath: String? = null
    ) : Route {
        override val key: String get() = "seasons:$tmdbId:$season"
    }

    /** A person's filmography: everything they worked on, grouped by role. */
    data class Person(
        val personId: Int,
        val name: String
    ) : Route {
        override val key: String get() = "person:$personId"
    }

    /** A studio's or network's own titles. */
    data class Studio(
        val studioId: Int,
        val name: String,
        val kind: String = "company"
    ) : Route {
        override val key: String get() = "studio:$studioId"
    }

    data object Profiles : Route {
        override val key: String get() = "profiles"
    }

    data object Settings : Route {
        override val key: String get() = "settings"
    }
}

/**
 * Pushes [route] onto [stack], collapsing loops.
 *
 * If the same page is already on the stack, everything from that earlier visit
 * onwards is dropped before the new one is added, so Back walks c → b → a
 * rather than repeating c → b → c → b → a. Two views of the same title share a
 * [Route.key], so they count as one page no matter how they were reached.
 */
fun MutableList<Route>.pushCollapsing(route: Route) {
    val existing = indexOfLast { it.key == route.key }
    if (existing >= 0) {
        while (size > existing) removeAt(lastIndex)
    }
    add(route)
}
