package com.airping.app.protocol

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.UUID

class MeshCodecTest {
    private val fixtures by lazy {
        checkNotNull(javaClass.getResourceAsStream("/v2/fixtures.json"))
            .bufferedReader(Charsets.UTF_8).use { JsonParser.parseReader(it).asJsonObject }
    }

    @Test
    fun referenceVectorsRoundTripByteForByte() {
        assertEquals("airping-binary-v2", fixtures.get("format").asString)
        val vectors = fixtures.getAsJsonArray("valid")
        assertEquals(4, vectors.size())
        for (vector in vectors) {
            val item = vector.asJsonObject
            val name = item.get("name").asString
            val fields = item.getAsJsonObject("packet")
            assertEquals(name, MeshCodec.VERSION, fields.get("version").asInt)
            val packet = fields.packet()
            val bytes = item.get("hex").asString.bytes()
            assertEquals(name, packet, MeshCodec.decode(bytes))
            assertArrayEquals(name, bytes, MeshCodec.encode(packet))
        }
    }

    @Test
    fun invalidReferenceVectorsAreRejected() {
        val vectors = fixtures.getAsJsonArray("invalid")
        assertEquals(9, vectors.size())
        for (vector in vectors) {
            val item = vector.asJsonObject
            assertNull(item.get("name").asString, MeshCodec.decode(item.get("hex").asString.bytes()))
        }
    }

    @Test
    fun payloadBoundaryUsesUtf8BytesAndRejectsUnpairedSurrogates() {
        val packet = fixtures.getAsJsonArray("valid")[1].asJsonObject.getAsJsonObject("packet").packet()
        val limit = "🌍".repeat(1_024)
        val frame = MeshCodec.encode(packet.copy(payload = limit))
        assertNotNull(frame)
        assertEquals(MeshCodec.MAX_PACKET_BYTES, frame?.size)
        assertEquals(limit, frame?.let(MeshCodec::decode)?.payload)
        assertNull(MeshCodec.encode(packet.copy(payload = limit + "!")))
        assertNull(MeshCodec.encode(packet.copy(payload = "\uD800")))
        assertNull(MeshCodec.encode(packet.copy(payload = "\t\u00A0")))
    }

    private fun JsonObject.packet(): MeshPacket = MeshPacket(
        type = MeshType.valueOf(get("type").asString),
        id = UUID.fromString(get("id").asString),
        sender = UUID.fromString(get("sender").asString),
        recipient = UUID.fromString(get("recipient").asString),
        createdAt = get("createdAt").asLong,
        expiresAt = get("expiresAt").asLong,
        hopCount = get("hopCount").asInt,
        maxHops = get("maxHops").asInt,
        priority = MeshPriority.valueOf(get("priority").asString),
        acknowledgement = get("acknowledgement").takeUnless { it.isJsonNull }?.asString?.let(UUID::fromString),
        payload = get("payload").asString
    )

    private fun String.bytes() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
