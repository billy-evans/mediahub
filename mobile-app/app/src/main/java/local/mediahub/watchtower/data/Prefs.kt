package local.mediahub.watchtower.data

import android.content.Context
import android.os.Build
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "watchtower_prefs")

/**
 * Non-secret preferences. Secrets (session cookie, device token) live in
 * [SessionStore] behind the Android Keystore — never here.
 */
class Prefs(private val context: Context) {

    companion object {
        val SERVER_URL = stringPreferencesKey("server_url")
        val ENV_NAME = stringPreferencesKey("env_name")
        val USERNAME = stringPreferencesKey("username")
        val AUTO_LOCK_SECONDS = intPreferencesKey("auto_lock_seconds")
        val BIOMETRIC = booleanPreferencesKey("biometric")
        val OPS_WATCH = booleanPreferencesKey("ops_watch")
        val NOTIFY_AGENT_START = booleanPreferencesKey("notify_agent_start")
        val NOTIFY_AGENT_FINISH = booleanPreferencesKey("notify_agent_finish")
        val NOTIFY_FAILURES = booleanPreferencesKey("notify_failures")
        val NOTIFY_AUTOMATION = booleanPreferencesKey("notify_automation")
        val QUIET_HOURS = stringPreferencesKey("quiet_hours")
        val POLL_SECONDS = intPreferencesKey("poll_seconds")
        val READ_ONLY_PROD = booleanPreferencesKey("read_only_prod")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val LAST_ALERT_AT = longPreferencesKey("last_alert_at")
        val LAST_UPDATE_AT = longPreferencesKey("last_update_at")
        val ONBOARDED = booleanPreferencesKey("onboarded")
        val DEVICE_ID = stringPreferencesKey("device_id")
        val DIGEST_ENABLED = booleanPreferencesKey("digest_enabled")
        val ON_CALL = booleanPreferencesKey("on_call")
    }

    val serverUrl: Flow<String> = context.dataStore.data.map { it[SERVER_URL] ?: defaultServerUrl() }
    val envName: Flow<String> = context.dataStore.data.map { it[ENV_NAME] ?: envFromUrl(it[SERVER_URL] ?: defaultServerUrl()) }
    val username: Flow<String> = context.dataStore.data.map { it[USERNAME] ?: "" }
    val autoLockSeconds: Flow<Int> = context.dataStore.data.map { it[AUTO_LOCK_SECONDS] ?: 60 }
    val biometric: Flow<Boolean> = context.dataStore.data.map { it[BIOMETRIC] ?: false }
    val opsWatch: Flow<Boolean> = context.dataStore.data.map { it[OPS_WATCH] ?: true }
    val notifyFailures: Flow<Boolean> = context.dataStore.data.map { it[NOTIFY_FAILURES] ?: true }
    val pollSeconds: Flow<Int> = context.dataStore.data.map { it[POLL_SECONDS] ?: 5 }
    val readOnlyProd: Flow<Boolean> = context.dataStore.data.map { it[READ_ONLY_PROD] ?: true }
    val onboarded: Flow<Boolean> = context.dataStore.data.map { it[ONBOARDED] ?: false }
    val lastAlertedAt: Flow<Long> = context.dataStore.data.map { it[LAST_ALERT_AT] ?: 0L }
    val lastUpdateNotifiedAt: Flow<Long> = context.dataStore.data.map { it[LAST_UPDATE_AT] ?: 0L }
    val onCall: Flow<Boolean> = context.dataStore.data.map { it[ON_CALL] ?: false }
    suspend fun setOnCall(v: Boolean) = context.dataStore.edit { it[ON_CALL] = v }

    suspend fun currentServerUrl(): String = serverUrl.first()
    suspend fun currentEnv(): String = envName.first()
    suspend fun currentUsername(): String = username.first()
    suspend fun isOnboarded(): Boolean = onboarded.first()

    suspend fun setServer(url: String, env: String) = context.dataStore.edit {
        it[SERVER_URL] = url.trim().trimEnd('/')
        it[ENV_NAME] = env
    }

    suspend fun setUsername(u: String) = context.dataStore.edit { it[USERNAME] = u }
    suspend fun setOnboarded(v: Boolean) = context.dataStore.edit { it[ONBOARDED] = v }
    suspend fun setAutoLock(seconds: Int) = context.dataStore.edit { it[AUTO_LOCK_SECONDS] = seconds }
    suspend fun setBiometric(v: Boolean) = context.dataStore.edit { it[BIOMETRIC] = v }
    suspend fun setOpsWatch(v: Boolean) = context.dataStore.edit { it[OPS_WATCH] = v }
    suspend fun setPoll(seconds: Int) = context.dataStore.edit { it[POLL_SECONDS] = seconds.coerceIn(2, 120) }
    suspend fun setReadOnlyProd(v: Boolean) = context.dataStore.edit { it[READ_ONLY_PROD] = v }
    suspend fun setNotifyFailures(v: Boolean) = context.dataStore.edit { it[NOTIFY_FAILURES] = v }
    suspend fun markAlerted(at: Long) = context.dataStore.edit { it[LAST_ALERT_AT] = at }
    suspend fun markUpdateNotified(at: Long) = context.dataStore.edit { it[LAST_UPDATE_AT] = at }

    suspend fun deviceId(): String {
        val existing = context.dataStore.data.first()[DEVICE_ID]
        if (existing != null) return existing
        val id = java.util.UUID.randomUUID().toString()
        context.dataStore.edit { it[DEVICE_ID] = id }
        return id
    }

    private fun defaultServerUrl(): String =
        if (isProbablyEmulator()) "http://10.0.2.2:3001" else "http://192.168.1.100:3001"

    private fun isProbablyEmulator(): Boolean =
        Build.FINGERPRINT.contains("generic") || Build.MODEL.contains("sdk", ignoreCase = true) ||
            Build.PRODUCT.contains("sdk", ignoreCase = true)

    private fun envFromUrl(url: String): String = if (url.contains(":3001")) "staging" else "production"
}
