package com.airping.app.meet

import com.airping.app.protocol.Ext
import com.airping.app.protocol.ExtFields
import com.airping.app.protocol.LocationFix
import com.airping.app.protocol.MeshPacket
import com.airping.app.protocol.MessageCodec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

/** Where a meeting's chat lines go: a one-to-one chat or a group. */
sealed interface MeetChat {
    data class Peer(val id: UUID) : MeetChat
    data class Group(val id: UUID) : MeetChat
}

/** Someone asked this phone to meet. */
data class MeetRequest(val id: UUID, val from: UUID, val fromName: String, val groupId: UUID?)

data class Meeting(
    val id: UUID,
    val requester: UUID,
    val mine: Boolean,
    val chat: MeetChat,
    val invited: Set<UUID> = emptySet(),
    val accepted: Map<UUID, LocationFix> = emptyMap(),
    val declined: Set<UUID> = emptySet(),
    val point: LatLon? = null,
    /** Where everyone stood when the point was chosen. Never updated afterwards. */
    val starts: Map<UUID, LatLon> = emptyMap(),
    val phase: Phase = Phase.WAITING,
    val note: String? = null
) {
    enum class Phase { WAITING, ACTIVE, ARRIVED, CANCELLED, FAILED }

    val open get() = phase == Phase.WAITING || phase == Phase.ACTIVE

    /** The distance [me] has to walk from where they stood to the point. */
    fun walk(me: UUID): Double? {
        val start = starts[me] ?: return null
        return point?.let { MeetGeometry.distanceMeters(start, it) }
    }
}

data class MeetState(val requests: List<MeetRequest> = emptyList(), val meeting: Meeting? = null)

/**
 * Meeting points. One person asks in a chat, the others accept with their location, and the
 * requester's phone picks the point everyone can reach with the shortest longest walk. In a
 * one-to-one chat that happens as soon as the other person accepts; in a group, when the
 * requester taps Go. People who accept later get the same point. Not thread-safe: call from one
 * coroutine.
 */
class MeetingService(
    private val me: () -> Pair<UUID, String>?,
    private val myFix: () -> LocationFix?,
    private val send: (kind: Ext, to: UUID, body: String) -> Unit,
    private val log: (chat: MeetChat, line: String) -> Unit,
    private val nameOf: (UUID) -> String = { "Device ${it.toString().take(8)}" },
    private val newId: () -> UUID = UUID::randomUUID
) {
    private val mutableState = MutableStateFlow(MeetState())
    val state = mutableState.asStateFlow()
    private var meeting: Meeting?
        get() = mutableState.value.meeting
        set(value) { mutableState.value = mutableState.value.copy(meeting = value) }

    /** Ask [others] to meet. [groupId] is null in a one-to-one chat. False if a meeting is already open. */
    fun start(others: Collection<UUID>, groupId: UUID?): Boolean {
        val (myId, myName) = me() ?: return false
        if (meeting?.open == true) return false
        val people = others.filter { it != myId }.toSet()
        if (people.isEmpty() || (groupId == null && people.size != 1)) return false
        val id = newId()
        val chat = groupId?.let { MeetChat.Group(it) } ?: MeetChat.Peer(people.first())
        meeting = Meeting(id, myId, mine = true, chat = chat, invited = people)
        people.forEach { send(Ext.MEET_REQUEST, it, "$id|${groupId ?: ""}|${clean(myName)}") }
        log(chat, "Meet request sent")
        return true
    }

    fun accept(requestId: UUID) {
        val request = takeRequest(requestId) ?: return
        val chat = chatFor(request.groupId, request.from)
        val fix = myFix()
        if (fix == null) {
            send(Ext.MEET_ANSWER, request.from, "${request.id}|nofix")
            meeting = Meeting(request.id, request.from, false, chat, phase = Meeting.Phase.FAILED,
                note = "Couldn't get your location. Try again.")
            return
        }
        send(Ext.MEET_ANSWER, request.from, "${request.id}|yes|${fix.encode()}")
        meeting = Meeting(request.id, request.from, mine = false, chat = chat)
        log(chat, "You accepted the meet request")
    }

    fun decline(requestId: UUID) {
        val request = takeRequest(requestId) ?: return
        send(Ext.MEET_ANSWER, request.from, "${request.id}|no")
    }

    /** Group requester: choose the point now, from everyone who has accepted so far. */
    fun go() {
        val current = meeting?.takeIf { it.mine && it.phase == Meeting.Phase.WAITING } ?: return
        if (current.accepted.isEmpty()) return
        choosePoint(current)
    }

    /** The requester cancelling ends it for everyone; anyone else just leaves. */
    fun cancel() {
        val current = meeting?.takeIf { it.open } ?: return
        if (current.mine) {
            current.invited.forEach { send(Ext.MEET_CANCEL, it, current.id.toString()) }
            log(current.chat, "Meeting cancelled")
        } else {
            send(Ext.MEET_CANCEL, current.requester, current.id.toString())
            log(current.chat, "You left the meeting")
        }
        meeting = current.copy(phase = Meeting.Phase.CANCELLED)
    }

    /** Closes a finished meeting's screen. */
    fun dismiss() {
        if (meeting?.open == false) meeting = null
    }

    /** Feed this phone's live position. Within [ARRIVAL_METERS] of the point, the meeting ends for you. */
    fun moved(fix: LocationFix) {
        val current = meeting?.takeIf { it.phase == Meeting.Phase.ACTIVE } ?: return
        val point = current.point ?: return
        if (MeetGeometry.distanceMeters(LatLon(fix.latitude, fix.longitude), point) <= ARRIVAL_METERS) {
            meeting = current.copy(phase = Meeting.Phase.ARRIVED)
            log(current.chat, "You arrived at the meeting point")
        }
    }

    fun receive(kind: Ext, packet: MeshPacket) {
        val fields = ExtFields.split(Ext.body(packet), 3)
        val id = MessageCodec.parseId(fields[0]) ?: return
        when (kind) {
            Ext.MEET_REQUEST -> {
                val groupId = fields.getOrNull(1)?.let(MessageCodec::parseId)
                val name = fields.getOrNull(2)?.takeIf { it.isNotBlank() } ?: nameOf(packet.sender)
                val requests = mutableState.value.requests
                if (requests.none { it.id == id } && meeting?.id != id) {
                    mutableState.value = mutableState.value.copy(requests = requests + MeetRequest(id, packet.sender, name, groupId))
                }
            }
            Ext.MEET_ANSWER -> answered(id, packet.sender, fields.getOrNull(1), fields.getOrNull(2))
            Ext.MEET_POINT -> pointChosen(id, packet.sender, fields.getOrNull(1), fields.getOrNull(2))
            Ext.MEET_CANCEL -> cancelled(id, packet.sender)
            else -> Unit
        }
    }

    private fun answered(id: UUID, from: UUID, answer: String?, fixText: String?) {
        val current = meeting?.takeIf { it.mine && it.id == id && it.open && from in it.invited } ?: return
        val name = nameOf(from)
        when (answer) {
            "yes" -> {
                val fix = fixText?.let(LocationFix::parse) ?: return answered(id, from, "nofix", null)
                val updated = current.copy(accepted = current.accepted + (from to fix))
                meeting = updated
                log(current.chat, "$name accepted")
                when {
                    updated.phase == Meeting.Phase.ACTIVE -> sendPoint(updated, from)
                    current.chat is MeetChat.Peer -> choosePoint(updated)
                }
            }
            "no" -> {
                meeting = current.copy(declined = current.declined + from).let {
                    if (current.chat is MeetChat.Peer) it.copy(phase = Meeting.Phase.CANCELLED, note = "$name declined") else it
                }
                log(current.chat, "$name declined")
            }
            else -> {
                // No GPS fix on their side: tell both people and pick nothing.
                if (current.chat is MeetChat.Peer) {
                    send(Ext.MEET_CANCEL, from, id.toString())
                    meeting = current.copy(phase = Meeting.Phase.FAILED, note = "Couldn't get $name's location. Try again.")
                } else {
                    meeting = current.copy(note = "Couldn't get $name's location.")
                }
            }
        }
    }

    private fun choosePoint(current: Meeting) {
        val (myId, _) = me() ?: return
        val mine = myFix()
        if (mine == null) {
            current.accepted.keys.forEach { send(Ext.MEET_CANCEL, it, current.id.toString()) }
            meeting = current.copy(phase = Meeting.Phase.FAILED, note = "Couldn't get your location. Try again.")
            return
        }
        val starts = (current.accepted + (myId to mine)).mapValues { LatLon(it.value.latitude, it.value.longitude) }
        val point = MeetGeometry.meetingPoint(starts.values.toList()) ?: return
        val active = current.copy(point = point, starts = starts, phase = Meeting.Phase.ACTIVE, note = null)
        meeting = active
        active.accepted.keys.forEach { sendPoint(active, it) }
        log(current.chat, "Meeting point set")
    }

    /** A person who accepted after the point was chosen gets the same point, plus their own start. */
    private fun sendPoint(active: Meeting, to: UUID) {
        val point = active.point ?: return
        var starts = active.starts
        if (to !in starts) {
            val fix = active.accepted[to] ?: return
            starts = starts + (to to LatLon(fix.latitude, fix.longitude))
            meeting = active.copy(starts = starts)
        }
        val list = starts.entries.joinToString(";") { (id, p) -> "$id=${coords(p)}" }
        send(Ext.MEET_POINT, to, "${active.id}|${coords(point)}|$list")
    }

    private fun pointChosen(id: UUID, from: UUID, pointText: String?, startsText: String?) {
        val current = meeting?.takeIf { !it.mine && it.id == id && it.requester == from && it.open } ?: return
        val point = pointText?.let(::parseCoords) ?: return
        val starts = startsText.orEmpty().split(';').mapNotNull { item ->
            val who = MessageCodec.parseId(item.substringBefore('=')) ?: return@mapNotNull null
            parseCoords(item.substringAfter('=', ""))?.let { who to it }
        }.toMap()
        meeting = current.copy(point = point, starts = starts, phase = Meeting.Phase.ACTIVE)
        log(current.chat, "Meeting point set")
    }

    private fun cancelled(id: UUID, from: UUID) {
        mutableState.value = mutableState.value.copy(requests = mutableState.value.requests.filterNot { it.id == id })
        val current = meeting?.takeIf { it.id == id && it.open } ?: return
        val name = nameOf(from)
        if (from == current.requester) {
            meeting = current.copy(phase = Meeting.Phase.CANCELLED, note = "$name cancelled the meeting")
            log(current.chat, "$name cancelled the meeting")
        } else if (current.mine) {
            meeting = current.copy(accepted = current.accepted - from, declined = current.declined + from)
            log(current.chat, "$name left the meeting")
        }
    }

    private fun takeRequest(id: UUID): MeetRequest? {
        val request = mutableState.value.requests.firstOrNull { it.id == id } ?: return null
        if (meeting?.open == true) return null
        mutableState.value = mutableState.value.copy(requests = mutableState.value.requests - request)
        return request
    }

    private fun chatFor(groupId: UUID?, peer: UUID): MeetChat = groupId?.let { MeetChat.Group(it) } ?: MeetChat.Peer(peer)

    private fun clean(name: String) = name.replace("|", "/")

    private fun coords(p: LatLon) = String.format(Locale.ROOT, "%.6f,%.6f", p.latitude, p.longitude)

    private fun parseCoords(text: String): LatLon? {
        val parts = text.split(',')
        if (parts.size != 2) return null
        val lat = parts[0].toDoubleOrNull() ?: return null
        val lon = parts[1].toDoubleOrNull() ?: return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        return LatLon(lat, lon)
    }

    companion object {
        const val ARRIVAL_METERS = 10.0
    }
}
