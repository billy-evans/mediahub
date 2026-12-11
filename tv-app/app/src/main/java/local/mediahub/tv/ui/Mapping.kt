package local.mediahub.tv.ui

import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.core.ProgressDto
import local.mediahub.tv.core.WatchlistDto

/**
 * The API exposes the same title in four shapes (row item, watchlist row,
 * progress row, catalog result). The UI only ever wants [MediaItemDto], so the
 * conversions live in one place rather than in each screen.
 */

fun WatchlistDto.toMediaItem(): MediaItemDto = MediaItemDto(
    id = tmdbId,
    tmdbId = tmdbId,
    mediaType = mediaType,
    title = title,
    name = title,
    posterPath = posterPath,
    backdropPath = backdropPath,
    voteAverage = voteAverage,
    weightedRating = weightedRating?.takeIf { it > 0 },
    releaseDate = releaseDate,
    releaseYear = releaseYear.take(4).toIntOrNull(),
    // Every watchlist entry is, by definition, in My List. Saying so here means
    // the My List screen can hide the label without the item losing it when it
    // appears on Home or Search.
    inWatchlist = true
)

fun ProgressDto.toMediaItem(): MediaItemDto = MediaItemDto(
    id = tmdbId,
    tmdbId = tmdbId,
    mediaType = mediaType,
    title = title,
    name = title,
    posterPath = posterPath,
    backdropPath = backdropPath,
    seasonNumber = seasonNumber,
    episodeNumber = episodeNumber,
    currentTimeSec = currentTimeSec,
    totalDurationSec = totalDurationSec,
    lastInfoHash = lastInfoHash,
    updatedAt = updatedAt
)
