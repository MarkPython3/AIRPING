
package com.airping.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.airping.app.protocol.MessageCodec
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.identityDataStore by preferencesDataStore("airping_identity")

data class UserIdentity(val deviceId: UUID, val username: String)

class IdentityStore(context: Context) {
    private val store = context.applicationContext.identityDataStore

    val identity = store.data.map { preferences ->
        val id = preferences[DEVICE_ID]?.let(MessageCodec::parseId)
        id?.let { UserIdentity(it, preferences[USERNAME].orEmpty()) }
    }

    suspend fun initialize() {
        store.edit { preferences ->
            if (preferences[DEVICE_ID]?.let(MessageCodec::parseId) == null) {
                preferences[DEVICE_ID] = UUID.randomUUID().toString()
            }
        }
    }

    suspend fun setUsername(value: String) {
        val name = value.trim()
        require(MessageCodec.validName(name))
        store.edit { it[USERNAME] = name }
    }

    private companion object {
        val DEVICE_ID = stringPreferencesKey("device_uuid")
        val USERNAME = stringPreferencesKey("username")
    }
}
