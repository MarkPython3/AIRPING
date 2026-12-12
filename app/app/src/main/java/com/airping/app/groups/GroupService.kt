package com.airping.app.groups

import com.airping.app.protocol.Ext
import com.airping.app.protocol.ExtFields
import com.airping.app.protocol.MeshPacket
import com.airping.app.protocol.MessageCodec
import java.util.UUID

enum class GroupState { INVITED, JOINED, DECLINED, LEFT }

data class GroupRecord(
    val id: UUID,
    val name: String,
    val state: GroupState,
    val inviterId: UUID?,
    val inviterName: String?,
    val updatedAt: Long
)

data class GroupLine(
    val groupId: UUID,
    val id: UUID,
    val senderId: UUID,
    val senderName: String,
    val body: String,
    val timestamp: Long,
    val outgoing: Boolean,
    /** True for local lines such as "Ana joined" or "Meeting point set". Never sent. */
    val event: Boolean,
    /** Members the message was sent to. Receipts are counted against it. */
    val recipients: Int
)

/** Group storage. Room in the app, a map in tests. */
interface GroupStore {
    suspend fun group(id: UUID): GroupRecord?
    suspend fun saveGroup(group: GroupRecord)
    suspend fun members(groupId: UUID): Map<UUID, String>
    suspend fun setMembers(groupId: UUID, members: Map<UUID, String>)
    /** False when this line is already stored. */
    suspend fun addLine(line: GroupLine): Boolean
    suspend fun addReceipt(groupId: UUID, messageId: UUID, memberId: UUID)
}

/**
 * Group chats on top of one-to-one delivery: every message goes to each member separately,
 * with one shared message id, and each member's receipt is counted. Invited people must accept.
 * New members do not get earlier messages. Up to [MAX_MEMBERS] people.
 *
 * Member lists travel with every change, so a member who was out of range catches up the next
 * time a group packet reaches them. Not thread-safe: call from one coroutine.
 */
class GroupService(
    private val store: GroupStore,
    private val me: () -> Pair<UUID, String>?,
    private val send: (kind: Ext, to: UUID, body: String, id: UUID) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
    private val newId: () -> UUID = UUID::randomUUID
) {
    /** Creates a group with only you in it, and invites [invitees]. Returns its id. */
    suspend fun create(name: String, invitees: Map<UUID, String>): UUID? {
        val (myId, myName) = me() ?: return null
        val clean = name.trim().take(MAX_NAME).ifEmpty { return null }
        val id = newId()
        store.saveGroup(GroupRecord(id, clean, GroupState.JOINED, null, null, clock()))
        store.setMembers(id, mapOf(myId to myName))
        event(id, "You created the group")
        invitees.filterKeys { it != myId }.forEach { (who, whoName) -> invite(id, who, whoName) }
        return id
    }

    /** Any member can invite someone they know. */
    suspend fun invite(groupId: UUID, who: UUID, whoName: String): Boolean {
        val group = store.group(groupId)?.takeIf { it.state == GroupState.JOINED } ?: return false
        val members = store.members(groupId)
        if (who in members || members.size >= MAX_MEMBERS) return false
        send(Ext.GROUP_INVITE, who, "$groupId|${clean(group.name)}|${ExtFields.members(members)}", newId())
        event(groupId, "You invited $whoName")
        return true
    }

    suspend fun answer(groupId: UUID, accept: Boolean) {
        val (_, myName) = me() ?: return
        val group = store.group(groupId)?.takeIf { it.state == GroupState.INVITED } ?: return
        val inviter = group.inviterId ?: return
        store.saveGroup(group.copy(state = if (accept) GroupState.JOINED else GroupState.DECLINED, updatedAt = clock()))
        send(Ext.GROUP_JOIN, inviter, "$groupId|${if (accept) "yes" else "no"}|${clean(myName)}", newId())
        if (accept) event(groupId, "You joined the group")
    }

    suspend fun leave(groupId: UUID) {
        val (myId, _) = me() ?: return
        val group = store.group(groupId)?.takeIf { it.state == GroupState.JOINED } ?: return
        store.members(groupId).keys.filter { it != myId }.forEach { send(Ext.GROUP_LEAVE, it, groupId.toString(), newId()) }
        store.saveGroup(group.copy(state = GroupState.LEFT, updatedAt = clock()))
        event(groupId, "You left the group")
    }

    /** Sends [text] to every other member. Returns the message id. */
    suspend fun sendMessage(groupId: UUID, text: String): UUID? {
        val (myId, myName) = me() ?: return null
        if (!MessageCodec.validText(text)) return null
        // The packet carries "GM:groupId|name|text" in one payload, so the text has less room
        // than a chat message. Too long means nothing is sent and nothing is shown as sent.
        if ("GM:$groupId|${clean(myName)}|$text".toByteArray(Charsets.UTF_8).size > MessageCodec.MAX_TEXT_BYTES) return null
        store.group(groupId)?.takeIf { it.state == GroupState.JOINED } ?: return null
        val others = store.members(groupId).keys.filter { it != myId }
        val id = newId()
        store.addLine(GroupLine(groupId, id, myId, myName, text, clock(), outgoing = true, event = false, recipients = others.size))
        others.forEach { send(Ext.GROUP_MESSAGE, it, "$groupId|${clean(myName)}|$text", id) }
        return id
    }

    /** Adds a local line, such as a meeting update, to the group. */
    suspend fun event(groupId: UUID, text: String) {
        val myId = me()?.first ?: return
        store.addLine(GroupLine(groupId, newId(), myId, "", text, clock(), outgoing = true, event = true, recipients = 0))
    }

    suspend fun receive(kind: Ext, packet: MeshPacket) {
        val body = Ext.body(packet)
        when (kind) {
            Ext.GROUP_INVITE -> invited(packet.sender, ExtFields.split(body, 3))
            Ext.GROUP_JOIN -> joined(packet.sender, ExtFields.split(body, 3))
            Ext.GROUP_MEMBERS -> roster(ExtFields.split(body, 3))
            Ext.GROUP_LEAVE -> left(packet.sender, body)
            Ext.GROUP_MESSAGE -> message(packet, ExtFields.split(body, 3))
            Ext.GROUP_ACK -> MessageCodec.parseId(body)?.let { groupId ->
                packet.acknowledgement?.let { store.addReceipt(groupId, it, packet.sender) }
            }
            else -> Unit
        }
    }

    private suspend fun invited(from: UUID, fields: List<String>) {
        if (fields.size < 3) return
        val groupId = MessageCodec.parseId(fields[0]) ?: return
        val existing = store.group(groupId)
        if (existing?.state == GroupState.JOINED) return
        val members = ExtFields.members(fields[2])
        store.saveGroup(GroupRecord(groupId, fields[1].take(MAX_NAME), GroupState.INVITED, from, members[from], clock()))
        store.setMembers(groupId, members)
    }

    private suspend fun joined(from: UUID, fields: List<String>) {
        val groupId = MessageCodec.parseId(fields[0]) ?: return
        val group = store.group(groupId)?.takeIf { it.state == GroupState.JOINED } ?: return
        val name = fields.getOrNull(2)?.takeIf { it.isNotBlank() } ?: "Device ${from.toString().take(8)}"
        if (fields.getOrNull(1) != "yes") {
            event(groupId, "$name declined the invitation")
            return
        }
        val members = store.members(groupId)
        if (members.size >= MAX_MEMBERS && from !in members) return
        val updated = members + (from to name)
        store.setMembers(groupId, updated)
        event(groupId, "$name joined")
        shareRoster(group, updated)
    }

    private suspend fun shareRoster(group: GroupRecord, members: Map<UUID, String>) {
        val myId = me()?.first ?: return
        val body = "${group.id}|${clean(group.name)}|${ExtFields.members(members)}"
        members.keys.filter { it != myId }.forEach { send(Ext.GROUP_MEMBERS, it, body, newId()) }
    }

    private suspend fun roster(fields: List<String>) {
        if (fields.size < 3) return
        val groupId = MessageCodec.parseId(fields[0]) ?: return
        val group = store.group(groupId) ?: return
        if (group.state != GroupState.JOINED && group.state != GroupState.INVITED) return
        val members = ExtFields.members(fields[2])
        val myId = me()?.first ?: return
        if (group.state == GroupState.JOINED && myId !in members) return
        store.setMembers(groupId, members)
    }

    private suspend fun left(from: UUID, body: String) {
        val groupId = MessageCodec.parseId(body) ?: return
        store.group(groupId)?.takeIf { it.state == GroupState.JOINED } ?: return
        val members = store.members(groupId)
        val name = members[from] ?: return
        store.setMembers(groupId, members - from)
        event(groupId, "$name left")
    }

    private suspend fun message(packet: MeshPacket, fields: List<String>) {
        if (fields.size < 3) return
        val groupId = MessageCodec.parseId(fields[0]) ?: return
        store.group(groupId)?.takeIf { it.state == GroupState.JOINED } ?: return
        val members = store.members(groupId)
        val name = fields[1].ifBlank { members[packet.sender] ?: "Device ${packet.sender.toString().take(8)}" }
        // A member we have not heard about yet (their roster update is still on its way).
        if (packet.sender !in members && members.size < MAX_MEMBERS) store.setMembers(groupId, members + (packet.sender to name))
        // A phone with a fast clock must not pin its messages to the bottom of the chat.
        val at = minOf(packet.createdAt, clock())
        store.addLine(GroupLine(groupId, packet.id, packet.sender, name, fields[2], at, false, false, 0))
    }

    private fun clean(text: String) = text.replace("|", "/")

    companion object {
        const val MAX_MEMBERS = 16
        const val MAX_NAME = 40
    }
}
