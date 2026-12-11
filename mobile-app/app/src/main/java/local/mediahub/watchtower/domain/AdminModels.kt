package local.mediahub.watchtower.domain

import kotlinx.serialization.Serializable

// DTOs for the media-hub admin endpoints the app reuses directly.

@Serializable
data class Hydrator(
    val running: Boolean = false, val paused: Boolean = false, val stopping: Boolean = false, val job: String? = null,
    val rateCap: Double = 0.0, val targetRate: Double = 0.0, val requestsPerSec: Double = 0.0, val concurrency: Int = 0,
    val requestsDone: Long = 0, val startedAt: String? = null, val lastError: String? = null, val lastErrorAt: String? = null,
    val backfillDone: Long = 0, val backfillTotalWork: Long = 0, val backfillRemaining: Long = 0,
    val backfillCoverage: Double = 0.0, val backfillEtaSeconds: Long? = null,
    val creditsRemaining: Long = 0, val creditsDone: Long = 0, val creditsDoneTotal: Long = 0,
    val creditsCoverage: Double = 0.0, val creditsEtaSeconds: Long? = null,
    val votesRemaining: Long = 0, val votesDone: Long = 0, val votesDoneTotal: Long = 0,
    val votesCoverage: Double = 0.0, val votesEtaSeconds: Long? = null,
    val studiosRemaining: Long = 0, val studiosDone: Long = 0, val studiosDoneTotal: Long = 0,
    val studiosCoverage: Double = 0.0, val studiosEtaSeconds: Long? = null,
    val creditRows: Long = 0, val studioCount: Long = 0, val studioLinks: Long = 0, val libraryTitles: Long = 0,
    val inFlight: Int = 0, val statsAt: String? = null, val totalTitles: Long = 0, val gapMs: Int = 0,
    val gapsRemaining: Long = 0, val gapsDone: Long = 0
)

@Serializable
data class WarehouseStatus(
    val isRunning: Boolean = false, val isPaused: Boolean = false, val cancelRequested: Boolean = false,
    val mode: String? = null, val currentPhase: String? = null,
    val totalCatalogCount: Long = 0, val hydratedCount: Long = 0, val unhydratedCount: Long = 0,
    val moviesCount: Long = 0, val tvCount: Long = 0,
    val sessionTarget: Long = 0, val sessionProcessed: Long = 0, val itemsPerSec: Double = 0.0,
    val etaSeconds: Long? = null, val etaFormatted: String? = null, val percentage: Double = 0.0,
    val lastSyncAt: String? = null, val nextHourlySyncAt: String? = null,
    val concurrency: Int = 0, val batchDelayMs: Int = 0, val hydrator: Hydrator? = null
)

@Serializable
data class DrivesResponse(
    val dbSizeBytes: Long = 0, val defaultPath: String? = null, val qbitDefaultPath: String? = null,
    val drives: List<DriveTelemetry> = emptyList()
)

@Serializable
data class DiscoveryFeed(
    val feed_key: String = "", val label: String? = null, val last_attempt_at: String? = null,
    val last_success_at: String? = null, val next_refresh_at: String? = null,
    val status: String? = null, val last_error: String? = null, val item_count: Int = 0
)

@Serializable data class DiscoveryResponse(val feeds: List<DiscoveryFeed> = emptyList())

@Serializable
data class CachedRow(
    val info_hash: String = "", val release_title: String = "", val size_bytes: String = "0",
    val seeders: Int = 0, val quality: String? = null, val source_indexer: String? = null,
    val last_checked: String? = null, val is_permanent: Boolean = false
)

@Serializable
data class UserRow(
    val id: Int = 0, val username: String = "", val is_admin: Boolean = false,
    val discord_username: String? = null, val max_streams: Int = 3, val can_delete_permanent: Boolean = false,
    val created_at: String? = null, val is_immutable_master: Boolean = false
)

@Serializable
data class InviteRow(
    val code: String = "", val uses: Int = 0, val max_uses: Int = 1, val grants_admin: Boolean = false,
    val is_active: Boolean = true, val created_by_username: String? = null,
    val claimed_by_username: String? = null, val claimed_at: String? = null, val expires_at: String? = null
)

@Serializable
data class AuditRow(
    val id: Long = 0, val user_id: Int? = null, val username: String? = null,
    val event_type: String = "", val details: String? = null, val ip_address: String? = null, val created_at: String? = null
)

@Serializable data class CleanupRules(val enabled: Boolean = false, val minRatio: Double = 1.0, val maxInactiveDays: Int = 14)

@Serializable
data class IntegrationsConfig(
    val omdbApiKey: String = "", val discordBotToken: String = "", val webhookUrl: String = ""
)

@Serializable
data class AdminSettings(
    val cleanup_rules: CleanupRules? = null,
    val integrations_config: IntegrationsConfig? = null,
    val discord_config: IntegrationsConfig? = null
)

@Serializable data class IntegrationMask(val present: Boolean = false, val masked: String = "")

@Serializable
data class IntegrationsView(
    val omdb: IntegrationMask = IntegrationMask(),
    val discordBot: IntegrationMask = IntegrationMask(),
    val webhook: IntegrationMask = IntegrationMask(),
    val cleanup: CleanupRules? = null
)

@Serializable data class TestResult(val ok: Boolean = false, val message: String = "")
