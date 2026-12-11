package local.mediahub.watchtower.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.flow.first
import local.mediahub.watchtower.data.NetResult
import local.mediahub.watchtower.di.Graph

/** Polls alerts in the background and raises a notification for anything new. */
class AlertWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val prefs = Graph.prefs
        Graph.configureRepo()
        if (!Graph.api.hasSession()) return Result.success()
        runCatching { UpdateNotifier.poll(applicationContext) }
        val notifyFailures = prefs.notifyFailures.first()
        return when (val res = Graph.repo.alerts()) {
            is NetResult.Ok -> {
                val lastAt = prefs.lastAlertedAt.first()
                val fresh = res.value.items.filter { (it.since ?: 0L) > lastAt }
                if (notifyFailures) {
                    fresh.filter { it.severity == "critical" || it.severity == "warning" }
                        .take(3)
                        .forEachIndexed { i, a ->
                            Notifications.post(
                                applicationContext,
                                Notifications.ID_ALERT_BASE + i,
                                Notifications.alert(applicationContext, a.id, a.title, a.detail ?: "", a.severity)
                            )
                        }
                }
                if (fresh.isNotEmpty()) prefs.markAlerted(System.currentTimeMillis())
                Result.success()
            }
            is NetResult.Err -> if (res.status == 0) Result.retry() else Result.success()
        }
    }

    companion object { const val NAME = "watchtower-alerts" }
}

/** Refreshes the home-screen widget's data. */
class WidgetUpdater(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Graph.configureRepo()
        if (!Graph.api.hasSession()) return Result.success()
        return when (val res = Graph.repo.overview()) {
            is NetResult.Ok -> {
                WidgetState.save(applicationContext, res.value)
                WatchtowerWidget().updateAll(applicationContext)
                Result.success()
            }
            is NetResult.Err -> if (res.status == 0) Result.retry() else Result.success()
        }
    }
    companion object { const val NAME = "watchtower-widget" }
}
