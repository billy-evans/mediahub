package local.mediahub.tv.core

import android.content.Context
import java.io.File

/**
 * Google Play distribution updater stub.
 * Updates are managed exclusively by Google Play; self-downloading or installing
 * APKs is compiled out of this flavor.
 */
object TvPlatformUpdater : TvDistributionUpdater {

    override val isSelfUpdateSupported: Boolean = false

    override suspend fun checkForUpdate(api: ApiClient, currentBuildCode: Int): AppUpdateInfo? = null

    override suspend fun downloadAndVerify(
        api: ApiClient,
        context: Context,
        info: AppUpdateInfo,
        onProgress: (Int) -> Unit
    ): File {
        throw UnsupportedOperationException("Updates are managed by Google Play")
    }

    override fun launchInstaller(context: Context, apkFile: File): Boolean = false
}
