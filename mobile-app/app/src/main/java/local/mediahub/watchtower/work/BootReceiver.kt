package local.mediahub.watchtower.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import local.mediahub.watchtower.di.Graph

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        Graph.init(context)
        val enabled = runBlocking { Graph.prefs.opsWatch.first() }
        if (enabled) OpsWatchService.start(context)
    }
}
