package local.mediahub.watchtower.di

import android.content.Context
import local.mediahub.watchtower.data.*

/**
 * A tiny service locator. The app is small enough that a DI framework would add
 * more ceremony than value; everything here is constructed once in
 * [WatchtowerApp].
 */
object Graph {
    lateinit var prefs: Prefs
        private set
    lateinit var session: SessionStore
        private set
    lateinit var api: ApiClient
        private set
    lateinit var cache: OfflineCache
        private set
    lateinit var diagnostics: Diagnostics
        private set
    lateinit var repo: WatchtowerRepository
        private set
    lateinit var appContext: Context
        private set

    @Synchronized
    fun init(context: Context) {
        if (::repo.isInitialized) return
        appContext = context.applicationContext
        prefs = Prefs(appContext)
        session = SessionStore(appContext)
        api = ApiClient(session)
        cache = OfflineCache(appContext)
        diagnostics = Diagnostics(appContext)
        repo = WatchtowerRepository(api, cache, diagnostics)
    }

    /**
     * Point the repository at the configured server, including the public
     * fallback. Every caller — the foreground loop, the Ops Watch beacon and the
     * background workers — must go through this, or an off-LAN poll would try
     * only the LAN address and fail.
     */
    suspend fun configureRepo() {
        val url = prefs.currentServerUrl()
        val env = prefs.currentEnv()
        repo.configure(url, env, fallbackFor(url, env))
    }
}
