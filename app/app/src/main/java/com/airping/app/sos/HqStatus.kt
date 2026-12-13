package com.airping.app.sos

import com.airping.app.data.StoredMessage

/**
 * Festival HQ's own record of what the dashboard did with each alert, so the organizer phone
 * stops saying "1 needs help" once the dashboard pressed "Mark resolved" or "Clear".
 *
 * Keyed by "fromId/at": the participant's id and the alert's message time, which is exactly the
 * pair the dashboard sends back as fromId/alertAt. Pure, so it is tested on the JVM.
 */
object HqStatus {
    private const val MEMORY = 200

    fun key(fromId: String, at: Long) = "$fromId/$at"

    fun keyOf(alert: StoredMessage) = key(alert.peerId, alert.timestamp)

    private fun isAlert(message: StoredMessage) = message.body.startsWith("SOS from ")

    /** Apply one dashboard action. [inbox] is HQ's received SOS traffic, newest first. */
    fun apply(current: Map<String, String>, update: SosDemo.Update, inbox: List<StoredMessage>): Map<String, String> {
        val next = LinkedHashMap(current)
        when (update.status) {
            SosDemo.CLEAR -> inbox.filter(::isAlert).forEach { next[keyOf(it)] = SosDemo.RESOLVED_STATUS }
            SosDemo.IN_PROGRESS, SosDemo.RESOLVED_STATUS -> {
                val key = update.alertAt?.let { key(update.fromId, it) }
                    ?: inbox.firstOrNull { it.peerId == update.fromId && isAlert(it) }?.let(::keyOf)
                    ?: return current
                // Resolved is final: a late "Send help" never reopens it.
                if (next[key] != SosDemo.RESOLVED_STATUS) next[key] = update.status
            }
            else -> return current
        }
        while (next.size > MEMORY) next.remove(next.keys.first())
        return next
    }

    /** This person's latest message is an alert the dashboard has not closed. */
    fun needsHelp(latest: StoredMessage, status: Map<String, String>): Boolean =
        isAlert(latest) && status[keyOf(latest)] != SosDemo.RESOLVED_STATUS

    fun encode(status: Map<String, String>): Set<String> = status.map { (k, v) -> "$k=$v" }.toSet()

    fun decode(saved: Set<String>?): Map<String, String> = saved.orEmpty().mapNotNull { entry ->
        val split = entry.lastIndexOf('=')
        if (split <= 0) null else entry.substring(0, split) to entry.substring(split + 1)
    }.sortedBy { it.first.substringAfterLast('/').toLongOrNull() ?: 0L }.toMap(LinkedHashMap())
}
