package local.mediahub.watchtower.domain

/**
 * Pure selection logic for the agent-notification poll.
 *
 * Kept out of the Android worker (`work/UpdateNotifier.kt`) so it can be
 * unit-tested on the JVM: the worker only adds the `Context`, the notification
 * builder and the DataStore high-water mark around these functions.
 *
 * The app posts a notification for every note whose [PushNotification.createdAt]
 * is newer than the last high-water mark. A long gap — first launch, a weekend
 * offline — can leave a backlog, so one poll only posts the newest
 * [MAX_PER_POLL]; the rest are still acknowledged by advancing the mark.
 */
object NotificationQueue {

    /** How many notes one poll may post, so a backlog cannot bury the shade. */
    const val MAX_PER_POLL = 5

    /** Notes newer than [since], oldest first. */
    fun fresh(items: List<PushNotification>, since: Long): List<PushNotification> =
        items.filter { it.createdAt > since }.sortedBy { it.createdAt }

    /** The subset to post this poll: the newest few of [fresh]. */
    fun toShow(fresh: List<PushNotification>): List<PushNotification> =
        fresh.takeLast(MAX_PER_POLL)

    /**
     * The new high-water mark after seeing [items]: the newest `createdAt`, and
     * never below [since] so a poll that returns only old notes cannot move the
     * mark backwards and re-post them.
     */
    fun highWater(items: List<PushNotification>, since: Long): Long {
        var high = since
        for (n in items) if (n.createdAt > high) high = n.createdAt
        return high
    }

    /**
     * Stable notification id for a server note. The same note always maps to the
     * same slot, so a concurrent poll (worker beside Ops Watch) updates the
     * existing notification rather than stacking a duplicate.
     */
    fun idFor(serverId: String, base: Int): Int = base + (serverId.hashCode() and 0xFFFF)
}
