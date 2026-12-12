package com.airping.app.features

import android.app.Application
import com.airping.app.data.MessageDatabase
import com.airping.app.data.StoredMessage
import com.airping.app.data.StoredPeer
import com.airping.app.data.UserIdentity
import com.airping.app.groups.GroupService
import com.airping.app.groups.RoomGroupStore
import com.airping.app.location.DeviceLocationSource
import com.airping.app.meet.MeetChat
import com.airping.app.meet.MeetingService
import com.airping.app.network.ExtensionHooks
import com.airping.app.network.MeshFeatureEvent
import com.airping.app.network.NetworkController
import com.airping.app.protocol.Ext
import com.airping.app.protocol.LocationFix
import com.airping.app.protocol.MessageCodec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/**
 * Everything added on top of the chat, Nearby and SOS app: GPS for meeting points, group
 * chats and meeting points. The ViewModel creates one and hands [hooks] to NetworkController.
 */
internal class AirPingFeatures(
    private val app: Application,
    private val scope: CoroutineScope,
    private val database: MessageDatabase,
    private val identity: StateFlow<UserIdentity?>,
    private val network: () -> NetworkController
) {
    val location = DeviceLocationSource(app)

    val hooks = ExtensionHooks(locationProvider = location::current)

    // ─── Names ─────────────────────────────────────────────────────────────────────────

    private val names = mutableMapOf<UUID, String>()
    fun nameOf(id: UUID): String = names[id] ?: "Device ${id.toString().take(8)}"
    private fun me(): Pair<UUID, String>? = identity.value?.let { it.deviceId to it.username.ifEmpty { "Me" } }

    // ─── Groups ────────────────────────────────────────────────────────────────────────

    val groupDao = database.groups()
    private val groupLock = Mutex()
    private val groupService = GroupService(
        RoomGroupStore(groupDao), ::me,
        send = { kind, to, body, id -> network().sendExtension(kind, to, body, id) }
    )

    fun createGroup(name: String, invitees: Map<UUID, String>) = groups { create(name, invitees) }
    fun inviteToGroup(groupId: UUID, who: UUID, name: String) = groups { invite(groupId, who, name) }
    fun answerInvite(groupId: UUID, accept: Boolean) = groups { answer(groupId, accept) }
    fun leaveGroup(groupId: UUID) = groups { leave(groupId) }
    fun sendToGroup(groupId: UUID, text: String) = groups { sendMessage(groupId, text) }

    private fun groups(action: suspend GroupService.() -> Unit) {
        scope.launch { groupLock.withLock { groupService.action() } }
    }

    // ─── Meetings ──────────────────────────────────────────────────────────────────────

    /** Runs on the ViewModel's main thread only, so it needs no lock. */
    val meetings = MeetingService(
        me = ::me,
        myFix = { location.current()?.let(LocationFix::parse) },
        send = { kind, to, body -> network().sendExtension(kind, to, body) },
        log = ::meetLine,
        nameOf = ::nameOf
    )

    /** Ask the person in a one-to-one chat to meet. */
    fun meetPeer(peerId: String) {
        val peer = MessageCodec.parseId(peerId) ?: return
        location.start()
        meetings.start(listOf(peer), groupId = null)
    }

    /** Ask everyone in a group to meet. */
    fun meetGroup(groupId: UUID) {
        location.start()
        scope.launch {
            val members = groupLock.withLock { RoomGroupStore(groupDao).members(groupId) }
            members.forEach { (id, name) -> names.putIfAbsent(id, name) }
            meetings.start(members.keys, groupId)
        }
    }

    private fun meetLine(chat: MeetChat, line: String) {
        scope.launch {
            when (chat) {
                is MeetChat.Group -> groupLock.withLock { groupService.event(chat.id, line) }
                is MeetChat.Peer -> {
                    // A local line in the one-to-one chat. It is never sent.
                    val dao = database.messages()
                    dao.insertPeer(StoredPeer(chat.id.toString(), nameOf(chat.id), directlyVerified = false))
                    dao.insert(StoredMessage(chat.id.toString(), UUID.randomUUID().toString(), true, line, System.currentTimeMillis(), EVENT))
                }
            }
        }
    }

    // ─── Start ─────────────────────────────────────────────────────────────────────────

    fun start() {
        scope.launch {
            database.messages().observeConversations().collect { list ->
                list.forEach { names[UUID.fromString(it.peerId)] = it.name }
            }
        }
        // GPS is needed to answer meet requests, so it runs from the start when permitted.
        location.start()
        scope.launch {
            network().featureEvents.collect { event ->
                when (event) {
                    is MeshFeatureEvent.App -> when (event.kind) {
                        Ext.MEET_REQUEST, Ext.MEET_ANSWER, Ext.MEET_POINT, Ext.MEET_CANCEL -> {
                            if (event.kind == Ext.MEET_REQUEST) {
                                Ext.body(event.packet).split('|').getOrNull(2)?.takeIf { it.isNotBlank() }
                                    ?.let { names.putIfAbsent(event.packet.sender, it) }
                            }
                            meetings.receive(event.kind, event.packet)
                        }
                        else -> groupLock.withLock {
                            if (event.kind == Ext.GROUP_MESSAGE) {
                                Ext.body(event.packet).split('|').getOrNull(1)?.takeIf { it.isNotBlank() }
                                    ?.let { names.putIfAbsent(event.packet.sender, it) }
                            }
                            groupService.receive(event.kind, event.packet)
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    fun stop() {
        location.stop()
    }

    companion object {
        /** Status of a local meeting line in a one-to-one chat. */
        const val EVENT = "EVENT"
    }
}
