package com.airping.app.sos

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.net.URI
import java.security.KeyStore
import java.security.cert.CertificateFactory
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory

internal class GatewayRequestFailure(val status: Int) : Exception()

internal class SosGatewayApi(private val setup: SosProvisioning) {
    private val socketFactory = setup.certificatePem?.let { pem ->
        val certificate = CertificateFactory.getInstance("X.509")
            .generateCertificate(pem.byteInputStream())
        val trust = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            setCertificateEntry("airping-backend", certificate)
        }
        val managers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
            init(trust)
        }
        SSLContext.getInstance("TLS").apply { init(null, managers.trustManagers, null) }.socketFactory
    }

    fun upload(alert: SosAlert, row: GatewaySos): SosSnapshot {
        val body = JsonObject().apply {
            addProperty("id", alert.id)
            addProperty("participantId", alert.participantId)
            addProperty("displayName", alert.displayName)
            addProperty("category", alert.category.name)
            addProperty("createdAt", alert.createdAt)
            addProperty("expiresAt", alert.expiresAt)
            addProperty("version", alert.version)
            addProperty("cancellationRevision", row.requestRevision)
            addProperty("gatewayReceivedAt", row.receivedAt)
            addProperty("proof", SosCrypto.proof(alert.secret))
            alert.battery?.let { addProperty("battery", it) }
        }
        return SosCrypto.parse(request("/api/sos", body), SosSnapshot::class.java)
    }

    fun updates(): List<SosSnapshot> =
        SosCrypto.parse(request("/api/sos/gateway"), JsonArray::class.java)
            .map { SosCrypto.parse(it.toString(), SosSnapshot::class.java) }

    fun report(id: String, revision: Int) {
        val body = JsonObject().apply {
            addProperty("id", id)
            addProperty("revision", revision)
        }
        request("/api/sos/gateway", body)
    }

    private fun request(path: String, body: JsonObject? = null): String {
        val base = requireNotNull(setup.backendUrl).trimEnd('/')
        val connection = URI(base + path).toURL().openConnection() as HttpsURLConnection
        try {
            socketFactory?.let { connection.sslSocketFactory = it }
            connection.connectTimeout = 4000
            connection.readTimeout = 4000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Authorization", "Bearer " + setup.backendToken)
            connection.setRequestProperty("X-AirPing-Gateway", setup.gatewayId)
            if (body != null) {
                val bytes = body.toString().encodeToByteArray()
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val status = connection.responseCode
            if (status !in 200..299) throw GatewayRequestFailure(status)
            return connection.inputStream.use {
                val bytes = ByteArray(131_073)
                var end = 0
                while (end < bytes.size) {
                    val count = it.read(bytes, end, bytes.size - end)
                    if (count < 0) break
                    end += count
                }
                check(end < bytes.size)
                bytes.decodeToString(0, end, throwOnInvalidSequence = true)
            }
        } finally {
            connection.disconnect()
        }
    }
}
