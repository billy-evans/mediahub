package local.mediahub.watchtower.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import java.util.concurrent.ConcurrentHashMap

/**
 * The cookie surface [ApiClient] needs. Extracted so the HTTP layer can be
 * exercised on the JVM without the Android Keystore.
 */
interface SessionCookies {
    fun cookieJar(): CookieJar
    fun hasSession(): Boolean
    fun clearCookies()
}

/**
 * Secrets store, backed by the Android Keystore via EncryptedSharedPreferences.
 * Holds the session cookie and any device token. The account password is never
 * stored anywhere.
 */
class SessionStore(context: Context) : SessionCookies {

    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        "watchtower_secure",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    private val memory = ConcurrentHashMap<String, String>()

    fun saveCookie(name: String, value: String) { prefs.edit().putString("cookie:$name", value).apply() }
    fun cookie(name: String): String? = prefs.getString("cookie:$name", null)
    override fun clearCookies() { prefs.edit().clear().apply() }

    fun saveDeviceToken(token: String) { prefs.edit().putString("device_token", token).apply() }
    fun deviceToken(): String? = prefs.getString("device_token", null)

    override fun hasSession(): Boolean = prefs.getString("cookie:mh_session", null) != null

    /** OkHttp CookieJar that persists the media-hub session cookie. */
    override fun cookieJar(): CookieJar = object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            for (c in cookies) saveCookie(c.name, c.value)
        }
        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val name = "mh_session"
            val value = cookie(name) ?: return emptyList()
            val cookie = Cookie.Builder()
                .name(name).value(value)
                .domain(url.host)
                .path("/")
                .build()
            return listOf(cookie)
        }
    }
}
