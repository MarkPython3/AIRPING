package com.airping.app.network

import com.airping.app.sos.SosDemo
import com.airping.app.data.MessageRepository
import com.airping.app.data.UserIdentity
import com.airping.app.diagnostics.logLine
import com.airping.app.mesh.MeshRouter
import com.airping.app.mesh.MeshStore
import com.airping.app.mesh.ReceiveResult
import com.airping.app.protocol.Ext
import com.airping.app.protocol.LocationFix
import com.airping.app.protocol.MeshCodec
import com.airping.app.protocol.MeshPacket
import com.airping.app.protocol.MeshType
import com.airping.app.protocol.MessageCodec
import com.airping.app.transport.Operation
import com.airping.app.transport.PeerTransport
import com.airping.app.transport.TransportEvent
import com.airping.app.transport.nearbyStatusMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

/** Serializes decisions about endpoints, verified identities and Room writes. */
class NetworkController(
    private val transport: PeerTransport,
    private val messages: MessageRepository,
    private val meshStore: MeshStore,
    private val scope: CoroutineScope,
    private val log: ((String) -> Unit)? = null,
    private val monotonicTime: () -> Long = android.os.SystemClock::elapsedRealtime,
    private val limits: NeighborLimits = NeighborLimits(),
    jitter: (Long) -> Long = { Random.nextLong(it + 1) },
    private val receiveSos: suspend (MeshPacket) -> ReceiveResult = { ReceiveResult.INVALID },
    /** Location, group and meeting hooks. See [ExtensionHooks]. */
    private val hooks: ExtensionHooks = ExtensionHooks()
) {
    private val queue = Channel<suspend () -> Unit>(128)
    private val candidates = PeerCandidates(monotonicTime, jitter)
    private val connectedAt = mutableMapOf<String, Long>()
    private val links = linkedMapOf<String, PeerLink>()
    private val linkTimers = mutableMapOf<String, Job>()
    private val droppedCallbacks = AtomicLong()
    private val earlyHellos = mutableMapOf<String, MeshPacket>()
    private var mesh: MeshRouter? = null
    private var discoveryPaused = false
    private var rescanNeeded = false
    private var startupRetries = 0
    private var startupRetry: Job? = null
    private var meshTick: Job? = null
    private var profile: UserIdentity? = null
    private var activeProfile: UserIdentity? = null
    private var generation = 0
    private var nextEvent = 0L
    private var snapshot = NetworkState()
    private val mutableState = MutableStateFlow(snapshot)
    val state = mutableState.asStateFlow()

    init {
        scope.launch {
            for (action in queue) execute(action)
        }
    }

    suspend fun configure(identity: UserIdentity?, enabled: Boolean, restart: Boolean = false) = queue.send {
        if (profile?.deviceId != identity?.deviceId) {
            stopSession()
            mesh = identity?.let {
                MeshRouter(it.deviceId, meshStore, System::currentTimeMillis, monotonicTime, receiveSos = receiveSos)
                    .also(::wireExtensions)
            }
        }
        profile = identity
        val desired = identity?.takeIf { enabled && it.username.isNotEmpty() }
        if (desired != activeProfile || (restart && desired != null)) {
            trace("configure", "enabled" to enabled, "start" to (desired != null), "restart" to restart)
            startupRetries = 0
            stopSession()
            desired?.let(::startSession)
        }
        pulse()
    }

    fun request(endpointId: String) = submit { requestCandidate(endpointId, suggested = false) }

    fun requestNext() = submit {
        if (hasOutgoingSlot()) {
            candidates.select(links.keys)?.let { requestCandidate(it, suggested = true) }
        }
    }

    private fun autoDial() {
        if (!hasOutgoingSlot()) return
        val connected = links.values.map { it.name }.toSet()
        val nearby = candidates.visible(links.keys, slotAvailable = true).filter { it.canConnect }
        // Only one side of a pair dials: the phone whose name sorts first (the organizer always
        // dials). Both dialing at once is what fails with Nearby 8012. The other side just accepts.
        val me = activeProfile?.username ?: return
        val mine = SosDemo.isAdmin(me)
        val pick = nearby.filter { it.name !in connected && (mine || (!SosDemo.isAdmin(it.name) && me < it.name)) }
            .let { list -> list.firstOrNull { SosDemo.isAdmin(it.name) } ?: list.firstOrNull() }
            ?: return
        requestCandidate(pick.endpointId, suggested = true)
    }

    private fun hasOutgoingSlot(): Boolean =
        activeProfile != null && snapshot.discovery == RadioStatus.ACTIVE &&
            limits.canDial(links.size, links.values.count { !it.incoming && it.phase != LinkPhase.CONNECTED })

    private fun requestCandidate(endpointId: String, suggested: Boolean) {
        val name = candidates.name(endpointId)
        if (!hasOutgoingSlot() || endpointId in links || name == null || !candidates.canConnect(endpointId)) {
            trace("connection_request_ignored", "endpoint" to endpointId, "cooldown" to candidates.coolingDown(endpointId))
            return
        }
        candidates.requested(endpointId)
        trace("connection_requested", "endpoint" to endpointId, "suggested" to suggested, "occupied" to links.size)
        links[endpointId] = PeerLink(endpointId, name, LinkPhase.REQUESTING)
        scheduleLinkTimeout(endpointId)
        // Stop scanning first. A scan running during connection setup can fail it with 8007.
        syncDiscovery()
        transport.request(endpointId)
        event("Outgoing connection requested")
    }

    fun decide(endpointId: String, accept: Boolean) = submit {
        val link = links[endpointId]?.takeIf { it.phase == LinkPhase.VERIFY } ?: return@submit
        trace("verification_decision", "endpoint" to endpointId, "accept" to accept)
        if (accept) {
            links[endpointId] = link.copy(phase = LinkPhase.CONNECTING, digits = null)
            scheduleLinkTimeout(endpointId)
            transport.accept(endpointId)
            event("Local verification accepted")
        } else {
            candidates.failed(endpointId)
            removeLink(endpointId)
            transport.reject(endpointId)
            event("Local verification declined")
        }
    }

    fun disconnect(endpointId: String) = submit {
        val link = links[endpointId] ?: return@submit
        if (link.phase != LinkPhase.CONNECTED) return@submit
        transport.disconnect(endpointId)
        removeLink(endpointId)
        rescanNeeded = true
        event("Peer disconnected locally")
    }

    fun send(peerId: String, body: String) = submit {
        val recipient = MessageCodec.parseId(peerId) ?: return@submit
        val router = mesh ?: return@submit
        if (router.enqueue(recipient, body) == null) {
            problem("Message could not be queued. Check the recipient, message or queue capacity.")
        }
        refreshMesh()
    }

    // ─── Location, group chat and meeting (additive; see MeshExtensions) ────────

    private val mutableFeatures = MutableSharedFlow<MeshFeatureEvent>(extraBufferCapacity = 256)

    /** Everything the extension traffic delivers. See [MeshFeatureEvent]. */
    val featureEvents = mutableFeatures.asSharedFlow()

    /** Floods [body] to every device within reach. */
    fun broadcast(body: String) = submit {
        mesh?.extensions?.broadcast(body) ?: return@submit
        refreshMesh()
    }

    /** Asks [peerId] for its coordinates. The answer arrives as [MeshFeatureEvent.Location]. */
    fun requestLocation(peerId: String) = submit {
        val target = MessageCodec.parseId(peerId) ?: return@submit
        mesh?.extensions?.requestLocation(target) ?: return@submit
        refreshMesh()
    }

    /** Group and meeting traffic. [id] lets one group message keep the same id for every member. */
    fun sendExtension(kind: Ext, recipient: UUID, body: String, id: UUID = UUID.randomUUID()) = submit {
        val extensions = mesh?.extensions ?: return@submit
        if (extensions.send(kind, recipient, body, id = id) == null) {
            // The send queue holds 64 packets and a group message takes one per member.
            problem("A group or meeting message could not be queued. Wait a moment and try again.")
            return@submit
        }
        refreshMesh()
    }

    private fun wireExtensions(router: MeshRouter) {
        val ext = router.extensions
        ext.locationProvider = hooks.locationProvider
        ext.onBroadcast = { packet ->
            mutableFeatures.tryEmit(
                MeshFeatureEvent.Broadcast(packet.sender, packet.id, Ext.body(packet), packet.createdAt, packet.hopCount)
            )
        }
        ext.onLocationUpdate = { packet ->
            mutableFeatures.tryEmit(
                MeshFeatureEvent.Location(packet.sender, packet.acknowledgement ?: packet.id, LocationFix.parse(Ext.body(packet)))
            )
        }
        ext.onApp = { kind, packet -> mutableFeatures.tryEmit(MeshFeatureEvent.App(kind, packet)) }
    }

    fun close() {
        queue.close()
        transport.stop()
    }

    private fun submit(action: suspend () -> Unit): Boolean = queue.trySend(action).isSuccess

    private suspend fun execute(action: suspend () -> Unit) {
        try {
            action()
            syncDiscovery()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            problem("Local operation failed (${error.javaClass.simpleName})")
        } finally {
            mutableState.value = snapshot.copy(
                // A phone we're already linked to can also be discovered under another endpoint id;
                // don't list it twice.
                nearby = links.values.map { it.name }.toSet().let { linked ->
                    candidates.visible(links.keys, hasOutgoingSlot()).filter { it.name !in linked }
                },
                links = links.values.toList(),
                linkLimit = limits.total,
                coolingCandidates = candidates.coolingCount(),
                droppedCallbacks = droppedCallbacks.get()
            )
        }
    }

    private fun startSession(identity: UserIdentity) {
        val session = ++generation
        activeProfile = identity
        trace("session_start", "generation" to session)
        snapshot = snapshot.copy(
            advertising = RadioStatus.STARTING, discovery = RadioStatus.STARTING, lastError = null
        )
        transport.start(identity.username) { callback ->
            val action: suspend () -> Unit = { if (session == generation) onTransport(callback) }
            if (!submit(action)) {
                droppedCallbacks.incrementAndGet()
                trace("event_dropped", "kind" to callback.javaClass.simpleName, "reason" to "queue_full")
            }
        }
        meshTick = scope.launch {
            while (true) {
                delay(MeshRouter.PULSE_INTERVAL_MS)
                queue.send { if (session == generation) pulse() }
            }
        }
        // Demo: join the mesh by yourself. Every couple of seconds dial a phone nearby, the
        // organizer (Festival HQ) first. The random spacing keeps two phones from dialing each
        // other at the same instant; failed attempts back off through the candidate cooldown.
        scope.launch {
            while (activeProfile != null && session == generation) {
                delay(1_500L + Random.nextLong(3_000L))
                queue.send { if (session == generation) autoDial() }
            }
        }
    }

    private fun stopSession() {
        if (activeProfile == null) return
        ++generation
        activeProfile = null
        trace("session_stop", "links" to links.size)
        startupRetry?.cancel()
        startupRetry = null
        discoveryPaused = false
        rescanNeeded = false
        meshTick?.cancel()
        meshTick = null
        mesh?.clearLinks()
        transport.stop()
        candidates.reset()
        connectedAt.clear()
        links.clear()
        earlyHellos.clear()
        linkTimers.values.forEach { it.cancel() }
        linkTimers.clear()
        snapshot = snapshot.copy(advertising = RadioStatus.OFF, discovery = RadioStatus.OFF)
        event("Nearby session stopped")
    }

    private suspend fun pulse() {
        val router = mesh ?: return
        for (frame in router.pulse()) {
            val endpoint = links.values.firstOrNull {
                it.phase == LinkPhase.CONNECTED && it.peerId == frame.peer.toString()
            }?.endpointId ?: continue
            transport.send(endpoint, frame.bytes, frame.key)
        }
        refreshMesh()
    }

    private suspend fun refreshMesh() {
        mesh?.let { snapshot = snapshot.copy(mesh = it.diagnostics()) }
    }

    private suspend fun onTransport(callback: TransportEvent) {
        when (callback) {
            is TransportEvent.Started -> {
                if (callback.operation == Operation.ADVERTISE) {
                    snapshot = snapshot.copy(advertising = RadioStatus.ACTIVE)
                    event("Advertising started")
                } else if (!discoveryPaused) {
                    snapshot = snapshot.copy(discovery = RadioStatus.ACTIVE)
                    event("Discovery started")
                }
                trace("started", "op" to callback.operation)
                if (snapshot.advertising == RadioStatus.ACTIVE && snapshot.discovery == RadioStatus.ACTIVE) {
                    startupRetries = 0
                    startupRetry?.cancel()
                    startupRetry = null
                }
            }
            is TransportEvent.Found -> {
                val name = callback.name.takeIf(MessageCodec::validName)
                trace("endpoint_found", "endpoint" to callback.endpointId, "validName" to (name != null))
                if (name == null) return
                if (discoveryPaused) return
                if (candidates.found(callback.endpointId, name, links.keys)) event("Endpoint discovered")
            }
            is TransportEvent.Lost -> {
                trace("endpoint_lost", "endpoint" to callback.endpointId)
                if (candidates.lost(callback.endpointId)) event("Endpoint lost")
            }
            is TransportEvent.Verification -> verify(callback)
            is TransportEvent.ConnectionResult -> connect(callback)
            is TransportEvent.Disconnected -> {
                trace("disconnected", "endpoint" to callback.endpointId, "phase" to links[callback.endpointId]?.phase)
                if (links.containsKey(callback.endpointId)) {
                    removeLink(callback.endpointId)
                    event("Peer disconnected")
                    rescanNeeded = true
                }
                candidates.lost(callback.endpointId)
            }
            is TransportEvent.Packet -> receive(callback)
            is TransportEvent.SendAccepted -> {
                val peer = links[callback.endpointId]?.peerId?.let(MessageCodec::parseId)
                trace("payload_enqueued", "endpoint" to callback.endpointId, "key" to callback.messageId)
                if (peer != null) {
                    mesh?.accepted(peer, callback.messageId)
                    snapshot = snapshot.copy(sent = snapshot.sent + 1)
                }
            }
            is TransportEvent.Transfer -> event("Nearby payload transfer status ${callback.status}")
            is TransportEvent.Failure -> failure(callback)
        }
    }

    private fun verify(request: TransportEvent.Verification) {
        val endpoint = request.endpointId
        val previous = links[endpoint]
        trace(
            "connection_initiated", "endpoint" to endpoint, "incoming" to request.incoming,
            "phase" to previous?.phase
        )
        if (previous != null && previous.phase != LinkPhase.REQUESTING) return
        if (!MessageCodec.validName(request.name) || !request.digits.matches(VERIFICATION_DIGITS) ||
            (!request.incoming && previous == null) || (links.size >= limits.total && previous == null)
        ) {
            transport.reject(endpoint)
            problem("An invalid or unsolicited verification request was rejected")
            return
        }
        links[endpoint] = PeerLink(
            endpoint, request.name, LinkPhase.VERIFY,
            digits = request.digits, incoming = request.incoming
        )
        scheduleLinkTimeout(endpoint)
        event(if (request.incoming) "Incoming verification requested" else "Peer verification requested")
        // Demo: no code comparison, accept straight away (same path as the "Codes match" button).
        links[endpoint] = links.getValue(endpoint).copy(phase = LinkPhase.CONNECTING, digits = null)
        transport.accept(endpoint)
        event("Local verification accepted")
    }

    private suspend fun connect(result: TransportEvent.ConnectionResult) {
        val endpoint = result.endpointId
        val link = links[endpoint]
        trace(
            "connection_result", "endpoint" to endpoint, "success" to result.success,
            "status" to nearbyStatusMessage(result.status), "phase" to link?.phase
        )
        if (!result.success) {
            if (link == null || link.phase == LinkPhase.CONNECTED || link.phase == LinkPhase.IDENTIFYING) return
            candidates.failed(endpoint)
            candidates.lost(endpoint)
            rescanNeeded = true
            removeLink(endpoint)
            snapshot = snapshot.copy(connectionFailures = snapshot.connectionFailures + 1)
            problem("Connection ended with ${nearbyStatusMessage(result.status)}")
            return
        }
        if (link?.phase == LinkPhase.IDENTIFYING || link?.phase == LinkPhase.CONNECTED) return
        if (link?.phase != LinkPhase.CONNECTING) {
            transport.disconnect(endpoint)
            removeLink(endpoint)
            problem("Connection closed without local verification")
            return
        }
        val me = activeProfile ?: return
        links[endpoint] = link.copy(phase = LinkPhase.IDENTIFYING)
        scheduleLinkTimeout(endpoint)
        val time = System.currentTimeMillis()
        val hello = MeshPacket(
            MeshType.HELLO, UUID.randomUUID(), me.deviceId, MeshCodec.NIL, time, time + 60_000,
            payload = me.username
        )
        trace("connection_accepted_by_both", "endpoint" to endpoint)
        MeshCodec.encode(hello)?.let {
            trace("payload_sent", "type" to "HELLO", "msg" to hello.id, "bytes" to it.size, "endpoint" to endpoint)
            transport.send(endpoint, it)
        }
        event("Nearby link verified. Exchanging device identities")
        earlyHellos.remove(endpoint)?.let { identify(links.getValue(endpoint), it) }
    }

    private suspend fun receive(packet: TransportEvent.Packet) {
        val link = links[packet.endpointId]
        val local = activeProfile ?: return
        if (link == null || link.phase !in listOf(LinkPhase.CONNECTING, LinkPhase.IDENTIFYING, LinkPhase.CONNECTED)) {
            trace(
                "payload_ignored", "endpoint" to packet.endpointId, "bytes" to packet.bytes?.size,
                "phase" to link?.phase
            )
            return
        }
        val bytes = packet.bytes
        val decoded = bytes?.let(MeshCodec::decode)
        trace(
            "payload_received", "endpoint" to packet.endpointId, "bytes" to bytes?.size,
            "type" to decoded?.type, "msg" to decoded?.id, "hops" to decoded?.hopCount,
            "decoded" to (decoded != null)
        )
        if (decoded?.type == MeshType.HELLO && decoded.sender != local.deviceId &&
            MeshCodec.isCurrent(decoded, System.currentTimeMillis())
        ) {
            if (link.phase == LinkPhase.CONNECTING) earlyHellos.putIfAbsent(link.endpointId, decoded)
            else identify(link, decoded)
            return
        }
        if (link.phase != LinkPhase.CONNECTED) return
        val peer = link.peerId?.let(MessageCodec::parseId) ?: return
        val result = mesh?.receiveDecoded(peer, decoded)
        trace("mesh_result", "msg" to decoded?.id, "type" to decoded?.type, "result" to result)
        if (decoded?.type?.isSos == true) return
        if (decoded?.type == MeshType.EXTENSION) return
        if (result == ReceiveResult.DELIVERED) event("Final recipient acknowledged stored text")
        if (result == ReceiveResult.RECEIVED) event("Text received and stored")
    }

    private suspend fun identify(link: PeerLink, hello: MeshPacket) {
        val peerId = hello.sender.toString()
        if (link.phase == LinkPhase.CONNECTED && peerId == link.peerId && hello.payload == link.name) return
        trace(
            "identity_received", "endpoint" to link.endpointId, "peer" to peerId.take(8),
            "nameMatches" to (hello.payload == link.name), "phase" to link.phase
        )
        if (link.phase != LinkPhase.IDENTIFYING || hello.payload != link.name ||
            !MeshCodec.isCurrent(hello, System.currentTimeMillis()) ||
            links.values.any { it.endpointId != link.endpointId && it.peerId == peerId }
        ) {
            transport.disconnect(link.endpointId)
            removeLink(link.endpointId)
            problem("Peer identity did not match the verified link or was already connected")
            return
        }
        messages.savePeer(peerId, hello.payload)
        links[link.endpointId] = link.copy(phase = LinkPhase.CONNECTED, peerId = peerId)
        connectedAt[link.endpointId] = monotonicTime()
        linkTimers.remove(link.endpointId)?.cancel()
        mesh?.connect(hello.sender)
        event("Verified peer connected")
    }

    private fun failure(failure: TransportEvent.Failure) {
        val endpoint = failure.endpointId
        trace(
            "nearby_failure", "op" to failure.operation, "endpoint" to endpoint,
            "key" to failure.messageId, "reason" to failure.reason
        )
        if (failure.operation == Operation.REQUEST) {
            val phase = endpoint?.let { links[it]?.phase } ?: return
            if (phase != LinkPhase.REQUESTING) {
                // Both phones asked at once. Nearby kept the peer's request, which is already
                // being verified, so this is not an error for the user.
                event("Duplicate outgoing request dropped in favour of the peer's request")
                return
            }
            // The endpoint ID is dead or the radio was busy. Offer a fresh list.
            endpoint?.let {
                candidates.failed(it)
                candidates.lost(it)
            }
            rescanNeeded = true
        }
        if (failure.operation == Operation.ADVERTISE || failure.operation == Operation.DISCOVER) {
            scheduleStartupRetry(failure)
        }
        if (failure.operation == Operation.REQUEST || failure.operation == Operation.ACCEPT ||
            failure.operation == Operation.DISCONNECT
        ) snapshot = snapshot.copy(connectionFailures = snapshot.connectionFailures + 1)
        when (failure.operation) {
            Operation.ADVERTISE -> snapshot = snapshot.copy(advertising = RadioStatus.ERROR)
            Operation.DISCOVER -> {
                discoveryPaused = false
                snapshot = snapshot.copy(discovery = RadioStatus.ERROR)
            }
            Operation.REQUEST -> {
                if (endpoint != null && links[endpoint]?.phase == LinkPhase.REQUESTING) removeLink(endpoint)
            }
            Operation.ACCEPT -> if (endpoint != null && links[endpoint]?.phase == LinkPhase.CONNECTING) {
                candidates.failed(endpoint)
                transport.disconnect(endpoint)
                removeLink(endpoint)
            }
            Operation.SEND -> {
                if (endpoint != null && links[endpoint]?.phase == LinkPhase.IDENTIFYING) {
                    candidates.failed(endpoint)
                    transport.disconnect(endpoint)
                    removeLink(endpoint)
                }
            }
            else -> Unit
        }
        problem("${failure.operation.name.lowercase().replaceFirstChar { it.uppercase() }}: ${failure.reason}")
    }

    private fun scheduleLinkTimeout(endpointId: String) {
        linkTimers.remove(endpointId)?.cancel()
        val expected = links[endpointId]
        linkTimers[endpointId] = scope.launch {
            delay(45_000)
            queue.send timeout@{
                val link = links[endpointId]
                if (link == null || link !== expected) return@timeout
                trace("link_timeout", "endpoint" to endpointId, "phase" to link.phase)
                rescanNeeded = true
                candidates.failed(endpointId)
                if (link.phase == LinkPhase.VERIFY) transport.reject(endpointId)
                else transport.disconnect(endpointId)
                removeLink(endpointId)
                snapshot = snapshot.copy(connectionFailures = snapshot.connectionFailures + 1)
                problem("Connection verification or identity exchange timed out")
            }
        }
    }

    private fun removeLink(endpointId: String) {
        linkTimers.remove(endpointId)?.cancel()
        earlyHellos.remove(endpointId)
        connectedAt.remove(endpointId)?.let { candidates.closed(endpointId, monotonicTime() - it) }
        links.remove(endpointId)?.peerId?.let(MessageCodec::parseId)?.let { mesh?.disconnect(it) }
    }

    /**
     * Scanning competes with connection setup for the same radio, so it is stopped while a link
     * is being set up. A fresh scan starts once pairing settles or after a link closes, because
     * Nearby does not report an endpoint again otherwise.
     */
    private fun syncDiscovery() {
        if (activeProfile == null || snapshot.discovery == RadioStatus.ERROR ||
            snapshot.discovery == RadioStatus.OFF
        ) return
        val pairing = links.values.any { it.phase != LinkPhase.CONNECTED }
        if (pairing) {
            if (!discoveryPaused) {
                discoveryPaused = true
                snapshot = snapshot.copy(discovery = RadioStatus.PAUSED)
                transport.pauseDiscovery()
            }
        } else if (discoveryPaused || rescanNeeded) {
            restartScan()
        }
    }

    private fun restartScan() {
        discoveryPaused = false
        rescanNeeded = false
        candidates.clearSightings()
        snapshot = snapshot.copy(discovery = RadioStatus.STARTING)
        transport.restartDiscovery()
    }

    /** Radio errors at startup are often brief, so the session is retried a few times. */
    private fun scheduleStartupRetry(failure: TransportEvent.Failure) {
        if (failure.status == null || failure.status in PERMANENT_STARTUP_STATUSES) return
        if (startupRetry?.isActive == true || startupRetries >= MAX_STARTUP_RETRIES) return
        val current = activeProfile ?: return
        val attempt = ++startupRetries
        val session = generation
        trace("startup_retry_scheduled", "attempt" to attempt, "op" to failure.operation)
        startupRetry = scope.launch {
            delay(1_500L * attempt)
            queue.send {
                if (session != generation) return@send
                val failedState = if (failure.operation == Operation.ADVERTISE) snapshot.advertising else snapshot.discovery
                if (failedState != RadioStatus.ERROR) return@send
                if (links.isNotEmpty()) {
                    if (failure.operation == Operation.DISCOVER) {
                        event("Retrying discovery while preserving links")
                        if (links.values.any { it.phase != LinkPhase.CONNECTED }) {
                            discoveryPaused = true
                            rescanNeeded = true
                            snapshot = snapshot.copy(discovery = RadioStatus.PAUSED)
                        } else {
                            restartScan()
                        }
                    }
                } else {
                    event("Retrying Nearby startup ($attempt of $MAX_STARTUP_RETRIES)")
                    stopSession()
                    startSession(current)
                }
            }
        }
    }

    private fun trace(name: String, vararg fields: Pair<String, Any?>) = log?.invoke(logLine(name, *fields))

    private fun event(description: String) {
        val item = NetworkEvent(++nextEvent, System.currentTimeMillis(), description)
        snapshot = snapshot.copy(events = listOf(item) + snapshot.events.take(79))
    }

    private fun problem(description: String) {
        snapshot = snapshot.copy(lastError = description)
        trace("error", "text" to description)
        event(description)
    }

    private companion object {
        val VERIFICATION_DIGITS = Regex("[0-9]{4,8}")
        const val MAX_STARTUP_RETRIES = 3
        // 8032–8038 and 8025–8031 are missing permissions or settings. Retrying cannot fix those.
        val PERMANENT_STARTUP_STATUSES = 8025..8039
    }
}
