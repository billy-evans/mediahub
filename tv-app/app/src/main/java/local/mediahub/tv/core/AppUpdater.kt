package local.mediahub.tv.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.Request
import local.mediahub.tv.BuildConfig
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

data class AppUpdateInfo(
    val versionName: String,
    val buildCode: Int,
    val notes: String,
    val downloadUrl: String,
    val sha256: String = "",
    val sizeBytes: Long = 0L,
    val source: String = "server"
)

object AppUpdater {

    private const val GITHUB_LATEST_API = "https://api.github.com/repos/mediahub-project/mediahub/releases/latest"

    fun parseServerManifest(jsonText: String, baseUrl: String): AppUpdateInfo? {
        val root = runCatching { MediaHubJson.parseToJsonElement(jsonText).jsonObject }.getOrNull() ?: return null
        val channels = root["channels"] as? JsonObject ?: return null
        val tv = channels["tv"] as? JsonObject ?: return null
        val available = tv["available"]?.jsonPrimitive?.booleanOrNull ?: false
        if (!available) return null
        val buildCode = tv["buildCode"]?.jsonPrimitive?.intOrNull ?: 0
        if (buildCode <= 0) return null
        val versionName = tv["versionName"]?.jsonPrimitive?.contentOrNull?.ifBlank { "1.0.0" } ?: "1.0.0"
        val notes = tv["notes"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val sha256 = tv["sha256"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase()
        val sizeBytes = tv["sizeBytes"]?.jsonPrimitive?.longOrNull ?: 0L
        val dlPath = tv["downloadPath"]?.jsonPrimitive?.contentOrNull ?: "/api/updates/download/tv"
        val cleanBase = baseUrl.trimEnd('/')
        val fullUrl = if (dlPath.startsWith("http://") || dlPath.startsWith("https://")) dlPath else "$cleanBase$dlPath"
        return AppUpdateInfo(
            versionName = versionName,
            buildCode = buildCode,
            notes = notes,
            downloadUrl = fullUrl,
            sha256 = sha256,
            sizeBytes = sizeBytes,
            source = "server"
        )
    }

    fun parseGitHubRelease(jsonText: String): AppUpdateInfo? {
        val root = runCatching { MediaHubJson.parseToJsonElement(jsonText).jsonObject }.getOrNull() ?: return null
        val tag = root["tag_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val notes = root["body"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val assets = root["assets"] as? JsonArray ?: return null
        val apkAsset = assets.mapNotNull { it as? JsonObject }.firstOrNull { asset ->
            val name = asset["name"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase()
            name.endsWith(".apk") && (name.contains("tv") || name.contains("mediahub"))
        } ?: return null
        val dlUrl = apkAsset["browser_download_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (dlUrl.isBlank()) return null
        val sizeBytes = apkAsset["size"]?.jsonPrimitive?.longOrNull ?: 0L
        // Extract build number if mentioned in notes ("Build 151"), otherwise 0 so server manifest takes precedence
        val buildMatch = Regex("""Build\s+(\d+)""", RegexOption.IGNORE_CASE).find(notes)
        val buildCode = buildMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        return AppUpdateInfo(
            versionName = tag.removePrefix("v").ifBlank { "latest" },
            buildCode = buildCode,
            notes = notes.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty(),
            downloadUrl = dlUrl,
            sha256 = "",
            sizeBytes = sizeBytes,
            source = "github"
        )
    }

    fun isNewer(info: AppUpdateInfo, currentBuildCode: Int): Boolean =
        info.buildCode > currentBuildCode

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    suspend fun checkForUpdate(api: ApiClient, currentBuildCode: Int = BuildConfig.VERSION_CODE): AppUpdateInfo? =
        withContext(Dispatchers.IO) {
            // 1. Prefer the user's own MediaHub Server Update Hub (instant LAN/Tailscale, SHA-256 verified)
            val serverCandidate = runCatching {
                val url = api.absolute("/api/updates/manifest")
                val req = Request.Builder().url(url).get().build()
                api.http.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use null
                    val body = res.body?.string().orEmpty()
                    parseServerManifest(body, api.absolute(""))
                }
            }.getOrNull()
            if (serverCandidate != null && isNewer(serverCandidate, currentBuildCode)) {
                return@withContext serverCandidate
            }

            // 2. Fallback to GitHub Releases when server has no local dist artifact
            val ghCandidate = runCatching {
                val req = Request.Builder()
                    .url(GITHUB_LATEST_API)
                    .header("Accept", "application/vnd.github+json")
                    .get()
                    .build()
                api.http.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use null
                    parseGitHubRelease(res.body?.string().orEmpty())
                }
            }.getOrNull()
            if (ghCandidate != null && isNewer(ghCandidate, currentBuildCode)) {
                return@withContext ghCandidate
            }
            null
        }

    suspend fun downloadAndVerify(
        api: ApiClient,
        context: Context,
        info: AppUpdateInfo,
        onProgress: (Int) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val targetFile = File(updatesDir, "mediahub-update-${info.buildCode}.apk")
        val tmpFile = File(updatesDir, "mediahub-update-${info.buildCode}.apk.tmp")
        if (tmpFile.exists()) tmpFile.delete()

        val req = Request.Builder().url(info.downloadUrl).get().build()
        api.streamingHttp.newCall(req).execute().use { res ->
            if (!res.isSuccessful) error("Download failed (HTTP ${res.code})")
            val body = res.body ?: error("Empty update response")
            val total = body.contentLength().takeIf { it > 0L } ?: info.sizeBytes
            val expectedSha = (res.header("X-Checksum-SHA256") ?: info.sha256).trim().lowercase()
            val md = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            var lastPct = -1

            body.byteStream().use { input ->
                FileOutputStream(tmpFile).use { output ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        md.update(buf, 0, read)
                        downloaded += read
                        if (total > 0L) {
                            val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress(pct)
                            }
                        }
                    }
                }
            }

            if (expectedSha.length == 64) {
                val actualSha = md.digest().joinToString("") { "%02x".format(it) }
                if (actualSha != expectedSha) {
                    tmpFile.delete()
                    error("Update checksum mismatch — download aborted for safety")
                }
            }
        }

        if (targetFile.exists()) targetFile.delete()
        if (!tmpFile.renameTo(targetFile)) {
            tmpFile.copyTo(targetFile, overwrite = true)
            tmpFile.delete()
        }
        onProgress(100)
        targetFile
    }

    /**
     * Launches Android's native APK installer for [apkFile].
     * Returns true if the installer opened, or false if the user was routed to
     * "Allow from this source" permission settings first.
     */
    fun launchInstaller(context: Context, apkFile: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(permIntent)
            return false
        }
        val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.files", apkFile)
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
        return true
    }
}
