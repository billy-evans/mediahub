package local.mediahub.tv.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import local.mediahub.tv.BuildConfig
import java.io.IOException
import java.util.concurrent.TimeUnit

class ApiException(val status: Int, message: String) : IOException(message)

@Serializable
data class SharedQueueItemDto(
    val id: String = "",
    val tmdbId: Int = 0,
    val mediaType: String = "movie",
    val title: String = "",
    val season: Int? = null,
    val episode: Int? = null,
    val addedBy: String = "",
    val addedAt: String = ""
)

@Serializable
data class SharedQueueResponseDto(
    val queue: List<SharedQueueItemDto> = emptyList()
)

@Serializable
private data class SharedQueueConsumeRequest(
    val id: String
)

@Serializable
data class SharedQueueConsumeResponseDto(
    val ok: Boolean = false,
    val consumed: Boolean = false
)

@Serializable
private data class SharedQueueAddRequest(
    val mediaType: String,
    val tmdbId: Int,
    val title: String,
    val season: Int? = null,
    val episode: Int? = null
)

/**
 * Thin, typed wrapper over the MediaHub HTTP API.
 *
 * Session handling mirrors the browser exactly: the server issues an
 * `mh_session` cookie and every later call presents it. Keeping the cookie in
 * a [CookieJar] means the link-code flow, the password flow and profile
 * switching all "just work" without bespoke token plumbing.
 */
class ApiClient(
    private val settings: SettingsStore?,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {

    @Volatile
    private var baseUrl: String = BuildConfig.DEFAULT_SERVER_URL

    @Volatile
    private var fallbackBaseUrl: String = ""

    @Volatile
    private var sessionCookie: String? = null

    private val cookieJar = object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val session = cookies.firstOrNull { it.name == SESSION_COOKIE } ?: return
            // A 401 makes the server send a cleared mh_session. That is not a
            // sign-out: treating it as one overwrote the saved session with an
            // empty value, so the next launch (or the next reinstall) found no
            // cookie and showed the link-code screen even though the session on
            // the server was still valid. Keep the saved token; only an explicit
            // sign-out clears it.
            if (session.value.isBlank() || session.expiresAt <= System.currentTimeMillis()) {
                return
            }
            sessionCookie = session.value
            scope.launch { settings?.setSessionCookie(session.value) }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val value = sessionCookie ?: return emptyList()
            val primaryHost = baseUrl.toHttpUrlOrNull()?.host
            val fallbackHost = fallbackBaseUrl.takeIf { it.isNotBlank() }?.toHttpUrlOrNull()?.host
            val matchesHost = (primaryHost != null && url.host.equals(primaryHost, ignoreCase = true)) ||
                (fallbackHost != null && url.host.equals(fallbackHost, ignoreCase = true))
            if (!matchesHost) return emptyList()
            return listOf(
                Cookie.Builder()
                    .name(SESSION_COOKIE)
                    .value(value)
                    .domain(url.host)
                    .path("/")
                    .build()
            )
        }
    }

    val http: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /** Long-lived client for stream/SSE requests that deliberately outlive a normal call. */
    val streamingHttp: OkHttpClient = http.newBuilder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    suspend fun initialise() {
        baseUrl = settings?.serverUrlOnce() ?: BuildConfig.DEFAULT_SERVER_URL
        fallbackBaseUrl = settings?.fallbackServerUrlOnce() ?: ""
        sessionCookie = settings?.sessionCookieOnce()
    }

    fun currentBaseUrl(): String = baseUrl

    suspend fun setBaseUrl(url: String) {
        val clean = SettingsStore.normaliseServerUrl(url)
        baseUrl = clean
        settings?.setServerUrl(clean)
    }

    fun currentFallbackBaseUrl(): String = fallbackBaseUrl

    suspend fun setFallbackBaseUrl(url: String) {
        val trimmed = url.trim()
        val clean = if (trimmed.isEmpty()) "" else SettingsStore.normaliseServerUrl(trimmed)
        fallbackBaseUrl = clean
        settings?.setFallbackServerUrl(clean)
    }

    fun hasSession(): Boolean = !sessionCookie.isNullOrBlank()

    suspend fun clearSession() {
        sessionCookie = null
        settings?.setSessionCookie(null)
    }

    fun absolute(path: String): String = if (path.startsWith("http")) path else baseUrl + path

    fun imageUrl(path: String?, size: String = "original"): String? {
        if (path.isNullOrBlank()) return null
        if (path.startsWith("http")) return path
        return "https://image.tmdb.org/t/p/$size$path"
    }

    fun streamUrl(infoHash: String, isLocal: Boolean): String =
        absolute(if (isLocal) "/api/stream/local/$infoHash" else "/api/stream/$infoHash")

    fun transcodeUrl(infoHash: String): String = absolute("/api/stream/transcode/$infoHash")

    /* ------------------------------------------------------------------ verbs */

    suspend fun getRaw(path: String, timeoutSeconds: Long = 30): String =
        execute(Request.Builder().url(absolute(path)).get().build(), timeoutSeconds)

    suspend fun get(path: String, timeoutSeconds: Long = 30): JsonElement =
        MediaHubJson.parseToJsonElement(getRaw(path, timeoutSeconds))

    suspend inline fun <reified T> getAs(path: String, timeoutSeconds: Long = 30): T =
        MediaHubJson.decodeFromString(getRaw(path, timeoutSeconds))

    suspend fun post(path: String, body: String = "{}", timeoutSeconds: Long = 60): String =
        execute(
            Request.Builder()
                .url(absolute(path))
                .post(body.toRequestBody(JSON_MEDIA_TYPE))
                .build(),
            timeoutSeconds
        )

    suspend inline fun <reified T> postAs(path: String, body: String = "{}", timeoutSeconds: Long = 60): T =
        MediaHubJson.decodeFromString(post(path, body, timeoutSeconds))

    suspend fun delete(path: String): String =
        execute(Request.Builder().url(absolute(path)).delete().build(), 30)

    suspend fun patch(path: String, body: String = "{}", timeoutSeconds: Long = 30): String =
        execute(
            Request.Builder()
                .url(absolute(path))
                .patch(body.toRequestBody(JSON_MEDIA_TYPE))
                .build(),
            timeoutSeconds
        )

    suspend inline fun <reified T> postJson(path: String, payload: T, timeoutSeconds: Long = 60): String =
        post(path, MediaHubJson.encodeToString(payload), timeoutSeconds)

    suspend fun getSharedQueue(): List<SharedQueueItemDto> =
        getAs<SharedQueueResponseDto>("/api/tv/control/queue").queue

    suspend fun consumeSharedQueueItem(id: String): Boolean {
        val cleanId = id.trim()
        if (cleanId.isEmpty()) return false
        val body = MediaHubJson.encodeToString(SharedQueueConsumeRequest(cleanId))
        return postAs<SharedQueueConsumeResponseDto>("/api/tv/control/queue/consume", body).consumed
    }

    suspend fun addSharedQueueItem(
        mediaType: String,
        tmdbId: Int,
        title: String,
        season: Int? = null,
        episode: Int? = null
    ): List<SharedQueueItemDto> {
        val isTv = mediaType.equals("tv", ignoreCase = true)
        val payload = SharedQueueAddRequest(
            mediaType = if (isTv) "tv" else "movie",
            tmdbId = tmdbId,
            title = title.trim(),
            season = if (isTv) season?.takeIf { it > 0 } else null,
            episode = if (isTv) episode?.takeIf { it > 0 } else null
        )
        return postAs<SharedQueueResponseDto>("/api/tv/control/queue", MediaHubJson.encodeToString(payload)).queue
    }

    suspend fun probeServerHealth(url: String): ServerProbeResult =
        ServerProbe.probeServerHealth(url)

    /* ------------------------------------------------------------------ internals */

    private fun rewriteRequestForBase(request: Request, fromBase: String, toBase: String): Request? {
        val rawUrl = request.url.toString()
        val cleanFrom = fromBase.trimEnd('/')
        val cleanTo = toBase.trimEnd('/')
        if (cleanFrom.isEmpty() || cleanTo.isEmpty() || cleanFrom.equals(cleanTo, ignoreCase = true)) {
            return null
        }
        if (!rawUrl.startsWith(cleanFrom, ignoreCase = true)) return null
        val suffix = rawUrl.substring(cleanFrom.length)
        val newHttpUrl = (cleanTo + suffix).toHttpUrlOrNull() ?: return null
        return request.newBuilder().url(newHttpUrl).build()
    }

    private fun promoteFallbackUrl(previousPrimary: String, newPrimary: String) {
        baseUrl = newPrimary
        fallbackBaseUrl = previousPrimary
        scope.launch {
            runCatching {
                settings?.setServerUrl(newPrimary)
                settings?.setFallbackServerUrl(previousPrimary)
            }
        }
    }

    private fun executeWithFailover(client: OkHttpClient, request: Request): Response {
        val currentPrimary = baseUrl
        val currentFallback = fallbackBaseUrl
        return try {
            client.newCall(request).execute()
        } catch (_: IOException) {
            val retryRequest = if (
                currentFallback.isNotBlank() &&
                !currentFallback.equals(currentPrimary, ignoreCase = true)
            ) {
                rewriteRequestForBase(request, currentPrimary, currentFallback)
            } else {
                null
            }
            if (retryRequest != null) {
                try {
                    client.newCall(retryRequest).execute().also {
                        promoteFallbackUrl(previousPrimary = currentPrimary, newPrimary = currentFallback)
                    }
                } catch (_: IOException) {
                    throw ApiException(0, "Can't reach the MediaHub server. Check the address in Settings.")
                }
            } else {
                throw ApiException(0, "Can't reach the MediaHub server. Check the address in Settings.")
            }
        }
    }

    private suspend fun execute(request: Request, timeoutSeconds: Long): String = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val client = if (timeoutSeconds > 60) {
            http.newBuilder().readTimeout(timeoutSeconds, TimeUnit.SECONDS).build()
        } else {
            http
        }
        val response: Response = executeWithFailover(client, request)

        response.use {
            val text = it.body?.string().orEmpty()
            if (!it.isSuccessful) {
                // Do not drop the in-memory session on a 401. Boot retries and
                // other screens can see a transient 401 (an endpoint that needs a
                // profile, a server restart); wiping the cookie here turned that
                // into a permanent sign-out.
                throw ApiException(it.code, friendlyMessage(it.code, extractError(text)))
            }
            text
        }
    }

    /**
     * A failure line a person can read.
     *
     * The server sends an error string, but for a failure it did not plan for,
     * that string is whatever its upstream threw — "Request failed with status
     * code 404", "ECONNREFUSED", a stack trace. Those must never reach the
     * screen, which is how a title page came to say "Request failed with status
     * code 404" on the television. Anything that looks technical is replaced by
     * a plain line chosen from the status; a short message the server wrote on
     * purpose is kept.
     */
    private fun friendlyMessage(code: Int, serverMessage: String?): String {
        if (serverMessage != null && looksHuman(serverMessage)) return serverMessage
        return when (code) {
            401 -> "Please sign in again."
            403 -> "You don't have access to that."
            404 -> "That isn't available right now."
            408 -> "The server took too long to answer."
            in 500..599 -> "The server had a problem. Try again in a moment."
            else -> "Something went wrong (${code})."
        }
    }

    /** Whether an error string is a sentence and not an upstream trace. */
    private fun looksHuman(message: String): Boolean {
        if (message.isBlank() || message.length > 140 || message.contains('\n')) return false
        val technical = listOf(
            "status code", "ECONN", "ENOTFOUND", "ETIMEDOUT", "socket",
            "TypeError", "ReferenceError", "SyntaxError", "undefined"
        )
        return technical.none { message.contains(it, ignoreCase = true) }
    }

    /**
     * Streams a response body straight to a file.
     *
     * Used for the launch-intro tracks: they are a few hundred kB of PCM, so
     * reading them into a String first would be absurd.
     */
    suspend fun downloadTo(
        path: String,
        destination: java.io.File,
        timeoutSeconds: Long = 60
    ): java.io.File = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val client = http.newBuilder().readTimeout(timeoutSeconds, TimeUnit.SECONDS).build()
        val request = Request.Builder().url(absolute(path)).get().build()
        val response: Response = executeWithFailover(client, request)
        response.use {
            if (!it.isSuccessful) {
                throw ApiException(it.code, "Could not download the track (${it.code})")
            }
            val body = it.body ?: throw ApiException(it.code, "Empty response")
            destination.parentFile?.mkdirs()
            destination.outputStream().use { out -> body.byteStream().copyTo(out) }
        }
        destination
    }

    private fun extractError(body: String): String? = try {
        val obj = MediaHubJson.parseToJsonElement(body) as? JsonObject
        obj?.get("error")?.jsonPrimitive?.contentOrNull
            ?: obj?.get("message")?.jsonPrimitive?.contentOrNull
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    /** Server-sent events used by Watch Party sync. */
    fun openEventStream(roomId: String): Response {
        val request = Request.Builder()
            .url(absolute("/api/party/$roomId/events"))
            .header("Accept", "text/event-stream")
            .build()
        return streamingHttp.newCall(request).execute()
    }

    companion object {
        private const val SESSION_COOKIE = "mh_session"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
