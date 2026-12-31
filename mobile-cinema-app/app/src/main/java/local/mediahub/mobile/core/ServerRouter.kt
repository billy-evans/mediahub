package local.mediahub.mobile.core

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

data class ResolvedRoute(
    val activeUrl: String,
    val routeName: String,
    val rttMs: Long?
)

/**
 * Smart Auto-Route: probes Primary `/health` with a tight 1.2s timeout and
 * automatically fails over to Fallback (Public HTTPS) if Primary is unreachable.
 * Zero localhost defaults.
 */
object ServerRouter {

    private val probeClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(1200, TimeUnit.MILLISECONDS)
        .readTimeout(1200, TimeUnit.MILLISECONDS)
        .callTimeout(1500, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(false)
        .build()

    suspend fun probeServer(
        rawUrl: String,
        client: OkHttpClient = probeClient
    ): ServerProbeResult = withContext(Dispatchers.IO) {
        val base = SettingsStore.normaliseUrl(rawUrl)
        if (base.isEmpty()) {
            return@withContext ServerProbeResult(false, null, "Not configured")
        }

        val health = tryGet(client, "$base/health")
        if (health.code == 404 || health.code == 405) {
            return@withContext tryGet(client, "$base/api/updates/manifest").toResult()
        }
        health.toResult()
    }

    suspend fun resolveBestRoute(
        primaryUrl: String,
        fallbackUrl: String,
        client: OkHttpClient = probeClient
    ): ResolvedRoute? {
        val primary = SettingsStore.normaliseUrl(primaryUrl)
        val fallback = SettingsStore.normaliseUrl(fallbackUrl)
        if (primary.isEmpty() && fallback.isEmpty()) return null

        if (primary.isNotEmpty()) {
            val p = probeServer(primary, client)
            if (p.online) return ResolvedRoute(primary, "Primary", p.rttMs)
        }
        if (fallback.isNotEmpty() && !fallback.equals(primary, ignoreCase = true)) {
            val f = probeServer(fallback, client)
            if (f.online) return ResolvedRoute(fallback, "Fallback", f.rttMs)
        }
        val defaultUrl = primary.ifEmpty { fallback }
        return ResolvedRoute(defaultUrl, if (defaultUrl == primary) "Primary" else "Fallback", null)
    }

    private data class Attempt(val code: Int?, val rttMs: Long?, val ioError: Boolean) {
        fun toResult(): ServerProbeResult = when {
            ioError || code == null -> ServerProbeResult(false, null, "Unreachable")
            code in 200..299 -> {
                val ms = (rttMs ?: 0L).coerceAtLeast(0L)
                ServerProbeResult(true, ms, "Online · ${ms}ms")
            }
            else -> ServerProbeResult(false, null, "HTTP $code")
        }
    }

    private fun tryGet(client: OkHttpClient, url: String): Attempt {
        val req = try {
            Request.Builder().url(url).get().header("Accept", "application/json").build()
        } catch (_: IllegalArgumentException) {
            return Attempt(null, null, true)
        }
        val startNs = System.nanoTime()
        return try {
            client.newCall(req).execute().use { resp ->
                val ms = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
                Attempt(resp.code, ms, false)
            }
        } catch (_: IOException) {
            Attempt(null, null, true)
        }
    }
}
