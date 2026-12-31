package local.mediahub.mobile.core

import android.content.Context

interface DistributionUpdater {
    val isSelfUpdateSupported: Boolean
    suspend fun checkForUpdate(api: ApiClient): UpdateChannelInfo?
    suspend fun downloadAndInstall(context: Context, api: ApiClient, channel: UpdateChannelInfo)
}

object UpdateVersionPolicy {
    fun isNewer(channel: UpdateChannelInfo, currentVersionCode: Int): Boolean =
        channel.available && channel.versionCode > currentVersionCode && channel.downloadPath.isNotBlank()
}
