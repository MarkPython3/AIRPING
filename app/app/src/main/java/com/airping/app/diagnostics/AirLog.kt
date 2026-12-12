package com.airping.app.diagnostics

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Log
import java.security.MessageDigest
import java.security.SecureRandom

private val processSalt by lazy { ByteArray(16).also(SecureRandom()::nextBytes) }
private val correlationFields = setOf("endpoint", "peer", "key", "msg")

/** Correlates events within one process without exposing Nearby endpoints or persistent UUIDs. */
fun logLine(event: String, vararg fields: Pair<String, Any?>): String = buildString {
    append(event)
    for ((key, value) in fields) {
        if (value == null) continue
        val raw = value.toString()
        val safe = if (key in correlationFields) correlation(raw)
        else raw.map { if (it.isWhitespace() || it.isISOControl()) '_' else it }.joinToString("")
        append(' ').append(key).append('=').append(safe)
    }
}

private fun correlation(value: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
    digest.update(processSalt)
    return digest.digest(value.toByteArray(Charsets.UTF_8)).take(8)
        .joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
}

object AirLog {
    const val TAG = "AirPing"

    fun debugSink(context: Context): ((String) -> Unit)? =
        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) ::write else null

    private fun write(line: String) {
        Log.i(TAG, line)
    }
}
