package local.mediahub.tv.core

/**
 * Creative Commons Blender Open Movies catalog for 1-tap Demo Mode.
 * Allows reviewers and first-time TV users to experience MediaHub TV's
 * cinema interface and hardware playback without connecting a personal server.
 */
data class TvDemoTitle(
    val id: Int,
    val title: String,
    val year: Int,
    val runtimeMin: Int,
    val overview: String,
    val tagline: String,
    val rating: Double,
    val posterUrl: String,
    val backdropUrl: String,
    val streamUrl: String
)

object TvDemoCatalog {

    val titles: List<TvDemoTitle> = listOf(
        TvDemoTitle(
            id = -101,
            title = "Big Buck Bunny",
            year = 2008,
            runtimeMin = 10,
            overview = "A giant, gentle rabbit wakes up to a peaceful morning in the forest until three mischievous rodents push his patience too far.",
            tagline = "Blender Foundation Open Movie · CC BY 3.0",
            rating = 7.4,
            posterUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/BigBuckBunny.jpg",
            backdropUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/BigBuckBunny.jpg",
            streamUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4"
        ),
        TvDemoTitle(
            id = -102,
            title = "Sintel",
            year = 2010,
            runtimeMin = 15,
            overview = "A lonely young woman travels across treacherous lands searching for a baby dragon she once rescued and befriended.",
            tagline = "Blender Foundation Open Movie · CC BY 3.0",
            rating = 7.8,
            posterUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/Sintel.jpg",
            backdropUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/Sintel.jpg",
            streamUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4"
        ),
        TvDemoTitle(
            id = -103,
            title = "Tears of Steel",
            year = 2012,
            runtimeMin = 12,
            overview = "In a dystopian future Amsterdam, a group of warriors and scientists gather to stage a crucial event from the past in a desperate attempt to save the world from destructive robots.",
            tagline = "Blender Foundation Open Movie · CC BY 3.0",
            rating = 6.9,
            posterUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/TearsOfSteel.jpg",
            backdropUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/TearsOfSteel.jpg",
            streamUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4"
        )
    )

    fun byId(id: Int): TvDemoTitle? = titles.firstOrNull { it.id == id }

    fun streamUrlFor(id: Int): String? = byId(id)?.streamUrl

    fun toMediaItem(demo: TvDemoTitle): MediaItemDto = MediaItemDto(
        id = demo.id,
        tmdbId = demo.id,
        mediaType = "movie",
        title = demo.title,
        name = demo.title,
        posterPath = demo.posterUrl,
        backdropPath = demo.backdropUrl,
        overview = demo.overview,
        releaseDate = "${demo.year}-01-01",
        releaseYear = demo.year,
        voteAverage = demo.rating,
        runtime = demo.runtimeMin,
        tagline = demo.tagline,
        contentRating = "CC BY",
        available = true
    )

    fun buildDemoRows(): List<RowDto> = listOf(
        RowDto(
            id = "demo-open-movies",
            title = "Demo Cinema · Open-Source Films",
            items = titles.map(::toMediaItem)
        )
    )
}
