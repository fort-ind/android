package com.fortind.zenith.ui.chat

import android.content.res.Resources
import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import com.fortind.zenith.R
import com.fortind.zenith.chat.ChatConversation
import com.fortind.zenith.chat.ChatMessage
import com.fortind.zenith.chat.ChatRoom
import com.fortind.zenith.chat.ConversationKey
import com.fortind.zenith.chat.SendBlock
import com.fortind.zenith.chat.SendFailure
import com.fortind.zenith.chat.previewText
import com.fortind.zenith.chat.startOfDay
import com.fortind.zenith.mfm.MfmText
import com.fortind.zenith.timeline.MediaKind
import com.fortind.zenith.timeline.NoteFile
import com.fortind.zenith.timeline.NoteUser
import com.fortind.zenith.ui.PrimaryButton
import com.fortind.zenith.ui.StatusMessage
import com.fortind.zenith.ui.avatarInitial
import com.fortind.zenith.ui.mfm.MfmContent
import com.fortind.zenith.ui.social.LocalNoteEnvironment

@Stable
class ChatActions(
    val open: (ConversationKey) -> Unit,
    val openInfo: (String) -> Unit,
    val openPerson: (NoteUser) -> Unit,
    val openInWindow: ((ConversationKey) -> Unit)?,
)

val ChatContentMaxWidth = 640.dp

@Composable
fun UserNameText(user: NoteUser, style: TextStyle, modifier: Modifier = Modifier) {
    val environment = LocalNoteEnvironment.current
    val names = remember(user, environment.mfm) { environment.mfm.writtenBy(user, environment.userEmoji(user)) }
    MfmContent(
        nodes = user.nameMfm.ifEmpty { listOf(MfmText(user.username)) },
        environment = names,
        style = style,
        maxLines = 1,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RoomAvatar(room: ChatRoom, modifier: Modifier = Modifier, size: Dp = 48.dp) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(MaterialShapes.Cookie9Sided.toShape())
            .background(MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Text(
            text = remember(room.name) { avatarInitial(room.name) },
            style = when {
                size >= 72.dp -> MaterialTheme.typography.headlineLarge
                size >= 40.dp -> MaterialTheme.typography.titleMedium
                else -> MaterialTheme.typography.labelLarge
            },
            color = MaterialTheme.colorScheme.onTertiaryContainer,
        )
    }
}

@Composable
fun ChatMessagePane(
    shape: RoundedPolygon,
    icon: ImageVector,
    title: String,
    body: String,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.TopCenter) {
        Box(modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
            StatusMessage(shape = shape, icon = icon, title = title, body = body) {
                if (action != null) PrimaryButton(action, onAction)
            }
        }
    }
}

@StringRes
fun NoteFile.previewRes(): Int = when (kind) {
    MediaKind.Image -> R.string.chat_preview_photo
    MediaKind.Video -> R.string.chat_preview_video
    MediaKind.Audio -> R.string.chat_preview_audio
    MediaKind.Other -> R.string.chat_preview_file
}

fun ChatMessage.summary(resources: Resources): String =
    previewText() ?: resources.getString(file?.previewRes() ?: R.string.chat_file_unavailable)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BusyButton(label: String, busy: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(onClick = onClick, enabled = enabled && !busy, shapes = ButtonDefaults.shapes(), modifier = modifier) {
        if (busy) {
            LoadingIndicator(modifier = Modifier.size(24.dp).semantics { contentDescription = label }, color = LocalContentColor.current)
        } else {
            Text(label)
        }
    }
}

fun ChatConversation.preview(resources: Resources, myUserId: String?): String {
    val message = last ?: return resources.getString(R.string.chat_preview_no_messages)
    val summary = message.summary(resources)
    val sender = message.fromUser
    return when {
        message.fromUserId == myUserId -> resources.getString(R.string.chat_preview_you, summary)
        room != null && sender != null -> resources.getString(R.string.chat_preview_sender, sender.displayName, summary)
        else -> summary
    }
}

@Composable
fun conversationTime(millis: Long, now: Long): String {
    val context = LocalContext.current
    return remember(millis, startOfDay(now), context) {
        val flags = when {
            startOfDay(millis) == startOfDay(now) -> DateUtils.FORMAT_SHOW_TIME
            now - millis < DateUtils.WEEK_IN_MILLIS -> DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY
            else -> DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH
        }
        DateUtils.formatDateTime(context, millis, flags)
    }
}

@Composable
fun clockTime(millis: Long): String {
    val context = LocalContext.current
    return remember(millis, context) { DateUtils.formatDateTime(context, millis, DateUtils.FORMAT_SHOW_TIME) }
}

@Composable
fun dayLabel(dayStart: Long, now: Long): String {
    val context = LocalContext.current
    val today = startOfDay(now)
    return when (dayStart) {
        today -> stringResource(R.string.chat_day_today)
        startOfDay(today - DateUtils.HOUR_IN_MILLIS) -> stringResource(R.string.chat_day_yesterday)
        else -> remember(dayStart, context) {
            DateUtils.formatDateTime(context, dayStart, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY)
        }
    }
}

@StringRes
fun SendFailure.messageRes(): Int = when (this) {
    SendFailure.Offline -> R.string.chat_send_offline
    SendFailure.RateLimited -> R.string.chat_send_rate_limited
    SendFailure.Blocked -> R.string.chat_send_blocked
    SendFailure.Refused -> R.string.chat_send_refused
    SendFailure.NoSuchUser -> R.string.chat_send_no_user
    SendFailure.NoSuchRoom -> R.string.chat_send_no_room
    SendFailure.FileGone -> R.string.chat_send_file_gone
    SendFailure.MissingPermission -> R.string.chat_send_permission
    SendFailure.TooLong -> R.string.chat_send_too_long
}

@StringRes
fun SendBlock.messageRes(): Int = when (this) {
    SendBlock.ReadOnly -> R.string.chat_block_read_only
    SendBlock.MissingPermission -> R.string.chat_block_permission
    SendBlock.TheyCannotChat -> R.string.chat_block_cannot_chat
    SendBlock.TheyBlockedYou -> R.string.chat_block_blocked
    SendBlock.YouBlockedThem -> R.string.chat_block_you_blocked
    SendBlock.Suspended -> R.string.chat_block_suspended
    SendBlock.FollowersOnly -> R.string.chat_block_followers
    SendBlock.FollowingOnly -> R.string.chat_block_following
    SendBlock.MutualsOnly -> R.string.chat_block_mutuals
    SendBlock.NoOne -> R.string.chat_block_no_one
}
