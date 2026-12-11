package local.mediahub.tv.core

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json

/**
 * Single JSON configuration for every server response.
 *
 * The MediaHub API has grown organically, so responses routinely carry extra
 * fields (and occasionally send numbers as strings). Being permissive here
 * means a server-side addition can never crash an installed TV.
 */
@OptIn(ExperimentalSerializationApi::class)
val MediaHubJson: Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
    explicitNulls = false
    encodeDefaults = true
}
