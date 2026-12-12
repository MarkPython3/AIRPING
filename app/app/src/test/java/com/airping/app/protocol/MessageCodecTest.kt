package com.airping.app.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.UUID

class MessageCodecTest {
    private val sender = UUID.fromString("00776655-4433-2211-8899-aabbccddeeff")
    private val recipient = UUID.fromString("11223344-5566-7788-9911-aabbccddeeff")
    private val original = WireMessage(
        WireMessage.VERSION, UUID.fromString("db93d83b-6e63-47fb-8504-901fc089b66f"),
        sender, recipient, 1_767_225_600_000L, MessageType.TEXT, "Salut 🎧 — مرحبا", 0
    )

    @Test
    fun preservesExactUtf8TextAndMetadata() {
        assertEquals(original, MessageCodec.decode(requireNotNull(MessageCodec.encode(original))))
    }

    @Test
    fun validatesTheUtf8LimitRatherThanCharacterCount() {
        val maximum = original.copy(payload = "😀".repeat(1024))
        assertEquals(maximum, MessageCodec.decode(requireNotNull(MessageCodec.encode(maximum))))
        assertNull(MessageCodec.encode(maximum.copy(payload = maximum.payload + "x")))
        assertFalse(MessageCodec.validText("😀".repeat(1025)))
    }

    @Test
    fun rejectsTruncatedTrailingAndMalformedBytes() {
        val bytes = requireNotNull(MessageCodec.encode(original))
        assertNull(MessageCodec.decode(bytes.copyOf(20)))
        assertNull(MessageCodec.decode(bytes.copyOf(bytes.size - 1)))
        assertNull(MessageCodec.decode(bytes + 0.toByte()))
        assertNull(MessageCodec.decode(bytes.copyOf().apply { set(lastIndex, 0xFF.toByte()) }))
    }

    @Test
    fun rejectsUnrecognizedVersionAndTypeOrNonzeroHopLimit() {
        val bytes = requireNotNull(MessageCodec.encode(original))
        assertNull(MessageCodec.decode(bytes.copyOf().apply { set(0, 2.toByte()) }))
        assertNull(MessageCodec.decode(bytes.copyOf().apply { set(57, 127.toByte()) }))
        assertNull(MessageCodec.decode(bytes.copyOf().apply { set(58, 1.toByte()) }))
    }

    @Test
    fun distinguishesIdentityAndAcknowledgementPackets() {
        val hello = original.copy(
            messageType = MessageType.HELLO, recipientId = WireMessage.UNKNOWN_RECIPIENT, payload = "Mara"
        )
        assertEquals(hello, MessageCodec.decode(requireNotNull(MessageCodec.encode(hello))))
        assertNull(MessageCodec.encode(hello.copy(recipientId = recipient)))
        assertNull(MessageCodec.encode(hello.copy(payload = "Mara\u202e")))
        val ack = original.copy(messageType = MessageType.ACK, payload = original.messageId.toString())
        assertNotNull(MessageCodec.encode(ack))
        assertNull(MessageCodec.encode(ack.copy(payload = "1-1-1-1-1")))
    }

    @Test
    fun rejectsAnonymousSenderBlankMessageAndInvalidTime() {
        assertNull(MessageCodec.encode(original.copy(senderId = WireMessage.UNKNOWN_RECIPIENT)))
        assertNull(MessageCodec.encode(original.copy(payload = " \n ")))
        assertNull(MessageCodec.encode(original.copy(timestamp = 0)))
        assertNull(MessageCodec.encode(original.copy(recipientId = sender)))
    }
}
