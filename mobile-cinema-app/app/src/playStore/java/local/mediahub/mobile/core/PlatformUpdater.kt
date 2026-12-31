package local.mediahub.mobile.core

import android.content.Context

/**
 * Play Store distribution stub: updates are delivered exclusively by Google Play.
 */
object PlatformUpdater : DistributionUpdater {
    override val isSelfUpdateSupported: Boolean = false
    override suspend fun checkForUpdate(api: ApiClient): UpdateChannelInfo? = null
    override suspend fun downloadAndInstall(context: Context, api: ApiClient, channel: UpdateChannelInfo) = Unit
}
