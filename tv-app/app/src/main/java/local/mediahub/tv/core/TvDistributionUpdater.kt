package local.mediahub.tv.core

import android.content.Context
import local.mediahub.tv.BuildConfig
import java.io.File

/**
 * Flavor-specific self-update contract.
 * - `direct`: checks server / GitHub release manifests, verifies SHA-256, and launches the APK installer.
 * - `playStore`: disabled (`isSelfUpdateSupported = false`); updates are delivered exclusively via Google Play.
 */
interface TvDistributionUpdater {
    val isSelfUpdateSupported: Boolean

    suspend fun checkForUpdate(
        api: ApiClient,
        currentBuildCode: Int = BuildConfig.VERSION_CODE
    ): AppUpdateInfo?

    suspend fun downloadAndVerify(
        api: ApiClient,
        context: Context,
        info: AppUpdateInfo,
        onProgress: (Int) -> Unit = {}
    ): File

    fun launchInstaller(context: Context, apkFile: File): Boolean
}
