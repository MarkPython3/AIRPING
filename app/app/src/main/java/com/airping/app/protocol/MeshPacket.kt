package com.airping.app.protocol

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.util.UUID

/**
 * BROADCAST (8), LOCATION_REQUEST (9) and LOCATION_UPDATE (5) are extension types. Code 4 stays
 * reserved and rejected. See "Extension types" in docs/PROTOCOL.md.
 */
enum class MeshType(val code: Int) {
    HELLO(1), DIRECT_MESSAGE(2), ACKNOWLEDGEMENT(3),
    LOCATION_UPDATE(5), BROADCAST(8), LOCATION_REQUEST(9)
}
enum class MeshPriority(val code: Int) { NORMAL(0), HIGH(1) }

/** The envelope is platform-neutral. Only a transmitting node increments hopCount. */
data class MeshPacket(
    val type: MeshType,
    val id: UUID,
    val sender: UUID,
    val recipient: UUID,
    val createdAt: Long,
    val expiresAt: Long,
    val hopCount: Int = 0,
    val maxHops: Int = 0,
    val priority: MeshPriority = MeshPriority.NORMAL,
    val acknowledgement: UUID? = null,
    val payload: String = ""
) {
    val key: String get() = meshKey(type, sender, id, recipient)
}

internal fun meshKey(type: MeshType, sender: UUID, id: UUID, recipient: UUID): String =
    if (type == MeshType.ACKNOWLEDGEMENT) "${type.code}:$sender:$id:$recipient"
    else "${type.code}:$sender:$id"

object MeshCodec {
    const val VERSION = 2
    const val SERVICE_ID = "com.airping.app.offline.v2"
    const val HEADER_BYTES = 87
    const val MAX_PACKET_BYTES = HEADER_BYTES + MessageCodec.MAX_TEXT_BYTES
    const val MAX_HOPS = 8
    const val DEFAULT_HOPS = 4
    const val DEFAULT_LIFETIME_MS = 15 * 60_000L
    const val MAX_LIFETIME_MS = 60 * 60_000L
    private const val CLOCK_SKEW_MS = 5 * 60_000L
    private const val LAST_TIMESTAMP = 253402300799999L
    val NIL: UUID = UUID(0, 0)

    fun isCurrent(packet: MeshPacket, now: Long): Boolean =
        packet.createdAt <= now + CLOCK_SKEW_MS && packet.expiresAt > now

    fun encode(packet: MeshPacket): ByteArray? {
        if (packet.payload.length > MessageCodec.MAX_TEXT_BYTES || !valid(packet)) return null
        val body = try {
            Charsets.UTF_8.newEncoder().encode(CharBuffer.wrap(packet.payload))
        } catch (_: CharacterCodingException) {
            return null
        }
        if (body.remaining() > MessageCodec.MAX_TEXT_BYTES) return null
        return ByteBuffer.allocate(HEADER_BYTES + body.remaining()).apply {
            put(VERSION.toByte())
            putUuid(packet.id)
            putUuid(packet.sender)
            putUuid(packet.recipient)
            putLong(packet.createdAt)
            putLong(packet.expiresAt)
            put(packet.type.code.toByte())
            put(packet.hopCount.toByte())
            put(packet.maxHops.toByte())
            put(packet.priority.code.toByte())
            putUuid(packet.acknowledgement ?: NIL)
            putShort(body.remaining().toShort())
            put(body)
        }.array()
    }

    internal fun isHello(bytes: ByteArray): Boolean =
        bytes.size in HEADER_BYTES..MAX_PACKET_BYTES && bytes[0].toInt() == VERSION &&
            bytes[65].toInt() == MeshType.HELLO.code

    fun decode(bytes: ByteArray): MeshPacket? {
        if (bytes.size !in HEADER_BYTES..MAX_PACKET_BYTES) return null
        val buffer = ByteBuffer.wrap(bytes)
        if (buffer.get().toInt() != VERSION) return null
        val id = buffer.readUuid()
        val sender = buffer.readUuid()
        val recipient = buffer.readUuid()
        val created = buffer.long
        val expires = buffer.long
        val code = buffer.get().toInt()
        val type = MeshType.entries.firstOrNull { it.code == code } ?: return null
        val hops = buffer.get().toInt()
        val maxHops = buffer.get().toInt()
        val priorityCode = buffer.get().toInt()
        val priority = MeshPriority.entries.firstOrNull { it.code == priorityCode } ?: return null
        val reference = buffer.readUuid().takeUnless { it == NIL }
        if (buffer.short.toInt() != buffer.remaining()) return null
        val payload = try {
            Charsets.UTF_8.newDecoder().decode(buffer).toString()
        } catch (_: CharacterCodingException) {
            return null
        }
        return MeshPacket(type, id, sender, recipient, created, expires, hops, maxHops, priority, reference, payload)
            .takeIf(::valid)
    }

    private fun valid(packet: MeshPacket): Boolean {
        if (packet.id == NIL || packet.sender == NIL || packet.sender == packet.recipient ||
            packet.createdAt !in 1..LAST_TIMESTAMP || packet.expiresAt !in packet.createdAt..LAST_TIMESTAMP ||
            packet.expiresAt - packet.createdAt !in 1..MAX_LIFETIME_MS
        ) return false
        if (packet.type == MeshType.HELLO) {
            return packet.recipient == NIL && packet.hopCount == 0 && packet.maxHops == 0 &&
                packet.priority == MeshPriority.NORMAL && packet.acknowledgement == null &&
                MessageCodec.validName(packet.payload)
        }
        if (packet.type == MeshType.BROADCAST) {
            // No single recipient: every node floods it once within the hop budget.
            return packet.recipient == NIL && packet.maxHops in 1..MAX_HOPS &&
                packet.hopCount in 0..packet.maxHops && packet.acknowledgement == null &&
                packet.payload.isNotBlank()
        }
        if (packet.recipient == NIL || packet.maxHops !in 1..MAX_HOPS ||
            packet.hopCount !in 0..packet.maxHops
        ) return false
        // The reply to a request names the request in the acknowledgement field.
        if (packet.type == MeshType.LOCATION_REQUEST) {
            return packet.acknowledgement == null && packet.payload.isEmpty()
        }
        if (packet.type == MeshType.LOCATION_UPDATE) {
            return packet.acknowledgement != null && packet.payload.isNotBlank()
        }
        return if (packet.type == MeshType.DIRECT_MESSAGE) {
            packet.acknowledgement == null && packet.payload.isNotBlank()
        } else {
            packet.acknowledgement == packet.id && packet.payload.isEmpty()
        }
    }

    private fun ByteBuffer.putUuid(id: UUID) {
        putLong(id.mostSignificantBits)
        putLong(id.leastSignificantBits)
    }

    private fun ByteBuffer.readUuid() = UUID(long, long)
}
