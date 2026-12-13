package com.airping.app.relay

import com.airping.app.data.StoredMessage
import com.airping.app.sos.SosDemo
import java.util.UUID

/** What a newly received message means for the person holding a locked phone. */
sealed interface Alert {
    /** Festival HQ answered this phone's SOS. */
    data class SosReply(val text: String, val resolved: Boolean) : Alert

    /** On Festival HQ: someone on the mesh asked for help. */
    data class SosIncoming(val name: String, val category: String, val battery: String) : Alert

    /** On Festival HQ: that person stopped their SOS. */
    data class SosStopped(val name: String) : Alert

    data class Chat(val peerId: String, val body: String) : Alert
}

fun classify(message: StoredMessage, me: UUID?): Alert {
    if (message.peerId == SosDemo.ADMIN_ID) {
        when (message.body) {
            SosDemo.HELP_ON_THE_WAY -> return Alert.SosReply(message.body, resolved = false)
            SosDemo.RESOLVED -> return Alert.SosReply(message.body, resolved = true)
        }
    }
    if (me == SosDemo.adminId) {
        val event = SosDemo.event(message.body, message.peerId, message.timestamp)
        if (event != null) {
            val name = event.get("name").asString
            return if (event.get("kind").asString == "sos") {
                Alert.SosIncoming(name, event.get("category").asString, event.get("battery").asString)
            } else {
                Alert.SosStopped(name)
            }
        }
    }
    return Alert.Chat(message.peerId, message.body)
}

private val StoredMessage.key get() = "$peerId/$id/$outgoing"

/**
 * Turns "the latest rows" into "rows that just arrived". The first list is the baseline: history
 * that was already on the phone when the relay started is never announced.
 */
class FreshMessages(private val memory: Int = 500) {
    private var seen: LinkedHashSet<String>? = null

    /** New rows, oldest first. */
    fun take(list: List<StoredMessage>): List<StoredMessage> {
        val previous = seen
        val next = LinkedHashSet(previous.orEmpty())
        list.asReversed().forEach { next += it.key }
        while (next.size > memory) next.remove(next.first())
        seen = next
        if (previous == null) return emptyList()
        return list.filter { it.key !in previous }.asReversed()
    }
}

/**
 * This phone's own SOS reaching Festival HQ: the outgoing "SOS from …" row turning DELIVERED.
 * Same baseline rule as [FreshMessages]: an SOS that had already arrived is not announced again.
 */
class SosReceipts {
    private var delivered: Set<String>? = null

    fun take(trail: List<StoredMessage>): Boolean {
        val now = trail.filter {
            it.outgoing && it.peerId == SosDemo.ADMIN_ID && it.body.startsWith("SOS from ") &&
                it.status == StoredMessage.DELIVERED
        }.map { it.key }.toSet()
        val previous = delivered
        delivered = previous.orEmpty() + now
        return previous != null && (now - previous).isNotEmpty()
    }
}
