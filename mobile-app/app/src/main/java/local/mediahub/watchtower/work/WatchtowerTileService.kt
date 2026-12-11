package local.mediahub.watchtower.work

import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import local.mediahub.watchtower.MainActivity
import local.mediahub.watchtower.di.Graph

/**
 * Quick settings tile: opens Watchtower, and shows whether Ops Watch (the
 * persistent AI beacon) is armed. Toggling Ops Watch lives in the app.
 */
class WatchtowerTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        Graph.init(this)
        val enabled = runCatching { runBlocking { Graph.prefs.opsWatch.first() } }.getOrDefault(true)
        qsTile?.apply {
            state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = "AI Watch"
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        Graph.init(this)
        val i = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
            data = android.net.Uri.parse("mediahub://home")
        }
        startActivityAndCollapse(i)
    }
}
