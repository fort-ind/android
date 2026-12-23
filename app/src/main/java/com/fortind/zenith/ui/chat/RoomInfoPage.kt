@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.fortind.zenith.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fortind.zenith.R
import com.fortind.zenith.chat.ChatRoom
import com.fortind.zenith.chat.ConversationKey
import com.fortind.zenith.chat.MAX_ROOM_DESCRIPTION
import com.fortind.zenith.chat.MAX_ROOM_NAME
import com.fortind.zenith.timeline.NoteUser
import com.fortind.zenith.ui.Avatar
import com.fortind.zenith.ui.feed.FeedLoading
import com.fortind.zenith.ui.feed.TooltipIconButton
import com.fortind.zenith.ui.nav.CaptionTopAppBar
import com.fortind.zenith.ui.presenceDot
import com.fortind.zenith.ui.scrollbar

@Composable
fun RoomInfoPage(roomId: String, chat: ChatViewModel, actions: ChatActions, sidePane: Boolean, onBack: () -> Unit) {
    val inbox by chat.inbox.collectAsStateWithLifecycle()
    val uiState by chat.uiState.collectAsStateWithLifecycle()
    val model = remember(chat, roomId) { chat.conversation(ConversationKey.Room(roomId)) }
    val conversation by model.state.collectAsStateWithLifecycle()
    val room = inbox.room(roomId) ?: conversation.room
    val detail = uiState.rooms[roomId] ?: RoomDetailState()
    val listState = rememberLazyListState()
    var editing by rememberSaveable(roomId) { mutableStateOf(false) }
    var inviting by rememberSaveable(roomId) { mutableStateOf(false) }
    var leaving by rememberSaveable(roomId) { mutableStateOf(false) }
    val owned = room != null && room.ownerId == inbox.myUserId
    LaunchedEffect(chat, roomId, inbox.access, owned) { chat.loadRoom(roomId, owned) }
    val saved = roomId in uiState.savedRooms
    LaunchedEffect(saved) {
        if (saved) {
            editing = false
            chat.consumeRoomSaved(roomId)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        modifier = Modifier.testTag("chat:room"),
        topBar = {
            CaptionTopAppBar(
                title = { Text(stringResource(R.string.chat_room_info), modifier = Modifier.semantics { heading() }) },
                navigation = if (sidePane) {
                    null
                } else {
                    { TooltipIconButton(label = stringResource(R.string.person_back), icon = Icons.AutoMirrored.Filled.ArrowBack, onClick = onBack) }
                },
                actions = {
                    if (sidePane) TooltipIconButton(label = stringResource(R.string.chat_room_close), icon = Icons.Default.Close, onClick = onBack)
                },
            )
        },
    ) { padding ->
        if (room == null) {
            FeedLoading(Modifier.padding(padding))
            return@Scaffold
        }
        val people = remember(room, detail) {
            val owner = room.owner ?: detail.members.firstOrNull { it.user.id == room.ownerId }?.user
            listOfNotNull(owner) + detail.members.map { it.user }.filter { it.id != room.ownerId }
        }
        LazyColumn(
            state = listState,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            modifier = Modifier.fillMaxSize().padding(padding).imePadding().scrollbar(listState),
        ) {
            item(key = "header", contentType = "header") {
                if (editing && owned) {
                    RoomEditor(
                        room = room,
                        busy = room.id in uiState.busy,
                        onSave = { name, description ->
                            if (name.trim() == room.name && description.trim() == room.description) {
                                editing = false
                            } else {
                                chat.saveRoom(room, name, description)
                            }
                        },
                        onCancel = { editing = false },
                    )
                } else {
                    RoomHeader(room, owned, onEdit = { editing = true }, onInvite = { inviting = true })
                }
            }
            if (!owned && inbox.room(roomId) != null) {
                item(key = "mute", contentType = "mute") {
                    SegmentedListItem(
                        checked = room.isMuted,
                        onCheckedChange = { chat.setMuted(room, it) },
                        shapes = ListItemDefaults.segmentedShapes(0, 1),
                        enabled = room.id !in uiState.busy,
                        supportingContent = { Text(stringResource(R.string.chat_room_mute_supporting)) },
                        trailingContent = { Switch(checked = room.isMuted, onCheckedChange = null) },
                        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.widthIn(max = ChatContentMaxWidth).fillMaxWidth(),
                    ) { Text(stringResource(R.string.chat_mute_room)) }
                }
            }
            if (detail.loaded) {
                people("members", R.string.chat_room_members, people, room.ownerId, actions.openPerson)
                people("invited", R.string.chat_room_pending, detail.invited.mapNotNull { it.user }, room.ownerId, actions.openPerson)
            } else if (detail.failed) {
                item(key = "failed", contentType = "failed") {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Text(stringResource(R.string.chat_room_members_failed), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { chat.loadRoom(roomId, owned) }) { Text(stringResource(R.string.feed_retry)) }
                    }
                }
            } else {
                item(key = "loading", contentType = "loading") { FeedLoading() }
            }
            item(key = "leave", contentType = "leave") {
                TextButton(
                    onClick = { leaving = true },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.padding(top = 16.dp),
                ) {
                    Icon(if (owned) Icons.Default.Delete else Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                    Text(stringResource(if (owned) R.string.chat_delete_room else R.string.chat_leave_room), modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
    if (room == null) return
    if (leaving) LeaveRoomDialog(room, owned = owned, chat = chat, onDismiss = { leaving = false })
    if (inviting) {
        val present = remember(detail, room) { detail.members.mapTo(hashSetOf(room.ownerId)) { it.user.id } + detail.invited.mapNotNull { it.user?.id } }
        InviteDialog(chat, inbox, excluded = present, onInvite = { chat.invite(roomId, it) }, onDismiss = { inviting = false })
    }
}

@Composable
private fun RoomHeader(room: ChatRoom, owned: Boolean, onEdit: () -> Unit, onInvite: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.widthIn(max = ChatContentMaxWidth).fillMaxWidth().padding(vertical = 16.dp),
    ) {
        RoomAvatar(room, size = 88.dp)
        Text(room.name, style = MaterialTheme.typography.headlineSmallEmphasized, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        if (room.description.isNotBlank()) {
            Text(room.description, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        if (owned) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onInvite, shapes = ButtonDefaults.shapes()) {
                    Icon(Icons.Default.PersonAdd, contentDescription = null)
                    Text(stringResource(R.string.chat_room_invite), modifier = Modifier.padding(start = 8.dp))
                }
                FilledTonalButton(onClick = onEdit, shapes = ButtonDefaults.shapes()) {
                    Icon(Icons.Default.Edit, contentDescription = null)
                    Text(stringResource(R.string.chat_room_edit), modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun RoomEditor(room: ChatRoom, busy: Boolean, onSave: (String, String) -> Unit, onCancel: () -> Unit) {
    val name = rememberTextFieldState(room.name)
    val description = rememberTextFieldState(room.description)
    val valid = name.text.isNotBlank() && name.text.length <= MAX_ROOM_NAME && description.text.length <= MAX_ROOM_DESCRIPTION
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.widthIn(max = ChatContentMaxWidth).fillMaxWidth().padding(vertical = 16.dp),
    ) {
        OutlinedTextField(
            state = name,
            label = { Text(stringResource(R.string.chat_room_name)) },
            isError = name.text.isBlank() || name.text.length > MAX_ROOM_NAME,
            lineLimits = TextFieldLineLimits.SingleLine,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            state = description,
            label = { Text(stringResource(R.string.chat_room_description)) },
            isError = description.text.length > MAX_ROOM_DESCRIPTION,
            lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 2, maxHeightInLines = 6),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = onCancel) { Text(stringResource(R.string.chat_room_cancel)) }
            BusyButton(
                label = stringResource(R.string.chat_room_save),
                busy = busy,
                enabled = valid,
                onClick = { onSave(name.text.toString(), description.text.toString()) },
            )
        }
    }
}

private fun LazyListScope.people(section: String, title: Int, users: List<NoteUser>, ownerId: String, onOpen: (NoteUser) -> Unit) {
    if (users.isEmpty()) return
    item(key = section, contentType = "title") {
        Text(
            text = stringResource(title, users.size),
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.widthIn(max = ChatContentMaxWidth).fillMaxWidth().padding(start = 8.dp, top = 20.dp, bottom = 8.dp).semantics { heading() },
        )
    }
    itemsIndexed(users, key = { _, user -> "$section:${user.id}" }, contentType = { _, _ -> "person" }) { index, user ->
        PersonRow(
            user = user,
            index = index,
            count = users.size,
            onClick = { onOpen(user) },
            trailing = if (user.id == ownerId) {
                { Text(stringResource(R.string.chat_room_owner), style = MaterialTheme.typography.labelLarge) }
            } else {
                null
            },
        )
    }
}

@Composable
fun PersonRow(user: NoteUser, index: Int, count: Int, onClick: () -> Unit, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index, count),
        leadingContent = {
            Avatar(
                name = user.displayName,
                url = user.avatarUrl,
                modifier = Modifier.presenceDot(user.onlineStatus, ring = MaterialTheme.colorScheme.surfaceContainer),
            )
        },
        supportingContent = { Text(user.handle, maxLines = 1) },
        trailingContent = trailing,
        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = modifier.widthIn(max = ChatContentMaxWidth).fillMaxWidth().testTag("chat:person"),
    ) { UserNameText(user, MaterialTheme.typography.titleSmall) }
}
