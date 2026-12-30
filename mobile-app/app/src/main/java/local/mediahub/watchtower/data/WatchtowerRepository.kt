package local.mediahub.watchtower.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import local.mediahub.watchtower.domain.*

@Serializable data class Ack(val success: Boolean = false, val message: String? = null)

@Serializable data class TvDeviceLastState(
    val currentTab: String = "",
    val currentScreen: String = "",
    val playbackState: String = "",
    val title: String = "",
    val isPlaying: Boolean = false,
    val heapUsedMb: Double? = null,
    val heapMaxMb: Double? = null,
    val rttMs: Double? = null,
    val playerEngine: String = "",
    val videoResolution: String = ""
)

@Serializable data class TvFleetDevice(
    val deviceId: String = "",
    val friendlyName: String = "",
    val modelName: String = "",
    val appVersion: String = "",
    val buildCode: Int = 0,
    val online: Boolean = false,
    val adbTarget: String = "",
    val lastState: TvDeviceLastState = TvDeviceLastState()
)

@Serializable data class TvFleetResponse(
    val devices: List<TvFleetDevice> = emptyList()
)

@Serializable data class TvLogcatResponse(
    val ok: Boolean = false,
    val count: Int = 0,
    val lines: List<String> = emptyList()
)

@Serializable data class AlertsResponse(val items: List<Alert> = emptyList(), val health: Health = Health())

@Serializable data class NotificationsResponse(val items: List<PushNotification> = emptyList(), val unread: Int = 0)

sealed class NetResult<out T> {
    data class Ok<T>(val value: T, val staleAgeMs: Long = 0) : NetResult<T>() {
        val stale: Boolean get() = staleAgeMs > 0
    }
    data class Err(
        val message: String,
        val code: String?,
        val status: Int,
        val diagnosticId: String
    ) : NetResult<Nothing>()
}

/**
 * The single place the UI talks to. Reads fall back to the offline cache; writes
 * never do (they are disabled while offline).
 */
class WatchtowerRepository(
    private val api: ApiClient,
    private val cache: ReadCache,
    private val diag: DiagnosticSink
) {
    private val json: Json get() = api.json

    suspend fun configure(baseUrl: String, env: String, fallbackUrl: String? = null) {
        api.baseUrl = baseUrl.trimEnd('/')
        val fb = fallbackUrl?.trimEnd('/')
        api.fallbackUrl = fb?.takeIf { it.isNotBlank() && it != api.baseUrl }
        api.env = env
    }

    suspend fun signIn(baseUrl: String, env: String, user: String, pass: String): NetResult<MeUser> {
        return try {
            configure(baseUrl, env)
            val me = api.login(baseUrl, user, pass)
            NetResult.Ok(me)
        } catch (e: Exception) {
            err("POST", "/api/auth/login", e)
        }
    }

    suspend fun me(): NetResult<MeUser> = read("/api/auth/me", "me")

    suspend fun signOut() { api.logout(); api.clearSession() }

    // ---- reads ------------------------------------------------------------

    private suspend inline fun <reified T> read(path: String, cacheKey: String): NetResult<T> {
        return try {
            val raw = api.raw("GET", path, null)
            cache.put(cacheKey, raw)
            NetResult.Ok(json.decodeFromString<T>(raw))
        } catch (e: Exception) {
            fallback<T>(cacheKey, e)
        }
    }

    private suspend inline fun <reified T> fallback(cacheKey: String, e: Exception): NetResult<T> {
        val cached = cache.get(cacheKey)
        if (cached != null) {
            try {
                val decoded = json.decodeFromString<T>(cached.first)
                // Still record the failure so the Diagnostics screen shows why
                // the screen is serving cached data, then hand back the cache.
                noteFailure("GET", cacheKey, e)
                return NetResult.Ok(decoded, cached.second)
            } catch (_: Exception) { /* fall through to the error */ }
        }
        return err("GET", cacheKey, e)
    }

    /** Record a failure without turning it into a NetResult.Err. */
    private fun noteFailure(method: String, path: String, e: Exception) {
        val status = (e as? ApiException)?.status ?: 0
        val code = (e as? ApiException)?.code ?: "network"
        diag.record(method, path, status, code, e.message ?: "Network error")
    }

    private fun err(method: String, path: String, e: Exception): NetResult.Err {
        val status: Int
        val code: String?
        val message: String
        val rid: String?
        when (e) {
            is ApiException -> { status = e.status; code = e.code; message = e.message; rid = e.requestId }
            else -> { status = 0; code = "network"; message = e.message ?: "Network error"; rid = null }
        }
        val entry = diag.record(method, path, status, code, message)
        return NetResult.Err(message, code, status, rid ?: entry.id)
    }

    suspend fun overview(): NetResult<Overview> = read("/api/mobile/overview", "overview")

    suspend fun agents(state: String? = null, q: String? = null): NetResult<AgentsResponse> {
        val qs = buildList {
            if (!state.isNullOrBlank()) add("state=$state")
            if (!q.isNullOrBlank()) add("q=${enc(q)}")
        }.joinToString("&")
        val path = "/api/mobile/agents" + if (qs.isNotEmpty()) "?$qs" else ""
        return read(path, "agents_${state ?: "all"}")
    }

    suspend fun agentDetail(id: String): NetResult<AgentDetail> = read("/api/mobile/agents/$id", "agent_$id")
    suspend fun automations(): NetResult<AutomationsResponse> = read("/api/mobile/automations", "automations")
    suspend fun spend(range: String = "30d"): NetResult<Spend> = read("/api/mobile/spend?range=$range", "spend_$range")

    suspend fun timeline(source: String? = null, limit: Int = 40): NetResult<TimelineResponse> {
        val path = "/api/mobile/timeline?limit=$limit" + (if (!source.isNullOrBlank()) "&source=$source" else "")
        return read(path, "timeline_${source ?: "all"}")
    }

    suspend fun alerts(): NetResult<AlertsResponse> = read("/api/mobile/alerts", "alerts")
    suspend fun notifications(): NetResult<NotificationsResponse> = read("/api/mobile/notifications", "notifications")
    suspend fun appUpdate(): NetResult<AppUpdate> = read("/api/mobile/app-update", "app_update")

    /** Download the published APK to [dest]; returns bytes written. */
    suspend fun downloadUpdate(apkPath: String, dest: java.io.File, onProgress: ((Long, Long) -> Unit)? = null): NetResult<Long> =
        try { NetResult.Ok(api.download(apkPath, dest, onProgress)) }
        catch (e: Exception) { err("GET", apkPath, e) }
    suspend fun alertRules(): NetResult<AlertRulesResponse> = read("/api/mobile/alert-rules", "alert_rules")
    suspend fun system(): NetResult<SystemInfo> = read("/api/mobile/system", "system")
    suspend fun services(): NetResult<ServicesResponse> = read("/api/mobile/services", "services")
    suspend fun serviceDetail(kind: String, name: String): NetResult<ServiceDetail> = read("/api/mobile/services/$kind/$name", "svc_${kind}_$name")

    suspend fun logs(unit: String, lines: Int = 120, level: String? = null, q: String? = null): NetResult<LogsResponse> {
        var path = "/api/mobile/logs?unit=${enc(unit)}&lines=$lines"
        if (!level.isNullOrBlank()) path += "&level=$level"
        if (!q.isNullOrBlank()) path += "&q=${enc(q)}"
        return read(path, "logs_${unit}_$lines")
    }

    suspend fun network(): NetResult<NetworkInfo> = read("/api/mobile/network", "network")
    suspend fun backups(): NetResult<BackupsResponse> = read("/api/mobile/backups", "backups")
    suspend fun digest(range: String = "day"): NetResult<Digest> = read("/api/mobile/digest?range=$range", "digest_$range")
    suspend fun quality(): NetResult<Quality> = read("/api/mobile/quality", "quality")
    suspend fun forecast(): NetResult<Forecast> = read("/api/mobile/storage/forecast", "forecast")
    suspend fun streams(): NetResult<StreamsResponse> = read("/api/mobile/streams", "streams")
    suspend fun catalogue(query: String): NetResult<LookupResponse> = read("/api/mobile/catalogue/lookup?query=${enc(query)}", "lookup_${query.hashCode()}")
    suspend fun env(): NetResult<EnvInfo> = read("/api/mobile/env", "env")

    suspend fun tvControlDevices(): NetResult<TvFleetResponse> =
        read("/api/tv/control/devices", "tv_control_devices")

    suspend fun sendTvControlCommand(deviceId: String, payloadJson: String): NetResult<Ack> =
        try {
            api.raw("POST", "/api/tv/control/devices/${enc(deviceId)}/command", payloadJson)
            NetResult.Ok(Ack(success = true, message = "Sent"))
        } catch (e: Exception) {
            err("POST", "/api/tv/control/devices/$deviceId/command", e)
        }

    suspend fun tvScreenshotBytes(deviceId: String): NetResult<ByteArray> =
        try {
            NetResult.Ok(api.getBytes("/api/tv/control/devices/${enc(deviceId)}/screenshot?t=${System.currentTimeMillis()}"))
        } catch (e: Exception) {
            err("GET", "/api/tv/control/devices/$deviceId/screenshot", e)
        }

    suspend fun tvLogcat(deviceId: String, lines: Int = 100): NetResult<TvLogcatResponse> =
        try {
            val raw = api.raw("GET", "/api/tv/control/devices/${enc(deviceId)}/logcat?lines=$lines", null)
            NetResult.Ok(json.decodeFromString<TvLogcatResponse>(raw))
        } catch (e: Exception) {
            err("GET", "/api/tv/control/devices/$deviceId/logcat", e)
        }

    suspend fun tvQueue(): NetResult<List<TvQueueItem>> =
        try {
            NetResult.Ok(api.getTvQueue())
        } catch (e: Exception) {
            err("GET", "/api/tv/control/queue", e)
        }

    suspend fun removeTvQueueItem(id: String): NetResult<List<TvQueueItem>> =
        try {
            NetResult.Ok(api.removeTvQueueItem(id))
        } catch (e: Exception) {
            err("DELETE", "/api/tv/control/queue/$id", e)
        }

    suspend fun clearTvQueue(): NetResult<List<TvQueueItem>> =
        try {
            NetResult.Ok(api.clearTvQueue())
        } catch (e: Exception) {
            err("DELETE", "/api/tv/control/queue", e)
        }

    suspend fun playNextQueued(deviceId: String): NetResult<Ack> =
        try {
            api.playNextQueued(deviceId)
            NetResult.Ok(Ack(success = true, message = "Playing next queued item"))
        } catch (e: Exception) {
            err("POST", "/api/tv/control/devices/$deviceId/command", e)
        }

    suspend fun searchSmart(query: String, limit: Int = 20): NetResult<List<SmartSearchItem>> =
        try {
            NetResult.Ok(api.searchSmart(query, limit))
        } catch (e: Exception) {
            err("GET", "/api/search/smart", e)
        }

    suspend fun addTvQueueItem(
        mediaType: String,
        tmdbId: Int,
        title: String,
        season: Int? = null,
        episode: Int? = null
    ): NetResult<List<TvQueueItem>> =
        try {
            NetResult.Ok(api.addTvQueueItem(mediaType, tmdbId, title, season, episode))
        } catch (e: Exception) {
            err("POST", "/api/tv/control/queue", e)
        }

    suspend fun castToTv(
        deviceId: String,
        mediaType: String,
        tmdbId: Int,
        title: String,
        season: Int? = null,
        episode: Int? = null
    ): NetResult<Ack> =
        try {
            api.castToTv(deviceId, mediaType, tmdbId, title, season, episode)
            NetResult.Ok(Ack(success = true, message = "Casting to TV: $title"))
        } catch (e: Exception) {
            err("POST", "/api/tv/control/devices/$deviceId/command", e)
        }

    suspend fun opsInbox(): NetResult<OpsInboxState> =
        try {
            NetResult.Ok(api.getInbox())
        } catch (e: Exception) {
            err("GET", "/api/inbox", e)
        }

    suspend fun markInboxNeedDone(id: String): NetResult<OpsInboxState> =
        try {
            NetResult.Ok(api.markNeedDone(id))
        } catch (e: Exception) {
            err("POST", "/api/inbox/needs/$id/done", e)
        }

    suspend fun replyInboxQuestion(id: String, reply: String): NetResult<OpsInboxState> =
        try {
            NetResult.Ok(api.replyQuestion(id, reply))
        } catch (e: Exception) {
            err("POST", "/api/inbox/questions/$id/reply", e)
        }

    suspend fun addInboxNote(text: String): NetResult<OpsInboxState> =
        try {
            NetResult.Ok(api.addNote(text))
        } catch (e: Exception) {
            err("POST", "/api/inbox/notes", e)
        }

    suspend fun deleteInboxNote(id: String): NetResult<OpsInboxState> =
        try {
            NetResult.Ok(api.deleteNote(id))
        } catch (e: Exception) {
            err("DELETE", "/api/inbox/notes/$id", e)
        }

    suspend fun unpinnedDownloads(): NetResult<List<UnpinnedDownloadCandidate>> =
        try {
            NetResult.Ok(api.getUnpinnedDownloads())
        } catch (e: Exception) {
            err("GET", "/api/downloads", e)
        }

    suspend fun deleteDownload(infoHash: String): NetResult<Ack> =
        try {
            api.deleteDownload(infoHash)
            NetResult.Ok(Ack(success = true, message = "Deleted download"))
        } catch (e: Exception) {
            err("DELETE", "/api/downloads/$infoHash", e)
        }

    suspend fun downloads(q: String? = null, state: String? = null, sort: String? = null): NetResult<DownloadsResponse> {
        val qs = buildList {
            if (!q.isNullOrBlank()) add("q=${enc(q)}")
            if (!state.isNullOrBlank()) add("state=$state")
            if (!sort.isNullOrBlank()) add("sort=$sort")
        }.joinToString("&")
        val path = "/api/mobile/downloads" + if (qs.isNotEmpty()) "?$qs" else ""
        return read(path, "downloads_${state ?: "all"}")
    }

    suspend fun tv(): NetResult<TvResponse> = read("/api/mobile/tv", "tv")
    suspend fun builds(): NetResult<BuildsResponse> = read("/api/mobile/builds", "builds")
    suspend fun devices(): NetResult<DevicesResponse> = read("/api/mobile/devices", "devices")

    // ---- media-hub admin endpoints (reused directly) ----------------------

    suspend fun warehouseStatus(): NetResult<WarehouseStatus> = read("/api/mobile/warehouse", "warehouse")
    suspend fun hydrator(): NetResult<Hydrator> = read("/api/hydrator", "hydrator")
    suspend fun drives(): NetResult<DrivesResponse> = read("/api/drives", "drives")
    suspend fun discovery(): NetResult<DiscoveryResponse> = read("/api/discovery/curated", "discovery")
    suspend fun cachedTorrents(): NetResult<List<CachedRow>> = read("/api/admin/table/torrents", "cached")
    suspend fun users(): NetResult<List<UserRow>> = read("/api/admin/users", "users")
    suspend fun invites(): NetResult<List<InviteRow>> = read("/api/admin/invites", "invites")
    suspend fun audit(): NetResult<List<AuditRow>> = read("/api/admin/audit", "audit")
    suspend fun adminSettings(): NetResult<AdminSettings> = read("/api/admin/settings", "admin_settings")
    suspend fun integrations(): NetResult<IntegrationsView> = read("/api/mobile/integrations", "integrations")
    suspend fun testIntegration(which: String): NetResult<TestResult> =
        write("POST", "/api/mobile/integrations/test", buildJsonObject { put("which", which) }.toString())

    // ---- writes (never cached) -------------------------------------------

    private suspend inline fun <reified T> write(method: String, path: String, body: String?): NetResult<T> {
        return try {
            val raw = api.raw(method, path, body)
            NetResult.Ok(json.decodeFromString<T>(raw))
        } catch (e: Exception) {
            err(method, path, e)
        }
    }

    suspend fun ackAlert(id: String): NetResult<Ack> = write("POST", "/api/mobile/alerts/${enc(id)}/ack", "{}")
    suspend fun snoozeAlert(id: String, minutes: Int): NetResult<Ack> =
        write("POST", "/api/mobile/alerts/${enc(id)}/snooze", buildJsonObject { put("minutes", minutes) }.toString())
    suspend fun saveAlertRule(rule: AlertRule): NetResult<Ack> = write("POST", "/api/mobile/alert-rules", json.encodeToString(AlertRule.serializer(), rule))
    suspend fun deleteAlertRule(id: String): NetResult<Ack> = write("DELETE", "/api/mobile/alert-rules/${enc(id)}", null)

    suspend fun torrentAction(hash: String, action: String, extra: Map<String, String> = emptyMap()): NetResult<Ack> {
        val body = buildJsonObject {
            put("action", action)
            extra.forEach { (k, v) -> put(k, v) }
        }.toString()
        return write("POST", "/api/mobile/downloads/$hash/action", body)
    }

    suspend fun addTorrent(magnet: String?, torrentBase64: String?, savePath: String?): NetResult<Ack> {
        val body = buildJsonObject {
            magnet?.let { put("magnet", it) }
            torrentBase64?.let { put("torrentBase64", it) }
            savePath?.let { put("savePath", it) }
        }.toString()
        return write("POST", "/api/mobile/downloads/add", body)
    }

    suspend fun globalDownloads(action: String): NetResult<Ack> =
        write("POST", "/api/mobile/downloads/global", buildJsonObject { put("action", action) }.toString())

    suspend fun tvCommand(body: String): NetResult<Ack> = write("POST", "/api/mobile/tv/command", body)
    suspend fun restartService(kind: String, name: String): NetResult<Ack> = write("POST", "/api/mobile/services/$kind/$name/restart", "{}")
    suspend fun pairCreate(): NetResult<PairCreate> = write("POST", "/api/mobile/pair/create", "{}")

    suspend fun pairRedeem(code: String, deviceName: String): NetResult<Ack> =
        write("POST", "/api/mobile/pair/redeem", buildJsonObject { put("code", code); put("deviceName", deviceName) }.toString())

    suspend fun revokeDevice(id: String): NetResult<Ack> = write("POST", "/api/mobile/devices/${enc(id)}/revoke", "{}")

    // ---- media-hub admin writes -------------------------------------------

    suspend fun hydratorControl(action: String, rate: Double? = null): NetResult<Ack> {
        val body = buildJsonObject {
            put("action", action)
            rate?.let { put("rate", it) }
        }.toString()
        return write("POST", "/api/admin/hydrator/control", body)
    }

    suspend fun warehouseControl(action: String? = null, concurrency: Int? = null, batchDelayMs: Int? = null): NetResult<Ack> {
        val body = buildJsonObject {
            action?.let { put("action", it) }
            concurrency?.let { put("concurrency", it) }
            batchDelayMs?.let { put("batchDelayMs", it) }
        }.toString()
        return write("POST", "/api/admin/warehouse/control", body)
    }

    suspend fun warehouseSyncFull(concurrency: Int, batchDelayMs: Int): NetResult<Ack> =
        write("POST", "/api/admin/warehouse/sync-full", buildJsonObject {
            put("downloadExports", true); put("concurrency", concurrency); put("batchDelayMs", batchDelayMs)
        }.toString())

    suspend fun warehouseSyncHourly(): NetResult<Ack> = write("POST", "/api/admin/warehouse/sync-hourly", "{}")
    suspend fun warehouseVacuum(): NetResult<Ack> = write("POST", "/api/admin/warehouse/vacuum", "{}")
    suspend fun warehousePurge(): NetResult<Ack> = write("POST", "/api/admin/warehouse/purge", "{}")
    suspend fun discoveryRefresh(): NetResult<Ack> = write("POST", "/api/admin/discovery/refresh", "{}")

    suspend fun driveAdd(label: String, hostPath: String, qbitPath: String, isDefault: Boolean): NetResult<Ack> =
        write("POST", "/api/admin/drives", buildJsonObject {
            put("label", label); put("hostPath", hostPath); put("qbitPath", qbitPath); put("isDefault", isDefault)
        }.toString())

    suspend fun driveSetDefault(driveId: String): NetResult<Ack> =
        write("POST", "/api/admin/drives/default", buildJsonObject { put("driveId", driveId) }.toString())

    suspend fun driveDelete(driveId: String): NetResult<Ack> = write("DELETE", "/api/admin/drives/${enc(driveId)}", null)

    suspend fun userRole(id: Int, isAdmin: Boolean? = null, maxStreams: Int? = null, canDeletePermanent: Boolean? = null): NetResult<Ack> {
        val body = buildJsonObject {
            isAdmin?.let { put("isAdmin", it) }
            maxStreams?.let { put("maxStreams", it) }
            canDeletePermanent?.let { put("canDeletePermanent", it) }
        }.toString()
        return write("POST", "/api/admin/users/$id/role", body)
    }

    suspend fun inviteCreate(customCode: String?, maxUses: Int, expiresInMinutes: Int, grantsAdmin: Boolean): NetResult<Ack> {
        val body = buildJsonObject {
            if (!customCode.isNullOrBlank()) put("customCode", customCode)
            put("maxUses", maxUses); put("expiresInMinutes", expiresInMinutes); put("grantsAdmin", grantsAdmin)
        }.toString()
        return write("POST", "/api/admin/invites", body)
    }

    suspend fun inviteDelete(code: String): NetResult<Ack> = write("DELETE", "/api/admin/invites/${enc(code)}", null)
    suspend fun cachedDelete(hash: String): NetResult<Ack> = write("DELETE", "/api/admin/table/torrents/${enc(hash)}", null)
    suspend fun flushCache(): NetResult<Ack> = write("POST", "/api/admin/flush", "{}")

    suspend fun saveSetting(key: String, valueJson: String): NetResult<Ack> =
        write("POST", "/api/admin/settings", "{\"key\":\"$key\",\"value\":$valueJson}")

    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")
}
