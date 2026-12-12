
package com.airping.app.protocol

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.util.UUID

enum class MessageType(val wireCode: Int) { HELLO(1), TEXT(2), ACK(3) }

data class WireMessage(
    val protocolVersion: Int,
    val messageId: UUID,
    val senderId: UUID,
    val recipientId: UUID,
    val timestamp: Long,
    val messageType: MessageType,
    val payload: String,
    val hopLimit: Int
) {
    companion object {
        const val VERSION = 1
        val UNKNOWN_RECIPIENT = UUID(0, 0)
    }
}

object MessageCodec {
    const val MAX_TEXT_BYTES = 4096
    private const val HEADER_BYTES = 61
    const val MAX_PACKET_BYTES = HEADER_BYTES + MAX_TEXT_BYTES

    fun encode(message: WireMessage): ByteArray? {
        if (message.payload.length > MAX_TEXT_BYTES) return null
        val payload = utf8(message.payload) ?: return null
        if (!isValid(message, payload.size)) return null
        return ByteBuffer.allocate(HEADER_BYTES + payload.size).apply {
            put(message.protocolVersion.toByte())
            putUuid(message.messageId)
            putUuid(message.senderId)
            putUuid(message.recipientId)
            putLong(message.timestamp)
            put(message.messageType.wireCode.toByte())
            put(message.hopLimit.toByte())
            putShort(payload.size.toShort())
            put(payload)
        }.array()
    }

    fun decode(bytes: ByteArray): WireMessage? {
        if (bytes.size !in HEADER_BYTES..MAX_PACKET_BYTES) return null
        val buffer = ByteBuffer.wrap(bytes)
        val version = buffer.get().toInt()
        val messageId = buffer.readUuid()
        val senderId = buffer.readUuid()
        val recipientId = buffer.readUuid()
        val timestamp = buffer.long
        val typeCode = buffer.get().toInt()
        val type = MessageType.entries.firstOrNull { it.wireCode == typeCode } ?: return null
        val hops = buffer.get().toInt()
        val length = buffer.short.toInt()
        if (length != buffer.remaining()) return null
        val payload = try {
            Charsets.UTF_8.newDecoder().decode(buffer).toString()
        } catch (_: CharacterCodingException) {
            return null
        }
        val message = WireMessage(version, messageId, senderId, recipientId, timestamp, type, payload, hops)
        return message.takeIf { isValid(it, length) }
    }

    fun validName(name: String): Boolean =
        name.length in 1..32 && name == name.trim() && utf8(name) != null &&
            name.none {
                it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() ||
                    it == '\u2028' || it == '\u2029'
            }

    fun validText(text: String): Boolean =
        text.length <= MAX_TEXT_BYTES && text.isNotBlank() &&
            (utf8(text)?.size ?: Int.MAX_VALUE) <= MAX_TEXT_BYTES

    fun parseId(value: String): UUID? {
        if (value.length != 36) return null
        return try {
            UUID.fromString(value).takeIf { it.toString() == value && it != WireMessage.UNKNOWN_RECIPIENT }
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun isValid(message: WireMessage, length: Int): Boolean {
        val unknown = WireMessage.UNKNOWN_RECIPIENT
        if (message.protocolVersion != WireMessage.VERSION || message.hopLimit != 0 ||
            message.timestamp !in 1..253402300799999L || message.senderId == unknown ||
            message.messageId == unknown || message.senderId == message.recipientId
        ) return false
        return when (message.messageType) {
            MessageType.HELLO -> message.recipientId == unknown && validName(message.payload)
            MessageType.TEXT -> message.recipientId != unknown &&
                length in 1..MAX_TEXT_BYTES && message.payload.isNotBlank()
            MessageType.ACK -> message.recipientId != unknown && parseId(message.payload) != null
        }
    }

    private fun utf8(value: String): ByteArray? = try {
        val buffer = Charsets.UTF_8.newEncoder().encode(CharBuffer.wrap(value))
        ByteArray(buffer.remaining()).also { buffer.get(it) }
    } catch (_: CharacterCodingException) {
        null
    }

    private fun ByteBuffer.putUuid(id: UUID) {
        putLong(id.mostSignificantBits)
        putLong(id.leastSignificantBits)
    }

    private fun ByteBuffer.readUuid() = UUID(long, long)
}
