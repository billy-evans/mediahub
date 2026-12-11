package local.mediahub.tv.core

import android.content.Context
import local.mediahub.tv.data.MediaHubApi

/**
 * Process-wide dependency holder. Constructed by [local.mediahub.tv.MediaHubApp]
 * so the HTTP client, cookie jar and caches survive activity recreation.
 */
class AppContainer(context: Context) {
    val settings = SettingsStore(context)
    val api = ApiClient(settings)
    val hub = MediaHubApi(api)
    val subtitleStore = SubtitleStore(context, api)
}
