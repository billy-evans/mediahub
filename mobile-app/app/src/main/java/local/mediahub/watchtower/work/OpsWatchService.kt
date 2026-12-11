package local.mediahub.watchtower.work

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import local.mediahub.watchtower.data.NetResult
import local.mediahub.watchtower.di.Graph
import local.mediahub.watchtower.domain.AiState
import local.mediahub.watchtower.domain.Fmt

/**
 * A persistent beacon while an agent is working: "AI working · <title> · <model>
 * · 14m · shell". Polls the overview and updates a single ongoing notification;
 * stops itself when nothing is working.
 */
class OpsWatchService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loop: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(Notifications.ID_OPS, Notifications.opsNotification(this, "Ops Watch", "Checking the AI runtime…"))
        if (loop == null) loop = scope.launch { run() }
        return START_STICKY
    }

    private suspend fun run() {
        var idleTicks = 0
        while (true) {
            val enabled = Graph.prefs.opsWatch.first()
            if (!enabled) { stopSelf(); return }
            Graph.configureRepo()
            // Fast path for the agent's updates: this loop ticks every 30 s while
            // the beacon is on, so a note arrives in under a minute instead of
            // waiting for the 15-minute AlertWorker.
            runCatching { UpdateNotifier.poll(this) }
            when (val res = Graph.repo.overview()) {
                is NetResult.Ok -> {
                    val o = res.value
                    val hero = o.ai.hero
                    if (o.ai.workingCount > 0 && hero != null) {
                        idleTicks = 0
                        val body = buildString {
                            append(hero.title.take(48))
                            if (!hero.model.isNullOrBlank()) append(" · ").append(hero.model)
                            if (hero.elapsedSec > 0) append(" · ").append(Fmt.duration(hero.elapsedSec))
                            val step = hero.currentTool ?: hero.currentStepSummary
                            if (!step.isNullOrBlank()) append(" · ").append(step.take(40))
                        }
                        Notifications.post(
                            this, Notifications.ID_OPS,
                            Notifications.opsNotification(this, "AI working (${o.ai.workingCount})", body)
                        )
                    } else {
                        idleTicks++
                        Notifications.post(
                            this, Notifications.ID_OPS,
                            Notifications.opsNotification(
                                this, "Watchtower",
                                "No agent working · ${o.health.alertCount} alerts · warehouse ${Fmt.pct(o.warehouse?.percent)}"
                            )
                        )
                        // Keep the beacon for a short while after work stops, then exit.
                        if (idleTicks >= 4) { stopSelf(); return }
                    }
                }
                is NetResult.Err -> {
                    Notifications.post(
                        this, Notifications.ID_OPS,
                        Notifications.opsNotification(this, "Watchtower", "Server unreachable — ${res.message.take(60)}")
                    )
                }
            }
            delay(30_000)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        fun start(context: Context) {
            val i = Intent(context, OpsWatchService::class.java)
            context.startForegroundService(i)
        }
        fun stop(context: Context) {
            context.stopService(Intent(context, OpsWatchService::class.java))
        }
    }
}
