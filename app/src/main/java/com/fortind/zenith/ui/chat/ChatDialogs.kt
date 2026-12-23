package com.fortind.zenith.ui.chat

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.fortind.zenith.R
import com.fortind.zenith.chat.ChatRoom
import com.fortind.zenith.chat.ConversationKey
import kotlinx.coroutines.launch

@Composable
fun ConfirmDialog(title: String, body: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    onConfirm()
                },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.note_dialog_cancel)) } },
    )
}

@Composable
fun LeaveRoomDialog(room: ChatRoom, owned: Boolean, chat: ChatViewModel, onDismiss: () -> Unit) {
    ConfirmDialog(
        title = stringResource(if (owned) R.string.chat_delete_room_title else R.string.chat_leave_title, room.name),
        body = stringResource(if (owned) R.string.chat_delete_room_body else R.string.chat_leave_body),
        confirm = stringResource(if (owned) R.string.chat_delete_confirm else R.string.chat_leave_confirm),
        onConfirm = { if (owned) chat.deleteRoom(room) else chat.leave(room) },
        onDismiss = onDismiss,
    )
}

@Composable
fun ChatEventsEffect(
    chat: ChatViewModel,
    snackbar: SnackbarHostState,
    onOpen: (ConversationKey) -> Unit,
    onRoomLeft: (String) -> Unit,
) {
    val resources = LocalResources.current
    val open by rememberUpdatedState(onOpen)
    val left by rememberUpdatedState(onRoomLeft)
    LaunchedEffect(chat, snackbar, resources) {
        chat.events.collect { event ->
            val message = when (event) {
                is ChatEvent.RoomCreated -> {
                    open(ConversationKey.Room(event.room.id))
                    event.notInvited.takeIf { it.isNotEmpty() }?.let { missed ->
                        resources.getString(R.string.chat_room_created_not_invited, missed.joinToString { it.handle })
                    }
                }
                is ChatEvent.Joined -> {
                    open(ConversationKey.Room(event.room.id))
                    null
                }
                is ChatEvent.RoomLeft -> {
                    left(event.roomId)
                    null
                }
                is ChatEvent.Invited -> resources.getString(R.string.chat_room_invited, event.user.displayName)
                is ChatEvent.InviteRefused -> resources.getString(R.string.chat_room_invite_refused, event.user.displayName)
                ChatEvent.RoomSaved -> resources.getString(R.string.chat_room_saved)
                ChatEvent.MissingPermission -> resources.getString(R.string.chat_write_permission)
                ChatEvent.RateLimited -> resources.getString(R.string.chat_rate_limited)
                ChatEvent.Failed -> resources.getString(R.string.chat_action_failed)
            }
            if (message != null) launch { snackbar.showSnackbar(message) }
        }
    }
}
