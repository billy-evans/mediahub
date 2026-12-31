package local.mediahub.tv.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import local.mediahub.tv.BuildConfig
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Direct-distribution self-updater: checks the user's MediaHub server or GitHub Releases,
 * verifies SHA-256 integrity, and hands the APK to Android's package installer.
 */
object TvPlatformUpdater : TvDistributionUpdater {

    private const val GITHUB_LATEST_API = "https://api.github.com/repos/mediahub-project/mediahub/releases/latest"

    override val isSelfUpdateSupported: Boolean = true

    override suspend fun checkForUpdate(api: ApiClient, currentBuildCode: Int): AppUpdateInfo? =
        withContext(Dispatchers.IO) {
            val serverCandidate = runCatching {
                val url = api.absolute("/api/updates/manifest")
                val req = Request.Builder().url(url).get().build()
                api.http.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use null
                    val body = res.body?.string().orEmpty()
                    AppUpdater.parseServerManifest(body, api.absolute(""))
                }
            }.getOrNull()
            if (serverCandidate != null && AppUpdater.isNewer(serverCandidate, currentBuildCode)) {
                return@withContext serverCandidate
            }

            val ghCandidate = runCatching {
                val req = Request.Builder()
                    .url(GITHUB_LATEST_API)
                    .header("Accept", "application/vnd.github+json")
                    .get()
                    .build()
                api.http.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use null
                    AppUpdater.parseGitHubRelease(res.body?.string().orEmpty())
                }
            }.getOrNull()
            if (ghCandidate != null && AppUpdater.isNewer(ghCandidate, currentBuildCode)) {
                return@withContext ghCandidate
            }
            null
        }

    override suspend fun downloadAndVerify(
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

    override fun launchInstaller(context: Context, apkFile: File): Boolean {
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
