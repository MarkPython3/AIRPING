
package com.airping.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.airping.app.AirPingViewModel
import com.airping.app.data.StoredMessage
import com.airping.app.mesh.ChatDelivery
import com.airping.app.protocol.MessageCodec

@Composable
internal fun ConversationsScreen(
    model: AirPingViewModel,
    openChat: (String, String) -> Unit,
    openNearby: () -> Unit
) {
    val conversations by model.conversations.collectAsState()
    val identity by model.identity.collectAsState()
    var addressing by rememberSaveable { mutableStateOf(false) }
    var address by rememberSaveable { mutableStateOf("") }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            PageTitle("Conversations", "Your messages are saved on this device.")
            TextButton(onClick = { addressing = true }) { Text("Chat by device ID") }
        }
        if (conversations.isEmpty()) {
            item {
                Panel {
                    GroupTitle("No conversations yet")
                    Text("Pair with a nearby device or use a device ID shared with you.")
                    Button(onClick = openNearby) { Text("Find devices") }
                }
            }
        }
        items(conversations, key = { it.peerId }) { conversation ->
            Surface(
                modifier = Modifier.fillMaxWidth().clickable { openChat(conversation.peerId, conversation.name) },
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    GroupTitle(conversation.name)
                    Text(
                        conversation.lastBody,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(timestamp(conversation.lastTimestamp), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
    if (addressing) {
        val recipient = MessageCodec.parseId(address.trim().lowercase())?.takeUnless { it == identity?.deviceId }
        AlertDialog(
            onDismissRequest = { addressing = false },
            title = { Text("Chat by device ID") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Ask your recipient to share the device ID shown on their Network screen.")
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it.take(80) },
                        label = { Text("Recipient device ID") },
                        singleLine = true,
                        isError = address.isNotBlank() && recipient == null
                    )
                }
            },
            confirmButton = {
                Button(enabled = recipient != null, onClick = {
                    recipient?.toString()?.let { id ->
                        openChat(id, "Device ${id.take(8)}")
                        address = ""
                        addressing = false
                    }
                }) { Text("Open chat") }
            },
            dismissButton = { TextButton(onClick = { addressing = false }) { Text("Cancel") } }
        )
    }
}

@Composable
internal fun ChatScreen(
    model: AirPingViewModel,
    peerId: String,
    fallbackName: String,
    connected: Boolean,
    onBack: () -> Unit
) {
    var limit by rememberSaveable(peerId) { mutableIntStateOf(100) }
    val history by remember(peerId, limit) { model.history(peerId, limit) }.collectAsState(emptyList())
    val peer by remember(peerId) { model.peer(peerId) }.collectAsState(null)
    var draft by rememberSaveable(peerId) { mutableStateOf("") }
    val canSend = MessageCodec.validText(draft)
    var busy by remember(peerId) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onBack) { Text("Back") }
                Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    Text(
                        peer?.name ?: fallbackName,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        when {
                            connected -> "Verified direct connection"
                            peer?.directlyVerified == true -> "No direct link · mesh delivery may be possible"
                            else -> "Unverified remote identity"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (connected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (history.isEmpty()) {
                Text(
                    "Send your first offline message.",
                    Modifier.align(Alignment.Center).padding(20.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                reverseLayout = true,
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(history, key = { "${it.outgoing}-${it.id}" }) { MessageBubble(it) }
                if (history.size >= limit) {
                    item {
                        TextButton(onClick = { limit += 100 }) { Text("Load older messages") }
                    }
                }
            }
        }
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!connected) {
                    Text("Messages queue until a verified path becomes available.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it.take(MessageCodec.MAX_TEXT_BYTES) },
                        modifier = Modifier.weight(1f),
                        label = { Text("Message") },
                        maxLines = 4,
                        isError = draft.isNotBlank() && !MessageCodec.validText(draft)
                    )
                    Button(
                        enabled = canSend,
                        onClick = {
                            busy = !model.network.send(peerId, draft)
                            if (!busy) draft = ""
                        }
                    ) { Text("Send") }
                }
                if (busy) ErrorText("AirPing is busy. Tap Send to try again.")
                if (draft.isNotBlank() && !MessageCodec.validText(draft)) {
                    ErrorText("Message exceeds the 4,096-byte limit.")
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(message: StoredMessage) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = if (message.outgoing) Alignment.End else Alignment.Start
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 316.dp),
            color = if (message.outgoing) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surface,
            contentColor = if (message.outgoing) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurface,
            shape = RoundedCornerShape(18.dp)
        ) {
            SelectionContainer {
                Text(message.body, Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
            }
        }
        val state = when (message.status) {
            StoredMessage.SENDING -> "Sending"
            StoredMessage.DELIVERED -> "Delivered"
            StoredMessage.FAILED -> "Failed"
            ChatDelivery.QUEUED.name -> "Queued"
            ChatDelivery.FORWARDED.name -> "Forwarded · awaiting receipt"
            ChatDelivery.EXPIRED.name -> "Expired"
            else -> null
        }
        Text(
            listOfNotNull(timestamp(message.timestamp), state).joinToString(" · "),
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp),
            color = if (message.status == StoredMessage.FAILED || message.status == ChatDelivery.EXPIRED.name)
                MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall
        )
    }
}
