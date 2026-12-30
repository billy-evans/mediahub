package local.mediahub.tv.core

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/* ------------------------------------------------------------------ auth / profiles */


@Immutable
@Serializable
data class UserDto(
    val id: Int = 0,
    val username: String = "",
    val isAdmin: Boolean = false,
    val isMasterAdmin: Boolean = false,
    val displayName: String = "",
    val subPrefs: SubPrefsDto? = null,
    val activeProfileId: Int = 0,
    val maxStreams: Int = 3,
    val createdAt: String = ""
)


@Immutable
@Serializable
data class SubPrefsDto(
    val fontSize: String = "22px",
    val color: String = "#ffffff",
    val bgOpacity: String = "0.75",
    // Player-page styling. Each has a default that reproduces the look from
    // before these controls existed, so a preference saved by the web app (or
    // by an older build) keeps rendering the same.
    val bgColor: String = "#000000",
    val weight: String = "semibold",
    val edge: String = "shadow",
    val position: String = "normal",
    val font: String = "sans",
    // Whether captions start on when a title has a track: "auto" follows the
    // file's own default flag, "on" always enables the first track, "off"
    // starts silent. Some viewers never want subtitles; others always do.
    val defaultOn: String = "auto",
    // How many lines a caption may use before it is ellipsised. Long ASS
    // captions can run to five or six lines and swamp the picture.
    val maxLines: String = "2"
)


@Immutable
@Serializable
data class ProfilePrefsDto(
    /** Which kind of thing Search looks for: titles, people or studios. */
    val searchMode: String = "titles"
)


@Immutable
@Serializable
data class ProfileDto(
    val id: Int = 0,
    @SerialName("account_id") val accountId: Int = 0,
    @SerialName("profile_name") val name: String = "",
    @SerialName("avatar_color") val avatarColor: String = "#e50914",
    @SerialName("avatar_icon") val avatarIcon: String = "popcorn",
    @SerialName("is_default") val isDefault: Boolean = false,
    @SerialName("account_username") val accountUsername: String = "",
    /** Per-profile choices kept on the server, so they follow the profile. */
    val prefs: ProfilePrefsDto = ProfilePrefsDto()
)


@Immutable
@Serializable
data class AccountDto(
    val id: Int = 0,
    val username: String = "",
    val isAdmin: Boolean = false,
    @SerialName("is_current") val isCurrent: Boolean = false,
    val profiles: List<ProfileDto> = emptyList()
)


@Immutable
@Serializable
data class MeResponse(
    val user: UserDto? = null,
    val profiles: List<ProfileDto> = emptyList(),
    val accounts: List<AccountDto> = emptyList()
)


@Immutable
@Serializable
data class ProfilesResponse(
    val profiles: List<ProfileDto> = emptyList(),
    val activeProfileId: Int = 0,
    val icons: List<String> = emptyList()
)


@Immutable
@Serializable
data class LoginRequest(val username: String, val password: String)


@Immutable
@Serializable
data class LinkStartRequest(
    val deviceId: String = "",
    val deviceName: String = "Google TV"
)


@Immutable
@Serializable
data class LinkStartResponse(
    val code: String = "",
    val pollToken: String = "",
    val expiresInSec: Int = 600,
    val linkUrl: String = "",
    val linkHost: String = ""
)


@Immutable
@Serializable
data class LinkPollResponse(
    val status: String = "pending",
    val token: String? = null,
    val user: UserDto? = null
)

/* ------------------------------------------------------------------ catalog */


@Immutable
@Serializable
data class ReleaseStatusDto(
    val code: String = "released",
    val label: String = "",
    val cssClass: String = ""
)


@Immutable
@Serializable
data class MediaItemDto(
    val id: Int = 0,
    @SerialName("tmdb_id") val tmdbId: Int = 0,
    @SerialName("media_type") val mediaType: String = "movie",
    val title: String = "",
    val name: String = "",
    @SerialName("original_title") val originalTitle: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    val overview: String = "",
    @SerialName("release_date") val releaseDate: String = "",
    @SerialName("first_air_date") val firstAirDate: String = "",
    @SerialName("release_year") val releaseYear: Int? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("vote_count") val voteCount: Int = 0,
    @SerialName("genre_ids") val genreIds: List<Int> = emptyList(),
    val genres: List<GenreDto> = emptyList(),
    val runtime: Int = 0,
    @SerialName("number_of_seasons") val numberOfSeasons: Int = 0,
    @SerialName("number_of_episodes") val numberOfEpisodes: Int = 0,
    val status: String = "",
    val tagline: String = "",
    @SerialName("weightedRating") val weightedRating: Double? = null,
    @SerialName("is_local") val isLocal: Boolean = false,
    // Continue-watching fields
    @SerialName("season_number") val seasonNumber: Int = 0,
    @SerialName("episode_number") val episodeNumber: Int = 0,
    @SerialName("current_time_sec") val currentTimeSec: Double = 0.0,
    @SerialName("total_duration_sec") val totalDurationSec: Double = 0.0,
    @SerialName("last_info_hash") val lastInfoHash: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("added_at") val addedAt: String? = null,
    @SerialName("releaseStatusObj") val releaseStatusObj: ReleaseStatusDto? = null,
    // TMDB's logo for the title, already normalised to a PNG by the server. It
    // travels with the poster, so a card or hero can draw the artwork on the
    // same frame its title data arrives instead of asking again and popping the
    // text in first.
    @SerialName("logo_path") val logoPath: String? = null,
    // The most recent episode of a series. NEW and the New Episodes row both
    // read these; films leave them empty.
    @SerialName("last_air_date") val lastAirDate: String? = null,
    @SerialName("last_episode_air_date") val lastEpisodeAirDate: String? = null,
    @SerialName("last_episode_name") val lastEpisodeName: String? = null,
    @SerialName("last_episode_season") val lastEpisodeSeason: Int? = null,
    @SerialName("last_episode_number") val lastEpisodeNumber: Int? = null,
    // True when this profile has the title in My List. The server adds it to
    // every payload so the label cannot disagree between screens.
    @SerialName("in_watchlist") val inWatchlist: Boolean = false,
    // Filled in from the title endpoint when the hover card needs it: the
    // discovery rows never carry a maturity rating.
    @SerialName("content_rating") val contentRating: String = "",
    // False when a person's or studio's page lists a title the catalogue does
    // not hold. Everything the catalogue answers carries true.
    val available: Boolean = true,
    @SerialName("download_meta") val downloadMeta: DownloadMetaDto? = null
) {
    val resolvedTitle: String get() = title.ifBlank { name }
    val resolvedDate: String get() = releaseDate.ifBlank { firstAirDate }
    val year: String get() = resolvedDate.take(4).ifBlank { releaseYear?.toString() ?: "" }
    val progressFraction: Float
        get() = if (totalDurationSec > 1.0) (currentTimeSec / totalDurationSec).toFloat().coerceIn(0f, 1f) else 0f
}


@Immutable
@Serializable
data class GenreDto(val id: Int = 0, val name: String = "")


@Immutable
@Serializable
data class RowDto(
    val id: String = "",
    val title: String = "",
    val type: String = "",
    // Total items behind the row where the payload only carries a page of them
    // (the watchlist is capped at 40 but can hold hundreds). Zero means "same
    // as items.size" and no counter is shown.
    val count: Int = 0,
    val items: List<MediaItemDto> = emptyList()
)


@Immutable
@Serializable
data class DiscoveryRowsResponse(
    val source: String = "",
    @SerialName("generated_at") val generatedAt: String = "",
    @SerialName("cache_warmed") val cacheWarmed: Boolean = false,
    val rows: List<RowDto> = emptyList()
)


@Immutable
@Serializable
data class ResultsResponse(
    val results: List<MediaItemDto> = emptyList(),
    val page: Int = 1,
    val hasMore: Boolean = false,
    @SerialName("total_pages") val totalPages: Int = 0,
    @SerialName("total_results") val totalResults: Int = 0,
    val source: String = ""
)

@Immutable
@Serializable
data class DownloadAudioTrackDto(
    val index: Int = 0,
    val codec: String = "",
    val channels: Int = 0,
    val channelLayout: String = "",
    val language: String = "",
    val title: String = "",
    val isAtmos: Boolean = false,
    val bitrateBps: Long = 0L,
    val isDefault: Boolean = false
)


@Immutable
@Serializable
data class DownloadSubtitleTrackDto(
    val index: Int = 0,
    val codec: String = "",
    val language: String = "",
    val title: String = "",
    val isForced: Boolean = false,
    val isExternal: Boolean = false,
    val fileName: String = ""
)


@Immutable
@Serializable
data class DownloadTechSpecsDto(
    val width: Int = 0,
    val height: Int = 0,
    val resolutionLabel: String = "",
    val aspectRatio: String = "",
    val dynamicRange: String = "SDR",
    val videoCodec: String = "",
    val videoProfile: String = "",
    val bitDepth: Int = 0,
    val frameRate: String = "",
    val container: String = "",
    val overallBitrateBps: Long = 0L,
    val videoBitrateBps: Long = 0L,
    val durationSec: Double = 0.0,
    val audioTracks: List<DownloadAudioTrackDto> = emptyList(),
    val subtitleTracks: List<DownloadSubtitleTrackDto> = emptyList(),
    val probed: Boolean = false
)


@Immutable
@Serializable
data class DownloadEpisodeFileDto(
    val season: Int = 0,
    val episode: Int = 0,
    val fileName: String = "",
    val fullPath: String = "",
    val fileSizeBytes: Long = 0L,
    val isRemuxedMp4: Boolean = false,
    val specs: DownloadTechSpecsDto? = null
)


@Immutable
@Serializable
data class DownloadMetaDto(
    val infoHash: String = "",
    val torrentName: String = "",
    val savePath: String = "",
    val driveId: String = "",
    val driveLabel: String = "",
    val totalSizeBytes: Long = 0L,
    val fileSizeBytes: Long = 0L,
    val fileName: String = "",
    val fullPath: String = "",
    val addedAt: String? = null,
    val completedAt: String? = null,
    val ratio: Double = 0.0,
    val qbitState: String = "",
    val isPermanent: Boolean = false,
    val isRemuxedMp4: Boolean = false,
    val remuxStatus: String? = null,
    val episodeCount: Int = 1,
    val canDelete: Boolean = true,
    val canDeletePermanent: Boolean = false,
    val specs: DownloadTechSpecsDto? = null,
    val episodes: List<DownloadEpisodeFileDto> = emptyList()
)


@Immutable
@Serializable
data class DeleteDownloadResponseDto(
    val success: Boolean = false,
    val infoHash: String = "",
    val freedBytes: Long = 0L,
    val error: String? = null
)


@Immutable
@Serializable
data class DownloadSpecsResponseDto(
    val infoHash: String = "",
    val fileName: String = "",
    val fullPath: String = "",
    val fileSizeBytes: Long = 0L,
    val specs: DownloadTechSpecsDto = DownloadTechSpecsDto()
)


/** Titles with a completed torrent whose file is on the drive. */

@Immutable
@Serializable
data class DownloadsResponse(
    val items: List<MediaItemDto> = emptyList()
)

/** One storage volume as the server sees it, for the Downloads page bar. */

@Immutable
@Serializable
data class DriveTelemetryDto(
    val id: String = "",
    val label: String = "",
    val isDefault: Boolean = false,
    val isOnline: Boolean = true,
    val totalBytes: Long = 0,
    val usedBytes: Long = 0,
    val freeBytes: Long = 0,
    val downloadsBytes: Long = 0,
    val databaseBytes: Long = 0,
    val otherUsedBytes: Long = 0,
    val usedPercent: Int = 0
)


@Immutable
@Serializable
data class DrivesResponse(
    val dbSizeBytes: Long = 0,
    val defaultPath: String = "",
    val qbitDefaultPath: String = "",
    val drives: List<DriveTelemetryDto> = emptyList()
)

/* ------------------------------------------------------------------ labels */

/**
 * The cover-label settings, fetched from the hub's label editor.
 *
 * Every field has a default, so a document saved by a newer editor — or a hub
 * that has never been asked to save anything — still produces a sane cover.
 * The TV reads this on start and whenever Refresh is chosen.
 */

@Immutable
@Serializable
data class LabelStyleDto(
    val text: String = "",
    val color: String = "#475569",
    val enabled: Boolean = true,
    val places: Map<String, Boolean> = emptyMap(),
    // 0 means "use the global size"; a non-zero value is this label's own size.
    val size: Float = 0f,
    // Blank means "use the global corner"; otherwise one of the four corners.
    val place: String = ""
)


@Immutable
@Serializable
data class LabelWindowsDto(
    @SerialName("newDays") val newDays: Int = 30,
    @SerialName("episodeDays") val episodeDays: Int = 14,
    @SerialName("cinemasDays") val cinemasDays: Int = 45,
    @SerialName("topTen") val topTen: Int = 10
)


@Immutable
@Serializable
data class LabelConfigDto(
    val version: Int = 1,
    val size: Float = 10f,
    val radius: Float = 3f,
    @SerialName("paddingX") val paddingX: Float = 5f,
    @SerialName("paddingY") val paddingY: Float = 2f,
    val gap: Float = 4f,
    val opacity: Float = 0.92f,
    val uppercase: Boolean = true,
    val letterSpacing: Float = 0.6f,
    val shadow: Boolean = true,
    val place: String = "top-start",
    @SerialName("placesOn") val placesOn: Map<String, Boolean> = listOf(
        "Home", "Search", "Browse", "My List", "Downloads", "Title page", "Player"
    ).associateWith { true },
    val order: List<String> = listOf("NEW", "IN CINEMAS", "UPCOMING", "TOP 10", "OFFLINE", "IN MY LIST"),
    @SerialName("hideOnOwnPage") val hideOnOwnPage: Boolean = true,
    val windows: LabelWindowsDto = LabelWindowsDto(),
    val labels: Map<String, LabelStyleDto> = defaultLabels(),
    val updatedAt: String? = null
) {
    companion object {
        /**
         * The same defaults the hub serves, so the TV draws sensible labels on
         * its very first frame — before the label document has been fetched,
         * or when the hub has never been asked to save one.
         */
        fun defaultLabels(): Map<String, LabelStyleDto> {
            fun places(vararg on: String): Map<String, Boolean> = listOf(
                "Home", "Search", "Browse", "My List", "Downloads", "Title page", "Player"
            ).associateWith { it in on }
            // Browse is deliberately absent from every list: the UI keeps a
            // clean grid there, and the label editor is where he turns any of
            // them back on for that page. The place still exists, so a save
            // from the editor takes effect on the very next poll.
            return mapOf(
                "NEW" to LabelStyleDto("NEW", "#059669", true, places("Home", "Search", "My List", "Downloads")),
                "IN CINEMAS" to LabelStyleDto("IN CINEMAS", "#d97706", true, places("Home", "Search", "My List", "Downloads")),
                "UPCOMING" to LabelStyleDto("UPCOMING", "#2563eb", true, places("Home", "Search", "My List", "Downloads")),
                "TOP 10" to LabelStyleDto("TOP 10", "#db2777", true, places("Home")),
                "OFFLINE" to LabelStyleDto("OFFLINE", "#e50914", true, places("Home", "Search", "My List")),
                "IN MY LIST" to LabelStyleDto("IN MY LIST", "#7c3aed", true, places("Home", "Search", "Downloads"))
            )
        }
    }
}


@Immutable
@Serializable
data class LabelConfigResponse(
    val config: LabelConfigDto = LabelConfigDto(),
    val updatedAt: String? = null
)

/* ------------------------------------------------------------------ detail */


@Immutable
@Serializable
data class CastDto(
    val id: Int = 0,
    val name: String = "",
    val character: String = "",
    @SerialName("profile_path") val profilePath: String? = null,
    val order: Int = 0,
    // Crew entries carry a `job` (Director, Writer, …) instead of a character.
    val job: String = ""
)

/**
 * One person's credit on one title.
 *
 * The store keeps a row per person, so a series actor has their roles joined
 * into [character] ("Pennywise") and their episode count beside it, and a crew
 * member has every job they held joined into [job] ("Director, Writer") with
 * the department it belongs to.
 */

@Immutable
@Serializable
data class CreditPersonDto(
    @SerialName("person_id") val personId: Int = 0,
    val kind: String = "",
    val name: String = "",
    @SerialName("profile_path") val profilePath: String? = null,
    val character: String = "",
    val job: String = "",
    val department: String = "",
    @SerialName("episode_count") val episodeCount: Int = 0,
    @SerialName("billing_order") val billingOrder: Int = 0
) {
    /** "Pennywise · 4 episodes" — what the line under a face reads. */
    val line: String
        get() {
            val role = character.ifBlank { job }
            return if (episodeCount > 0) {
                val eps = if (episodeCount == 1) "1 episode" else "$episodeCount episodes"
                if (role.isBlank()) eps else "$role · $eps"
            } else {
                role
            }
        }
}


@Immutable
@Serializable
data class TitleCreditsDto(
    @SerialName("media_type") val mediaType: String = "movie",
    @SerialName("tmdb_id") val tmdbId: Int = 0,
    val directors: List<CreditPersonDto> = emptyList(),
    val cast: List<CreditPersonDto> = emptyList(),
    val crew: List<CreditPersonDto> = emptyList(),
    val departments: List<String> = emptyList(),
    val counts: CreditCountsDto? = null,
    @SerialName("hydrated_at") val hydratedAt: String? = null
)


@Immutable
@Serializable
data class CreditCountsDto(
    val directors: Int = 0,
    val cast: Int = 0,
    val crew: Int = 0,
    val total: Int = 0
)


@Immutable
@Serializable
data class CreditsDto(
    val cast: List<CastDto> = emptyList(),
    val crew: List<CastDto> = emptyList()
)


@Immutable
@Serializable
data class SeasonDto(
    val id: Int = 0,
    val name: String = "",
    @SerialName("season_number") val seasonNumber: Int = 0,
    @SerialName("episode_count") val episodeCount: Int = 0,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("air_date") val airDate: String = ""
)


@Immutable
@Serializable
data class OmdbDto(
    val imdbRating: String = "",
    val imdbVotes: String = "",
    val metascore: String = "",
    val rated: String = "",
    val awards: String = "",
    val director: String = "",
    val writer: String = "",
    val actors: String = ""
)


@Immutable
@Serializable
data class MediaDetailsDto(
    val id: Int = 0,
    val title: String = "",
    val name: String = "",
    // The maturity rating (TV-MA, PG-13), resolved server-side from TMDB's
    // certification endpoints. Shown in the hero and in Details (the default
    // "both").
    @SerialName("content_rating") val contentRating: String = "",
    @SerialName("original_title") val originalTitle: String = "",
    @SerialName("original_name") val originalName: String = "",
    val overview: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("release_date") val releaseDate: String = "",
    @SerialName("first_air_date") val firstAirDate: String = "",
    val runtime: Int = 0,
    @SerialName("episode_run_time") val episodeRunTime: List<Int> = emptyList(),
    val genres: List<GenreDto> = emptyList(),
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("vote_count") val voteCount: Int = 0,
    @SerialName("number_of_seasons") val numberOfSeasons: Int = 0,
    @SerialName("number_of_episodes") val numberOfEpisodes: Int = 0,
    val seasons: List<SeasonDto> = emptyList(),
    val status: String = "",
    val tagline: String = "",
    @SerialName("content_ratings") val contentRatings: kotlinx.serialization.json.JsonElement? = null,
    @SerialName("media_type") val mediaType: String = "",
    @SerialName("logo_path") val logoPath: String? = null,
    @SerialName("last_episode_air_date") val lastEpisodeAirDate: String? = null
) {
    val resolvedTitle: String get() = title.ifBlank { name }
    val year: String get() = releaseDate.ifBlank { firstAirDate }.take(4)
    val effectiveRuntime: Int get() = if (runtime > 0) runtime else episodeRunTime.firstOrNull() ?: 0
}


@Immutable
@Serializable
data class EpisodeDto(
    val id: Int = 0,
    @SerialName("episode_number") val episodeNumber: Int = 0,
    @SerialName("season_number") val seasonNumber: Int = 0,
    val name: String = "",
    val overview: String = "",
    @SerialName("still_path") val stillPath: String? = null,
    @SerialName("air_date") val airDate: String = "",
    val runtime: Int = 0,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    // TMDB returns these with the season; the episode sheet uses them as the
    // "Guest cast" section.
    @SerialName("guest_stars") val guestStars: List<GuestStarDto> = emptyList(),
    @SerialName("crew") val crew: List<EpisodeCrewDto> = emptyList()
)


@Immutable
@Serializable
data class GuestStarDto(
    val id: Int = 0,
    val name: String = "",
    val character: String = "",
    @SerialName("profile_path") val profilePath: String? = null,
    val order: Int = 0
)


@Immutable
@Serializable
data class EpisodeCrewDto(
    val id: Int = 0,
    val name: String = "",
    val job: String = "",
    val department: String = "",
    @SerialName("profile_path") val profilePath: String? = null
)


@Immutable
@Serializable
data class TmdbImagesDto(
    val logos: List<TmdbImageFileDto> = emptyList()
)


@Immutable
@Serializable
data class TmdbImageFileDto(
    @SerialName("file_path") val filePath: String? = null,
    @SerialName("iso_639_1") val language: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    val width: Int = 0,
    val height: Int = 0
)


@Immutable
@Serializable
data class SeasonEpisodesResponse(
    @SerialName("episode_count") val episodeCount: Int = 0,
    val episodes: List<EpisodeDto> = emptyList()
)


@Immutable
@Serializable
data class CollectionDto(
    val id: Int = 0,
    val name: String = "",
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val parts: List<MediaItemDto> = emptyList()
)


@Immutable
@Serializable
data class TrailerPrepareDto(
    val ready: Boolean = false,
    val url: String = ""
)


@Immutable
@Serializable
data class EnrichedMediaResponse(
    val details: MediaDetailsDto = MediaDetailsDto(),
    val credits: CreditsDto = CreditsDto(),
    val studios: List<StudioDto> = emptyList(),
    val similar: List<MediaItemDto> = emptyList(),
    val collection: CollectionDto? = null,
    val youtubeTrailerKey: String = "",
    val imdbId: String = "",
    val omdb: OmdbDto? = null
)

/* ------------------------------------------------------------------ sources / streams */


@Immutable
@Serializable
data class StreamDto(
    @SerialName("info_hash") val infoHash: String = "",
    @SerialName("release_title") val releaseTitle: String = "",
    val quality: String = "",
    @SerialName("size_bytes") val sizeBytes: String = "0",
    val seeders: Int = 0,
    val leechers: Int = 0,
    @SerialName("season_number") val seasonNumber: Int = 0,
    @SerialName("episode_number") val episodeNumber: Int = 0,
    @SerialName("is_season_pack") val isSeasonPack: Boolean = false,
    /** The server's own pick for this title: the release Play will use. */
    val best: Boolean = false,
    @SerialName("source_indexer") val sourceIndexer: String = "",
    @SerialName("magnet_url") val magnetUrl: String = "",
    @SerialName("is_local") val isLocal: Boolean = false
) {
    val sizeGb: Double get() = (sizeBytes.toDoubleOrNull() ?: 0.0) / 1_073_741_824.0
}


@Immutable
@Serializable
data class SourcesResponse(
    val source: String = "",
    val imdbId: String = "",
    val tmdbId: Int = 0,
    val count: Int = 0,
    val streams: List<StreamDto> = emptyList()
)


@Immutable
@Serializable
data class AudioTrackDto(
    val audioIndex: Int = 0,
    val streamIndex: Int = 0,
    val codec: String = "",
    val language: String = "",
    val label: String = "",
    val requiresTranscode: Boolean = false,
    val channels: Int = 0
)


@Immutable
@Serializable
data class ChapterDto(
    val title: String = "",
    val startSec: Double = 0.0,
    val endSec: Double = 0.0
)


@Immutable
@Serializable
data class StreamMetaDto(
    val hasCreditsChapter: Boolean = false,
    val creditsStartSec: Double? = null,
    val hasIntroChapter: Boolean = false,
    val introStartSec: Double? = null,
    val introEndSec: Double? = null,
    val durationSec: Double? = null,
    val chapters: List<ChapterDto> = emptyList(),
    val audioTracks: List<AudioTrackDto> = emptyList(),
    val videoCodec: String = "",
    val needsAudioTranscode: Boolean = false,
    val needsVideoTranscode: Boolean = false
)


@Immutable
@Serializable
data class SubtitleTrackDto(
    val label: String = "",
    val srclang: String = "en",
    val url: String = "",
    val source: String = "",
    val forced: Boolean = false
)


@Immutable
@Serializable
data class SubtitleResponse(val tracks: List<SubtitleTrackDto> = emptyList())


@Immutable
@Serializable
data class QbitTorrentDto(
    val hash: String = "",
    val name: String = "",
    val progress: Double = 0.0,
    val dlspeed: Long = 0,
    val upspeed: Long = 0,
    val size: Long = 0,
    val eta: Long = 0,
    val state: String = "",
    val savePath: String = "",
    val ratio: Double = 0.0,
    val isPermanent: Boolean = false,
    val remuxStatus: String? = null,
    val remuxProgressPct: Double? = null
)

/* ------------------------------------------------------------------ progress / list */


@Immutable
@Serializable
data class ProgressResolveDto(
    val tmdbId: Int = 0,
    val mediaType: String = "",
    val seasonNumber: Int = 0,
    val episodeNumber: Int = 0,
    val currentTimeSec: Double = 0.0,
    val totalDurationSec: Double = 0.0,
    val preferredHash: String? = null,
    val isLocalReady: Boolean = false
)


@Immutable
@Serializable
data class ProgressDto(
    @SerialName("tmdb_id") val tmdbId: Int = 0,
    @SerialName("media_type") val mediaType: String = "movie",
    @SerialName("season_number") val seasonNumber: Int = 0,
    @SerialName("episode_number") val episodeNumber: Int = 0,
    val title: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("current_time_sec") val currentTimeSec: Double = 0.0,
    @SerialName("total_duration_sec") val totalDurationSec: Double = 0.0,
    @SerialName("last_info_hash") val lastInfoHash: String? = null,
    @SerialName("updated_at") val updatedAt: String = ""
)


@Immutable
@Serializable
data class ProgressUpdate(
    val tmdbId: Int,
    val mediaType: String,
    val seasonNumber: Int = 0,
    val episodeNumber: Int = 0,
    val title: String = "",
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val currentTimeSec: Double = 0.0,
    val totalDurationSec: Double = 0.0,
    val lastInfoHash: String? = null
)


@Immutable
@Serializable
data class PersonDto(
    val id: Int = 0,
    val name: String = "",
    @SerialName("profile_path") val profilePath: String? = null,
    @SerialName("known_for") val knownFor: String = "",
    val credits: Int = 0
)


@Immutable
@Serializable
data class PersonSearchResponse(val results: List<PersonDto> = emptyList())

/** One credit on a person's filmography page. */

@Immutable
@Serializable
data class FilmographyTitleDto(
    val id: Int = 0,
    @SerialName("media_type") val mediaType: String = "movie",
    val title: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("release_date") val releaseDate: String = "",
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("vote_count") val voteCount: Int = 0,
    val popularity: Double = 0.0,
    val role: String = "",
    /** False when the catalogue does not hold it — worth seeing, not hiding. */
    val available: Boolean = true
) {
    val resolvedTitle: String get() = title
    val year: String get() = releaseDate.take(4)
}


@Immutable
@Serializable
data class FilmographySectionDto(
    val department: String = "",
    val count: Int = 0,
    val titles: List<FilmographyTitleDto> = emptyList()
)


@Immutable
@Serializable
data class FilmographyCountsDto(val total: Int = 0, val available: Int = 0)


@Immutable
@Serializable
data class FilmographyDto(
    val id: Int = 0,
    val name: String = "",
    @SerialName("profile_path") val profilePath: String? = null,
    val biography: String = "",
    @SerialName("known_for") val knownFor: String = "",
    val birthday: String = "",
    val sections: List<FilmographySectionDto> = emptyList(),
    val counts: FilmographyCountsDto? = null
)


@Immutable
@Serializable
data class StudioDto(
    val id: Int = 0,
    val name: String = "",
    @SerialName("logo_path") val logoPath: String? = null,
    val kind: String = "company"
)


@Immutable
@Serializable
data class StudioSearchResponse(val results: List<StudioDto> = emptyList())


@Immutable
@Serializable
data class StudioPageDto(
    val id: Int = 0,
    val name: String = "",
    @SerialName("logo_path") val logoPath: String? = null,
    val kind: String = "company",
    val titles: List<MediaItemDto> = emptyList()
)


@Immutable
@Serializable
data class WatchlistDto(
    @SerialName("tmdb_id") val tmdbId: Int = 0,
    @SerialName("media_type") val mediaType: String = "movie",
    val title: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("weightedRating") val weightedRating: Double? = null,
    @SerialName("release_year") val releaseYear: String = "",
    @SerialName("release_date") val releaseDate: String = "",
    @SerialName("added_at") val addedAt: String = ""
)

/* ------------------------------------------------------------------ party */


@Immutable
@Serializable
data class PartyRoomDto(
    val id: String = "",
    val roomId: String = "",
    val code: String = "",
    val host: String = "",
    val isHost: Boolean = false,
    val mediaType: String = "movie",
    val tmdbId: Int = 0,
    val season: Int = 0,
    val episode: Int = 0,
    val title: String = "",
    val infoHash: String = "",
    val isLocal: Boolean = false,
    val currentTimeSec: Double = 0.0,
    val isPlaying: Boolean = false,
    val members: List<PartyMemberDto> = emptyList()
)


@Immutable
@Serializable
data class PartyMemberDto(
    val id: String = "",
    val name: String = "",
    val isHost: Boolean = false
)


@Immutable
@Serializable
data class PartyEventDto(
    val type: String = "",
    val members: List<PartyMemberDto> = emptyList(),
    val sender: String = "",
    val message: String = "",
    val currentTimeSec: Double = 0.0,
    val isPlaying: Boolean = false,
    val tmdbId: Int = 0,
    val mediaType: String = "",
    val season: Int = 0,
    val episode: Int = 0,
    val title: String = "",
    val infoHash: String = "",
    val isLocal: Boolean = false
)

/* ------------------------------------------------------------------ intro tracks */

/**
 * One launch-intro track the server can hand over. Everything here is already a
 * treated 48 kHz WAV; the server converts anything else in the background and
 * leaves it out of the list until it is ready, so the app never downloads a file
 * it cannot decode.
 */

@Immutable
@Serializable
data class IntroTrackDto(
    val name: String = "",
    val size: Long = 0,
    val mtimeMs: Long = 0,
    val durationMs: Int = 0,
    /** The file this was converted from, when it was converted. */
    val source: String = "",
    /**
     * Loudness per 20 ms, 0..100, from the server. Lets any visual move with the
     * music without decoding audio on the TV. Empty when unavailable.
     */
    val envelope: List<Int> = emptyList()
)


@Immutable
@Serializable
data class IntroTracksResponse(
    /** The name in choice.txt, or empty for "pick at random". */
    val pick: String = "",
    val tracks: List<IntroTrackDto> = emptyList(),
    /** Files that were just sent off to be converted. */
    val pending: List<String> = emptyList(),
    /**
     * The playlist from `intros.json`. Empty entries means "rotate everything in
     * the folder", which is the behaviour when no playlist has been written.
     */
    val manifest: IntroManifestDto? = null
)

/**
 * One line of the playlist: which file, how often, and which visuals to pair
 * with it. Unset fields fall back to the app's chosen intro.
 */

@Immutable
@Serializable
data class IntroManifestEntryDto(
    val id: String = "",
    val file: String = "",
    val weight: Int = 1,
    val enabled: Boolean = true,
    val note: String = "",
    /** An [local.mediahub.tv.intro.IntroCatalogue] id, or empty for the app's choice. */
    val visuals: String = "",
    val accent: String = "",
    val highlight: String = "",
    val backdrop: String = "",
    val wordmark: String = "",
    val volume: Float = -1f,
    val logoScale: Float = -1f,
    val logoSizeDp: Float = -1f,
    val wordmarkSizeSp: Float = -1f,
    val letterGapDp: Float = -1f,
    val streakCount: Int = -1,
    val burstRays: Int = -1,
    val ringCount: Int = -1,
    val ruleWidthDp: Float = -1f,
    val showLogo: Boolean? = null,
    val showWordmark: Boolean? = null,
    val showRule: Boolean? = null,
    val showStreaks: Boolean? = null,
    val showBurst: Boolean? = null,
    val showRings: Boolean? = null,
    val showGlow: Boolean? = null,
    /** A PNG/JPG in `assets/`, e.g. `intros/art/nebula.png`. Empty means none. */
    val artAsset: String = "",
    val artOpacity: Float = -1f,
    /** Scale the glow with the music's loudness. */
    val pulseToSound: Boolean? = null,
    /** Pacing overrides, in milliseconds. Negative means "keep the spec's". */
    val leadMs: Int = -1,
    val tailMs: Int = -1,
    val exitMs: Int = -1,
    val fullBuildMs: Float = -1f,
    val bundledTrackMs: Int = -1,
    val minTrackMs: Int = -1
)


@Immutable
@Serializable
data class IntroManifestDto(
    val version: Int = 1,
    val entries: List<IntroManifestEntryDto> = emptyList()
)

/* ------------------------------------------------------------------ tv control */


@Immutable
@Serializable
data class TvDesignMetricsDto(
    val buttonScale: Float = 1.0f,
    val buttonPaddingH: Float = 18f,
    val buttonPaddingV: Float = 10f,
    val chipScale: Float = 1.0f,
    val cardScale: Float = 1.0f,
    val cardGap: Float = 14f,
    val cardCornerRadius: Float = 10f,
    val textScale: Float = 1.0f,
    val previewPanelRatio: Float = 0.42f,
    val sectionSpacing: Float = 16f,
    val screenPaddingH: Float = 40f,
    val headerHeightScale: Float = 1.0f,
    val gridColumns: Int = 0
) {
    val safeButtonScale: Float get() = if (buttonScale.isFinite() && buttonScale > 0.05f) buttonScale else 1.0f
    val safeButtonPaddingH: Float get() = if (buttonPaddingH.isFinite() && buttonPaddingH >= 0f) buttonPaddingH else 18f
    val safeButtonPaddingV: Float get() = if (buttonPaddingV.isFinite() && buttonPaddingV >= 0f) buttonPaddingV else 10f
    val safeChipScale: Float get() = if (chipScale.isFinite() && chipScale > 0.05f) chipScale else 1.0f
    val safeCardScale: Float get() = if (cardScale.isFinite() && cardScale > 0.05f) cardScale else 1.0f
    val safeCardGap: Float get() = if (cardGap.isFinite() && cardGap >= 0f) cardGap else 14f
    val safeCardCornerRadius: Float get() = if (cardCornerRadius.isFinite() && cardCornerRadius >= 0f) cardCornerRadius else 10f
    val safeTextScale: Float get() = if (textScale.isFinite() && textScale > 0.05f) textScale else 1.0f
    val safePreviewPanelRatio: Float get() = if (previewPanelRatio.isFinite()) previewPanelRatio.coerceIn(0.18f, 0.78f) else 0.42f
    val safeSectionSpacing: Float get() = if (sectionSpacing.isFinite() && sectionSpacing >= 0f) sectionSpacing else 16f
    val safeScreenPaddingH: Float get() = if (screenPaddingH.isFinite() && screenPaddingH >= 0f) screenPaddingH else 40f
    val safeHeaderHeightScale: Float get() = if (headerHeightScale.isFinite() && headerHeightScale > 0.05f) headerHeightScale else 1.0f
    val safeGridColumns: Int get() = if (gridColumns > 0) gridColumns else 0
}


@Immutable
@Serializable
data class TvDesignConfigDto(
    val version: Int = 2,
    val downloadsLayout: String = "accordion-expand",
    val navShellLayout: String = "classic-topbar",
    val homeLayout: String = "classic-billboard",
    val detailLayout: String = "classic-cinematic",
    val detailEpisodesLayout: String = "episodes-rail",
    val detailSuggestedLayout: String = "suggested-backdrop-rail",
    val detailCastLayout: String = "cast-portrait-rail",
    val detailInfoLayout: String = "info-classic-split",
    val searchLayout: String = "search-full-dossier",
    val browseLayout: String = "classic-grid",
    val myListLayout: String = "classic-grid",
    val sourcesLayout: String = "enhanced-list",
    val seasonEpisodesLayout: String = "season-list-classic",
    val fullCreditsLayout: String = "credits-classic",
    val personLayout: String = "person-classic",
    val studioLayout: String = "studio-classic",
    val settingsLayout: String = "settings-classic",
    val partyLayout: String = "party-classic",
    val profilesLayout: String = "profiles-classic",
    val playerHudLayout: String = "player-classic",
    val metrics: TvDesignMetricsDto = TvDesignMetricsDto(),
    val screenMetrics: Map<String, TvDesignMetricsDto> = emptyMap()
) {
    fun metricsFor(screenKey: String): TvDesignMetricsDto = screenMetrics[screenKey] ?: metrics
}


@Immutable
@Serializable
data class TvControlConfigResponseDto(
    val deviceId: String = "",
    val friendlyName: String = "",
    val effectiveDesign: TvDesignConfigDto = TvDesignConfigDto(),
    val globalDesign: TvDesignConfigDto = TvDesignConfigDto(),
    val hasOverride: Boolean = false,
    val updatedAt: String? = null
)
