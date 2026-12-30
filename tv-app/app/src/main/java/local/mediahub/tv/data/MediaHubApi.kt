package local.mediahub.tv.data

import androidx.media3.datasource.okhttp.OkHttpDataSource
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import local.mediahub.tv.core.ApiClient
import local.mediahub.tv.core.DeleteDownloadResponseDto
import local.mediahub.tv.core.DiscoveryRowsResponse
import local.mediahub.tv.core.DownloadSpecsResponseDto
import local.mediahub.tv.core.DownloadsResponse
import local.mediahub.tv.core.EnrichedMediaResponse
import local.mediahub.tv.core.IntroTracksResponse
import local.mediahub.tv.core.LinkPollResponse
import local.mediahub.tv.core.LinkStartRequest
import local.mediahub.tv.core.LinkStartResponse
import local.mediahub.tv.core.LoginRequest
import local.mediahub.tv.core.MeResponse
import local.mediahub.tv.core.MediaHubJson
import local.mediahub.tv.core.PartyRoomDto
import local.mediahub.tv.core.ProfileDto
import local.mediahub.tv.core.TrailerPrepareDto
import local.mediahub.tv.core.ProfilesResponse
import local.mediahub.tv.core.ProgressDto
import local.mediahub.tv.core.ProgressResolveDto
import local.mediahub.tv.core.ProgressUpdate
import local.mediahub.tv.core.QbitTorrentDto
import local.mediahub.tv.core.ResultsResponse
import local.mediahub.tv.core.SeasonEpisodesResponse
import local.mediahub.tv.core.TmdbImagesDto
import local.mediahub.tv.core.TvControlConfigResponseDto
import local.mediahub.tv.core.PersonSearchResponse
import local.mediahub.tv.core.FilmographyDto
import local.mediahub.tv.core.StudioSearchResponse
import local.mediahub.tv.core.StudioPageDto
import local.mediahub.tv.core.TitleCreditsDto
import local.mediahub.tv.core.SourcesResponse
import local.mediahub.tv.core.StreamMetaDto
import local.mediahub.tv.core.SubPrefsDto
import local.mediahub.tv.core.SubtitleResponse
import local.mediahub.tv.core.WatchlistDto
import java.net.URLEncoder

/**
 * The complete MediaHub API surface used by the TV app.
 *
 * Every method maps to an endpoint already used by the web client, so the
 * native app and the browser stay in lock-step on the same account data.
 */
class MediaHubApi(private val api: ApiClient) {

    /** The cover-label document the label editor writes. */
    suspend fun labelConfig(): local.mediahub.tv.core.LabelConfigResponse =
        api.getAs("/api/labels/config", timeoutSeconds = 25)

    /** The absolute URL for a server path. */
    fun absoluteUrl(path: String): String = api.absolute(path)

    /** A cookie-aware source, for video the player fetches itself. */
    fun videoDataSourceFactory(): OkHttpDataSource.Factory = OkHttpDataSource.Factory(api.http)

    /* ------------------------------------------------------------------ auth */

    suspend fun me(): MeResponse = api.getAs("/api/auth/me", timeoutSeconds = 20)

    suspend fun login(username: String, password: String): MeResponse? {
        val body = MediaHubJson.encodeToString(LoginRequest(username, password))
        api.post("/api/auth/login", body, timeoutSeconds = 25)
        return runCatching { me() }.getOrNull()
    }

    suspend fun logout() {
        runCatching { api.post("/api/auth/logout", "{}", timeoutSeconds = 15) }
        api.clearSession()
    }

    suspend fun startLink(deviceId: String, deviceName: String): LinkStartResponse {
        val body = MediaHubJson.encodeToString(LinkStartRequest(deviceId, deviceName))
        return api.postAs("/tv-api/link/start", body, timeoutSeconds = 20)
    }

    suspend fun pollLink(pollToken: String): LinkPollResponse =
        api.getAs("/tv-api/link/poll?pollToken=${enc(pollToken)}", timeoutSeconds = 20)

    /* ------------------------------------------------------------------ profiles */

    suspend fun profiles(): ProfilesResponse = api.getAs("/api/profiles")

    suspend fun switchProfile(profileId: Int): MeResponse {
        api.post("/api/profiles/switch", """{"profileId":$profileId}""")
        return me()
    }

    suspend fun createProfile(name: String, color: String, icon: String): ProfilesResponse {
        val body = buildJsonObject {
            put("profileName", name)
            put("avatarColor", color)
            put("avatarIcon", icon)
        }.toString()
        api.post("/api/profiles", body)
        return profiles()
    }

    suspend fun updateProfile(profile: ProfileDto): ProfilesResponse {
        val body = buildJsonObject {
            put("profileName", profile.name)
            put("avatarColor", profile.avatarColor)
            put("avatarIcon", profile.avatarIcon)
        }.toString()
        api.patch("/api/profiles/${profile.id}", body)
        return profiles()
    }

    suspend fun deleteProfile(profileId: Int): ProfilesResponse {
        api.delete("/api/profiles/$profileId")
        return profiles()
    }

    /**
     * Saves one profile-level preference on the server. The server merges it
     * into the profile's existing object, so a preference this build does not
     * know about survives.
     */
    suspend fun saveProfilePrefs(profileId: Int, prefs: kotlinx.serialization.json.JsonObject) {
        api.post("/api/profiles/$profileId/preferences", prefs.toString(), timeoutSeconds = 20)
    }

    /* ------------------------------------------------------------------ discovery */

    suspend fun discoveryRows(limit: Int = 40): DiscoveryRowsResponse =
        api.getAs("/api/discovery/rows?limit=$limit", timeoutSeconds = 45)

    suspend fun forYou(): ResultsResponse =
        api.getAs("/api/discovery/for-you", timeoutSeconds = 45)

    suspend fun trending(): ResultsResponse =
        api.getAs("/api/discovery/trending-unbiased", timeoutSeconds = 45)

    suspend fun curatedFeed(feedKey: String, limit: Int = 40): ResultsResponse =
        api.getAs("/api/discovery/curated/${enc(feedKey)}?limit=$limit", timeoutSeconds = 45)

    suspend fun search(query: String, limit: Int = 40, page: Int = 1): ResultsResponse =
        api.getAs(
            "/api/search/smart?query=${enc(query)}&limit=$limit&page=$page",
            timeoutSeconds = 45
        )

    suspend fun catalog(
        type: String,
        sortBy: String,
        minVotes: String,
        genre: String,
        decade: String,
        page: Int,
        limit: Int = 60,
        minRating: String = "",
        minRuntime: Int = 0,
        maxRuntime: Int = 0,
        language: String = "",
        watchlistMode: String = "both"
    ): ResultsResponse {
        val params = buildString {
            append("/api/catalog/query?type=").append(enc(type))
            append("&sortBy=").append(enc(sortBy))
            append("&minVotes=").append(enc(minVotes))
            append("&page=").append(page)
            append("&limit=").append(limit)
            if (genre.isNotEmpty()) append("&genre=").append(enc(genre))
            if (decade.isNotEmpty()) {
                append("&dateGte=").append(decade).append("-01-01")
                append("&dateLte=").append(decade.toInt() + 9).append("-12-31")
            }
            if (minRating.isNotEmpty()) append("&minRating=").append(enc(minRating))
            if (minRuntime > 0) append("&minRuntime=").append(minRuntime)
            if (maxRuntime > 0) append("&maxRuntime=").append(maxRuntime)
            if (language.isNotEmpty()) append("&language=").append(enc(language))
            if (watchlistMode == "in" || watchlistMode == "out") {
                append("&watchlistMode=").append(watchlistMode)
            }
        }
        return api.getAs(params, timeoutSeconds = 45)
    }

    /* ------------------------------------------------------------------ detail */

    suspend fun enriched(mediaType: String, tmdbId: Int): EnrichedMediaResponse =
        api.getAs("/api/media/$mediaType/$tmdbId/enriched", timeoutSeconds = 45)

    /**
     * Every credited person on a title.
     *
     * The server fetches this from TMDB the first time a title is opened and
     * keeps it, so the call is a local read after that — and it is what puts
     * the whole cast into the searchable index, not just the preview.
     */
    /** People matching a name. Local index first, TMDB behind it. */
    suspend fun searchPeople(query: String): PersonSearchResponse =
        api.getAs("/api/people/search?query=${enc(query)}", timeoutSeconds = 30)

    /** The trending cast for the empty search bar. */
    suspend fun peoplePopular(limit: Int = 10): PersonSearchResponse =
        api.getAs("/api/people/popular?limit=$limit", timeoutSeconds = 30)

    /** Everyone a person worked with, grouped, most popular first in each group. */
    suspend fun personFilmography(personId: Int): FilmographyDto =
        api.getAs("/api/people/$personId", timeoutSeconds = 45)

    /** Production companies and TV networks matching a name, mixed. */
    suspend fun searchStudios(query: String): StudioSearchResponse =
        api.getAs("/api/studios/search?query=${enc(query)}", timeoutSeconds = 30)

    /** The studios holding the most titles, for the empty search bar. */
    suspend fun studiosPopular(limit: Int = 10): StudioSearchResponse =
        api.getAs("/api/studios/popular?limit=$limit", timeoutSeconds = 30)

    /** A studio's own titles, most popular first, films and series together. */
    suspend fun studioPage(studioId: Int, kind: String): StudioPageDto =
        api.getAs("/api/studios/$studioId?kind=$kind", timeoutSeconds = 45)

    suspend fun credits(mediaType: String, tmdbId: Int): TitleCreditsDto =
        api.getAs("/api/media/$mediaType/$tmdbId/credits", timeoutSeconds = 30)

    /**
     * Starts (or joins) the server-side trailer fetch. The server answers at
     * once: ready when the file is cached, not ready while yt-dlp is working.
     */
    suspend fun prepareTrailer(mediaType: String, tmdbId: Int): TrailerPrepareDto =
        api.postAs("/api/trailer/$mediaType/$tmdbId/prepare", timeoutSeconds = 20)

    suspend fun seasonEpisodes(tmdbId: Int, season: Int): SeasonEpisodesResponse =
        api.getAs("/api/tmdb/tv/$tmdbId/season/$season", timeoutSeconds = 30)

    /** TMDB's logo artwork for a title, English preferred, text fallback if none. */
    suspend fun titleImages(mediaType: String, tmdbId: Int): TmdbImagesDto =
        api.getAs(
            "/api/tmdb/$mediaType/$tmdbId/images?include_image_language=en,null",
            timeoutSeconds = 25
        )

    /**
     * Loads the stored server address and session. The intro can be on screen
     * before the boot sequence has run, so it asks for this itself; it is
     * idempotent, so calling it twice costs nothing.
     */
    suspend fun prepare() = api.initialise()

    /* -------------------------------------------------------------- intro tunes */

    suspend fun introTracks(): IntroTracksResponse =
        api.getAs("/api/intro/tracks", timeoutSeconds = 20)

    suspend fun downloadIntroTrack(name: String, destination: java.io.File): java.io.File =
        api.downloadTo("/api/intro/track?name=" + enc(name), destination, timeoutSeconds = 60)

    /* ------------------------------------------------------------------ sources */

    suspend fun sources(
        mediaType: String,
        tmdbId: Int,
        season: Int,
        episode: Int,
        live: Boolean,
        title: String = ""
    ): SourcesResponse {
        val mode = if (live) "live" else "cached"
        // The server can resolve the title from TMDB, but sending it avoids that
        // round-trip and is what lets the indexer search build a precise query.
        // Without a title the live search has nothing to match on and filters
        // every release out, which makes every title look sourceless.
        val params = buildList {
            if (title.isNotBlank()) add("title=" + enc(title))
            if (mediaType == "tv") {
                add("season=$season")
                add("episode=$episode")
            }
        }
        val query = if (params.isEmpty()) "" else "?" + params.joinToString("&")
        return api.getAs(
            "/api/source/$mediaType/$tmdbId/$mode$query",
            timeoutSeconds = if (live) 75 else 45
        )
    }

    suspend fun streamMeta(
        infoHash: String,
        season: Int? = null,
        episode: Int? = null
    ): StreamMetaDto {
        val params = buildList {
            if (season != null && season > 0) add("season=$season")
            if (episode != null && episode > 0) add("episode=$episode")
        }
        val query = if (params.isEmpty()) "" else "?" + params.joinToString("&")
        return api.getAs("/api/stream/meta/$infoHash$query", timeoutSeconds = 30)
    }

    suspend fun subtitles(
        infoHash: String,
        tmdbId: Int,
        mediaType: String,
        season: Int,
        episode: Int
    ): SubtitleResponse {
        val query = buildString {
            append("?tmdbId=").append(tmdbId)
            append("&mediaType=").append(enc(mediaType))
            if (mediaType == "tv") append("&season=").append(season).append("&episode=").append(episode)
        }
        return api.getAs("/api/subtitles/$infoHash$query", timeoutSeconds = 25)
    }

    /* ------------------------------------------------------------------ torrents */

    suspend fun qbitStatus(): List<QbitTorrentDto> =
        api.getAs("/api/qbit/status", timeoutSeconds = 20)

    suspend fun saveToServer(
        magnetUrl: String,
        infoHash: String,
        tmdbId: Int,
        mediaType: String,
        title: String
    ): String {
        val body = buildJsonObject {
            put("magnetUrl", magnetUrl)
            put("infoHash", infoHash)
            put("makePermanent", false)
            put("driveId", "")
            put("tmdbId", tmdbId)
            put("mediaType", mediaType)
            put("title", title)
        }.toString()
        return api.post("/api/dispatch/qbittorrent", body, timeoutSeconds = 45)
    }

    suspend fun setPermanent(
        infoHash: String,
        tmdbId: Int,
        mediaType: String,
        title: String,
        permanent: Boolean
    ) {
        val body = buildJsonObject {
            put("infoHash", infoHash)
            put("tmdbId", tmdbId)
            put("mediaType", mediaType)
            put("title", title)
            put("isPermanent", permanent)
        }.toString()
        api.post("/api/torrents/permanent", body)
    }

    /* ------------------------------------------------------------------ progress / list */

    suspend fun progress(): List<ProgressDto> = api.getAs("/api/progress")

    suspend fun resolveProgress(mediaType: String, tmdbId: Int, season: Int, episode: Int): ProgressResolveDto {
        val query = if (mediaType == "tv") "?season=$season&episode=$episode" else ""
        return api.getAs("/api/progress/resolve/$mediaType/$tmdbId$query", timeoutSeconds = 25)
    }

    suspend fun saveProgress(update: ProgressUpdate) {
        api.post("/api/progress", MediaHubJson.encodeToString(update), timeoutSeconds = 20)
    }

    suspend fun deleteProgress(tmdbId: Int, mediaType: String, season: Int, episode: Int) {
        val query = buildString {
            append("?mediaType=").append(enc(mediaType))
            if (mediaType == "tv") append("&season=").append(season).append("&episode=").append(episode)
        }
        api.delete("/api/progress/$tmdbId$query")
    }

    suspend fun watchlist(): List<WatchlistDto> = api.getAs("/api/watchlist")

    /** Titles whose torrent is complete and whose file is on the drive. */
    suspend fun downloads(): DownloadsResponse = api.getAs("/api/downloads")

    /** Capacity and usage for the storage bar on Downloads. */
    suspend fun drives(): local.mediahub.tv.core.DrivesResponse =
        api.getAs("/api/drives", timeoutSeconds = 30)

    /** Deletes a completed download and its files from the server. */
    suspend fun deleteDownload(
        infoHash: String,
        unpinPermanent: Boolean = false
    ): DeleteDownloadResponseDto =
        MediaHubJson.decodeFromString(
            api.delete("/api/downloads/${enc(infoHash)}?unpin=$unpinPermanent")
        )

    /** Probed technical specs for a downloaded file or specific TV episode. */
    suspend fun downloadSpecs(
        infoHash: String,
        season: Int? = null,
        episode: Int? = null
    ): DownloadSpecsResponseDto {
        val params = buildList {
            if (season != null && season > 0) add("season=$season")
            if (episode != null && episode > 0) add("episode=$episode")
        }
        val query = if (params.isEmpty()) "" else "?" + params.joinToString("&")
        return api.getAs("/api/downloads/${enc(infoHash)}/specs$query", timeoutSeconds = 30)
    }

    suspend fun addWatchlist(item: WatchlistDto, releaseYear: String) {
        val body = buildJsonObject {
            put("tmdbId", item.tmdbId)
            put("mediaType", item.mediaType)
            put("title", item.title)
            put("posterPath", item.posterPath ?: "")
            put("releaseYear", releaseYear)
            put("releaseDate", item.releaseDate)
        }.toString()
        api.post("/api/watchlist", body)
    }

    suspend fun removeWatchlist(tmdbId: Int, mediaType: String) {
        api.delete("/api/watchlist/$tmdbId?mediaType=${enc(mediaType)}")
    }

    /* ------------------------------------------------------------------ party */

    suspend fun createParty(
        tmdbId: Int,
        mediaType: String,
        season: Int,
        episode: Int,
        title: String,
        infoHash: String,
        isLocal: Boolean,
        currentTimeSec: Double,
        isPlaying: Boolean
    ): PartyRoomDto {
        val body = buildJsonObject {
            put("tmdbId", tmdbId)
            put("mediaType", mediaType)
            put("season", season)
            put("episode", episode)
            put("title", title)
            put("infoHash", infoHash)
            put("isLocal", isLocal)
            put("currentTimeSec", currentTimeSec)
            put("isPlaying", isPlaying)
        }.toString()
        return api.postAs("/api/party/create", body)
    }

    suspend fun party(roomId: String): PartyRoomDto =
        api.getAs("/api/party/${enc(roomId)}", timeoutSeconds = 25)

    suspend fun partyAction(roomId: String, payload: kotlinx.serialization.json.JsonObject) {
        api.post("/api/party/${enc(roomId)}/action", payload.toString(), timeoutSeconds = 20)
    }

    suspend fun partySync(roomId: String, timeSec: Double, playing: Boolean) {
        api.post(
            "/api/party/${enc(roomId)}/action",
            buildJsonObject {
                put("action", "sync")
                put("currentTimeSec", timeSec)
                put("isPlaying", playing)
            }.toString(),
            timeoutSeconds = 15
        )
    }

    suspend fun partyChat(roomId: String, message: String) {
        api.post(
            "/api/party/${enc(roomId)}/action",
            buildJsonObject {
                put("action", "chat")
                put("message", message)
            }.toString(),
            timeoutSeconds = 15
        )
    }

    suspend fun partyAnnounceMedia(roomId: String, room: PartyRoomDto) {
        api.post(
            "/api/party/${enc(roomId)}/action",
            buildJsonObject {
                put("action", "media")
                put("tmdbId", room.tmdbId)
                put("mediaType", room.mediaType)
                put("season", room.season)
                put("episode", room.episode)
                put("title", room.title)
                put("infoHash", room.infoHash)
                put("isLocal", room.isLocal)
            }.toString(),
            timeoutSeconds = 15
        )
    }

    /* ------------------------------------------------------------------ tv control */

    suspend fun tvControlConfig(deviceId: String): TvControlConfigResponseDto =
        api.getAs("/api/tv/control/config?deviceId=${enc(deviceId)}", timeoutSeconds = 20)

    suspend fun postTvControlHeartbeat(payload: String) {
        api.post("/api/tv/control/heartbeat", payload, timeoutSeconds = 15)
    }

    /* ------------------------------------------------------------------ misc */

    /**
     * Subtitle look, shared with the web app so a size chosen on the phone
     * shows up on the TV. `bgOpacity` is a string like "0.75" for parity with
     * the server's JSON shape.
     */
    suspend fun saveSubPrefs(prefs: SubPrefsDto) {
        val body = buildJsonObject {
            put("subPrefs", buildJsonObject {
                put("fontSize", prefs.fontSize)
                put("color", prefs.color)
                put("bgOpacity", prefs.bgOpacity)
                put("bgColor", prefs.bgColor)
                put("weight", prefs.weight)
                put("edge", prefs.edge)
                put("position", prefs.position)
                put("font", prefs.font)
                put("defaultOn", prefs.defaultOn)
                put("maxLines", prefs.maxLines)
            })
        }.toString()
        api.post("/api/auth/preferences", body, timeoutSeconds = 20)
    }

    suspend fun discordRpc(title: String, state: String, current: Double, total: Double) {
        runCatching {
            api.post(
                "/api/discord/rpc",
                buildJsonObject {
                    put("title", title)
                    put("state", state)
                    put("currentTimeSec", current)
                    put("totalDurationSec", total)
                }.toString(),
                timeoutSeconds = 10
            )
        }
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
}
