package local.mediahub.tv.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

data class ServerProbeResult(
    val online: Boolean,
    val rttMs: Long?,
    val detail: String
)

/**
 * Lightweight, short-timeout health probe for Primary and Fallback MediaHub
 * server URLs. Probes `GET /health` first, falling back to `GET /api/updates/manifest`
 * on 404/405 for older servers that do not expose `/health`.
 */
object ServerProbe {

    private val defaultClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .callTimeout(4, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    suspend fun probeServerHealth(
        rawUrl: String,
        client: OkHttpClient = defaultClient
    ): ServerProbeResult = withContext(Dispatchers.IO) {
        val base = rawUrl.trim().trimEnd('/')
        if (base.isEmpty()) {
            return@withContext ServerProbeResult(
                online = false,
                rttMs = null,
                detail = "Not configured"
            )
        }

        val normalized = if (base.startsWith("http://", ignoreCase = true) || base.startsWith("https://", ignoreCase = true)) {
            base
        } else {
            "http://$base"
        }

        val healthAttempt = executeProbe(client, "$normalized/health")
        if (healthAttempt.statusCode == 404 || healthAttempt.statusCode == 405) {
            val manifestAttempt = executeProbe(client, "$normalized/api/updates/manifest")
            return@withContext manifestAttempt.toResult()
        }
        healthAttempt.toResult()
    }

    fun formatStatusLine(label: String, result: ServerProbeResult): String =
        "$label: ${result.detail}"

    private data class Attempt(
        val statusCode: Int?,
        val rttMs: Long?,
        val unreachable: Boolean
    ) {
        fun toResult(): ServerProbeResult = when {
            unreachable || statusCode == null -> ServerProbeResult(
                online = false,
                rttMs = null,
                detail = "Unreachable"
            )
            statusCode in 200..299 -> {
                val ms = (rttMs ?: 0L).coerceAtLeast(0L)
                ServerProbeResult(
                    online = true,
                    rttMs = ms,
                    detail = "Online · ${ms}ms"
                )
            }
            else -> ServerProbeResult(
                online = false,
                rttMs = null,
                detail = "HTTP $statusCode"
            )
        }
    }

    private fun executeProbe(client: OkHttpClient, url: String): Attempt {
        val request = try {
            Request.Builder()
                .url(url)
                .get()
                .header("Accept", "application/json")
                .build()
        } catch (_: IllegalArgumentException) {
            return Attempt(statusCode = null, rttMs = null, unreachable = true)
        }

        val startedNs = System.nanoTime()
        return try {
            client.newCall(request).execute().use { resp ->
                val rttMs = ((System.nanoTime() - startedNs) / 1_000_000L).coerceAtLeast(0L)
                Attempt(statusCode = resp.code, rttMs = rttMs, unreachable = false)
            }
        } catch (_: IOException) {
            Attempt(statusCode = null, rttMs = null, unreachable = true)
        }
    }
}
