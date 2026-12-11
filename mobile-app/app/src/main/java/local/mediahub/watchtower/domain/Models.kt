package local.mediahub.watchtower.domain

import kotlinx.serialization.Serializable

// ---- AI observatory -------------------------------------------------------

@Serializable
data class Tokens(
    val input: Long = 0, val output: Long = 0, val reasoning: Long = 0,
    val cacheRead: Long = 0, val cacheWrite: Long = 0
) {
    val total: Long get() = input + output
    val all: Long get() = input + output + reasoning + cacheRead
}

@Serializable
data class Files(val changed: Int = 0, val added: Int = 0, val deleted: Int = 0)

@Serializable
data class Session(
    val id: String = "",
    val title: String = "",
    val directory: String? = null,
    val agent: String? = null,
    val model: String? = null,
    val provider: String? = null,
    val variant: String? = null,
    val state: String = "unknown",
    val stateReason: String? = null,
    val currentTool: String? = null,
    val currentStepSummary: String? = null,
    val elapsedSec: Long = 0,
    val lastActivitySec: Long? = null,
    val lastActivityAt: Long? = null,
    val cost: Double = 0.0,
    val tokens: Tokens = Tokens(),
    val files: Files = Files(),
    val outcome: String? = null,
    val timeBusy: Long? = null,
    val timeIdle: Long? = null,
    val runningTool: String? = null,
    val lastToolError: Boolean = false,
    val parentId: String? = null,
    val parts: Int = 0
) {
    val modelName: String get() = (model ?: "unknown").substringAfterLast('/')
    val stateEnum: AiState get() = AiState.from(state)
}

@Serializable
data class AiSummary(
    val state: String = "unknown",
    val workingCount: Int = 0,
    val stalledCount: Int = 0,
    val failedCount: Int = 0,
    val available: Boolean = true,
    val error: String? = null,
    val hero: Session? = null,
    val sessions: List<Session> = emptyList()
)

@Serializable
data class Health(val state: String = "green", val reason: String = "", val alertCount: Int = 0)

@Serializable
data class Alert(
    val id: String = "", val severity: String = "info", val source: String = "",
    val title: String = "", val detail: String? = null, val since: Long? = null,
    val link: String? = null, val runbook: String? = null, val ackedAt: Long? = null
)

/**
 * A short message the agent pushes from the server (`POST /api/mobile/notify`).
 * The app polls for these and raises a local notification; nothing is sent
 * through FCM, so delivery needs no Google key or public port.
 */
@Serializable
data class PushNotification(
    val id: String = "", val title: String = "", val body: String = "",
    val severity: String = "info", val link: String? = null,
    val createdAt: Long = 0L, val readAt: Long? = null
)

/**
 * The newest published build, from `GET /api/mobile/app-update`. The app
 * compares [versionCode] against its own and gates its UI when the server has a
 * newer one. `available` is false when nothing is published.
 */
@Serializable
data class AppUpdate(
    val available: Boolean = false,
    val versionCode: Int = 0,
    val versionName: String = "",
    val sha256: String = "",
    val notes: String = "",
    val sizeBytes: Long = 0L,
    val apkPath: String = "/api/mobile/app-update.apk",
    val publishedAt: Long = 0L,
    val generatedAt: String? = null,
    val env: String? = null
)

@Serializable
data class DownloadsSummary(val cached: Int = 0, val permanent: Int = 0, val activeSessions: Int = 0, val indexers: String? = null)

@Serializable
data class WarehouseSummary(val total: Long = 0, val hydrated: Long = 0, val percent: Double = 0.0, val etaSec: Long? = null, val running: Boolean = false, val paused: Boolean = false)

@Serializable
data class StorageSummary(val usedBytes: Long = 0, val freeBytes: Long = 0, val totalBytes: Long = 0, val percent: Double = 0.0)

@Serializable
data class SystemSummary(
    val cpuPercent: Int = 0, val ramPercent: Int = 0, val ramUsedBytes: Long = 0, val ramTotalBytes: Long = 0,
    val loadAvg1m: String? = null, val uptimeHours: Double? = null, val gpuPercent: Int = 0, val gpuActive: Boolean = false
)

@Serializable
data class SpendSummary(val remaining: Double = 0.0, val total: Double = 0.0)

@Serializable
data class NextAutomation(val name: String = "", val nextDueAt: Long? = null, val inSec: Long? = null, val lastOutcome: String? = null)

@Serializable
data class Overview(
    val env: String? = null,
    val generatedAt: String? = null,
    val cacheAgeMs: Long = 0,
    val ai: AiSummary = AiSummary(),
    val health: Health = Health(),
    val downloads: DownloadsSummary? = null,
    val warehouse: WarehouseSummary? = null,
    val storage: StorageSummary? = null,
    val system: SystemSummary? = null,
    val spend: SpendSummary? = null,
    val alerts: List<Alert> = emptyList(),
    val nextAutomation: NextAutomation? = null,
    val automationCount: Int = 0
)

/**
 * Marker for responses whose payload is a list in `items`. [Loadable] uses it
 * to turn an empty list into an explicit empty state instead of a blank screen.
 */
interface ItemsResponse {
    val items: List<*>
}

@Serializable
data class AgentsResponse(override val items: List<Session> = emptyList(), val total: Int = 0) : ItemsResponse

@Serializable
data class PartItem(
    val kind: String = "", val name: String? = null, val status: String? = null, val summary: String? = null,
    val startedAt: Long? = null, val endedAt: Long? = null, val durationMs: Long? = null
)

@Serializable
data class Step(
    val index: Int = 0, val at: Long? = null, val agent: String? = null, val model: String? = null,
    val finish: String? = null, val cost: Double = 0.0, val tokens: Tokens? = null
)

@Serializable
data class AgentDetail(
    val ok: Boolean = false,
    val session: Session? = null,
    val parts: List<PartItem> = emptyList(),
    val steps: List<Step> = emptyList(),
    val filesTouched: List<String> = emptyList(),
    val lastOutcome: String? = null,
    val automation: Automation? = null,
    val error: String? = null
)

@Serializable
data class Trigger(val type: String = "", val every: String? = null, val cron: String? = null, val at: String? = null)

@Serializable
data class Automation(
    val id: String = "", val name: String = "", val directory: String? = null, val sessionId: String? = null,
    val trigger: Trigger? = null, val triggerHuman: String? = null, val tz: String? = null,
    val status: String = "unknown", val nextDueAt: Long? = null, val nextInSec: Long? = null,
    val expiresAt: Long? = null, val runCount: Int = 0, val failures: Int = 0,
    val lastRunAt: Long? = null, val lastOutcome: String? = null, val lastOutput: String? = null,
    val promptSummary: String? = null, val target: String? = null
)

@Serializable
data class AutomationsResponse(override val items: List<Automation> = emptyList()) : ItemsResponse

// ---- Spend ----------------------------------------------------------------

@Serializable data class Account(val name: String = "", val color: String? = null, val keyMask: String? = null, val enabled: Boolean = true, val totalCredits: Double = 0.0, val totalUsage: Double = 0.0, val remaining: Double = 0.0, val lastSyncAt: String? = null, val lastSyncStatus: String? = null)
@Serializable data class Credits(val total: Double = 0.0, val used: Double = 0.0, val remaining: Double = 0.0)
@Serializable data class SpendTotals(val requests: Long = 0, val promptTokens: Long = 0, val completionTokens: Long = 0, val reasoningTokens: Long = 0, val cachedTokens: Long = 0, val totalTokens: Long = 0, val usage: Double = 0.0, val cacheHitRate: Double = 0.0)
@Serializable data class TopModel(val model: String = "", val modelName: String? = null, val providers: List<String> = emptyList(), val providerCount: Int = 0)
@Serializable data class HeatCell(val day: String = "", val tokens: Long = 0, val usage: Double = 0.0, val requests: Long = 0)
@Serializable data class ActivityRow(val day: String? = null, val model: String? = null, val modelName: String? = null, val tokens: Long = 0, val usage: Double = 0.0, val requests: Long = 0)
@Serializable data class SyncLog(val accountName: String? = null, val startedAt: String? = null, val status: String? = null, val records: Int = 0, val message: String? = null)
@Serializable data class Series(val buckets: List<String> = emptyList(), val series: List<kotlinx.serialization.json.JsonElement> = emptyList())
@Serializable data class Spend(
    val range: String = "", val accounts: List<Account> = emptyList(), val credits: Credits = Credits(),
    val totals: SpendTotals? = null, val series: Series? = null,
    val topModels: List<TopModel> = emptyList(), val heatmap: List<HeatCell> = emptyList(),
    val recent: List<ActivityRow> = emptyList(), val syncLogs: List<SyncLog> = emptyList()
)

// ---- Timeline / system / services ----------------------------------------

@Serializable data class TimelineItem(val id: String = "", val at: String? = null, val source: String = "", val severity: String = "info", val title: String = "", val detail: String? = null, val user: String? = null, val link: String? = null)
@Serializable data class TimelineResponse(override val items: List<TimelineItem> = emptyList()) : ItemsResponse

@Serializable data class MemInfo(val total: Long? = null, val available: Long? = null, val cached: Long? = null, val dirty: Long? = null)
@Serializable data class SwapEntry(val name: String = "", val size: Long = 0, val used: Long = 0)
@Serializable data class DriveTelemetry(val id: String = "", val label: String = "", val hostPath: String? = null, val qbitPath: String? = null, val isDefault: Boolean = false, val isOnline: Boolean = true, val totalBytes: Long = 0, val usedBytes: Long = 0, val freeBytes: Long = 0, val downloadsBytes: Long = 0, val databaseBytes: Long = 0, val otherUsedBytes: Long = 0, val usedPercent: Double = 0.0)
@Serializable data class SystemInfo(
    val cpuPercent: Int = 0, val cpuCores: Int = 0, val gpuPercent: Int = 0, val gpuActive: Boolean = false, val gpuActivity: String? = null,
    val loadAvg1m: String? = null, val ramUsedBytes: Long = 0, val ramTotalBytes: Long = 0, val ramPercent: Int = 0,
    val diskUsedBytes: Long = 0, val diskFreeBytes: Long = 0, val diskTotalBytes: Long = 0, val diskPercent: Int = 0,
    val dbSizeBytes: Long = 0, val uptimeHours: Double? = null, val drives: List<DriveTelemetry> = emptyList(),
    val meminfo: MemInfo? = null, val swap: List<SwapEntry> = emptyList()
)

@Serializable data class ServiceItem(val kind: String = "", val name: String = "", val status: String = "", val active: Boolean = false, val description: String? = null, val image: String? = null, val ports: String? = null, val cpu: Double? = null, val mem: Long? = null, val restarts: Int? = null)
@Serializable data class ServicesResponse(override val items: List<ServiceItem> = emptyList()) : ItemsResponse
@Serializable data class ServiceDetail(val kind: String = "", val name: String = "", val logs: List<String> = emptyList())
@Serializable data class LogsResponse(val unit: String = "", val lines: List<String> = emptyList(), val count: Int = 0)
@Serializable data class Iface(val name: String = "", val address: String = "", val internal: Boolean = false)
@Serializable data class Peer(val name: String = "", val os: String? = null, val online: Boolean = false, val ip: String? = null, val lastSeen: String? = null, val relay: String? = null, val direct: Boolean = false)
@Serializable data class NetworkInfo(val interfaces: List<Iface> = emptyList(), val peers: List<Peer> = emptyList(), val tailscaleSelf: String? = null)
@Serializable data class BackupItem(val dir: String = "", val name: String = "", val sizeBytes: Long = 0, val mtime: String? = null, val ageSec: Long = 0)
@Serializable data class BackupsResponse(override val items: List<BackupItem> = emptyList(), val last: BackupItem? = null, val ageSec: Long? = null) : ItemsResponse
@Serializable data class DigestAi(val sessions: Int = 0, val cost: Double = 0.0, val working: Int = 0)
@Serializable data class DigestBuild(val code: Int = 0, val at: String? = null, val note: String? = null)
@Serializable data class DigestEvent(val at: String? = null, val type: String? = null, val detail: String? = null)
@Serializable data class Digest(val rangeDays: Int = 1, val since: String? = null, val ai: DigestAi = DigestAi(), val adminEvents: Int = 0, val builds: List<DigestBuild> = emptyList(), val topEvents: List<DigestEvent> = emptyList())

// ---- Catalogue ------------------------------------------------------------

@Serializable data class CachedSource(val info_hash: String = "", val quality: String? = null, val seeders: Int = 0)
@Serializable data class LookupItem(val tmdbId: Long = 0, val mediaType: String = "", val title: String = "", val releaseDate: String? = null, val rating: Double? = null, val votes: Long? = null, val poster: String? = null, val backdrop: String? = null, val present: Boolean = true, val hydrated: Boolean = false, val credits: Int? = null, val studios: Int? = null, val cachedSources: Int = 0, val streamable: Boolean = false, val gaps: List<String> = emptyList(), val cached: List<CachedSource> = emptyList())
@Serializable data class LookupResponse(val query: String = "", val found: Boolean = false, override val items: List<LookupItem> = emptyList(), val explanation: String? = null) : ItemsResponse
@Serializable data class QualityCoverage(val poster: Double? = null, val votes: Double? = null, val credits: Double? = null, val studios: Double? = null)
@Serializable data class Quality(val total: Long = 0, val missingPoster: Long? = null, val missingVotes: Long? = null, val missingCredits: Long? = null, val missingStudios: Long? = null, val duplicates: Long? = null, val coverage: QualityCoverage = QualityCoverage(), val score: Double? = null, val computing: Boolean = false, val computedAt: String? = null)
@Serializable data class Forecast(val drives: List<DriveTelemetry> = emptyList(), val daysToFull: Double? = null, val permanent: PermanentFootprint? = null, val note: String? = null)
@Serializable data class PermanentFootprint(val count: Int = 0)

// ---- Downloads / TV / builds ---------------------------------------------

@Serializable data class Torrent(
    val hash: String = "", val name: String = "", val progress: Double = 0.0, val dlspeed: Long = 0, val upspeed: Long = 0,
    val size: Long = 0, val eta: Long = 0, val state: String = "", val savePath: String? = null, val ratio: Double = 0.0,
    val lastActivity: Long = 0, val isPermanent: Boolean = false, val remuxStatus: String? = null, val remuxProgressPct: Double? = null,
    val remuxDetails: String? = null, val verifyStatus: String? = null, val verifyDetails: String? = null,
    val verifyProgress: Double? = null, val dlEta: Long? = null, val verifyEta: Long? = null
)
@Serializable data class DownloadTotals(val dlSpeed: Long = 0, val upSpeed: Long = 0, val downloading: Int = 0, val complete: Int = 0)
@Serializable data class DownloadsResponse(override val items: List<Torrent> = emptyList(), val total: Int = 0, val totals: DownloadTotals = DownloadTotals()) : ItemsResponse

@Serializable data class TvState(
    val online: Boolean = false, val deviceName: String? = null, val title: String? = null, val mediaType: String? = null,
    val season: Int = 0, val episode: Int = 0, val positionSec: Double = 0.0, val durationSec: Double = 0.0,
    val isPlaying: Boolean = false, val playbackState: String? = null, val subtitleOffsetMs: Int = 0, val searchQuery: String? = null
)
@Serializable data class Build(val version: String = "", val code: Int = 0, val builtAt: String? = null, val note: String? = null, val lane: String? = null, val file: String? = null, val sizeBytes: Long = 0)
@Serializable data class MobileBuild(val file: String = "", val sizeBytes: Long = 0, val builtAt: String? = null)
@Serializable data class TvResponse(val state: TvState? = null, val latestBuild: Build? = null)
@Serializable data class BuildsResponse(val tv: List<Build> = emptyList(), val mobile: List<MobileBuild> = emptyList())

// ---- Alerts / devices / env ----------------------------------------------

@Serializable data class AlertRule(val id: String = "", val kind: String = "", val enabled: Boolean = true, val severity: String = "warning", val threshold: Double? = null, val channels: List<String> = emptyList())
@Serializable data class AlertRulesResponse(override val items: List<AlertRule> = emptyList()) : ItemsResponse
@Serializable data class Device(val id: String = "", val name: String = "", val createdAt: Long? = null, val lastSeen: Long? = null)
@Serializable data class DevicesResponse(override val items: List<Device> = emptyList()) : ItemsResponse
@Serializable data class EnvInfo(val env: String = "production", val readOnly: Boolean = false, val baseUrl: String = "")
@Serializable data class PairCreate(val code: String = "", val expiresAt: Long = 0, val ttlSec: Int = 300)

@Serializable data class StreamItem(val userId: Int = 0, val streamId: String = "", val sinceSec: Long = 0)
@Serializable data class StreamsResponse(override val items: List<StreamItem> = emptyList(), val count: Int = 0) : ItemsResponse

@Serializable data class ApiError(val error: String = "", val code: String? = null, val detail: String? = null, val requestId: String? = null)
