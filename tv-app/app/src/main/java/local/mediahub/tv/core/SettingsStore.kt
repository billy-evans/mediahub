package local.mediahub.tv.core

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import local.mediahub.tv.BuildConfig

private val Context.dataStore by preferencesDataStore(name = "mediahub_settings")

/**
 * Persistent, user-editable configuration.
 *
 * The server address is configurable because the hub runs on a LAN IP that can
 * change; the default matches the live install so a fresh TV works with no setup.
 */
class SettingsStore(private val context: Context) {

    private object Keys {
        val SERVER_URL = stringPreferencesKey("server_url")
        val FALLBACK_SERVER_URL = stringPreferencesKey("fallback_server_url")
        val DEVICE_ID = stringPreferencesKey("device_id")
        val SUBTITLE_LANGUAGE = stringPreferencesKey("subtitle_language")
        val SUBTITLE_SIZE = stringPreferencesKey("subtitle_size")
        val COOKIE = stringPreferencesKey("session_cookie")
        val LAST_OPENED_AT = longPreferencesKey("last_opened_at_ms")
        val PLAY_INTRO = booleanPreferencesKey("play_intro")
        val INTRO_ID = stringPreferencesKey("intro_id")
        val PLAYBACK_SPEED = stringPreferencesKey("playback_speed")
    }

    val serverUrl: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.SERVER_URL]?.takeIf { it.isNotBlank() } ?: BuildConfig.DEFAULT_SERVER_URL
    }

    suspend fun serverUrlOnce(): String = serverUrl.first()

    suspend fun setServerUrl(url: String) {
        val clean = normaliseServerUrl(url)
        context.dataStore.edit { it[Keys.SERVER_URL] = clean }
    }

    val fallbackServerUrl: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.FALLBACK_SERVER_URL]?.trim().orEmpty()
    }

    suspend fun fallbackServerUrlOnce(): String = fallbackServerUrl.first()

    suspend fun setFallbackServerUrl(url: String) {
        val trimmed = url.trim()
        val clean = if (trimmed.isEmpty()) "" else normaliseServerUrl(trimmed)
        context.dataStore.edit { prefs ->
            if (clean.isEmpty()) prefs.remove(Keys.FALLBACK_SERVER_URL)
            else prefs[Keys.FALLBACK_SERVER_URL] = clean
        }
    }

    val deviceId: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.DEVICE_ID] ?: ""
    }

    suspend fun deviceIdOnce(): String = deviceId.first()

    suspend fun ensureDeviceId(): String {
        val existing = deviceIdOnce()
        if (existing.isNotEmpty()) return existing
        val generated = "tv-" + java.util.UUID.randomUUID().toString()
        context.dataStore.edit { it[Keys.DEVICE_ID] = generated }
        return generated
    }

    val subtitleLanguage: Flow<String> = context.dataStore.data.map { it[Keys.SUBTITLE_LANGUAGE] ?: "en" }
    val subtitleSize: Flow<Float> = context.dataStore.data.map { (it[Keys.SUBTITLE_SIZE] ?: "22").toFloatOrNull() ?: 22f }

    suspend fun setSubtitleLanguage(code: String) {
        context.dataStore.edit { it[Keys.SUBTITLE_LANGUAGE] = code }
    }

    suspend fun setSubtitleSize(size: Float) {
        context.dataStore.edit { it[Keys.SUBTITLE_SIZE] = size.toString() }
    }

    /** Raw `mh_session` cookie value, persisted so a reboot keeps you signed in. */
    val sessionCookie: Flow<String?> = context.dataStore.data.map { it[Keys.COOKIE] }
    suspend fun sessionCookieOnce(): String? = sessionCookie.first()

    suspend fun setSessionCookie(value: String?) {
        context.dataStore.edit { prefs ->
            if (value.isNullOrBlank()) prefs.remove(Keys.COOKIE) else prefs[Keys.COOKIE] = value
        }
    }

    /**
     * Epoch millis of the last time the app was used. Zero means "never" (a
     * fresh install), which is how the welcome screen tells a first run from a
     * long absence.
     */
    val lastOpenedAt: Flow<Long> = context.dataStore.data.map { it[Keys.LAST_OPENED_AT] ?: 0L }

    suspend fun lastOpenedAtOnce(): Long = lastOpenedAt.first()

    suspend fun setLastOpenedAt(epochMs: Long) {
        context.dataStore.edit { it[Keys.LAST_OPENED_AT] = epochMs }
    }

    /**
     * Whether the branded intro plays on a cold start. On by default; a viewer
     * who finds it tiresome can turn it off without losing anything else.
     */
    val introEnabled: Flow<Boolean> = context.dataStore.data.map { it[Keys.PLAY_INTRO] ?: true }

    suspend fun introEnabledOnce(): Boolean = introEnabled.first()

    suspend fun setIntroEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PLAY_INTRO] = enabled }
    }

    /**
     * Which [local.mediahub.tv.intro.IntroSpec] to play. An unknown id is
     * resolved to the classic backup by the catalogue, so a removed intro never
     * leaves the app without one.
     */
    val introId: Flow<String> = context.dataStore.data.map {
        it[Keys.INTRO_ID] ?: local.mediahub.tv.intro.IntroCatalogue.CLASSIC_ID
    }

    suspend fun introIdOnce(): String = introId.first()

    suspend fun setIntroId(id: String) {
        context.dataStore.edit { it[Keys.INTRO_ID] = id }
    }

    val playbackSpeed: Flow<Float> = context.dataStore.data.map { prefs ->
        PlaybackSpeedPolicy.parse(prefs[Keys.PLAYBACK_SPEED])
    }

    suspend fun playbackSpeedOnce(): Float = playbackSpeed.first()

    suspend fun setPlaybackSpeed(speed: Float) {
        val clamped = PlaybackSpeedPolicy.clamp(speed)
        context.dataStore.edit { it[Keys.PLAYBACK_SPEED] = clamped.toString() }
    }

    /* ------------------------------------------------------- player memory */

    // These are per-profile, so two people sharing a TV each keep their own
    // subtitle offset and their own favourite tracks. Profile 0 (signed out)
    // simply gets the shared defaults.

    private fun subtitleDelayKey(profileId: Int) = longPreferencesKey("subtitle_delay_ms_$profileId")
    private fun lastSubtitleKey(profileId: Int) = stringPreferencesKey("last_subtitle_$profileId")
    private fun lastAudioKey(profileId: Int) = stringPreferencesKey("last_audio_$profileId")

    /** Caption offset in milliseconds; positive means subtitles appear later. */
    suspend fun subtitleDelayMs(profileId: Int): Long =
        context.dataStore.data.map { it[subtitleDelayKey(profileId)] ?: 0L }.first()

    suspend fun setSubtitleDelayMs(profileId: Int, ms: Long) {
        context.dataStore.edit { it[subtitleDelayKey(profileId)] = ms }
    }

    /** Label of the subtitle track this profile chose last, e.g. "English 2". */
    suspend fun lastSubtitleLabel(profileId: Int): String =
        context.dataStore.data.map { it[lastSubtitleKey(profileId)] ?: "" }.first()

    suspend fun setLastSubtitleLabel(profileId: Int, label: String) {
        context.dataStore.edit { it[lastSubtitleKey(profileId)] = label }
    }

    /** Label of the audio track this profile chose last. */
    suspend fun lastAudioLabel(profileId: Int): String =
        context.dataStore.data.map { it[lastAudioKey(profileId)] ?: "" }.first()

    suspend fun setLastAudioLabel(profileId: Int, label: String) {
        context.dataStore.edit { it[lastAudioKey(profileId)] = label }
    }

    /* --------------------------------------------------- per-title memory */

    // A handful of titles have awkward subtitles: two good English tracks and
    // three bad ones, or a sidecar that drifts. Remembering the choice and the
    // offset per title means those films behave on the next viewing without
    // changing anything for everything else.

    private fun titleSubtitleKey(key: String) = stringPreferencesKey("title_sub_$key")
    private fun titleDelayKey(key: String) = stringPreferencesKey("title_delay_$key")
    private fun titleAudioDelayKey(key: String) = stringPreferencesKey("title_audio_delay_$key")

    suspend fun titleSubtitleLabel(key: String): String =
        context.dataStore.data.map { it[titleSubtitleKey(key)] ?: "" }.first()

    suspend fun setTitleSubtitleLabel(key: String, label: String) {
        context.dataStore.edit { it[titleSubtitleKey(key)] = label }
    }

    /** This title's caption offset, or null when it has no override. */
    suspend fun titleDelayMs(key: String): Long? =
        context.dataStore.data.map { prefs ->
            prefs[titleDelayKey(key)]?.toLongOrNull()
        }.first()

    suspend fun setTitleDelayMs(key: String, ms: Long) {
        context.dataStore.edit { it[titleDelayKey(key)] = ms.toString() }
    }

    suspend fun clearTitleDelay(key: String) {
        context.dataStore.edit { it.remove(titleDelayKey(key)) }
    }

    /**
     * This title's audio offset in milliseconds, or null when it has no
     * override. Positive means the sound is played later than the picture.
     * Films with a bad dub or an odd master keep their fix between viewings.
     */
    suspend fun titleAudioDelayMs(key: String): Long? =
        context.dataStore.data.map { prefs ->
            prefs[titleAudioDelayKey(key)]?.toLongOrNull()
        }.first()

    suspend fun setTitleAudioDelayMs(key: String, ms: Long) {
        context.dataStore.edit { it[titleAudioDelayKey(key)] = ms.toString() }
    }

    companion object {
        fun normaliseServerUrl(raw: String): String {
            var value = raw.trim()
            if (value.isEmpty()) return BuildConfig.DEFAULT_SERVER_URL
            if (!value.startsWith("http://") && !value.startsWith("https://")) value = "http://$value"
            return value.trimEnd('/')
        }

        /** Stable, filesystem-safe key for "this exact title or episode". */
        fun titleKey(tmdbId: Int, mediaType: String, season: Int, episode: Int): String =
            "$tmdbId-${mediaType.ifBlank { "movie" }}-$season-$episode"
    }
}
