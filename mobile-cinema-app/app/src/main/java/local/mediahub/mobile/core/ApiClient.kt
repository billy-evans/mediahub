package local.mediahub.mobile.core

import androidx.media3.datasource.okhttp.OkHttpDataSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class ApiException(val status: Int, override val message: String) : IOException(message)

/**
 * Typed HTTP client with strictly host-scoped `mh_session` cookie persistence
 * (never leaks session cookies to external hosts like TMDB).
 */
class ApiClient(
    private val settings: SettingsStore?,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    @Volatile var primaryUrl: String = ""
    @Volatile var fallbackUrl: String = ""
    @Volatile var activeUrl: String = ""
    @Volatile var activeRouteName: String = "Primary"
    @Volatile var sessionCookie: String? = null

    private val allowedHosts: Set<String>
        get() = listOf(primaryUrl, fallbackUrl, activeUrl)
            .mapNotNull { it.takeIf(String::isNotBlank)?.toHttpUrlOrNull()?.host?.lowercase() }
            .toSet()

    internal val cookieJar: CookieJar = object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            if (url.host.lowercase() !in allowedHosts) return
            val session = cookies.firstOrNull { it.name == SESSION_COOKIE } ?: return
            if (session.value.isBlank() || session.expiresAt <= System.currentTimeMillis()) return
            sessionCookie = session.value
            scope.launch { settings?.setSessionCookie(session.value) }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val token = sessionCookie ?: return emptyList()
            if (url.host.lowercase() !in allowedHosts) return emptyList()
            return listOf(
                Cookie.Builder()
                    .name(SESSION_COOKIE)
                    .value(token)
                    .domain(url.host)
                    .path("/")
                    .build()
            )
        }
    }

    val http: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun videoDataSourceFactory(): OkHttpDataSource.Factory = OkHttpDataSource.Factory(http)

    suspend fun initialise(): ResolvedRoute? {
        primaryUrl = settings?.primaryUrlOnce().orEmpty()
        fallbackUrl = settings?.fallbackUrlOnce().orEmpty()
        sessionCookie = settings?.sessionCookieOnce()
        val resolved = ServerRouter.resolveBestRoute(primaryUrl, fallbackUrl)
        if (resolved != null) {
            activeUrl = resolved.activeUrl
            activeRouteName = resolved.routeName
        } else {
            activeUrl = ""
        }
        return resolved
    }

    suspend fun configureServers(primary: String, fallback: String): ResolvedRoute? {
        primaryUrl = SettingsStore.normaliseUrl(primary)
        fallbackUrl = SettingsStore.normaliseUrl(fallback)
        settings?.setServerUrls(primaryUrl, fallbackUrl)
        val resolved = ServerRouter.resolveBestRoute(primaryUrl, fallbackUrl)
        activeUrl = resolved?.activeUrl.orEmpty()
        activeRouteName = resolved?.routeName ?: "Primary"
        return resolved
    }

    fun isConfigured(): Boolean = activeUrl.isNotBlank()
    fun hasSession(): Boolean = !sessionCookie.isNullOrBlank()

    suspend fun clearSession() {
        sessionCookie = null
        settings?.setSessionCookie(null)
    }

    fun absolute(path: String): String =
        if (path.startsWith("http://", true) || path.startsWith("https://", true)) path
        else activeUrl.trimEnd('/') + path

    fun imageUrl(path: String?, size: String = "w500"): String? {
        if (path.isNullOrBlank()) return null
        if (path.startsWith("http://", true) || path.startsWith("https://", true)) return path
        return "https://image.tmdb.org/t/p/$size$path"
    }

    fun streamUrl(
        infoHash: String,
        isLocal: Boolean,
        quality: String = "orig",
        season: Int = 0,
        episode: Int = 0,
        startSec: Double = 0.0
    ): String {
        val cleanQuality = SettingsStore.normaliseQuality(quality)
        val encodedHash = enc(infoHash)
        if (cleanQuality == "orig") {
            return absolute(if (isLocal) "/api/stream/local/$encodedHash" else "/api/stream/$encodedHash")
        }
        val params = buildList {
            add("quality=$cleanQuality")
            if (season > 0) add("season=$season")
            if (episode > 0) add("episode=$episode")
            if (startSec > 1.0) add("start=${startSec.toLong()}")
        }.joinToString("&")
        return absolute("/api/stream/transcode/$encodedHash?$params")
    }

    /* ----------------------------------------------------------- API calls */

    suspend fun login(username: String, password: String): MeResponse {
        val body = MediaHubJson.encodeToString(LoginRequest(username.trim(), password))
        raw("POST", "/api/auth/login", body)
        return me()
    }

    suspend fun me(): MeResponse = getAs("/api/auth/me")

    suspend fun logout() {
        runCatching { raw("POST", "/api/auth/logout", "{}") }
        clearSession()
    }

    suspend fun profiles(): ProfilesResponse = getAs("/api/profiles")

    suspend fun switchProfile(profileId: Int): MeResponse {
        raw("POST", "/api/profiles/switch", buildJsonObject { put("profileId", profileId) }.toString())
        return me()
    }

    suspend fun discoveryRows(limit: Int = 25): List<RowDto> =
        getAs<DiscoveryRowsResponse>("/api/discovery/rows?limit=$limit").rows

    suspend fun searchSmart(query: String, limit: Int = 30): List<MediaItemDto> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        return getAs<ResultsResponse>("/api/search/smart?query=${enc(q)}&limit=$limit").results
            .filter { it.resolvedId > 0 && it.resolvedTitle.isNotBlank() }
    }

    suspend fun enriched(mediaType: String, tmdbId: Int): EnrichedMediaResponse =
        getAs("/api/media/${enc(mediaType)}/$tmdbId/enriched")

    suspend fun seasonEpisodes(tmdbId: Int, season: Int): List<EpisodeDto> =
        getAs<SeasonEpisodesResponse>("/api/tmdb/tv/$tmdbId/season/$season").episodes

    suspend fun sources(
        mediaType: String,
        tmdbId: Int,
        title: String,
        season: Int = 0,
        episode: Int = 0,
        live: Boolean = false
    ): List<StreamDto> {
        val mode = if (live) "live" else "cached"
        val params = buildList {
            if (title.isNotBlank()) add("title=${enc(title)}")
            if (mediaType == "tv" && season > 0 && episode > 0) {
                add("season=$season")
                add("episode=$episode")
            }
        }
        val qs = if (params.isEmpty()) "" else "?" + params.joinToString("&")
        return getAs<SourcesResponse>("/api/source/${enc(mediaType)}/$tmdbId/$mode$qs").streams
    }

    suspend fun streamMeta(infoHash: String, season: Int = 0, episode: Int = 0): StreamMetaDto {
        val params = buildList {
            if (season > 0) add("season=$season")
            if (episode > 0) add("episode=$episode")
        }
        val qs = if (params.isEmpty()) "" else "?" + params.joinToString("&")
        return getAs("/api/stream/meta/${enc(infoHash)}$qs")
    }

    suspend fun watchlist(): List<WatchlistDto> = getAs("/api/watchlist")

    suspend fun addWatchlist(item: MediaItemDto) {
        val body = buildJsonObject {
            put("tmdbId", item.resolvedId)
            put("mediaType", item.resolvedMediaType)
            put("title", item.resolvedTitle)
            item.resolvedPosterPath?.let { put("posterPath", it) }
            put("releaseDate", item.releaseDate.ifBlank { item.firstAirDate })
        }.toString()
        raw("POST", "/api/watchlist", body)
    }

    suspend fun removeWatchlist(tmdbId: Int, mediaType: String) {
        raw("DELETE", "/api/watchlist/$tmdbId?mediaType=${enc(mediaType)}", null)
    }

    suspend fun saveProgress(update: ProgressUpdate) {
        raw("POST", "/api/progress", MediaHubJson.encodeToString(update))
    }

    suspend fun updateManifest(): UpdateManifestResponse = getAs("/api/updates/manifest")

    /* ---------------------------------------------------- TV Remote & Queue */

    suspend fun tvDevices(): List<TvFleetDevice> =
        getAs<TvFleetResponse>("/api/tv/control/devices").devices

    suspend fun sendTvCommand(deviceId: String, payloadJson: String): String =
        raw("POST", "/api/tv/control/devices/${enc(deviceId.ifBlank { "all" })}/command", payloadJson)

    suspend fun tvQueue(): List<TvQueueItem> =
        getAs<TvQueueResponse>("/api/tv/control/queue").queue

    suspend fun removeTvQueueItem(id: String): List<TvQueueItem> =
        MediaHubJson.decodeFromString<TvQueueResponse>(
            raw("DELETE", "/api/tv/control/queue/${enc(id.trim())}", null)
        ).queue

    suspend fun clearTvQueue(): List<TvQueueItem> =
        MediaHubJson.decodeFromString<TvQueueResponse>(
            raw("DELETE", "/api/tv/control/queue", null)
        ).queue

    suspend fun playNextQueued(deviceId: String): String =
        sendTvCommand(deviceId, buildJsonObject { put("command", "playNextQueued") }.toString())

    /* ------------------------------------------------------------ Ops Inbox */

    suspend fun getInbox(): OpsInboxState = getAs("/api/inbox")

    suspend fun markNeedDone(id: String): OpsInboxState =
        MediaHubJson.decodeFromString(raw("POST", "/api/inbox/needs/${enc(id.trim())}/done", "{}"))

    suspend fun replyQuestion(id: String, reply: String): OpsInboxState =
        MediaHubJson.decodeFromString(
            raw(
                "POST",
                "/api/inbox/questions/${enc(id.trim())}/reply",
                buildJsonObject { put("reply", reply.trim()) }.toString()
            )
        )

    suspend fun addNote(text: String): OpsInboxState =
        MediaHubJson.decodeFromString(
            raw("POST", "/api/inbox/notes", buildJsonObject { put("text", text.trim()) }.toString())
        )

    suspend fun deleteNote(id: String): OpsInboxState =
        MediaHubJson.decodeFromString(raw("DELETE", "/api/inbox/notes/${enc(id.trim())}", null))

    suspend fun downloadTo(path: String, dest: File): File = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(absolute(path)).get().build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw ApiException(resp.code, "Download failed (HTTP ${resp.code})")
            val body = resp.body ?: throw ApiException(500, "Empty download body")
            dest.parentFile?.mkdirs()
            dest.outputStream().use { out -> body.byteStream().copyTo(out) }
        }
        dest
    }

    /* ----------------------------------------------------------- internals */

    private suspend inline fun <reified T> getAs(path: String): T =
        MediaHubJson.decodeFromString(raw("GET", path, null))

    internal suspend fun raw(method: String, path: String, body: String?): String = withContext(Dispatchers.IO) {
        if (activeUrl.isBlank()) throw ApiException(0, "Server URL not configured")
        val reqBody = body?.toRequestBody(JSON_MEDIA)
        val req = Request.Builder()
            .url(absolute(path))
            .method(method, reqBody)
            .header("Accept", "application/json")
            .build()
        http.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val errMsg = extractError(text) ?: "Request failed (HTTP ${resp.code})"
                throw ApiException(resp.code, errMsg)
            }
            text
        }
    }

    private fun extractError(body: String): String? = runCatching {
        val obj = MediaHubJson.parseToJsonElement(body) as? JsonObject
        obj?.get("error")?.jsonPrimitive?.contentOrNull
            ?: obj?.get("message")?.jsonPrimitive?.contentOrNull
    }.getOrNull()

    private fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")

    companion object {
        const val SESSION_COOKIE = "mh_session"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }
}
