package local.mediahub.mobile.core

/**
 * Pure stream selection helper ranking local media, server-flagged best streams,
 * video resolution tier (2160p > 1080p > 720p > 480p), and file size.
 */
object StreamPicker {

    fun resolutionRank(quality: String, releaseTitle: String): Int {
        val text = "$quality $releaseTitle".lowercase()
        return when {
            text.contains("2160") || text.contains("4k") -> 4
            text.contains("1080") -> 3
            text.contains("720") -> 2
            text.contains("480") -> 1
            else -> 0
        }
    }

    fun pickBest(streams: List<StreamDto>): StreamDto? =
        streams
            .filter { it.infoHash.isNotBlank() || it.directUrl.isNotBlank() }
            .sortedWith(
                compareByDescending<StreamDto> { it.isLocal }
                    .thenByDescending { it.best }
                    .thenByDescending { resolutionRank(it.quality, it.releaseTitle) }
                    .thenByDescending { it.sizeGb }
            )
            .firstOrNull()
}
