package local.mediahub.watchtower.work

import android.content.Context
import kotlinx.coroutines.flow.first
import local.mediahub.watchtower.data.NetResult
import local.mediahub.watchtower.di.Graph
import local.mediahub.watchtower.domain.NotificationQueue

/**
 * Raises a local notification for every short update the agent has pushed to
 * the server since the last poll.
 *
 * Both the 15-minute [AlertWorker] and the 30-second Ops Watch loop call this;
 * whichever runs first advances the high-water mark in prefs, so a note is shown
 * once. Each note keeps a stable notification id derived from its server id, so
 * a concurrent poll would update the same notification rather than stack a
 * second copy.
 */
object UpdateNotifier {

    suspend fun poll(context: Context) {
        val prefs = Graph.prefs
        val lastAt = prefs.lastUpdateNotifiedAt.first()
        when (val res = Graph.repo.notifications()) {
            is NetResult.Ok -> {
                // If the user has notifications off, do not consume the queue:
                // leave the high-water mark so the notes appear once they turn
                // them on, instead of being marked seen and lost.
                if (!Notifications.canPost(context)) return
                val fresh = NotificationQueue.fresh(res.value.items, lastAt)
                if (fresh.isEmpty()) return
                // Only the newest few — a backlog (e.g. first launch after a long
                // gap) should not bury the shade in old notes.
                NotificationQueue.toShow(fresh).forEach { n ->
                    val id = NotificationQueue.idFor(n.id, Notifications.ID_UPDATE_BASE)
                    Notifications.post(
                        context,
                        id,
                        Notifications.update(
                            context,
                            id = n.id,
                            title = n.title,
                            body = n.body,
                            severity = n.severity,
                            link = n.link
                        )
                    )
                }
                prefs.markUpdateNotified(NotificationQueue.highWater(res.value.items, lastAt))
            }
            is NetResult.Err -> Unit
        }
    }
}