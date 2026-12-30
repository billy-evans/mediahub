package local.mediahub.tv.core

import android.os.Build
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Request
import local.mediahub.tv.BuildConfig
import local.mediahub.tv.data.MediaHubApi
import java.net.URLEncoder

data class TvTelemetrySnapshot(
    val currentTab: String = "home",
    val currentScreen: String = "home",
    val activeProfileId: Int = 0,
    val activeProfileName: String = "",
    val playbackState: String = "idle",
    val title: String = "",
    val tmdbId: Int = 0,
    val mediaType: String = "",
    val positionSec: Double = 0.0,
    val durationSec: Double = 0.0,
    val isPlaying: Boolean = false,
    val playerEngine: String = "",
    val videoResolution: String = "",
    val videoCodec: String = "",
    val audioCodec: String = ""
)

/**
 * Live SSE + heartbeat client for the multi-device TV Control Plane.
 *
 * Subscribes to `/api/tv/control/events?role=device...` with exponential backoff
 * reconnection and dispatches incoming design updates (`tv-hello`, `config-update`)
 * and remote commands (`tv-command`) onto the main thread for <1s hot-reload.
 */
class TvControlClient(
    private val api: ApiClient,
    private val hub: MediaHubApi,
    private val scope: CoroutineScope,
    private val onDesignConfig: (TvDesignConfigDto, String) -> Unit,
    private val onCommand: (JsonObject) -> Unit,
    private val onConnectionChanged: (Boolean) -> Unit,
    private val onQueueUpdated: () -> Unit = {},
    private val cacheSizeBytesProvider: () -> Long = { 0L }
) {

    private val startedElapsedMs: Long = SystemClock.elapsedRealtime()

    @Volatile
    private var lastMeasuredRttMs: Int = -1

    @Volatile
    private var activeDeviceId: String = ""

    @Volatile
    private var telemetry: TvTelemetrySnapshot = TvTelemetrySnapshot()

    @Volatile
    private var activeCall: Call? = null

    private var sseJob: Job? = null
    private var heartbeatJob: Job? = null

    fun start(deviceId: String) {
        val cleanId = deviceId.trim()
        if (cleanId.isEmpty()) return
        if (activeDeviceId == cleanId && sseJob?.isActive == true && heartbeatJob?.isActive == true) {
            return
        }
        stop()
        activeDeviceId = cleanId
        sseJob = scope.launch(Dispatchers.IO) { runSseLoop(cleanId) }
        heartbeatJob = scope.launch(Dispatchers.IO) { runHeartbeatLoop() }
    }

    fun stop() {
        sseJob?.cancel()
        sseJob = null
        heartbeatJob?.cancel()
        heartbeatJob = null
        runCatching { activeCall?.cancel() }
        activeCall = null
        scope.launch(Dispatchers.Main) { onConnectionChanged(false) }
    }

    fun updateTelemetry(
        sendImmediately: Boolean = false,
        transform: (TvTelemetrySnapshot) -> TvTelemetrySnapshot
    ) {
        val updated = transform(telemetry)
        if (updated == telemetry && !sendImmediately) return
        telemetry = updated
        if (sendImmediately && activeDeviceId.isNotEmpty()) {
            sendHeartbeatNow()
        }
    }

    fun sendHeartbeatNow() {
        val deviceId = activeDeviceId
        if (deviceId.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            runCatching { postHeartbeat(deviceId, telemetry) }
        }
    }

    private suspend fun runHeartbeatLoop() {
        while (scope.isActive) {
            val deviceId = activeDeviceId
            if (deviceId.isNotEmpty()) {
                runCatching { postHeartbeat(deviceId, telemetry) }
            }
            delay(HEARTBEAT_INTERVAL_MS)
        }
    }

    private suspend fun postHeartbeat(deviceId: String, snap: TvTelemetrySnapshot) {
        val rt = Runtime.getRuntime()
        val heapUsedMb = ((rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L) / (1024L * 1024L)).toInt()
        val heapMaxMb = (rt.maxMemory().coerceAtLeast(0L) / (1024L * 1024L)).toInt()
        val cacheSizeMb = kotlin.math.round((runCatching { cacheSizeBytesProvider() }.getOrDefault(0L) / (1024.0 * 1024.0)) * 10.0) / 10.0
        val uptimeSec = ((SystemClock.elapsedRealtime() - startedElapsedMs) / 1000L).coerceAtLeast(0L)

        val payload = buildJsonObject {
            put("deviceId", deviceId)
            put("modelName", (Build.MODEL ?: "Google TV").take(64))
            put("appVersion", BuildConfig.VERSION_NAME)
            put("buildCode", BuildConfig.VERSION_CODE)
            put("flavour", "native-tv")
            put("currentTab", snap.currentTab)
            put("currentScreen", snap.currentScreen)
            put("activeProfileId", snap.activeProfileId)
            put("activeProfileName", snap.activeProfileName)
            put("playbackState", snap.playbackState)
            put("title", snap.title)
            put("tmdbId", snap.tmdbId)
            put("mediaType", snap.mediaType)
            put("positionSec", snap.positionSec)
            put("durationSec", snap.durationSec)
            put("isPlaying", snap.isPlaying)
            put("heapUsedMb", heapUsedMb)
            put("heapMaxMb", heapMaxMb)
            put("cacheSizeMb", cacheSizeMb)
            put("uptimeSec", uptimeSec)
            if (lastMeasuredRttMs >= 0) put("rttMs", lastMeasuredRttMs)
            if (snap.playerEngine.isNotBlank()) put("playerEngine", snap.playerEngine)
            if (snap.videoResolution.isNotBlank()) put("videoResolution", snap.videoResolution)
            if (snap.videoCodec.isNotBlank()) put("videoCodec", snap.videoCodec)
            if (snap.audioCodec.isNotBlank()) put("audioCodec", snap.audioCodec)
        }.toString()
        val t0 = SystemClock.elapsedRealtime()
        hub.postTvControlHeartbeat(payload)
        lastMeasuredRttMs = (SystemClock.elapsedRealtime() - t0).coerceIn(0L, 60_000L).toInt()
    }

    private suspend fun runSseLoop(deviceId: String) {
        var backoffIdx = 0
        while (scope.isActive && activeDeviceId == deviceId) {
            val model = enc((Build.MODEL ?: "Google TV").take(64))
            val version = enc(BuildConfig.VERSION_NAME)
            val path = "/api/tv/control/events?role=device" +
                "&deviceId=${enc(deviceId)}" +
                "&model=$model" +
                "&version=$version" +
                "&buildCode=${BuildConfig.VERSION_CODE}" +
                "&flavour=native-tv"

            try {
                val request = Request.Builder()
                    .url(api.absolute(path))
                    .header("Accept", "text/event-stream")
                    .header("Cache-Control", "no-cache")
                    .build()
                val call = api.streamingHttp.newCall(request)
                activeCall = call

                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        withContext(Dispatchers.Main) { onConnectionChanged(false) }
                    } else {
                        backoffIdx = 0
                        withContext(Dispatchers.Main) { onConnectionChanged(true) }
                        val source = response.body?.source()
                        if (source != null) {
                            val dataBuf = StringBuilder()
                            while (scope.isActive && activeDeviceId == deviceId) {
                                val line = source.readUtf8Line() ?: break
                                if (line.isEmpty()) {
                                    if (dataBuf.isNotEmpty()) {
                                        val frame = dataBuf.toString().trim()
                                        dataBuf.setLength(0)
                                        if (frame.isNotEmpty()) handleSseFrame(frame)
                                    }
                                    continue
                                }
                                if (line.startsWith(":")) continue
                                if (line.startsWith("data:")) {
                                    val chunk = line.removePrefix("data:").trimStart()
                                    if (dataBuf.isEmpty() && chunk.startsWith("{")) {
                                        val parsed = runCatching {
                                            MediaHubJson.parseToJsonElement(chunk) as? JsonObject
                                        }.getOrNull()
                                        if (parsed != null) {
                                            handleJsonEvent(parsed)
                                            continue
                                        }
                                    }
                                    if (dataBuf.isNotEmpty()) dataBuf.append('\n')
                                    dataBuf.append(chunk)
                                }
                            }
                            if (dataBuf.isNotEmpty()) {
                                val frame = dataBuf.toString().trim()
                                dataBuf.setLength(0)
                                if (frame.isNotEmpty()) handleSseFrame(frame)
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Network drop or server restart: back off and reconnect cleanly.
            } finally {
                activeCall = null
                withContext(Dispatchers.Main) { onConnectionChanged(false) }
            }

            if (!scope.isActive || activeDeviceId != deviceId) break
            val waitMs = BACKOFF_MS[backoffIdx]
            backoffIdx = (backoffIdx + 1).coerceAtMost(BACKOFF_MS.lastIndex)
            delay(waitMs)
        }
    }

    private suspend fun handleSseFrame(raw: String) {
        if (raw == "{}") return
        val obj = runCatching { MediaHubJson.parseToJsonElement(raw) as? JsonObject }.getOrNull()
            ?: return
        handleJsonEvent(obj)
    }

    private suspend fun handleJsonEvent(obj: JsonObject) {
        val type = obj["type"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        when (type) {
            "tv-hello", "config-update" -> {
                val designElem = obj["effectiveDesign"] ?: obj["design"]
                val design = designElem?.let {
                    runCatching { MediaHubJson.decodeFromJsonElement<TvDesignConfigDto>(it) }.getOrNull()
                }
                val friendlyName = obj["friendlyName"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (design != null) {
                    withContext(Dispatchers.Main) {
                        onDesignConfig(design, friendlyName)
                    }
                }
            }

            "tv-command" -> {
                withContext(Dispatchers.Main) {
                    onCommand(obj)
                }
            }

            "queue-update" -> {
                withContext(Dispatchers.Main) {
                    onQueueUpdated()
                }
            }
        }
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    companion object {
        private const val HEARTBEAT_INTERVAL_MS = 15_000L
        private val BACKOFF_MS = longArrayOf(2_000L, 5_000L, 10_000L, 20_000L)
    }
}
