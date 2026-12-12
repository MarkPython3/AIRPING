package com.airping.app.protocol

import java.util.UUID

/**
 * Location, group chat and meeting packets all travel as [MeshType.EXTENSION] (code 5), so
 * they never touch the chat, receipt or SOS codes. The payload is "<code>:<body>", and the
 * code selects one [Ext] kind. Each kind has its own envelope rules, checked by [valid].
 *
 * Bodies use "|" between fields and ";" between list items. Names and text come last so
 * they may contain those characters.
 */
enum class Ext(val code: String, val broadcast: Boolean = false, val reference: Boolean = false, val emptyBody: Boolean = false) {
    /** Flooded text, no recipient, no receipts. */
    BROADCAST("B", broadcast = true),
    /** Asks one phone for its coordinates. */
    LOCATION_REQUEST("LQ", emptyBody = true),
    /** The answer: LocationFix text or "unavailable". References the request. */
    LOCATION_UPDATE("LU", reference = true),
    /** "groupId|groupName|memberId=name;memberId=name..." Invitation to a group. */
    GROUP_INVITE("GI"),
    /** "groupId|yes" or "groupId|no". Sent to the inviter. */
    GROUP_JOIN("GJ"),
    /** "groupId|groupName|memberId=name;..." The current member list, sent to every member. */
    GROUP_MEMBERS("GU"),
    /** "groupId". Sent to every member by someone leaving. */
    GROUP_LEAVE("GL"),
    /** "groupId|senderName|text". The packet id is the message id, the same for every member. */
    GROUP_MESSAGE("GM"),
    /** "groupId". Delivery receipt for a group message; references it. */
    GROUP_ACK("GA", reference = true),
    /** "meetingId|groupId-or-empty|requesterName". Someone wants to meet. */
    MEET_REQUEST("MR"),
    /** "meetingId|yes|LocationFix" or "meetingId|no". Sent to the requester. */
    MEET_ANSWER("MA"),
    /** "meetingId|lat,lon|id=lat,lon;id=lat,lon..." The chosen point and everyone's start. */
    MEET_POINT("MP"),
    /** "meetingId". From the requester it ends the meeting; from anyone else, they left. */
    MEET_CANCEL("MC");

    companion object {
        private val byCode = entries.associateBy { it.code }

        fun of(packet: MeshPacket): Ext? =
            packet.takeIf { it.type == MeshType.EXTENSION }?.payload?.substringBefore(':', "")?.let(byCode::get)

        fun body(packet: MeshPacket): String = packet.payload.substringAfter(':', "")

        fun payload(kind: Ext, body: String) = "${kind.code}:$body"

        /** Envelope rules. Called by MeshCodec for every EXTENSION packet. */
        internal fun valid(packet: MeshPacket): Boolean {
            val kind = of(packet) ?: return false
            if (packet.priority == MeshPriority.CRITICAL) return false
            if (packet.maxHops !in 1..MeshCodec.MAX_HOPS || packet.hopCount !in 0..packet.maxHops) return false
            if ((packet.recipient == MeshCodec.NIL) != kind.broadcast) return false
            if ((packet.acknowledgement != null) != kind.reference) return false
            val body = body(packet)
            return if (kind.emptyBody) body.isEmpty() else body.isNotBlank()
        }
    }
}

/** Helpers for the "|" and ";" bodies used by groups and meetings. */
object ExtFields {
    fun split(body: String, limit: Int): List<String> = body.split('|', limit = limit)

    fun members(text: String): Map<UUID, String> =
        if (text.isBlank()) emptyMap() else text.split(';').mapNotNull { item ->
            val id = MessageCodec.parseId(item.substringBefore('=')) ?: return@mapNotNull null
            id to item.substringAfter('=', "").replace(";", ",").replace("|", "/")
        }.toMap()

    fun members(map: Map<UUID, String>): String =
        map.entries.joinToString(";") { (id, name) -> "$id=${name.replace(";", ",").replace("|", "/")}" }
}
