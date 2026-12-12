package com.airping.app.mesh

import com.airping.app.protocol.MeshCodec
import com.airping.app.protocol.MeshPacket
import com.airping.app.protocol.MeshPriority
import java.util.UUID

/** An in-memory byte transport. Connecting an edge represents completed link verification. */
internal class SimulatedNetwork(size: Int) {
    class Node(val id: UUID, val store: SimulatedStore, var router: MeshRouter)
    data class Sent(val from: Int, val to: Int, val time: Long, val packet: MeshPacket)
    private data class Delivery(val due: Long, val from: Int, val to: Int, val epoch: Int, val bytes: ByteArray)

    var time = 0L
        private set
    var radio: (Sent) -> List<Long> = { listOf(0) }
    val sent = mutableListOf<Sent>()
    private var nextId = 0L
    private var nextEpoch = 0
    private val edges = mutableMapOf<Pair<Int, Int>, Int>()
    private val deliveries = mutableListOf<Delivery>()
    val nodes = List(size) { index ->
        val id = UUID(1, index.toLong() + 1)
        val store = SimulatedStore()
        Node(id, store, router(id, store))
    }

    private val indices = nodes.mapIndexed { index, node -> node.id to index }.toMap()

    private fun router(id: UUID, store: SimulatedStore) = MeshRouter(
        id, store, { START + time }, { time }, { UUID(2, ++nextId) }
    )

    fun connect(a: Int, b: Int) {
        if (edge(a, b) in edges) return
        edges[edge(a, b)] = ++nextEpoch
        nodes[a].router.connect(nodes[b].id)
        nodes[b].router.connect(nodes[a].id)
    }

    fun disconnect(a: Int, b: Int) {
        edges.remove(edge(a, b))
        nodes[a].router.disconnect(nodes[b].id)
        nodes[b].router.disconnect(nodes[a].id)
    }

    fun restart(index: Int) {
        edges.keys.filter { index == it.first || index == it.second }.forEach { (a, b) -> disconnect(a, b) }
        val node = nodes[index]
        node.router = router(node.id, node.store)
    }

    suspend fun send(
        from: Int, to: Int, text: String = "AirPing 🌍 · 日本語 · Bună",
        hops: Int = MeshCodec.DEFAULT_HOPS, ttl: Long = MeshCodec.DEFAULT_LIFETIME_MS,
        priority: MeshPriority = MeshPriority.NORMAL
    ): UUID? = nodes[from].router.enqueue(nodes[to].id, text, hops, ttl, priority)

    suspend fun step(advanceBy: Long = 1_000) {
        time += advanceBy
        for ((from, node) in nodes.withIndex()) {
            for (transfer in node.router.pulse()) {
                val to = indices.getValue(transfer.peer)
                val epoch = edges[edge(from, to)] ?: continue
                val packet = checkNotNull(MeshCodec.decode(transfer.bytes))
                val flight = Sent(from, to, time, packet)
                sent += flight
                node.router.accepted(transfer.peer, transfer.key)
                radio(flight).forEach { delay ->
                    deliveries += Delivery(time + delay, from, to, epoch, transfer.bytes.copyOf())
                }
            }
        }
        val due = deliveries.filter { it.due <= time }
        deliveries.removeAll(due.toSet())
        for ((_, from, to, epoch, bytes) in due) {
            if (edges[edge(from, to)] == epoch) nodes[to].router.receive(nodes[from].id, bytes)
        }
    }

    suspend fun run(steps: Int) { repeat(steps) { step() } }

    fun chat(node: Int, peer: Int, id: UUID, outgoing: Boolean) =
        nodes[node].store.chat[Triple(nodes[peer].id, id, outgoing)]

    private fun edge(a: Int, b: Int) = minOf(a, b) to maxOf(a, b)

    companion object { const val START = 1_800_000_000_000L }
}

internal class SimulatedStore : MeshStore {
    private data class Row(val packet: MeshPacket, val kind: QueueKind, val ingress: UUID?)
    data class Chat(val body: String, val timestamp: Long, val delivery: ChatDelivery)
    private val queue = mutableMapOf<String, Row>()
    val chat = mutableMapOf<Triple<UUID, UUID, Boolean>, Chat>()
    val queued: Int get() = queue.size

    override suspend fun <T> transaction(action: suspend () -> T): T = action()

    override suspend fun pending() = queue.values.map { (packet, kind, ingress) ->
        PendingPacket(packet.key, packet.recipient.toString(), ingress?.toString(),
            packet.priority.code, packet.createdAt, kind)
    }

    override suspend fun packet(key: String) = queue[key]?.packet
    override suspend fun count(kind: QueueKind) = queue.values.count { it.kind == kind }
    override suspend fun counts() = queue.values.groupingBy { it.kind }.eachCount()
    override suspend fun oldestExpiry() = queue.values.minOfOrNull { it.packet.expiresAt }
    override suspend fun put(packet: MeshPacket, kind: QueueKind, ingress: UUID?) {
        queue[packet.key] = Row(packet, kind, ingress)
    }
    override suspend fun remove(key: String) { queue.remove(key) }

    override suspend fun expire(now: Long): Int {
        val expired = queue.values.filter { it.packet.expiresAt <= now }
        for (row in expired) {
            if (row.kind == QueueKind.LOCAL) advanceDelivery(row.packet, ChatDelivery.EXPIRED)
            queue.remove(row.packet.key)
        }
        return expired.size
    }

    override suspend fun saveChat(packet: MeshPacket, outgoing: Boolean, delivery: ChatDelivery): ChatInsert {
        val peer = if (outgoing) packet.recipient else packet.sender
        val row = Chat(packet.payload, packet.createdAt, delivery)
        return when (chat.putIfAbsent(Triple(peer, packet.id, outgoing), row)) {
            null -> ChatInsert.STORED
            row -> ChatInsert.DUPLICATE
            else -> ChatInsert.CONFLICT
        }
    }

    override suspend fun chatDelivery(peer: UUID, id: UUID, outgoing: Boolean) =
        chat[Triple(peer, id, outgoing)]?.delivery

    override suspend fun advanceDelivery(packet: MeshPacket, delivery: ChatDelivery) {
        val key = Triple(packet.recipient, packet.id, true)
        val row = chat.getValue(key)
        if (row.delivery == ChatDelivery.QUEUED ||
            (row.delivery == ChatDelivery.FORWARDED && delivery != ChatDelivery.FORWARDED)
        ) chat[key] = row.copy(delivery = delivery)
    }

    override suspend fun knownRemoteIdentities() = chat.keys.map { it.first }.toSet().size
}
