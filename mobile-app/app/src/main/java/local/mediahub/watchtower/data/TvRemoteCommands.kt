package local.mediahub.watchtower.data

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Pure JSON payload builders aligned with `lib/tv-control.js`
 * (`TV_CONTROL_COMMANDS` and `sanitizeCommandPayload`).
 */
object TvRemoteCommands {

    private val ALLOWED_DPAD_KEYS = setOf("up", "down", "left", "right", "center", "back", "home", "menu")

    fun stepVolume(current: Int, delta: Int): Int =
        (current + delta).coerceIn(0, 100)

    fun dpadPayload(key: String): String {
        val clean = key.trim().lowercase()
        val safeKey = if (clean in ALLOWED_DPAD_KEYS) clean else "center"
        return buildJsonObject {
            put("command", "dpad")
            put("key", safeKey)
        }.toString()
    }

    fun togglePlayPausePayload(): String =
        buildJsonObject { put("command", "toggle") }.toString()

    fun setVolumePayload(volume: Int): String =
        buildJsonObject {
            put("command", "setVolume")
            put("volume", volume.coerceIn(0, 100))
        }.toString()

    fun mutePayload(muted: Boolean): String =
        buildJsonObject {
            put("command", "mute")
            put("muted", muted)
        }.toString()
}
