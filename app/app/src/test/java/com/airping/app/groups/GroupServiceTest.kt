package com.airping.app.groups

import com.airping.app.mesh.SimulatedNetwork
import com.airping.app.protocol.Ext
import com.airping.app.protocol.MeshPacket
import com.airping.app.protocol.MeshType
import com.airping.app.protocol.meshKey
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class MemoryGroupStore : GroupStore {
    val groups = mutableMapOf<UUID, GroupRecord>()
    val members = mutableMapOf<UUID, Map<UUID, String>>()
    val lines = mutableListOf<GroupLine>()
    val receipts = mutableSetOf<Triple<UUID, UUID, UUID>>()
    override suspend fun group(id: UUID) = groups[id]
    override suspend fun saveGroup(group: GroupRecord) { groups[group.id] = group }
    override suspend fun members(groupId: UUID) = members[groupId].orEmpty()
    override suspend fun setMembers(groupId: UUID, members: Map<UUID, String>) { this.members[groupId] = members }
    override suspend fun addLine(line: GroupLine): Boolean {
        if (lines.any { it.groupId == line.groupId && it.id == line.id && it.senderId == line.senderId }) return false
        return lines.add(line)
    }
    override suspend fun addReceipt(groupId: UUID, messageId: UUID, memberId: UUID) { receipts += Triple(groupId, messageId, memberId) }
}

/** Phones whose GroupServices talk over the real router and extension code on a simulated mesh. */
private class GroupMesh(names: List<String>) {
    val net = SimulatedNetwork(names.size)
    val stores = names.map { MemoryGroupStore() }
    val services = names.indices.map { i ->
        GroupService(
            stores[i], { net.nodes[i].id to names[i] },
            send = { kind, to, body, id -> runBlocking { net.nodes[i].router.extensions.send(kind, to, body, id = id) } },
            clock = { SimulatedNetwork.START + net.time }
        )
    }
    init {
        for (i in 0 until names.size - 1) net.connect(i, i + 1)
        net.nodes.forEachIndexed { i, node ->
            node.router.extensions.onApp = { kind, packet -> runBlocking { services[i].receive(kind, packet) } }
        }
    }
    fun id(i: Int) = net.nodes[i].id
}

class GroupServiceTest {
    @Test
    fun inviteAcceptMessageAndReceiptsAcrossRelays() = runBlocking {
        val m = GroupMesh(listOf("Ana", "Bo", "Cy", "Di"))
        val gid = checkNotNull(m.services[0].create("Stage crew", mapOf(m.id(2) to "Cy", m.id(3) to "Di")))
        m.net.run(10)
        assertEquals(GroupState.INVITED, m.stores[2].groups[gid]?.state)
        assertEquals("Stage crew", m.stores[3].groups[gid]?.name)
        m.services[2].answer(gid, accept = true)
        m.services[3].answer(gid, accept = false)
        m.net.run(10)
        assertEquals(setOf(m.id(0), m.id(2)), m.stores[0].members[gid]?.keys)
        assertEquals(setOf(m.id(0), m.id(2)), m.stores[2].members[gid]?.keys) // roster shared back
        assertEquals(GroupState.DECLINED, m.stores[3].groups[gid]?.state)
        assertTrue(m.stores[0].lines.any { it.event && it.body == "Di declined the invitation" })

        val msg = checkNotNull(m.services[0].sendMessage(gid, "Meet at the bar | 9pm"))
        m.net.run(10)
        val got = m.stores[2].lines.single { !it.event }
        assertEquals("Meet at the bar | 9pm", got.body)
        assertEquals("Ana", got.senderName)
        assertEquals(msg, got.id)
        assertEquals(setOf(Triple(gid, msg, m.id(2))), m.stores[0].receipts)
        // The receipt removed the queued copy, so it stops being retried.
        assertEquals(null, m.net.nodes[0].store.packet(meshKey(MeshType.EXTENSION, m.id(0), msg, m.id(2))))
        assertTrue("Di declined, so gets nothing", m.stores[3].lines.isEmpty())
    }

    @Test
    fun newMembersDoNotGetEarlierMessagesAndLeavingIsShared() = runBlocking {
        val m = GroupMesh(listOf("Ana", "Bo", "Cy"))
        val gid = checkNotNull(m.services[0].create("Friends", mapOf(m.id(1) to "Bo")))
        m.net.run(5); m.services[1].answer(gid, true); m.net.run(5)
        m.services[1].sendMessage(gid, "before Cy"); m.net.run(5)
        m.services[1].invite(gid, m.id(2), "Cy"); m.net.run(5)          // any member can invite
        m.services[2].answer(gid, true); m.net.run(8)
        assertEquals(3, m.stores[0].members[gid]?.size)                 // Bo's inviter-side roster reached Ana
        assertTrue(m.stores[2].lines.none { it.body == "before Cy" })
        m.services[2].leave(gid); m.net.run(5)
        assertEquals(setOf(m.id(0), m.id(1)), m.stores[0].members[gid]?.keys)
        assertTrue(m.stores[1].lines.any { it.event && it.body == "Cy left" })
        assertEquals(GroupState.LEFT, m.stores[2].groups[gid]?.state)
    }

    @Test
    fun groupsStopAtSixteenMembers() = runBlocking {
        val store = MemoryGroupStore()
        val sent = mutableListOf<Ext>()
        val me = UUID(1, 1)
        val service = GroupService(store, { me to "Me" }, { kind, _, _, _ -> sent += kind })
        val gid = checkNotNull(service.create("Big", (2L..16L).associate { UUID(1, it) to "P$it" }))
        assertEquals(15, sent.count { it == Ext.GROUP_INVITE })
        store.setMembers(gid, (1L..16L).associate { UUID(1, it) to "P$it" })
        assertTrue(!service.invite(gid, UUID(1, 99), "Late"))
        val join = MeshPacket(MeshType.EXTENSION, UUID(9, 9), UUID(1, 99), me, 1, 2, 1, 4,
            payload = Ext.payload(Ext.GROUP_JOIN, "$gid|yes|Late"))
        service.receive(Ext.GROUP_JOIN, join)
        assertEquals(16, store.members[gid]?.size)
    }
}
