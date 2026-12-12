package com.airping.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.airping.app.AirPingViewModel
import com.airping.app.data.Conversation
import com.airping.app.groups.GroupMessageView
import com.airping.app.groups.GroupService
import com.airping.app.groups.GroupSummary
import com.airping.app.protocol.MessageCodec
import com.airping.app.ui.theme.Air
import java.util.UUID

/** Chat ids that start with this open a group instead of a one-to-one chat. */
internal const val GroupChatPrefix = "group:"

/**
 * Groups and invitations on the Chats screen, above the one-to-one chats. Same rows as the
 * chats: a monogram, the name, the last line in grey. An invitation is a row with two words.
 */
@Composable
internal fun GroupsSection(model: AirPingViewModel, openChat: (String, String) -> Unit) {
    val groups by remember { model.features.groupDao.observeGroups() }.collectAsState(emptyList())
    val conversations by model.conversations.collectAsState()
    var creating by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GroupTitle("Groups", Modifier.weight(1f))
            QuietButton("New group", { creating = true }, Modifier.padding(top = 16.dp))
        }
        if (groups.isEmpty()) {
            Text(
                "Message several people at once. Everyone you add has to accept.",
                Modifier.padding(bottom = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = Air.colors.mute
            )
        }
        groups.forEach { group -> GroupRow(group, model, openChat) }
        if (conversations.isNotEmpty()) GroupTitle("People")
    }
    if (creating) {
        NewGroupDialog(conversations, onDismiss = { creating = false }) { name, picked ->
            model.features.createGroup(name, picked)
            creating = false
        }
    }
}

@Composable
private fun GroupRow(group: GroupSummary, model: AirPingViewModel, openChat: (String, String) -> Unit) {
    val invited = group.state == "INVITED"
    PressableRow(
        onClick = { if (!invited) openChat(GroupChatPrefix + group.id, group.name) },
        modifier = Modifier.heightIn(min = 76.dp)
    ) {
        GroupMark(group.name)
        Spacer(Modifier.width(14.dp))
        Column(
            Modifier.weight(1f).hairlineBottom().padding(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(group.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(shortTime(group.lastTimestamp), style = MaterialTheme.typography.labelSmall, color = Air.colors.faint)
            }
            if (invited) {
                Text(
                    "${group.inviterName ?: "Someone"} invited you · ${group.members} in the group",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Air.colors.mute
                )
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    QuietButton("Join", { model.features.answerInvite(UUID.fromString(group.id), true) })
                    QuietButton("Decline", { model.features.answerInvite(UUID.fromString(group.id), false) }, color = Air.colors.mute)
                }
            } else {
                Text(
                    group.lastBody ?: "${group.members} members",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Air.colors.mute
                )
            }
        }
    }
}

/** A group's mark: the monogram's ring, doubled. Still no colour. */
@Composable
private fun GroupMark(name: String, size: androidx.compose.ui.unit.Dp = 44.dp) {
    Box(Modifier.size(size)) {
        Box(Modifier.size(size).border(1.dp, Air.colors.hairline, CircleShape).padding(4.dp).border(1.dp, Air.colors.hairline, CircleShape))
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Text(name.trim().firstOrNull()?.uppercase() ?: "·", style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** Pick people you already chat with. Up to 15 others, so the group stays at 16. */
@Composable
private fun PeoplePicker(conversations: List<Conversation>, exclude: Set<String>, picked: Set<String>, toggle: (String) -> Unit) {
    val choices = conversations.filter { it.peerId !in exclude }
    if (choices.isEmpty()) {
        Text("Chat with someone first. Groups are made from people you know.", style = MaterialTheme.typography.bodyMedium, color = Air.colors.mute)
        return
    }
    Column(Modifier.heightIn(max = 280.dp)) {
        LazyColumn {
            items(choices, key = { it.peerId }) { person ->
                val on = person.peerId in picked
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Checkbox) { toggle(person.peerId) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Monogram(person.name, size = 32.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(person.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    // A filled ink dot when chosen, a hairline ring when not.
                    Box(
                        Modifier.size(20.dp).border(1.dp, if (on) Air.colors.ink else Air.colors.hairline, CircleShape),
                        contentAlignment = Alignment.Center
                    ) { if (on) Box(Modifier.size(10.dp).background(Air.colors.ink, CircleShape)) }
                }
            }
        }
    }
}

@Composable
private fun NewGroupDialog(conversations: List<Conversation>, onDismiss: () -> Unit, create: (String, Map<UUID, String>) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var picked by remember { mutableStateOf(setOf<String>()) }
    val limit = GroupService.MAX_MEMBERS - 1
    AirDialog(
        title = "New group",
        onDismiss = onDismiss,
        confirm = {
            InkButton("Create", {
                create(name, conversations.filter { it.peerId in picked }.associate { UUID.fromString(it.peerId) to it.name })
            }, enabled = name.isNotBlank() && picked.isNotEmpty())
        },
        dismiss = { QuietButton("Cancel", onDismiss, color = Air.colors.mute) }
    ) {
        Field(name, { name = it.take(GroupService.MAX_NAME) }, "Name", placeholder = "Friday crew")
        Text("Invite (${picked.size} of $limit)", style = MaterialTheme.typography.labelMedium, color = Air.colors.mute)
        PeoplePicker(conversations, emptySet(), picked) { id ->
            picked = if (id in picked) picked - id else if (picked.size < limit) picked + id else picked
        }
    }
}

@Composable
internal fun GroupChatScreen(model: AirPingViewModel, groupId: String, fallbackName: String, onBack: () -> Unit) {
    val air = Air.colors
    val dao = model.features.groupDao
    val group by remember(groupId) { dao.observeGroup(groupId) }.collectAsState(null)
    val members by remember(groupId) { dao.observeMembers(groupId) }.collectAsState(emptyList())
    var limit by rememberSaveable(groupId) { mutableIntStateOf(100) }
    val history by remember(groupId, limit) { dao.observeMessages(groupId, limit) }.collectAsState(emptyList())
    val conversations by model.conversations.collectAsState()
    val me by model.identity.collectAsState()
    val id = UUID.fromString(groupId)
    val joined = group?.state == "JOINED"
    var draft by rememberSaveable(groupId) { mutableStateOf("") }
    var inviting by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var showMembers by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(air.paper)) {
        Row(
            Modifier.fillMaxWidth().hairlineBottom().padding(start = 4.dp, end = Gutter, top = 6.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(44.dp)
                    .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onBack)
                    .semantics { contentDescription = "Back" },
                contentAlignment = Alignment.Center
            ) { Chevron(Modifier.size(22.dp)) }
            Spacer(Modifier.width(4.dp))
            GroupMark(group?.name ?: fallbackName, 36.dp)
            Spacer(Modifier.width(12.dp))
            Column(
                Modifier.weight(1f).clickable(remember { MutableInteractionSource() }, indication = null) { showMembers = true }
            ) {
                Text(group?.name ?: fallbackName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (joined) "${members.size} members" else "You are not in this group",
                    style = MaterialTheme.typography.labelSmall,
                    color = air.mute
                )
            }
            if (joined) QuietButton("Meet", { model.features.meetGroup(id) }, enabled = members.size > 1)
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (history.isEmpty()) {
                Column(
                    Modifier.align(Alignment.Center).padding(Gutter),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Say hello", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Each message goes to every member, phone to phone.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = air.mute,
                        textAlign = TextAlign.Center
                    )
                }
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                reverseLayout = true,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp)
            ) {
                items(history.size, key = { "${history[it].senderId}-${history[it].id}" }) { index ->
                    val message = history[index]
                    val above = history.getOrNull(index + 1)
                    GroupBubble(message, showName = !message.outgoing && !message.event &&
                        (above == null || above.senderId != message.senderId || above.event))
                }
                if (history.size >= limit) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                            QuietButton("Earlier messages", { limit += 100 }, color = air.mute)
                        }
                    }
                }
            }
        }

        if (joined) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 10.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it.take(MessageCodec.MAX_TEXT_BYTES) },
                    modifier = Modifier.weight(1f),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = air.ink),
                    cursorBrush = SolidColor(air.signal),
                    maxLines = 5,
                    decorationBox = { inner ->
                        Box(
                            Modifier.fillMaxWidth().heightIn(min = 44.dp)
                                .background(air.fill, RoundedCornerShape(22.dp))
                                .border(1.dp, air.hairline, RoundedCornerShape(22.dp))
                                .padding(horizontal = 18.dp, vertical = 11.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (draft.isEmpty()) Text("Message the group", style = MaterialTheme.typography.bodyLarge, color = air.faint)
                            inner()
                        }
                    }
                )
                val canSend = MessageCodec.validText(draft)
                Box(
                    Modifier.size(44.dp)
                        .background(if (canSend) air.ink else air.fill, CircleShape)
                        .clickable(remember { MutableInteractionSource() }, indication = null, enabled = canSend, role = Role.Button) {
                            model.features.sendToGroup(id, draft)
                            draft = ""
                        }
                        .semantics { contentDescription = "Send" },
                    contentAlignment = Alignment.Center
                ) { ArrowUp(Modifier.size(20.dp), if (canSend) air.paper else air.faint) }
            }
        }
    }

    if (showMembers) {
        AirDialog(
            title = group?.name ?: fallbackName,
            onDismiss = { showMembers = false },
            confirm = {
                if (joined && members.size < GroupService.MAX_MEMBERS) InkButton("Invite", { showMembers = false; inviting = true })
            },
            dismiss = {
                if (joined) QuietButton("Leave group", { showMembers = false; leaving = true }, color = air.danger)
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                members.forEach { member ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Monogram(member.name, size = 32.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            if (member.memberId == me?.deviceId?.toString()) "${member.name} (you)" else member.name,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }
        }
    }
    if (inviting) {
        var picked by remember { mutableStateOf(setOf<String>()) }
        AirDialog(
            title = "Invite to ${group?.name ?: fallbackName}",
            onDismiss = { inviting = false },
            confirm = {
                InkButton("Invite", {
                    conversations.filter { it.peerId in picked }.forEach {
                        model.features.inviteToGroup(id, UUID.fromString(it.peerId), it.name)
                    }
                    inviting = false
                }, enabled = picked.isNotEmpty())
            },
            dismiss = { QuietButton("Cancel", { inviting = false }, color = air.mute) }
        ) {
            val room = GroupService.MAX_MEMBERS - members.size
            Text("They join after they accept. Room for $room more.", style = MaterialTheme.typography.bodyMedium, color = air.mute)
            PeoplePicker(conversations, members.map { it.memberId }.toSet(), picked) { pid ->
                picked = if (pid in picked) picked - pid else if (picked.size < room) picked + pid else picked
            }
        }
    }
    if (leaving) {
        AirDialog(
            title = "Leave this group?",
            onDismiss = { leaving = false },
            confirm = { InkButton("Leave", { model.features.leaveGroup(id); leaving = false; onBack() }) },
            dismiss = { QuietButton("Stay", { leaving = false }, color = air.mute) }
        ) {
            Text("The others are told you left. You stop getting messages.", style = MaterialTheme.typography.bodyMedium, color = air.mute)
        }
    }
}

/** Same bubbles as a one-to-one chat. Other people's names sit above their first message. */
@Composable
private fun GroupBubble(message: GroupMessageView, showName: Boolean) {
    val air = Air.colors
    if (message.event) {
        EventLine(message.body, message.timestamp)
        return
    }
    val mine = message.outgoing
    Column(
        Modifier.fillMaxWidth().padding(top = if (showName || mine) 10.dp else 2.dp),
        horizontalAlignment = if (mine) Alignment.End else Alignment.Start
    ) {
        if (showName) {
            Text(message.senderName, Modifier.padding(start = 6.dp, bottom = 4.dp), style = MaterialTheme.typography.labelSmall, color = air.mute)
        }
        Box(
            Modifier.widthIn(max = 296.dp)
                .background(if (mine) air.ink else air.fill, RoundedCornerShape(20.dp))
                .padding(horizontal = 15.dp, vertical = 10.dp)
        ) {
            SelectionContainer {
                Text(message.body, style = MaterialTheme.typography.bodyLarge, color = if (mine) air.paper else air.ink)
            }
        }
        val meta = if (mine) {
            val state = when {
                message.recipients == 0 -> null
                message.delivered >= message.recipients -> "Delivered to all"
                message.delivered > 0 -> "Delivered to ${message.delivered} of ${message.recipients}"
                else -> "Waiting for a path"
            }
            listOfNotNull(clockTime(message.timestamp), state).joinToString("  ·  ")
        } else clockTime(message.timestamp)
        Row(
            Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (mine && message.recipients > 0 && message.delivered >= message.recipients) SignalDot(size = 5.dp)
            Text(meta, style = MaterialTheme.typography.labelSmall, color = air.faint)
        }
    }
}

/** A quiet centred line for things that happened, like "Ana joined" or "Meeting point set". */
@Composable
internal fun EventLine(text: String, timestamp: Long) {
    Text(
        "$text  ·  ${clockTime(timestamp)}",
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        style = MaterialTheme.typography.labelSmall,
        color = Air.colors.mute,
        textAlign = TextAlign.Center
    )
}
