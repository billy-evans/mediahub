package local.mediahub.tv.ui

/**
 * The copy to show when a stream fails to play.
 *
 * The server has already tried every source for a TV episode before it answers
 * a 404, so a 404 on an episode stream means no source can serve it — say so
 * plainly instead of handing the viewer ExoPlayer's `errorCodeName`. Every
 * other failure keeps the generic line.
 */
fun streamErrorMessage(responseCode: Int?, isTvEpisode: Boolean, codeName: String?): String {
    if (responseCode == 404 && isTvEpisode) return "This episode isn't available in any source."
    return if (codeName.isNullOrBlank()) "This file could not be played."
    else "This file could not be played. $codeName"
}
