package com.airping.app.sos

import com.google.gson.JsonObject
import java.net.HttpURLConnection
import java.net.URI
import java.util.UUID

/**
 * Hackathon demo SOS. No keys, no setup files, no server.
 *
 * 1. A user phone sends "SOS from <name> · <category> · battery <n>%" as an ordinary mesh
 *    chat message to the organizer, hopping through other phones over Bluetooth.
 * 2. The phone named [ADMIN_NAME] is the organizer. It owns the fixed [ADMIN_ID], so every
 *    phone already knows where to send. When an SOS message lands, it posts it to [TOPIC].
 * 3. dashboard/public/sos-live.html listens to [TOPIC] and shows it. Open it in any browser.
 *
 * Not for a real event: anyone who knows the topic can read or post to it.
 */
object SosDemo {
    const val ADMIN_NAME = "Festival HQ"
    const val ADMIN_ID = "ad000000-0000-4000-8000-000000000123"
    const val TOPIC = "airping-hackstage-demo-k7q2" // same as dashboard/public/sos-live.html

    val adminId: UUID = UUID.fromString(ADMIN_ID)

    private val ADMIN_NAMES = setOf("festival hq", "festivalhq", "admin123") // admin123: older test phones

    fun isAdmin(name: String) = name.trim().lowercase() in ADMIN_NAMES

    fun alert(name: String, category: SosCategory, battery: Int?) =
        "SOS from $name · ${category.label} · battery ${battery?.let { "$it%" } ?: "?"}"

    fun stop(name: String) = "SOS stopped by $name"

    private val alertPattern = Regex("^SOS from (.+) · (\\w+) · battery (\\d+%|\\?)$")
    private val stopPattern = Regex("^SOS stopped by (.+)$")

    fun isSos(body: String) = alertPattern.matches(body) || stopPattern.matches(body)

    /** Turn a received SOS chat into the dashboard event. Null if it isn't one. */
    fun event(body: String, fromId: String, at: Long): JsonObject? {
        alertPattern.matchEntire(body)?.let { m ->
            return JsonObject().apply {
                addProperty("kind", "sos")
                addProperty("name", m.groupValues[1])
                addProperty("category", m.groupValues[2])
                addProperty("battery", m.groupValues[3])
                addProperty("fromId", fromId)
                addProperty("at", at)
            }
        }
        stopPattern.matchEntire(body)?.let { m ->
            return JsonObject().apply {
                addProperty("kind", "stop")
                addProperty("name", m.groupValues[1])
                addProperty("fromId", fromId)
                addProperty("at", at)
            }
        }
        return null
    }

    /** Post one event to the dashboard topic. Blocking: call off the main thread. */
    fun publish(event: JsonObject): Boolean {
        val connection = URI("https://ntfy.sh/$TOPIC").toURL().openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 6000
            connection.readTimeout = 6000
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.outputStream.use { it.write(event.toString().encodeToByteArray()) }
            connection.responseCode in 200..299
        } catch (_: Exception) {
            false
        } finally {
            connection.disconnect()
        }
    }
}
