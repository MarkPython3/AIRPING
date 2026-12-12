package com.airping.app.sos

import com.airping.app.protocol.MeshCodec
import com.airping.app.protocol.MeshPacket
import com.airping.app.protocol.MeshPriority
import com.airping.app.protocol.MeshType
import com.airping.app.protocol.MessageCodec
import com.google.gson.Gson
import com.google.gson.JsonParseException
import java.net.URI
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.MGF1ParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec

enum class SosCategory(val label: String) {
    UNSPECIFIED("Unspecified"), MEDICAL("Medical"), SECURITY("Security"), OTHER("Other")
}

enum class SosState(val label: String) {
    QUEUED("Saved on this device"),
    GATEWAY_RECEIVED("Gateway received the SOS"),
    BACKEND_RECEIVED("Organizer system received the SOS"),
    OPERATOR_ACKNOWLEDGED("An organizer acknowledged the SOS"),
    IN_PROGRESS("Organizer reports assistance in progress"),
    RESOLVED("Organizer marked the incident resolved"),
    CANCELLED("Organizer accepted the cancellation"),
    DELIVERY_UNCONFIRMED("Delivery is unconfirmed"),
    EXPIRED("The transmission window expired");

    val terminal get() = this == RESOLVED || this == CANCELLED || this == EXPIRED
}

internal data class SosAlert(
    val id: String,
    val participantId: String,
    val displayName: String,
    val category: SosCategory,
    val createdAt: Long,
    val expiresAt: Long,
    val battery: Int?,
    val secret: String,
    val version: Int = 1
) {
    fun valid(packet: MeshPacket, time: Long): Boolean =
        version == 1 && id == packet.acknowledgement.toString() && participantId == packet.sender.toString() &&
            MessageCodec.validName(displayName) && SosCategory.entries.contains(category) &&
            createdAt > 0 && createdAt <= time + 300_000 && expiresAt > createdAt &&
            expiresAt - createdAt <= MeshCodec.MAX_LIFETIME_MS &&
            (battery == null || battery in 0..100) && SosCrypto.secretBytes(secret).size == 32
}

internal data class SosSubmission(val alert: SosAlert, val revision: Int)
internal data class SosConfirmation(val secret: String, val revision: Int)

internal data class SosSnapshot(
    val id: String,
    val participantId: String,
    val status: SosState,
    val revision: Int,
    val acknowledgedAt: Long?,
    val cancellationRequested: Boolean,
    val cancellationRevision: Int,
    val requestRevision: Int = 0,
    val version: Int = 1,
    val backendSignature: String? = null
) {
    fun valid(id: String, participantId: String): Boolean =
        version == 1 && this.id == id && this.participantId == participantId &&
            requestRevision in 0..1 && cancellationRevision in 0..1 &&
            when (status) {
                SosState.GATEWAY_RECEIVED -> revision == 0 && acknowledgedAt == null
                SosState.BACKEND_RECEIVED -> revision > 0 && acknowledgedAt == null
                SosState.OPERATOR_ACKNOWLEDGED, SosState.IN_PROGRESS, SosState.RESOLVED ->
                    revision > 0 && (acknowledgedAt ?: 0) > 0
                SosState.CANCELLED -> revision > 0 && cancellationRevision == 1
                else -> false
            }

    fun signedBytes(): ByteArray = listOf(
        "AIRPING-SOS-STATUS/1", id, participantId, status.name, revision, acknowledgedAt ?: 0L,
        if (cancellationRequested) 1 else 0, cancellationRevision
    ).joinToString("\n").encodeToByteArray()

    val type: MeshType get() = when (status) {
        SosState.GATEWAY_RECEIVED -> MeshType.SOS_GATEWAY_ACK
        SosState.BACKEND_RECEIVED -> MeshType.SOS_BACKEND_ACK
        SosState.OPERATOR_ACKNOWLEDGED -> MeshType.SOS_OPERATOR_ACK
        else -> MeshType.SOS_STATUS_UPDATE
    }
}

internal data class SosProvisioning(
    val gatewayId: String,
    val encryptionPublic: String,
    val signingPublic: String,
    val backendSigningPublic: String,
    val encryptionPrivate: String? = null,
    val signingPrivate: String? = null,
    val backendUrl: String? = null,
    val backendToken: String? = null,
    val certificatePem: String? = null,
    val version: Int = 1
) {
    val isGateway get() = backendUrl != null

    fun validate(localId: UUID) {
        require(version == 1 && MessageCodec.parseId(gatewayId)?.toString() == gatewayId)
        val encryption = SosCrypto.publicKey(encryptionPublic)
        val signing = SosCrypto.publicKey(signingPublic)
        val authority = SosCrypto.publicKey(backendSigningPublic)
        require(setOf(encryption.modulus, signing.modulus, authority.modulus).size == 3)
        if (isGateway) {
            require(gatewayId == localId.toString())
            require(SosCrypto.privateKey(requireNotNull(encryptionPrivate)).modulus == encryption.modulus)
            require(SosCrypto.privateKey(requireNotNull(signingPrivate)).modulus == signing.modulus)
            require(backendToken?.matches(Regex("[A-Za-z0-9_-]{32,128}")) == true)
            val url = URI(requireNotNull(backendUrl))
            require(url.scheme == "https" && url.host != null && url.userInfo == null &&
                url.query == null && url.fragment == null && url.path in listOf("", "/"))
        } else {
            require(gatewayId != localId.toString() && encryptionPrivate == null && signingPrivate == null &&
                backendToken == null && certificatePem == null)
        }
    }

    fun sameTrust(other: SosProvisioning) =
        gatewayId == other.gatewayId && encryptionPublic == other.encryptionPublic &&
            signingPublic == other.signingPublic && backendSigningPublic == other.backendSigningPublic &&
            isGateway == other.isGateway
}

internal object SosCrypto {
    private val random = SecureRandom()
    private val gson = Gson()
    private val keys = KeyFactory.getInstance("RSA")
    private val encoding = Base64.getUrlEncoder().withoutPadding()
    private val decoding = Base64.getUrlDecoder()
    private const val RSA_BYTES = 384
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128
    private val oaep = OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT)

    fun json(value: Any): String = gson.toJson(value)

    fun <T> parse(value: String, type: Class<T>): T =
        gson.fromJson(value, type) ?: throw JsonParseException("Missing SOS object")

    fun secret(): String = encoding.encodeToString(randomBytes(32))
    fun secretBytes(secret: String): ByteArray = decoding.decode(secret)
    fun sameSecret(first: String, second: String) =
        MessageDigest.isEqual(secretBytes(first), secretBytes(second))

    fun proof(secret: String) = MessageDigest.getInstance("SHA-256").digest(secretBytes(secret))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    fun publicKey(value: String): RSAPublicKey =
        (keys.generatePublic(X509EncodedKeySpec(decoding.decode(value))) as RSAPublicKey).also {
            require(it.modulus.bitLength() == RSA_BYTES * 8)
        }

    fun privateKey(value: String): RSAPrivateKey =
        (keys.generatePrivate(PKCS8EncodedKeySpec(decoding.decode(value))) as RSAPrivateKey).also {
            require(it.modulus.bitLength() == RSA_BYTES * 8)
        }

    fun packet(type: MeshType, id: String, sender: String, recipient: String, time: Long, expiresAt: Long) =
        MeshPacket(
            type, UUID.randomUUID(), UUID.fromString(sender), UUID.fromString(recipient), time, expiresAt,
            maxHops = MeshCodec.MAX_HOPS, priority = MeshPriority.CRITICAL, acknowledgement = UUID.fromString(id)
        )

    fun sealToGateway(packet: MeshPacket, body: Any, key: PublicKey): MeshPacket {
        val contentKey = randomBytes(32)
        val wrapped = Cipher.getInstance("RSA/ECB/OAEPPadding").run {
            init(Cipher.ENCRYPT_MODE, key, oaep)
            doFinal(contentKey)
        }
        val payload = wrapped + encrypt(packet, contentKey, json(body).encodeToByteArray())
        return packet.copy(payload = encoding.encodeToString(payload))
    }

    fun openAtGateway(packet: MeshPacket, key: PrivateKey): String {
        val payload = decoding.decode(packet.payload)
        require(payload.size >= RSA_BYTES + NONCE_BYTES + TAG_BITS / 8)
        val contentKey = Cipher.getInstance("RSA/ECB/OAEPPadding").run {
            init(Cipher.DECRYPT_MODE, key, oaep)
            doFinal(payload.copyOfRange(0, RSA_BYTES))
        }
        require(contentKey.size == 32)
        return decrypt(packet, contentKey, payload.copyOfRange(RSA_BYTES, payload.size)).decodeToString(throwOnInvalidSequence = true)
    }

    fun verifyBackend(snapshot: SosSnapshot, key: PublicKey): Boolean {
        val signature = snapshot.backendSignature ?: return false
        return Signature.getInstance("SHA256withRSA").run {
            initVerify(key)
            update(snapshot.signedBytes())
            verify(decoding.decode(signature))
        }
    }

    fun sealReply(packet: MeshPacket, snapshot: SosSnapshot, secret: String, key: PrivateKey): MeshPacket {
        val ciphertext = encrypt(packet, secretBytes(secret), json(snapshot).encodeToByteArray())
        val signature = Signature.getInstance("SHA256withRSA").run {
            initSign(key)
            update(header(packet))
            update(ciphertext)
            sign()
        }
        return packet.copy(payload = encoding.encodeToString(signature + ciphertext))
    }

    fun openReply(packet: MeshPacket, secret: String, key: PublicKey): SosSnapshot {
        val payload = decoding.decode(packet.payload)
        require(payload.size >= RSA_BYTES + NONCE_BYTES + TAG_BITS / 8)
        val ciphertext = payload.copyOfRange(RSA_BYTES, payload.size)
        val authentic = Signature.getInstance("SHA256withRSA").run {
            initVerify(key)
            update(header(packet))
            update(ciphertext)
            verify(payload.copyOfRange(0, RSA_BYTES))
        }
        require(authentic)
        return parse(decrypt(packet, secretBytes(secret), ciphertext).decodeToString(throwOnInvalidSequence = true), SosSnapshot::class.java)
    }

    private fun header(packet: MeshPacket): ByteArray = ByteBuffer.allocate(84).apply {
        put(1)
        put(packet.type.code.toByte())
        put(packet.priority.code.toByte())
        put(packet.maxHops.toByte())
        for (id in listOf(packet.id, packet.sender, packet.recipient, requireNotNull(packet.acknowledgement))) {
            putLong(id.mostSignificantBits)
            putLong(id.leastSignificantBits)
        }
        putLong(packet.createdAt)
        putLong(packet.expiresAt)
    }.array()

    private fun encrypt(packet: MeshPacket, key: ByteArray, plaintext: ByteArray): ByteArray {
        val nonce = randomBytes(NONCE_BYTES)
        return nonce + cipher(Cipher.ENCRYPT_MODE, packet, key, nonce).doFinal(plaintext)
    }

    private fun decrypt(packet: MeshPacket, key: ByteArray, payload: ByteArray): ByteArray =
        cipher(Cipher.DECRYPT_MODE, packet, key, payload.copyOfRange(0, NONCE_BYTES))
            .doFinal(payload, NONCE_BYTES, payload.size - NONCE_BYTES)

    private fun cipher(mode: Int, packet: MeshPacket, key: ByteArray, nonce: ByteArray): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
            updateAAD(header(packet))
        }

    private fun randomBytes(size: Int) = ByteArray(size).also(random::nextBytes)
}
