package com.airping.app.mesh

import com.airping.app.protocol.LocationFix
import com.airping.app.protocol.MeshCodec
import com.airping.app.protocol.MeshPacket
import com.airping.app.protocol.MeshPriority
import com.airping.app.protocol.MeshType
import com.airping.app.protocol.meshKey
import java.util.UUID

data class MeshTransmission(val peer: UUID, val key: String, val bytes: ByteArray)

enum class ReceiveResult {
    RECEIVED, RELAY_QUEUED, DELIVERED, DUPLICATE, INVALID, EXPIRED, HOP_LIMIT, QUEUE_FULL
}

data class MeshDiagnostics(
    val pending: Int = 0,
    val relayQueue: Int = 0,
    val acknowledgementQueue: Int = 0,
    val remoteIdentities: Int = 0,
    val stored: Long = 0,
    val forwarded: Long = 0,
    val delivered: Long = 0,
    val duplicates: Long = 0,
    val expired: Long = 0,
    val rejected: Long = 0,
    val capacityDrops: Long = 0,
    val offered: Long = 0,
    val retries: Long = 0,
    val alternateOffers: Long = 0,
    val reclaimedReceipts: Long = 0,
    val lastReceivedHops: Int? = null
)

/** Call serially. Neighbors are UUIDs bound to currently verified transport links. */
class MeshRouter(
    private val self: UUID,
    private val store: MeshStore,
    private val now: () -> Long,
    private val retryTime: () -> Long,
    private val nextId: () -> UUID = UUID::randomUUID
) {
    private data class Attempt(val count: Int, val nextTry: Long)
    private data class Candidate(
        val packet: PendingPacket,
        val peer: UUID,
        val attempt: Attempt?,
        val alternate: Boolean
    )
    private val offeredReceipts = mutableMapOf<String, Long>()
    private var nextExpiry: Long? = null
    private val links = linkedMapOf<UUID, MutableMap<String, Attempt>>()
    private var counters = MeshDiagnostics()
    private var nextPulseAt = Long.MIN_VALUE

    fun connect(peer: UUID) {
        if (peer != self && peer != MeshCodec.NIL && links.size < MAX_NEIGHBORS) {
            links.putIfAbsent(peer, mutableMapOf())
        }
    }

    fun disconnect(peer: UUID) { links.remove(peer) }
    fun clearLinks() { links.clear() }

    suspend fun enqueue(
        recipient: UUID,
        body: String,
        maxHops: Int = MeshCodec.DEFAULT_HOPS,
        lifetime: Long = MeshCodec.DEFAULT_LIFETIME_MS,
        priority: MeshPriority = MeshPriority.NORMAL
    ): UUID? {
        val time = now()
        if (lifetime !in 1..MeshCodec.MAX_LIFETIME_MS) return null
        val packet = MeshPacket(
            MeshType.DIRECT_MESSAGE, nextId(), self, recipient, time, time + lifetime,
            maxHops = maxHops, priority = priority, payload = body
        )
        if (MeshCodec.encode(packet) == null) return null
        expire()
        val accepted = store.transaction {
            val available = store.count(QueueKind.LOCAL) < QueueKind.LOCAL.capacity
            val delivery = if (available) ChatDelivery.QUEUED else ChatDelivery.FAILED
            if (store.saveChat(packet, outgoing = true, delivery) != ChatInsert.STORED) {
                false
            } else {
                if (available) savePacket(packet, QueueKind.LOCAL)
                available
            }
        }
        if (!accepted) counters = counters.copy(capacityDrops = counters.capacityDrops + 1)
        return packet.id.takeIf { accepted }
    }

    suspend fun receive(neighbor: UUID, bytes: ByteArray?): ReceiveResult =
        receiveDecoded(neighbor, bytes?.let(MeshCodec::decode))

    internal suspend fun receiveDecoded(neighbor: UUID, packet: MeshPacket?): ReceiveResult {
        val time = now()
        val result = when {
            neighbor !in links || packet == null || packet.type == MeshType.HELLO ||
                packet.hopCount == 0 || (packet.hopCount == 1) != (packet.sender == neighbor) ->
                ReceiveResult.INVALID
            !MeshCodec.isCurrent(packet, time) ->
                if (packet.expiresAt <= time) ReceiveResult.EXPIRED else ReceiveResult.INVALID
            packet.sender == self -> ReceiveResult.DUPLICATE
            packet.type == MeshType.BROADCAST -> store.transaction { receiveBroadcast(neighbor, packet) }
            packet.recipient == self -> store.transaction {
                when (packet.type) {
                    MeshType.DIRECT_MESSAGE -> receiveText(packet)
                    MeshType.ACKNOWLEDGEMENT -> receiveAcknowledgement(packet)
                    MeshType.LOCATION_REQUEST -> receiveLocationRequest(packet)
                    MeshType.LOCATION_UPDATE -> receiveLocationUpdate(packet)
                    MeshType.HELLO, MeshType.BROADCAST -> ReceiveResult.INVALID
                }
            }
            packet.hopCount == packet.maxHops -> ReceiveResult.HOP_LIMIT
            else -> store.transaction { queueRelay(neighbor, packet) }
        }
        counters = when (result) {
            ReceiveResult.RECEIVED -> counters.copy(
                stored = counters.stored + 1, lastReceivedHops = packet?.hopCount
            )
            ReceiveResult.DELIVERED -> counters.copy(
                delivered = counters.delivered + 1, lastReceivedHops = packet?.hopCount
            )
            ReceiveResult.DUPLICATE -> counters.copy(duplicates = counters.duplicates + 1)
            ReceiveResult.EXPIRED -> counters.copy(expired = counters.expired + 1)
            ReceiveResult.QUEUE_FULL -> counters.copy(capacityDrops = counters.capacityDrops + 1)
            ReceiveResult.INVALID, ReceiveResult.HOP_LIMIT -> counters.copy(rejected = counters.rejected + 1)
            ReceiveResult.RELAY_QUEUED -> counters
        }
        return result
    }

    private suspend fun queueRelay(neighbor: UUID, packet: MeshPacket): ReceiveResult {
        val previous = store.packet(packet.key)
        if (previous != null) {
            if (previous.copy(hopCount = packet.hopCount) != packet) return ReceiveResult.INVALID
            if (previous.hopCount <= packet.hopCount) return ReceiveResult.DUPLICATE
        }
        val kind = if (packet.type == MeshType.ACKNOWLEDGEMENT) QueueKind.RELAY_ACK else QueueKind.RELAY_TEXT
        if (previous == null && store.count(kind) >= kind.capacity) return ReceiveResult.QUEUE_FULL
        savePacket(packet, kind, neighbor)
        if (previous != null) links.values.forEach { it.remove(packet.key) }
        return ReceiveResult.RELAY_QUEUED
    }

    private suspend fun receiveText(packet: MeshPacket): ReceiveResult {
        // Preserve the text's metadata for deterministic receipts and queue deduplication.
        val ack = MeshPacket(
            MeshType.ACKNOWLEDGEMENT, packet.id, self, packet.sender, packet.createdAt, packet.expiresAt,
            maxHops = packet.maxHops, priority = packet.priority, acknowledgement = packet.id
        )
        val previous = store.packet(ack.key)
        if (previous != null && previous != ack) return ReceiveResult.INVALID
        var reclaim: String? = null
        if (previous == null && store.count(QueueKind.FINAL_ACK) >= QueueKind.FINAL_ACK.capacity) {
            val cutoff = retryTime() - RECEIPT_RETENTION_MS
            // Only reclaim a receipt that was offered to a link. A duplicate text can recreate it.
            reclaim = store.pending().asSequence()
                .filter { it.kind == QueueKind.FINAL_ACK && it.priority <= packet.priority.code }
                .mapNotNull { entry -> offeredReceipts[entry.key]?.takeIf { it <= cutoff }?.let { entry.key to it } }
                .minWithOrNull(compareBy<Pair<String, Long>> { it.second }.thenBy { it.first })?.first
                ?: return ReceiveResult.QUEUE_FULL
        }
        val result = store.saveChat(packet, outgoing = false, ChatDelivery.RECEIVED)
        if (result == ChatInsert.CONFLICT) return ReceiveResult.INVALID
        if (reclaim != null) {
            store.remove(reclaim)
            offeredReceipts.remove(reclaim)
            links.values.forEach { it.remove(reclaim) }
            counters = counters.copy(reclaimedReceipts = counters.reclaimedReceipts + 1)
        }
        if (previous == null) savePacket(ack, QueueKind.FINAL_ACK)
        return if (result == ChatInsert.STORED) ReceiveResult.RECEIVED else ReceiveResult.DUPLICATE
    }

    private suspend fun receiveAcknowledgement(ack: MeshPacket): ReceiveResult {
        val key = meshKey(MeshType.DIRECT_MESSAGE, self, ack.id, ack.sender)
        val original = store.packet(key)
        if (original == null) {
            val delivered = store.chatDelivery(ack.sender, ack.id, outgoing = true) == ChatDelivery.DELIVERED
            return if (delivered) ReceiveResult.DUPLICATE else ReceiveResult.INVALID
        }
        if (original.recipient != ack.sender || original.sender != ack.recipient ||
            original.id != ack.acknowledgement || original.createdAt != ack.createdAt ||
            original.expiresAt != ack.expiresAt || original.maxHops != ack.maxHops ||
            original.priority != ack.priority || !MeshCodec.isCurrent(original, now())
        ) return ReceiveResult.INVALID
        store.advanceDelivery(original, ChatDelivery.DELIVERED)
        store.remove(key)
        return ReceiveResult.DELIVERED
    }

    // --- Broadcast and coordinate requests (additive; chat and receipts above are unchanged) ---

    /** Called once per new broadcast that reaches this node. Runs inside the router's transaction. */
    var onBroadcast: ((MeshPacket) -> Unit)? = null

    /** Called when an answer to our [requestLocation] arrives. The payload parses with LocationFix. */
    var onLocationUpdate: ((MeshPacket) -> Unit)? = null

    /** Returns this device's [com.airping.app.protocol.LocationFix] text, or null when it has none. */
    var locationProvider: (() -> String?)? = null

    private val seen = LinkedHashSet<String>()

    /** True the first time a key is seen. Bounded so a long event cannot grow it without limit. */
    private fun firstSeen(key: String): Boolean {
        if (!seen.add(key)) return false
        if (seen.size > SEEN_LIMIT) seen.iterator().apply { next(); remove() }
        return true
    }

    /** Floods [body] to every reachable node within [maxHops]. No receipts. */
    suspend fun broadcast(
        body: String,
        maxHops: Int = MeshCodec.DEFAULT_HOPS,
        lifetime: Long = MeshCodec.DEFAULT_LIFETIME_MS,
        priority: MeshPriority = MeshPriority.NORMAL
    ): UUID? = enqueueLocal(MeshType.BROADCAST, MeshCodec.NIL, body, maxHops, lifetime, priority)

    /** Asks [target] for its coordinates. The answer arrives through [onLocationUpdate]. */
    suspend fun requestLocation(
        target: UUID,
        maxHops: Int = MeshCodec.DEFAULT_HOPS,
        lifetime: Long = LOCATION_LIFETIME_MS,
        priority: MeshPriority = MeshPriority.NORMAL
    ): UUID? = enqueueLocal(MeshType.LOCATION_REQUEST, target, "", maxHops, lifetime, priority)

    private suspend fun enqueueLocal(
        type: MeshType, recipient: UUID, body: String, maxHops: Int, lifetime: Long, priority: MeshPriority
    ): UUID? {
        val time = now()
        if (lifetime !in 1..MeshCodec.MAX_LIFETIME_MS) return null
        val packet = MeshPacket(
            type, nextId(), self, recipient, time, time + lifetime,
            maxHops = maxHops, priority = priority, payload = body
        )
        if (MeshCodec.encode(packet) == null) return null
        expire()
        val accepted = store.transaction {
            val available = store.count(QueueKind.LOCAL) < QueueKind.LOCAL.capacity
            if (available) savePacket(packet, QueueKind.LOCAL)
            available
        }
        if (!accepted) counters = counters.copy(capacityDrops = counters.capacityDrops + 1)
        return packet.id.takeIf { accepted }
    }

    private suspend fun receiveBroadcast(neighbor: UUID, packet: MeshPacket): ReceiveResult {
        if (!firstSeen(packet.key)) return ReceiveResult.DUPLICATE
        onBroadcast?.invoke(packet)
        if (packet.hopCount >= packet.maxHops) return ReceiveResult.RECEIVED
        return queueRelay(neighbor, packet)
    }

    private suspend fun receiveLocationRequest(packet: MeshPacket): ReceiveResult {
        if (!firstSeen(packet.key)) return ReceiveResult.DUPLICATE
        if (store.count(QueueKind.LOCAL) >= QueueKind.LOCAL.capacity) return ReceiveResult.QUEUE_FULL
        val time = now()
        // Always answer, so the requester can tell "no fix" from "out of range".
        val reply = MeshPacket(
            MeshType.LOCATION_UPDATE, nextId(), self, packet.sender, time, time + LOCATION_LIFETIME_MS,
            maxHops = packet.maxHops, priority = packet.priority, acknowledgement = packet.id,
            payload = locationProvider?.invoke() ?: LocationFix.UNAVAILABLE
        )
        if (MeshCodec.encode(reply) == null) return ReceiveResult.INVALID
        savePacket(reply, QueueKind.LOCAL)
        return ReceiveResult.RECEIVED
    }

    private suspend fun receiveLocationUpdate(packet: MeshPacket): ReceiveResult {
        // Accept only an answer from the device we asked, to a request still outstanding.
        val key = meshKey(MeshType.LOCATION_REQUEST, self, packet.acknowledgement ?: return ReceiveResult.INVALID, packet.sender)
        val request = store.packet(key) ?: return ReceiveResult.DUPLICATE
        if (request.recipient != packet.sender) return ReceiveResult.INVALID
        store.remove(request.key)
        onLocationUpdate?.invoke(packet)
        return ReceiveResult.DELIVERED
    }

    suspend fun pulse(): List<MeshTransmission> {
        val time = retryTime()
        if (time < nextPulseAt) return emptyList()
        nextPulseAt = time + PULSE_INTERVAL_MS
        expire()
        if (links.isEmpty()) return emptyList()
        val entries = store.pending()
        val keys = entries.mapTo(hashSetOf()) { it.key }
        links.values.forEach { it.keys.retainAll(keys) }
        offeredReceipts.keys.retainAll(keys)
        val byId = links.keys.associateBy(UUID::toString)
        val candidates = buildList {
            for (entry in entries) {
                val attempts = when (entry.kind) {
                    QueueKind.LOCAL, QueueKind.FINAL_ACK -> MAX_ATTEMPTS
                    QueueKind.RELAY_TEXT, QueueKind.RELAY_ACK -> MAX_RELAY_ATTEMPTS
                }
                val direct = byId[entry.recipient]?.takeUnless { it.toString() == entry.ingress }
                // Give a relayed receipt one more retry on its last link to the original sender.
                val directAttempts = if (entry.kind == QueueKind.RELAY_ACK) MAX_DIRECT_RELAY_ACK_ATTEMPTS else attempts
                val directBudget = direct != null && (links.getValue(direct)[entry.key]?.count ?: 0) < directAttempts
                val peers = if (direct != null && directBudget) listOf(direct) else links.keys
                for (peer in peers) {
                    if (peer.toString() == entry.ingress) continue
                    val attempt = links.getValue(peer)[entry.key]
                    val limit = if (peer == direct) directAttempts else attempts
                    if (attempt != null && (attempt.count >= limit || attempt.nextTry > time)) continue
                    add(Candidate(entry, peer, attempt, alternate = direct != null && peer != direct))
                }
            }
        }.sortedWith(
            compareByDescending<Candidate> { it.packet.priority }
                .thenBy { it.packet.kind == QueueKind.LOCAL || it.packet.kind == QueueKind.RELAY_TEXT }
                .thenBy { it.attempt?.count ?: 0 }
                .thenBy { it.packet.createdAt }
                .thenBy { it.packet.key }
                .thenBy { it.peer }
        )
        return candidates.take(BATCH_SIZE).mapNotNull { candidate ->
            val entry = candidate.packet
            val packet = store.packet(entry.key) ?: return@mapNotNull null
            val bytes = MeshCodec.encode(packet.copy(hopCount = packet.hopCount + 1))
                ?: return@mapNotNull null
            val count = (candidate.attempt?.count ?: 0) + 1
            links.getValue(candidate.peer)[entry.key] = Attempt(count, time + (1_000L shl (count - 1)))
            counters = counters.copy(
                offered = counters.offered + 1,
                retries = counters.retries + if (count > 1) 1 else 0,
                alternateOffers = counters.alternateOffers + if (candidate.alternate) 1 else 0
            )
            MeshTransmission(candidate.peer, entry.key, bytes)
        }
    }

    /** Nearby confirmed it accepted the bytes for transfer. Delivery still requires an end ACK. */
    suspend fun accepted(peer: UUID, key: String) {
        if (links[peer]?.containsKey(key) != true) return
        val packet = store.packet(key) ?: return
        if (packet.sender != self) counters = counters.copy(forwarded = counters.forwarded + 1)
        if (packet.sender == self && packet.type == MeshType.ACKNOWLEDGEMENT) {
            offeredReceipts.putIfAbsent(key, retryTime())
        }
        if (packet.type == MeshType.DIRECT_MESSAGE && packet.sender == self) {
            store.advanceDelivery(packet, ChatDelivery.FORWARDED)
        }
    }

    private suspend fun savePacket(packet: MeshPacket, kind: QueueKind, ingress: UUID? = null) {
        store.put(packet, kind, ingress)
        nextExpiry = nextExpiry?.let { minOf(it, packet.expiresAt) }
    }

    private suspend fun expire() {
        val time = now()
        val due = nextExpiry ?: (store.oldestExpiry() ?: Long.MAX_VALUE).also { nextExpiry = it }
        if (time < due) return
        val removed = store.transaction { store.expire(time) }
        nextExpiry = store.oldestExpiry() ?: Long.MAX_VALUE
        if (removed > 0) counters = counters.copy(expired = counters.expired + removed)
    }

    suspend fun diagnostics(): MeshDiagnostics {
        val counts = store.counts()
        val relayAcks = counts[QueueKind.RELAY_ACK] ?: 0
        return counters.copy(
            pending = counts[QueueKind.LOCAL] ?: 0,
            relayQueue = (counts[QueueKind.RELAY_TEXT] ?: 0) + relayAcks,
            acknowledgementQueue = (counts[QueueKind.FINAL_ACK] ?: 0) + relayAcks,
            remoteIdentities = store.knownRemoteIdentities()
        )
    }

    companion object {
        const val MAX_NEIGHBORS = 16
        const val BATCH_SIZE = 12
        const val MAX_ATTEMPTS = 5
        const val MAX_RELAY_ATTEMPTS = 2
        private const val MAX_DIRECT_RELAY_ACK_ATTEMPTS = 3
        const val PULSE_INTERVAL_MS = 1_000L
        private const val RECEIPT_RETENTION_MS = 5_000L
        const val LOCATION_LIFETIME_MS = 60_000L
        private const val SEEN_LIMIT = 1_024
    }
}
