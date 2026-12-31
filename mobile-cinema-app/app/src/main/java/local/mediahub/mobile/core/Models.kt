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
    val sizeGb: Double = 0.0,
    val best: Boolean = false,
    val isLocal: Boolean = false,
    val directUrl: String = ""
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

@Serializable
data class TvDeviceLastState(
    val currentScreen: String = "",
    val title: String = "",
    val isPlaying: Boolean = false
)

@Serializable
data class TvFleetDevice(
    val deviceId: String = "",
    val friendlyName: String = "",
    val modelName: String = "",
    val buildCode: Int = 0,
    val online: Boolean = false,
    val lastState: TvDeviceLastState = TvDeviceLastState()
)

@Serializable
data class TvFleetResponse(
    val devices: List<TvFleetDevice> = emptyList()
)

@Serializable
data class TvQueueItem(
    val id: String = "",
    val tmdbId: Int = 0,
    val mediaType: String = "movie",
    val title: String = "",
    val season: Int? = null,
    val episode: Int? = null
) {
    fun badgeLabel(): String = if (mediaType.equals("tv", ignoreCase = true)) {
        val s = season ?: 0
        val e = episode ?: 0
        if (s > 0 && e > 0) "S%02dE%02d".format(java.util.Locale.US, s, e) else "TV"
    } else {
        "Movie"
    }
}

@Serializable
data class TvQueueResponse(
    val ok: Boolean = true,
    val queue: List<TvQueueItem> = emptyList()
)

@Serializable
data class OpsInboxNeed(
    val id: String = "",
    val title: String = "",
    val detail: String = "",
    val optional: Boolean = false
)

@Serializable
data class OpsInboxQuestion(
    val id: String = "",
    val prompt: String = "",
    val options: List<String> = emptyList(),
    val reply: String? = null
)

@Serializable
data class OpsInboxNote(
    val id: String = "",
    val text: String = "",
    val ack: Boolean = false
)

@Serializable
data class OpsInboxUpdate(
    val id: String = "",
    val version: String = "",
    val summary: String = "",
    val optional: Boolean = false,
    val rollbackCmd: String = ""
)

@Serializable
data class OpsInboxSummary(
    val openNeeds: Int = 0,
    val unansweredQuestions: Int = 0,
    val unreadNotes: Int = 0
) {
    val badgeCount: Int get() = openNeeds + unansweredQuestions
}

@Serializable
data class OpsInboxState(
    val needs: List<OpsInboxNeed> = emptyList(),
    val questions: List<OpsInboxQuestion> = emptyList(),
    val notes: List<OpsInboxNote> = emptyList(),
    val updates: List<OpsInboxUpdate> = emptyList(),
    val summary: OpsInboxSummary = OpsInboxSummary()
)
