package local.mediahub.watchtower.data

import local.mediahub.watchtower.BuildConfig

/**
 * The public fallback endpoint for a profile, or null.
 *
 * The Tailscale Funnel URL proxies to production `:3000`, so it is only a valid
 * second address for the production profile — pointing a staging profile at it
 * would silently send staging traffic to production. The session cookie is
 * host-agnostic (see [SessionStore]), so failing over does not need a re-login.
 */
fun fallbackFor(url: String, env: String): String? {
    if (env != "production") return null
    val funnel = BuildConfig.FUNNEL_URL.trimEnd('/')
    if (funnel.isBlank()) return null
    return if (url.trimEnd('/') == funnel) null else funnel
}
