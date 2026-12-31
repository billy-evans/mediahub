package local.mediahub.mobile.core

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import local.mediahub.mobile.BuildConfig

private val Context.mobileDataStore by preferencesDataStore(name = "mediahub_mobile_settings")

class SettingsStore(private val context: Context) {

    private object Keys {
        val PRIMARY_URL = stringPreferencesKey("primary_url")
        val FALLBACK_URL = stringPreferencesKey("fallback_url")
        val SESSION_COOKIE = stringPreferencesKey("session_cookie")
        val QUALITY_PREF = stringPreferencesKey("quality_pref")
        val SPEED_PREF = stringPreferencesKey("speed_pref")
    }

    val primaryUrl: Flow<String> = context.mobileDataStore.data.map { prefs ->
        val stored = prefs[Keys.PRIMARY_URL]?.trim().orEmpty()
        if (stored.isNotEmpty()) stored else BuildConfig.DEFAULT_PRIMARY_URL.trim()
    }

    val fallbackUrl: Flow<String> = context.mobileDataStore.data.map { prefs ->
        val stored = prefs[Keys.FALLBACK_URL]?.trim().orEmpty()
        if (stored.isNotEmpty()) stored else BuildConfig.DEFAULT_FALLBACK_URL.trim()
    }

    val sessionCookie: Flow<String?> = context.mobileDataStore.data.map { it[Keys.SESSION_COOKIE] }

    val qualityPref: Flow<String> = context.mobileDataStore.data.map { prefs ->
        normaliseQuality(prefs[Keys.QUALITY_PREF])
    }

    val speedPref: Flow<Float> = context.mobileDataStore.data.map { prefs ->
        normaliseSpeed(prefs[Keys.SPEED_PREF]?.toFloatOrNull() ?: 1.0f)
    }

    suspend fun primaryUrlOnce(): String = primaryUrl.first()
    suspend fun fallbackUrlOnce(): String = fallbackUrl.first()
    suspend fun sessionCookieOnce(): String? = sessionCookie.first()
    suspend fun qualityPrefOnce(): String = qualityPref.first()
    suspend fun speedPrefOnce(): Float = speedPref.first()

    suspend fun setServerUrls(primary: String, fallback: String) {
        val cleanPrimary = normaliseUrl(primary)
        val cleanFallback = normaliseUrl(fallback)
        context.mobileDataStore.edit { prefs ->
            if (cleanPrimary.isEmpty()) prefs.remove(Keys.PRIMARY_URL) else prefs[Keys.PRIMARY_URL] = cleanPrimary
            if (cleanFallback.isEmpty()) prefs.remove(Keys.FALLBACK_URL) else prefs[Keys.FALLBACK_URL] = cleanFallback
        }
    }

    suspend fun setSessionCookie(cookie: String?) {
        context.mobileDataStore.edit { prefs ->
            if (cookie.isNullOrBlank()) prefs.remove(Keys.SESSION_COOKIE) else prefs[Keys.SESSION_COOKIE] = cookie
        }
    }

    suspend fun setQualityPref(quality: String) {
        context.mobileDataStore.edit { it[Keys.QUALITY_PREF] = normaliseQuality(quality) }
    }

    suspend fun setSpeedPref(speed: Float) {
        context.mobileDataStore.edit { it[Keys.SPEED_PREF] = normaliseSpeed(speed).toString() }
    }

    companion object {
        private val ALLOWED_QUALITIES = setOf("orig", "1080", "720", "480")

        fun normaliseUrl(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return ""
            val withScheme = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
                trimmed
            } else {
                "https://$trimmed"
            }
            return withScheme.trimEnd('/')
        }

        fun normaliseQuality(raw: String?): String {
            val q = raw?.trim()?.lowercase().orEmpty()
            return if (q in ALLOWED_QUALITIES) q else "orig"
        }

        fun normaliseSpeed(raw: Float): Float {
            if (raw.isNaN() || raw.isInfinite()) return 1.0f
            return raw.coerceIn(0.75f, 2.0f)
        }
    }
}
