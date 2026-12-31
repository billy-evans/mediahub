package local.mediahub.tv.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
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

/**
 * Pure update manifest parsing and SHA-256 verification helpers.
 * Platform-specific APK download and installation live exclusively in the
 * `direct` flavor's [TvPlatformUpdater].
 */
object AppUpdater {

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
}
