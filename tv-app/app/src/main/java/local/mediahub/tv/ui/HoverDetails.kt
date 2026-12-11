package local.mediahub.tv.ui

import local.mediahub.tv.core.MediaDetailsDto
import local.mediahub.tv.core.MediaItemDto

private val homeGenreNamesById = mapOf(
    12 to "Adventure", 14 to "Fantasy", 16 to "Animation", 18 to "Drama",
    27 to "Horror", 28 to "Action", 35 to "Comedy", 36 to "History",
    37 to "Western", 53 to "Thriller", 80 to "Crime", 99 to "Documentary",
    878 to "Science Fiction", 9648 to "Mystery", 10402 to "Music",
    10749 to "Romance", 10751 to "Family", 10752 to "War", 10759 to "Action & Adventure",
    10762 to "Kids", 10763 to "News", 10764 to "Reality", 10765 to "Sci-Fi & Fantasy",
    10766 to "Soap", 10767 to "Talk", 10768 to "War & Politics", 10770 to "TV Movie"
)

/** The row can supply IDs before the enriched response supplies display names. */
fun MediaItemDto.homeGenreNames(): List<String> = genres.asSequence()
    .map { it.name.trim() }
    .filter { it.isNotEmpty() }
    .ifEmpty { genreIds.asSequence().mapNotNull(homeGenreNamesById::get) }
    .distinct()
    .take(2)
    .toList()

/**
 * Fills a thin row item with what only the detail endpoint knows.
 *
 * The discovery rows are deliberately small payloads: continue-watching and
 * watchlist entries carry ids, artwork and progress but no synopsis, genres,
 * score, runtime or certificate. The hover card needs all of that, so a focused
 * tile asks for the title's details once and merges them in. Values the row
 * already had always win — a rich row item must never be replaced by a staler
 * copy from another endpoint.
 *
 * Pure so the merge rules can be tested without Compose or the network.
 */
fun MediaItemDto.withDetails(
    details: MediaDetailsDto,
    rated: String = ""
): MediaItemDto = copy(
    title = title.ifBlank { details.title },
    name = name.ifBlank { details.name },
    originalTitle = originalTitle.ifBlank { details.originalTitle },
    overview = overview.ifBlank { details.overview },
    posterPath = posterPath ?: details.posterPath,
    backdropPath = backdropPath ?: details.backdropPath,
    releaseDate = releaseDate.ifBlank { details.releaseDate },
    firstAirDate = firstAirDate.ifBlank { details.firstAirDate },
    voteAverage = if (voteAverage > 0) voteAverage else details.voteAverage,
    voteCount = if (voteCount > 0) voteCount else details.voteCount,
    genres = if (genres.isEmpty()) details.genres else genres,
    runtime = if (runtime > 0) runtime else details.effectiveRuntime,
    numberOfSeasons = if (numberOfSeasons > 0) numberOfSeasons else details.numberOfSeasons,
    numberOfEpisodes = if (numberOfEpisodes > 0) numberOfEpisodes else details.numberOfEpisodes,
    status = status.ifBlank { details.status },
    contentRating = contentRating.ifBlank { rated.trim() },
    logoPath = logoPath ?: details.logoPath,
    lastEpisodeAirDate = lastEpisodeAirDate ?: details.lastEpisodeAirDate
)

/**
 * True when the hover card already has everything it wants to show. Anything
 * missing sends the tile to the title endpoint once; the result is cached, so
 * the cost is one small request per title the user actually rests on.
 */
fun MediaItemDto.hasHoverDetails(): Boolean =
    overview.isNotBlank() &&
        genres.isNotEmpty() &&
        (runtime > 0 || numberOfSeasons > 0) &&
        contentRating.isNotBlank()

/**
 * The line under a continue-watching tile: "S2:E4" for a series, otherwise the
 * runtime. Netflix shows the episode for a series rather than the film length,
 * because "where am I" matters more than "how long is it".
 */
fun hoverLength(item: MediaItemDto): String? = when {
    item.mediaType == "tv" && item.seasonNumber > 0 ->
        "S${item.seasonNumber}:E${item.episodeNumber.coerceAtLeast(1)}"
    item.mediaType == "tv" && item.numberOfSeasons > 0 ->
        "${item.numberOfSeasons} Season${if (item.numberOfSeasons > 1) "s" else ""}"
    item.runtime > 0 -> formatRuntimeMinutes(item.runtime)
    else -> null
}

/** "1h 43m" for 103. */
fun formatRuntimeMinutes(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h > 0 && m > 0 -> "${h}h ${m}m"
        h > 0 -> "${h}h"
        else -> "${m}m"
    }
}

/** "103m left" for a part-watched title. */
fun minutesLeft(item: MediaItemDto): String {
    val left = ((item.totalDurationSec - item.currentTimeSec) / 60.0)
        .toInt()
        .coerceAtLeast(1)
    return "${left}m left"
}

/**
 * The line under a Continue Watching card: Disney+'s "S2 E4 · 23m left".
 *
 * The year and the score tell a viewer nothing when the question is "where am
 * I", so on this row the episode and the remaining time take that line's place.
 * A film simply shows what is left.
 */
fun continueWatchingSubtitle(item: MediaItemDto): String {
    val where = if (item.mediaType == "tv" && item.seasonNumber > 0) {
        "S${item.seasonNumber} E${item.episodeNumber.coerceAtLeast(1)}"
    } else {
        ""
    }
    val left = if (item.totalDurationSec > 0) minutesLeft(item) else ""
    return listOf(where, left).filter { it.isNotEmpty() }.joinToString(" · ")
}
