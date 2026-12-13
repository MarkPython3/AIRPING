package com.airping.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.ui.text.font.FontWeight
import com.airping.app.sos.SosDemo
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.airping.app.AirPingViewModel
import com.airping.app.data.Conversation
import com.airping.app.data.StoredMessage
import com.airping.app.mesh.ChatDelivery
import com.airping.app.protocol.MessageCodec
import com.airping.app.ui.theme.Air
import com.airping.app.ui.theme.Mono
import java.util.UUID

@Composable
internal fun ConversationsScreen(
    model: AirPingViewModel,
    openChat: (String, String) -> Unit,
    openNearby: () -> Unit
) {
    val conversations by model.conversations.collectAsState()
    val identity by model.identity.collectAsState()
    ConversationsContent(conversations, identity?.deviceId, openChat, openNearby)
}

@Composable
internal fun ConversationsContent(
    conversations: List<Conversation>,
    myId: UUID?,
    openChat: (String, String) -> Unit,
    openNearby: () -> Unit
) {
    var addressing by rememberSaveable { mutableStateOf(false) }
    var address by rememberSaveable { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ListPadding) {
        item(key = "title") {
            PageTitle("Chats", "Saved on this device only.") {
                QuietButton("By ID", { addressing = true })
            }
        }
        if (conversations.isEmpty()) {
            item(key = "empty") {
                Column(
                    Modifier.fillMaxWidth().padding(top = 72.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AirPingMark(Modifier.size(36.dp), live = false)
                    Spacer(Modifier.size(4.dp))
                    Text("Quiet in here", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Pair with someone nearby, or open a chat with a device ID they shared with you.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Air.colors.mute,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 280.dp)
                    )
                    Spacer(Modifier.size(8.dp))
                    InkButton("Find people nearby", openNearby)
                }
            }
        }
        items(conversations, key = { it.peerId }) { conversation ->
            PressableRow(
                onClick = { openChat(conversation.peerId, conversation.name) },
                modifier = Modifier.heightIn(min = 76.dp).animateItem()
            ) {
                Monogram(conversation.name)
                Spacer(Modifier.width(14.dp))
                Column(
                    Modifier.weight(1f).hairlineBottom().padding(vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            conversation.name,
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(shortTime(conversation.lastTimestamp), style = MaterialTheme.typography.labelSmall, color = Air.colors.faint)
                    }
                    Text(
                        conversation.lastBody,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Air.colors.mute
                    )
                }
            }
        }
    }
    if (addressing) {
        val recipient = MessageCodec.parseId(address.trim().lowercase())?.takeUnless { it == myId }
        val invalid = address.isNotBlank() && recipient == null
        AirDialog(
            title = "Chat by device ID",
            onDismiss = { addressing = false },
            confirm = {
                InkButton("Open chat", {
                    recipient?.toString()?.let { id ->
                        openChat(id, "Device ${id.take(8)}")
                        address = ""
                        addressing = false
                    }
                }, enabled = recipient != null)
            },
            dismiss = { QuietButton("Cancel", { addressing = false }, color = Air.colors.mute) }
        ) {
            Text(
                "Ask them for the device ID on their Network screen.",
                style = MaterialTheme.typography.bodyMedium,
                color = Air.colors.mute
            )
            Field(
                value = address,
                onValueChange = { address = it.take(80) },
                label = "Device ID",
                placeholder = "xxxxxxxx-xxxx-…",
                textStyle = Mono.copy(fontSize = MaterialTheme.typography.bodyMedium.fontSize),
                error = invalid,
                hint = if (invalid) "That doesn't look like a device ID." else null
            )
        }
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
    ChatContent(
        key = peerId,
        name = peer?.name ?: fallbackName,
        connected = connected,
        meshVerified = peer?.directlyVerified == true,
        history = history,
        canLoadMore = history.size >= limit,
        loadMore = { limit += 100 },
        send = { model.network.send(peerId, it) },
        onBack = onBack
    )
}

@Composable
internal fun ChatContent(
    key: String,
    name: String,
    connected: Boolean,
    meshVerified: Boolean,
    history: List<StoredMessage>,
    canLoadMore: Boolean,
    loadMore: () -> Unit,
    send: (String) -> Boolean,
    onBack: () -> Unit,
    initialDraft: String = ""
) {
    var draft by rememberSaveable(key) { mutableStateOf(initialDraft) }
    val canSend = MessageCodec.validText(draft)
    var busy by remember(key) { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val air = Air.colors
    var sent by remember(key) { mutableIntStateOf(0) }
    // Messages you send in this session rise out of the composer; history just sits there.
    val openedAt = remember(key) { System.currentTimeMillis() }
    val risen = remember(key) { mutableSetOf<String>() }
    val listState = rememberLazyListState()
    // Follow the newest message. It reaches the list a beat after Send (the database writes
    // first), and a lazy list holds on to the item you were looking at, so without this a new
    // message lands just below the fold. Your own messages always bring you down; theirs only
    // if you're already at the bottom, so reading history isn't interrupted.
    val newest = history.firstOrNull()
    val newestKey = newest?.let { "${it.outgoing}-${it.id}" }
    var seenNewest by remember(key) { mutableStateOf<String?>(null) }
    LaunchedEffect(newestKey) {
        val before = seenNewest
        seenNewest = newestKey
        if (newest == null || before == null || before == newestKey) return@LaunchedEffect
        val atBottom = listState.firstVisibleItemIndex <= 1
        if (newest.outgoing || atBottom) listState.animateScrollToItem(0)
    }
    val organizer = key == SosDemo.ADMIN_ID
    val mesh = rememberMeshState()
    val anchors = mesh.anchors
    MeshDriver(mesh, sent)

    Box(Modifier.fillMaxSize().background(air.paper).onGloballyPositioned { anchors.field = it }) {
    MeshField(mesh, Modifier.matchParentSize())
    Column(Modifier.fillMaxSize()) {
        // Header
        Row(
            Modifier.fillMaxWidth().hairlineBottom().padding(start = 4.dp, end = Gutter, top = 6.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onBack)
                    .semantics { contentDescription = "Back" },
                contentAlignment = Alignment.Center
            ) { Chevron(Modifier.size(22.dp)) }
            Spacer(Modifier.width(4.dp))
            // The avatar's ring catches the packet: a green flash that settles back to hairline.
            val catch = remember { androidx.compose.animation.core.Animatable(0f) }
            LaunchedEffect(mesh.landed) {
                if (mesh.landed > 0) {
                    // Sight, motion and touch agree: a light tick as the packet arrives.
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    catch.snapTo(1f)
                    catch.animateTo(0f, androidx.compose.animation.core.tween(700))
                }
            }
            Box(Modifier.onGloballyPositioned { anchors.to = it }) {
                Monogram(name, live = connected, size = 36.dp, ring = lerp(air.hairline, air.signal, catch.value))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when {
                        organizer && connected -> "Organizer · direct"
                        organizer -> "Organizer · via mesh"
                        connected -> "Connected · direct"
                        meshVerified -> "Out of range · via mesh"
                        else -> "Unverified identity"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (connected) air.signal else air.mute
                )
            }
        }

        // Conversation
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (history.isEmpty()) {
                Column(
                    Modifier.align(Alignment.Center).padding(Gutter),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AirPingMark(Modifier.size(36.dp), live = connected)
                    Spacer(Modifier.size(8.dp))
                    Text("Say hello", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Messages travel phone to phone. No towers, no servers.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = air.mute,
                        textAlign = TextAlign.Center
                    )
                }
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                state = listState,
                reverseLayout = true,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp)
            ) {
                items(history.size, key = { "${history[it].outgoing}-${history[it].id}" }) { index ->
                    val message = history[index]
                    // reverseLayout: index - 1 is the message shown *below* this one.
                    val below = history.getOrNull(index - 1)
                    val above = history.getOrNull(index + 1)
                    val id = "${message.outgoing}-${message.id}"
                    val fresh = message.timestamp >= openedAt && id !in risen
                    val rise = remember { Animatable(if (fresh) 0f else 1f) }
                    LaunchedEffect(Unit) {
                        if (rise.value < 1f) {
                            risen += id
                            rise.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 420f))
                        }
                    }
                    MessageBubble(
                        message,
                        joinsAbove = above?.outgoing == message.outgoing,
                        joinsBelow = below?.outgoing == message.outgoing,
                        showMeta = below == null || below.outgoing != message.outgoing ||
                            below.status != message.status || below.timestamp - message.timestamp > 5 * 60_000,
                        modifier = Modifier
                            .animateItem(
                                fadeInSpec = null,
                                placementSpec = spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow)
                            )
                            .graphicsLayer {
                                val p = rise.value
                                translationY = (1f - p) * 64.dp.toPx()
                                alpha = (p * 2.5f).coerceAtMost(1f)
                                val s = 0.92f + 0.08f * p
                                scaleX = s
                                scaleY = s
                                transformOrigin = TransformOrigin(if (message.outgoing) 1f else 0f, 1f)
                            }
                    )
                }
                if (canLoadMore) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                            QuietButton("Earlier messages", loadMore, color = air.mute)
                        }
                    }
                }
            }
        }

        // Composer
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 10.dp)) {
            AnimatedVisibility(!connected, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Text(
                    "Not in range. Messages wait and leave when a path opens.",
                    Modifier.padding(start = 4.dp, bottom = 8.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = air.mute
                )
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val overLimit = draft.isNotBlank() && !MessageCodec.validText(draft)
                val ring by animateColorAsState(if (overLimit) air.danger else air.hairline, label = "composer")
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it.take(MessageCodec.MAX_TEXT_BYTES) },
                    modifier = Modifier.weight(1f),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = air.ink),
                    cursorBrush = SolidColor(air.signal),
                    maxLines = 5,
                    decorationBox = { inner ->
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .background(air.fill, RoundedCornerShape(22.dp))
                                .border(1.dp, ring, RoundedCornerShape(22.dp))
                                .padding(horizontal = 18.dp, vertical = 11.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (draft.isEmpty()) Text("Message", style = MaterialTheme.typography.bodyLarge, color = air.faint)
                            inner()
                        }
                    }
                )
                SendButton(enabled = canSend, Modifier.onGloballyPositioned { anchors.from = it }) {
                    busy = !send(draft)
                    if (!busy) {
                        draft = ""
                        sent++
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                }
            }
            if (busy) Box(Modifier.padding(start = 4.dp, top = 6.dp)) { ErrorText("AirPing is busy. Tap send to try again.") }
            if (draft.isNotBlank() && !MessageCodec.validText(draft)) {
                Box(Modifier.padding(start = 4.dp, top = 6.dp)) { ErrorText("Too long: messages are limited to 4,096 bytes.") }
            }
        }
    }
    MeshPackets(mesh, Modifier.matchParentSize())
    }
}

@Composable
private fun SendButton(enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val air = Air.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.9f else 1f,
        spring(dampingRatio = 1f, stiffness = if (pressed) Spring.StiffnessHigh else Spring.StiffnessMedium),
        label = "send"
    )
    val bg by animateColorAsState(if (enabled) air.ink else air.fill, label = "send-bg")
    val fg by animateColorAsState(if (enabled) air.paper else air.faint, label = "send-fg")
    Box(
        modifier
            .size(44.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .background(bg, CircleShape)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Send" },
        contentAlignment = Alignment.Center
    ) { ArrowUp(Modifier.size(20.dp), fg) }
}

@Composable
private fun MessageBubble(
    message: StoredMessage,
    joinsAbove: Boolean,
    joinsBelow: Boolean,
    showMeta: Boolean,
    modifier: Modifier = Modifier
) {
    if (isSystemMessage(message.body)) {
        SystemCard(message, modifier)
        return
    }
    val air = Air.colors
    val mine = message.outgoing
    // Consecutive messages from one side read as a single block: inner corners tighten.
    val big = 20.dp
    val small = 6.dp
    val shape = if (mine) RoundedCornerShape(big, if (joinsAbove) small else big, if (joinsBelow) small else big, big)
        else RoundedCornerShape(if (joinsAbove) small else big, big, big, if (joinsBelow) small else big)
    Column(
        modifier.fillMaxWidth().padding(top = if (joinsAbove) 2.dp else 10.dp),
        horizontalAlignment = if (mine) Alignment.End else Alignment.Start
    ) {
        Box(
            Modifier
                .widthIn(max = 296.dp)
                .background(if (mine) air.ink else air.fill, shape)
                .padding(horizontal = 15.dp, vertical = 10.dp)
        ) {
            SelectionContainer {
                Text(
                    message.body,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (mine) air.paper else air.ink
                )
            }
        }
        if (showMeta || message.failed) MessageMeta(message)
    }
}

private val StoredMessage.failed get() = status == StoredMessage.FAILED || status == ChatDelivery.EXPIRED.name

/** Time, and for your own messages where they are. "Delivered" arrives with a small pop. */
@Composable
private fun MessageMeta(message: StoredMessage) {
    val air = Air.colors
    val mine = message.outgoing
    val failed = message.failed
    val delivered = message.status == StoredMessage.DELIVERED
    val state = when (message.status) {
        StoredMessage.SENDING -> "Sending"
        StoredMessage.DELIVERED -> "Delivered"
        StoredMessage.FAILED -> "Not sent"
        ChatDelivery.QUEUED.name -> "Waiting for a path"
        ChatDelivery.FORWARDED.name -> "Relayed"
        ChatDelivery.EXPIRED.name -> "Expired"
        else -> null
    }
    Row(
        Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AnimatedVisibility(
            mine && delivered,
            enter = scaleIn(spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium), initialScale = 0.4f) + fadeIn(),
            exit = fadeOut()
        ) {
            Box(Modifier.padding(end = 6.dp)) { SignalDot(size = 5.dp) }
        }
        Text(
            listOfNotNull(clockTime(message.timestamp), state.takeIf { mine || failed }).joinToString("  ·  "),
            style = MaterialTheme.typography.labelSmall,
            color = if (failed) air.danger else air.faint
        )
    }
}

/** SOS traffic with Festival HQ reads as events in the conversation, not as chat. */
internal fun isSystemMessage(body: String) =
    SosDemo.isSos(body) || body == SosDemo.HELP_ON_THE_WAY || body == SosDemo.RESOLVED

@Composable
private fun SystemCard(message: StoredMessage, modifier: Modifier = Modifier) {
    val air = Air.colors
    val body = message.body
    val (title, text) = when {
        body.startsWith("SOS from ") -> "SOS" to body.removePrefix("SOS from ").replace(" · ", "  ·  ")
        body.startsWith("SOS stopped by ") -> "SOS stopped" to body.removePrefix("SOS stopped by ")
        else -> SosDemo.ADMIN_NAME to body
    }
    Column(
        modifier.fillMaxWidth().padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            Modifier
                .widthIn(max = 320.dp)
                .border(1.dp, air.hairline, RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = air.ink)
            SelectionContainer {
                Text(text, style = MaterialTheme.typography.bodyMedium, color = air.mute, textAlign = TextAlign.Center)
            }
        }
        MessageMeta(message)
    }
}
