package local.mediahub.mobile.core

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import local.mediahub.mobile.BuildConfig
import java.io.File
import java.security.MessageDigest

object PlatformUpdater : DistributionUpdater {

    override val isSelfUpdateSupported: Boolean = true

    override suspend fun checkForUpdate(api: ApiClient): UpdateChannelInfo? {
        val manifest = runCatching { api.updateManifest() }.getOrNull() ?: return null
        val channel = manifest.channels.mobileCinema ?: return null
        return if (UpdateVersionPolicy.isNewer(channel, BuildConfig.VERSION_CODE)) channel else null
    }

    override suspend fun downloadAndInstall(
        context: Context,
        api: ApiClient,
        channel: UpdateChannelInfo
    ) {
        val dest = File(context.cacheDir, "updates/mediahub-mobile-${channel.versionName}.apk")
        api.downloadTo(channel.downloadPath, dest)
        if (channel.sha256.isNotBlank()) {
            val actual = sha256Hex(dest)
            if (!actual.equals(channel.sha256.trim(), ignoreCase = true)) {
                dest.delete()
                throw IllegalStateException("Package checksum mismatch")
            }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", dest)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }

    private suspend fun sha256Hex(file: File): String = withContext(Dispatchers.IO) {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }
}
