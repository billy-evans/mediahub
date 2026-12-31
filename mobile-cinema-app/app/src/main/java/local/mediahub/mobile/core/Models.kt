package local.mediahub.mobile.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

val MediaHubJson: Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
    explicitNulls = false
}

@Serializable
data class LoginRequest(
    val username: String,
    val password: String
)

@Serializable
data class UserDto(
    val id: Int = 0,
    val username: String = "",
    val isAdmin: Boolean = false
)

@Serializable
data class MeResponse(
    val authenticated: Boolean = false,
    val user: UserDto? = null
)

@Serializable
data class ProfileDto(
    val id: Int = 0,
    val name: String = "",
    val avatarColor: String = "",
    val avatarIcon: String = ""
)

@Serializable
data class ProfilesResponse(
    val profiles: List<ProfileDto> = emptyList(),
    val activeProfileId: Int? = null
)

@Serializable
data class MediaItemDto(
    val id: Int = 0,
    val tmdbId: Int = 0,
    @SerialName("media_type") val mediaTypeSnake: String = "",
    val mediaType: String = "",
    val title: String = "",
    val name: String = "",
    val overview: String = "",
    @SerialName("poster_path") val posterPathSnake: String? = null,
    val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPathSnake: String? = null,
    val backdropPath: String? = null,
    @SerialName("release_date") val releaseDate: String = "",
    @SerialName("first_air_date") val firstAirDate: String = "",
    @SerialName("vote_average") val voteAverage: Double = 0.0
) {
    val resolvedId: Int get() = if (tmdbId > 0) tmdbId else id
    val resolvedTitle: String get() = title.ifBlank { name }.trim()
    val resolvedMediaType: String get() = when {
        mediaType.equals("tv", ignoreCase = true) || mediaTypeSnake.equals("tv", ignoreCase = true) -> "tv"
        mediaType.equals("movie", ignoreCase = true) || mediaTypeSnake.equals("movie", ignoreCase = true) -> "movie"
        firstAirDate.isNotBlank() && releaseDate.isBlank() -> "tv"
        else -> "movie"
    }
    val resolvedPosterPath: String? get() = posterPath ?: posterPathSnake
    val resolvedBackdropPath: String? get() = backdropPath ?: backdropPathSnake
    val year: String get() = (releaseDate.ifBlank { firstAirDate }).take(4)
}

@Serializable
data class RowDto(
    val id: String = "",
    val title: String = "",
    val items: List<MediaItemDto> = emptyList()
)

@Serializable
data class DiscoveryRowsResponse(
    val rows: List<RowDto> = emptyList()
)

@Serializable
data class ResultsResponse(
    val results: List<MediaItemDto> = emptyList()
)

@Serializable
data class SeasonDto(
    @SerialName("season_number") val seasonNumber: Int = 0,
    val name: String = "",
    @SerialName("episode_count") val episodeCount: Int = 0
)

@Serializable
data class MediaDetailsDto(
    val id: Int = 0,
    val title: String = "",
    val name: String = "",
    val overview: String = "",
    val runtime: Int? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("release_date") val releaseDate: String = "",
    @SerialName("first_air_date") val firstAirDate: String = "",
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    val seasons: List<SeasonDto> = emptyList()
) {
    val resolvedTitle: String get() = title.ifBlank { name }.trim()
    val year: String get() = (releaseDate.ifBlank { firstAirDate }).take(4)
}

@Serializable
data class EnrichedMediaResponse(
    val details: MediaDetailsDto? = null,
    val inWatchlist: Boolean = false
)

@Serializable
data class EpisodeDto(
    @SerialName("episode_number") val episodeNumber: Int = 0,
    val name: String = "",
    val overview: String = "",
    @SerialName("still_path") val stillPath: String? = null,
    val runtime: Int? = null
)

@Serializable
data class SeasonEpisodesResponse(
    val episodes: List<EpisodeDto> = emptyList()
)

@Serializable
data class StreamDto(
    val infoHash: String = "",
    val title: String = "",
    val releaseTitle: String = "",
    val quality: String = "",
    val seeders: Int = 0,
    val sizeGb: Double = 0.0,
    val best: Boolean = false,
    val isLocal: Boolean = false,
    val magnetUrl: String = ""
)

@Serializable
data class SourcesResponse(
    val streams: List<StreamDto> = emptyList()
)

@Serializable
data class StreamMetaDto(
    val durationSec: Double = 0.0,
    val hasIntroChapter: Boolean = false,
    val introStartSec: Double? = null,
    val introEndSec: Double? = null
)

@Serializable
data class WatchlistDto(
    val tmdbId: Int = 0,
    val mediaType: String = "movie",
    val title: String = "",
    val posterPath: String? = null,
    val releaseDate: String = "",
    val addedAt: String = ""
) {
    fun toMediaItem(): MediaItemDto = MediaItemDto(
        id = tmdbId,
        tmdbId = tmdbId,
        mediaType = mediaType,
        title = title,
        posterPath = posterPath,
        releaseDate = releaseDate
    )
}

@Serializable
data class ProgressUpdate(
    val tmdbId: Int,
    val mediaType: String,
    val season: Int = 0,
    val episode: Int = 0,
    val currentTime: Double,
    val duration: Double,
    val title: String = "",
    val posterPath: String? = null
)

@Serializable
data class UpdateChannelInfo(
    val available: Boolean = false,
    val versionCode: Int = 0,
    val versionName: String = "",
    val downloadPath: String = "",
    val sha256: String = "",
    val notes: String = ""
)

@Serializable
data class UpdateChannelsMap(
    val mobileCinema: UpdateChannelInfo? = null
)

@Serializable
data class UpdateManifestResponse(
    val ok: Boolean = false,
    val channels: UpdateChannelsMap = UpdateChannelsMap()
)
