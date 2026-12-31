package local.mediahub.mobile.core

/**
 * Built-in Creative Commons / public-domain Blender Open Movies catalog so
 * reviewers and first-time users can explore Browse, Search, My List, Details,
 * and ExoPlayer HD playback in 1 tap with zero login wall.
 */
object DemoCatalog {

    data class DemoEntry(
        val item: MediaItemDto,
        val details: MediaDetailsDto,
        val streamUrl: String
    )

    private const val SAMPLE_BASE = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample"

    val entries: List<DemoEntry> = listOf(
        DemoEntry(
            item = MediaItemDto(
                id = 900001,
                tmdbId = 900001,
                mediaType = "movie",
                title = "Big Buck Bunny",
                overview = "A gentle giant rabbit faces off against three mischievous rodents in this beloved Blender Open Movie.",
                posterPath = "$SAMPLE_BASE/images/BigBuckBunny.jpg",
                backdropPath = "$SAMPLE_BASE/images/BigBuckBunny.jpg",
                releaseDate = "2008-04-10",
                voteAverage = 8.1
            ),
            details = MediaDetailsDto(
                id = 900001,
                title = "Big Buck Bunny",
                overview = "A gentle giant rabbit faces off against three mischievous rodents in this Creative Commons Blender Open Movie (Blender Foundation).",
                runtime = 10,
                posterPath = "$SAMPLE_BASE/images/BigBuckBunny.jpg",
                backdropPath = "$SAMPLE_BASE/images/BigBuckBunny.jpg",
                releaseDate = "2008-04-10",
                voteAverage = 8.1
            ),
            streamUrl = "$SAMPLE_BASE/BigBuckBunny.mp4"
        ),
        DemoEntry(
            item = MediaItemDto(
                id = 900002,
                tmdbId = 900002,
                mediaType = "movie",
                title = "Sintel",
                overview = "A lonely young woman travels across harsh lands searching for a baby dragon she once rescued.",
                posterPath = "$SAMPLE_BASE/images/Sintel.jpg",
                backdropPath = "$SAMPLE_BASE/images/Sintel.jpg",
                releaseDate = "2010-09-27",
                voteAverage = 8.4
            ),
            details = MediaDetailsDto(
                id = 900002,
                title = "Sintel",
                overview = "A lonely young woman travels across harsh lands searching for a baby dragon she once rescued. Creative Commons Blender Open Movie (Blender Foundation).",
                runtime = 15,
                posterPath = "$SAMPLE_BASE/images/Sintel.jpg",
                backdropPath = "$SAMPLE_BASE/images/Sintel.jpg",
                releaseDate = "2010-09-27",
                voteAverage = 8.4
            ),
            streamUrl = "$SAMPLE_BASE/Sintel.mp4"
        ),
        DemoEntry(
            item = MediaItemDto(
                id = 900003,
                tmdbId = 900003,
                mediaType = "movie",
                title = "Tears of Steel",
                overview = "In a futuristic Amsterdam, a group of warriors and scientists gather to reverse a devastating event.",
                posterPath = "$SAMPLE_BASE/images/TearsOfSteel.jpg",
                backdropPath = "$SAMPLE_BASE/images/TearsOfSteel.jpg",
                releaseDate = "2012-09-26",
                voteAverage = 7.9
            ),
            details = MediaDetailsDto(
                id = 900003,
                title = "Tears of Steel",
                overview = "In a futuristic Amsterdam, a group of warriors and scientists gather to reverse a devastating event. Creative Commons Blender Open Movie (Blender Foundation).",
                runtime = 12,
                posterPath = "$SAMPLE_BASE/images/TearsOfSteel.jpg",
                backdropPath = "$SAMPLE_BASE/images/TearsOfSteel.jpg",
                releaseDate = "2012-09-26",
                voteAverage = 7.9
            ),
            streamUrl = "$SAMPLE_BASE/TearsOfSteel.mp4"
        )
    )

    fun demoRows(): List<RowDto> = listOf(
        RowDto(
            id = "demo-featured",
            title = "Open Cinema Showcase (Creative Commons)",
            items = entries.map { it.item }
        ),
        RowDto(
            id = "demo-shorts",
            title = "HD Demo Streams",
            items = entries.reversed().map { it.item }
        )
    )

    fun search(query: String): List<MediaItemDto> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        return entries
            .map { it.item }
            .filter { it.title.contains(q, ignoreCase = true) || it.overview.contains(q, ignoreCase = true) }
    }

    fun entryFor(id: Int): DemoEntry? = entries.firstOrNull { it.item.resolvedId == id }
}
