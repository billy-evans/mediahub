package local.mediahub.watchtower.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import local.mediahub.watchtower.domain.ApiError
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

@Serializable
data class TvQueueItem(
    val id: String = "",
    val tmdbId: Int = 0,
    val mediaType: String = "movie",
    val title: String = "",
    val season: Int? = null,
    val episode: Int? = null,
    val addedBy: String = "",
    val addedAt: String = ""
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
    val queue: List<TvQueueItem> = emptyList(),
    val removedId: String? = null
)

@Serializable
data class SmartSearchItem(
    val id: Int = 0,
    @SerialName("media_type") val mediaType: String = "",
    val title: String = "",
    val name: String = "",
    @SerialName("release_date") val releaseDate: String = "",
    @SerialName("first_air_date") val firstAirDate: String = ""
) {
    val resolvedTitle: String get() = title.ifBlank { name }.trim()
    val resolvedMediaType: String get() = when {
        mediaType.equals("tv", ignoreCase = true) -> "tv"
        mediaType.equals("movie", ignoreCase = true) -> "movie"
        firstAirDate.isNotBlank() && releaseDate.isBlank() -> "tv"
        else -> "movie"
    }
    val year: String get() = (releaseDate.ifBlank { firstAirDate }).take(4)
    fun badgeLabel(): String = if (resolvedMediaType == "tv") "TV" else "Movie"
}

@Serializable
data class SmartSearchResponse(
    val results: List<SmartSearchItem> = emptyList()
)

@Serializable
data class OpsInboxNeed(
    val id: String = "",
    val title: String = "",
    val detail: String = "",
    val optional: Boolean = false,
    val createdAt: String = ""
)

@Serializable
data class OpsInboxQuestion(
    val id: String = "",
    val prompt: String = "",
    val options: List<String> = emptyList(),
    val reply: String? = null,
    val repliedAt: String? = null,
    val createdAt: String = ""
)

@Serializable
data class OpsInboxNote(
    val id: String = "",
    val text: String = "",
    val ack: Boolean = false,
    val createdAt: String = ""
)

@Serializable
data class OpsInboxUpdate(
    val id: String = "",
    val version: String = "",
    val summary: String = "",
    val optional: Boolean = false,
    val rollbackCmd: String = "",
    val createdAt: String = ""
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

@Serializable
data class CleanupDownloadMeta(
    val infoHash: String = "",
    val isPermanent: Boolean = false,
    val totalSizeBytes: Long = 0L,
    val fileSizeBytes: Long = 0L,
    val torrentName: String = "",
    val completedAt: String = ""
)

@Serializable
data class CleanupDownloadRawItem(
    val title: String = "",
    val name: String = "",
    val addedAt: String = "",
    val lastInfoHash: String = "",
    val downloadMeta: CleanupDownloadMeta? = null
)

@Serializable
data class CleanupDownloadsResponse(
    val items: List<CleanupDownloadRawItem> = emptyList()
)

data class UnpinnedDownloadCandidate(
    val infoHash: String,
    val title: String,
    val sizeBytes: Long,
    val addedAt: String
)

object StorageCleanupFilter {
    /**
     * Strictly excludes pinned (`isPermanent == true`) downloads and items
     * without a valid hash, sorting oldest-first (then largest-first).
     */
    fun unpinnedOnly(items: List<CleanupDownloadRawItem>): List<UnpinnedDownloadCandidate> =
        items.mapNotNull { item ->
            val meta = item.downloadMeta ?: return@mapNotNull null
            if (meta.isPermanent) return@mapNotNull null
            val hash = meta.infoHash.ifBlank { item.lastInfoHash }.trim()
            if (hash.isEmpty()) return@mapNotNull null
            val title = item.title.ifBlank { item.name }
                .ifBlank { meta.torrentName }
                .ifBlank { hash.take(12) }
                .trim()
            val size = meta.totalSizeBytes.takeIf { it > 0L } ?: meta.fileSizeBytes.coerceAtLeast(0L)
            val added = item.addedAt.ifBlank { meta.completedAt }.trim()
            UnpinnedDownloadCandidate(
                infoHash = hash,
                title = title,
                sizeBytes = size,
                addedAt = added
            )
        }.sortedWith(
            compareBy<UnpinnedDownloadCandidate> { it.addedAt }
                .thenByDescending { it.sizeBytes }
        )
}

class ApiException(
    val status: Int,
    val code: String?,
    override val message: String,
    val requestId: String? = null
) : Exception(message)

/**
 * One OkHttp client for the whole app. The session cookie is persisted by the
 * EncryptedSharedPreferences-backed CookieJar; the password is never stored.
 */
class ApiClient(private val store: SessionCookies) {

    internal val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
        isLenient = true
    }

    private val client = OkHttpClient.Builder()
        .cookieJar(store.cookieJar())
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        // The overview fan-out can take 20 s on a host busy with the emulator;
        // the server caches it, so this is only the cold-start ceiling.
        .callTimeout(45, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    @Volatile var baseUrl: String = "http://10.0.2.2:3001"

    /**
     * Optional second endpoint for the same server. Off the home LAN the primary
     * is unreachable; the client then tries this one (the Tailscale Funnel URL)
     * and, if it answers, promotes it so later calls go straight there. The
     * session cookie is host-agnostic (see SessionStore), so no re-login.
     */
    @Volatile var fallbackUrl: String? = null
    @Volatile var env: String = "staging"

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private fun bases(): List<String> {
        val primary = baseUrl.trimEnd('/')
        val fb = fallbackUrl?.trimEnd('/')
        return if (fb.isNullOrBlank() || fb == primary) listOf(primary) else listOf(primary, fb)
    }

    /** Remember which base answered so the next call goes straight there. */
    private fun promote(workingBase: String) {
        val current = baseUrl.trimEnd('/')
        if (workingBase != current) {
            fallbackUrl = current
            baseUrl = workingBase
        }
    }

    private fun call(base: String, method: String, path: String, body: String?): okhttp3.Response {
        val rb = body?.toRequestBody(jsonMedia)
        val builder = Request.Builder().url(base + path).method(method, rb)
            .header("Accept", "application/json")
            .header("User-Agent", "Watchtower/1.0 (Android)")
        if (body != null) builder.header("Content-Type", "application/json")
        return client.newCall(builder.build()).execute()
    }

    /** Try each base in turn; only a network failure (IOException) fails over. */
    private fun execute(method: String, path: String, body: String?): okhttp3.Response {
        var last: java.io.IOException? = null
        for (b in bases()) {
            try {
                val resp = call(b, method, path, body)
                promote(b)
                return resp
            } catch (e: java.io.IOException) { last = e }
        }
        throw last ?: java.io.IOException("No server endpoint configured")
    }

    internal suspend fun raw(method: String, path: String, body: String?): String = withContext(Dispatchers.IO) {
        execute(method, path, body).use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val err = try { json.decodeFromString(ApiError.serializer(), text) } catch (_: Exception) { null }
                throw ApiException(
                    resp.code,
                    err?.code,
                    err?.error ?: "Request failed (HTTP ${resp.code})",
                    err?.requestId
                )
            }
            text
        }
    }

    /** Stream an authenticated GET to [dest]; returns bytes written. */
    internal suspend fun getBytes(path: String): ByteArray = withContext(Dispatchers.IO) {
        var last: java.io.IOException? = null
        for (b in bases()) {
            try {
                val req = Request.Builder().url(b + path)
                    .header("User-Agent", "Watchtower/1.0 (Android)")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw ApiException(resp.code, null, "Request failed (HTTP ${resp.code})")
                    return@withContext resp.body?.bytes() ?: ByteArray(0)
                }
            } catch (e: java.io.IOException) {
                last = e
            }
        }
        throw last ?: java.io.IOException("Server unreachable")
    }

    internal suspend fun download(path: String, dest: java.io.File, onProgress: ((Long, Long) -> Unit)? = null): Long =
        withContext(Dispatchers.IO) {
            var last: java.io.IOException? = null
            for (b in bases()) {
                try {
                    val req = Request.Builder().url(b + path)
                        .header("Accept", "application/vnd.android.package-archive")
                        .header("User-Agent", "Watchtower/1.0 (Android)")
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) throw ApiException(resp.code, null, "Download failed (HTTP ${resp.code})")
                        val body = resp.body ?: throw ApiException(500, null, "Empty download")
                        val total = body.contentLength()
                        var written = 0L
                        dest.outputStream().use { out ->
                            body.byteStream().use { input ->
                                val buf = ByteArray(64 * 1024)
                                while (true) {
                                    val n = input.read(buf); if (n < 0) break
                                    out.write(buf, 0, n); written += n
                                    onProgress?.invoke(written, total)
                                }
                            }
                        }
                        promote(b)
                        return@withContext written
                    }
                } catch (e: java.io.IOException) { last = e }
            }
            throw last ?: java.io.IOException("No server endpoint configured")
        }

    internal suspend inline fun <reified T> get(path: String): T =
        json.decodeFromString<T>(raw("GET", path, null))

    internal suspend inline fun <reified T> post(path: String, body: String? = null): T =
        json.decodeFromString<T>(raw("POST", path, body))

    internal suspend inline fun <reified T> delete(path: String): T =
        json.decodeFromString<T>(raw("DELETE", path, null))

    suspend fun getTvQueue(): List<TvQueueItem> =
        get<TvQueueResponse>("/api/tv/control/queue").queue

    suspend fun removeTvQueueItem(id: String): List<TvQueueItem> =
        delete<TvQueueResponse>("/api/tv/control/queue/${URLEncoder.encode(id, "UTF-8")}").queue

    suspend fun clearTvQueue(): List<TvQueueItem> =
        delete<TvQueueResponse>("/api/tv/control/queue").queue

    suspend fun playNextQueued(deviceId: String): String {
        val target = URLEncoder.encode(deviceId.ifBlank { "all" }, "UTF-8")
        val body = buildJsonObject { put("command", "playNextQueued") }.toString()
        return raw("POST", "/api/tv/control/devices/$target/command", body)
    }

    suspend fun searchSmart(query: String, limit: Int = 20): List<SmartSearchItem> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        val encoded = URLEncoder.encode(clean, "UTF-8")
        return get<SmartSearchResponse>("/api/search/smart?query=$encoded&limit=$limit")
            .results
            .filter { it.id > 0 && it.resolvedTitle.isNotBlank() }
    }

    suspend fun addTvQueueItem(
        mediaType: String,
        tmdbId: Int,
        title: String,
        season: Int? = null,
        episode: Int? = null
    ): List<TvQueueItem> {
        val isTv = mediaType.equals("tv", ignoreCase = true)
        val body = buildJsonObject {
            put("mediaType", if (isTv) "tv" else "movie")
            put("tmdbId", tmdbId)
            put("title", title.trim())
            if (isTv) {
                season?.takeIf { it > 0 }?.let { put("season", it) }
                episode?.takeIf { it > 0 }?.let { put("episode", it) }
            }
        }.toString()
        return post<TvQueueResponse>("/api/tv/control/queue", body).queue
    }

    suspend fun castToTv(
        deviceId: String,
        mediaType: String,
        tmdbId: Int,
        title: String,
        season: Int? = null,
        episode: Int? = null
    ): String {
        val target = URLEncoder.encode(deviceId.ifBlank { "all" }, "UTF-8")
        val isTv = mediaType.equals("tv", ignoreCase = true)
        val body = buildJsonObject {
            put("command", "play")
            put("mediaType", if (isTv) "tv" else "movie")
            put("tmdbId", tmdbId)
            put("title", title.trim())
            if (isTv) {
                put("season", (season ?: 1).coerceAtLeast(1))
                put("episode", (episode ?: 1).coerceAtLeast(1))
            }
        }.toString()
        return raw("POST", "/api/tv/control/devices/$target/command", body)
    }

    suspend fun getInbox(): OpsInboxState =
        get("/api/inbox")

    suspend fun markNeedDone(id: String): OpsInboxState {
        val encoded = URLEncoder.encode(id.trim(), "UTF-8")
        return post("/api/inbox/needs/$encoded/done", "{}")
    }

    suspend fun replyQuestion(id: String, reply: String): OpsInboxState {
        val encoded = URLEncoder.encode(id.trim(), "UTF-8")
        val body = buildJsonObject { put("reply", reply.trim()) }.toString()
        return post("/api/inbox/questions/$encoded/reply", body)
    }

    suspend fun addNote(text: String): OpsInboxState {
        val body = buildJsonObject { put("text", text.trim()) }.toString()
        return post("/api/inbox/notes", body)
    }

    suspend fun deleteNote(id: String): OpsInboxState {
        val encoded = URLEncoder.encode(id.trim(), "UTF-8")
        return delete("/api/inbox/notes/$encoded")
    }

    suspend fun getUnpinnedDownloads(): List<UnpinnedDownloadCandidate> =
        StorageCleanupFilter.unpinnedOnly(get<CleanupDownloadsResponse>("/api/downloads").items)

    suspend fun deleteDownload(infoHash: String): String {
        val encoded = URLEncoder.encode(infoHash.trim(), "UTF-8")
        return raw("DELETE", "/api/downloads/$encoded", null)
    }

    suspend fun login(base: String, username: String, password: String): MeUser {
        baseUrl = base.trimEnd('/')
        val body = json.encodeToString(LoginRequest.serializer(), LoginRequest(username, password))
        val resp: AuthResponse = post("/api/auth/login", body)
        return resp.user ?: throw ApiException(500, "internal", "Login succeeded but no user was returned")
    }

    suspend fun me(): MeUser {
        val resp: AuthResponse = get("/api/auth/me")
        return resp.user ?: throw ApiException(401, "unauthorized", "Not signed in")
    }

    suspend fun logout() {
        try { post<AuthResponse>("/api/auth/logout") } catch (_: Exception) {}
    }

    suspend fun logoutAll() {
        try { post<AuthResponse>("/api/auth/logout-all") } catch (_: Exception) {}
    }

    fun hasSession(): Boolean = store.hasSession()

    fun clearSession() = store.clearCookies()
}
