package com.fortind.zenith.ui.chat

import android.net.Uri
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fortind.zenith.R
import com.fortind.zenith.chat.CHAT_COUNTER_FROM
import com.fortind.zenith.chat.MAX_CHAT_TEXT
import com.fortind.zenith.chat.SendBlock
import com.fortind.zenith.composer.Attachment
import com.fortind.zenith.composer.AttachmentFailure
import com.fortind.zenith.composer.AttachmentPhase
import com.fortind.zenith.ui.composer.AttachmentThumbnail
import com.fortind.zenith.ui.composer.failureText
import com.fortind.zenith.ui.composer.rememberMediaPicker
import com.fortind.zenith.ui.feed.LabelTooltip
import com.fortind.zenith.ui.feed.TooltipIconButton
import com.fortind.zenith.ui.handCursor

private const val MAX_LINES = 6
private const val PERCENT = 100

@Composable
fun MessageBox(
    model: ConversationModel,
    state: ConversationUiState,
    name: String?,
    focusRequester: FocusRequester,
    animateMedia: Boolean,
    onPickEmoji: (Rect?) -> Unit,
    onPickFromDrive: () -> Unit,
    onPicked: (List<Uri>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val length by remember(model) { computedStateOf { model.text.text.length } }
    val hasText by remember(model) { computedStateOf { model.text.text.isNotBlank() } }
    val attachment = state.attachment
    val tooLong = length > MAX_CHAT_TEXT
    val canSend = !tooLong && if (attachment == null) hasText else attachment.isReady
    val hint = if (name.isNullOrBlank()) stringResource(R.string.chat_box_hint) else stringResource(R.string.chat_box_hint_named, name)
    val emojiButton = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (attachment != null) AttachmentChip(attachment, animateMedia, model)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextField(
                state = model.text,
                placeholder = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { AttachButton(onPicked, onPickFromDrive) },
                trailingIcon = {
                    TooltipIconButton(
                        label = stringResource(R.string.chat_box_emoji),
                        icon = Icons.Default.EmojiEmotions,
                        onClick = { onPickEmoji(emojiButton[0]?.takeIf { it.isAttached }?.boundsInWindow()) },
                        modifier = Modifier.onPlaced { emojiButton[0] = it },
                    )
                },
                supportingText = if (length >= CHAT_COUNTER_FROM) {
                    { Counter(length, tooLong) }
                } else {
                    null
                },
                isError = tooLong,
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = MAX_LINES),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = MaterialTheme.shapes.extraLarge,
                colors = pillFieldColors(),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
                    .onPreviewKeyEvent { event ->
                        val sends = event.isSendKey() && model.text.composition == null
                        if (sends && event.type == KeyEventType.KeyDown && canSend) model.send()
                        sends
                    }
                    .testTag("chat:box"),
            )
            val sendLabel = stringResource(R.string.chat_box_send)
            LabelTooltip(sendLabel) {
                FilledIconButton(
                    onClick = model::send,
                    enabled = canSend,
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(56.dp).handCursor(canSend).testTag("chat:send"),
                ) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = sendLabel) }
            }
        }
    }
}

private fun KeyEvent.isSendKey(): Boolean {
    val enter = key == Key.Enter || key == Key.NumPadEnter
    val fromSoftKeyboard = nativeKeyEvent.flags and AndroidKeyEvent.FLAG_SOFT_KEYBOARD != 0
    return enter && !isShiftPressed && !isAltPressed && !fromSoftKeyboard
}

@Composable
private fun Counter(length: Int, tooLong: Boolean) {
    val spoken = if (tooLong) {
        stringResource(R.string.chat_box_too_long)
    } else {
        pluralStringResource(R.plurals.chat_box_counter, MAX_CHAT_TEXT, length, MAX_CHAT_TEXT)
    }
    Text(
        text = "$length/$MAX_CHAT_TEXT",
        modifier = Modifier.semantics {
            contentDescription = spoken
            if (tooLong) liveRegion = LiveRegionMode.Polite
        },
    )
}

@Composable
private fun AttachButton(onPicked: (List<Uri>) -> Unit, onPickFromDrive: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val pickMedia = rememberMediaPicker(remaining = 1, onPicked = onPicked)
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { onPicked(listOf(it)) } }
    Box {
        TooltipIconButton(label = stringResource(R.string.chat_box_attach), icon = Icons.Default.Add, onClick = { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chat_box_attach_media)) },
                leadingIcon = { Icon(Icons.Default.AddPhotoAlternate, contentDescription = null) },
                onClick = {
                    open = false
                    pickMedia()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chat_box_attach_file)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.InsertDriveFile, contentDescription = null) },
                onClick = {
                    open = false
                    pickFile.launch(arrayOf("*/*"))
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chat_box_attach_drive)) },
                leadingIcon = { Icon(Icons.Default.Cloud, contentDescription = null) },
                onClick = {
                    open = false
                    onPickFromDrive()
                },
            )
        }
    }
}

@Composable
private fun AttachmentChip(attachment: Attachment, animate: Boolean, model: ConversationModel) {
    val colors = MaterialTheme.colorScheme
    val failed = attachment.phase == AttachmentPhase.Failed
    Surface(
        shape = MaterialTheme.shapes.large,
        color = if (failed) colors.errorContainer else colors.secondaryContainer,
        contentColor = if (failed) colors.onErrorContainer else colors.onSecondaryContainer,
        modifier = Modifier.testTag("chat:attachment"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 8.dp),
        ) {
            Box(modifier = Modifier.size(48.dp).clip(MaterialTheme.shapes.medium)) { AttachmentThumbnail(attachment, animate) }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(attachment.media.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(attachmentStatus(attachment), style = MaterialTheme.typography.bodySmall)
                if (attachment.phase == AttachmentPhase.Uploading || attachment.phase == AttachmentPhase.Compressing) {
                    LinearProgressIndicator(progress = { attachment.progress }, modifier = Modifier.fillMaxWidth())
                }
                if (failed) {
                    Row {
                        TextButton(onClick = { model.retryUpload() }) { Text(stringResource(R.string.attachment_retry)) }
                        if (attachment.failure == AttachmentFailure.TooLarge) {
                            TextButton(onClick = { model.retryUpload(compress = true) }) { Text(stringResource(R.string.attachment_compress)) }
                        }
                    }
                }
            }
            TooltipIconButton(label = stringResource(R.string.chat_attachment_remove), icon = Icons.Default.Close, onClick = model::removeAttachment)
        }
    }
}

@Composable
private fun attachmentStatus(attachment: Attachment): String = when (attachment.phase) {
    AttachmentPhase.Compressing -> stringResource(R.string.attachment_state_compressing)
    AttachmentPhase.Uploading -> stringResource(R.string.chat_attachment_uploading, (attachment.progress * PERCENT).toInt())
    AttachmentPhase.Ready -> stringResource(R.string.chat_attachment_ready)
    AttachmentPhase.Failed -> failureText(attachment)
}

@Composable
fun SendBlockedBar(block: SendBlock, onSignInAgain: () -> Unit, onUnblock: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth().padding(12.dp).testTag("chat:blocked"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 4.dp),
        ) {
            Text(stringResource(block.messageRes()), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            when (block) {
                SendBlock.MissingPermission -> TextButton(onClick = onSignInAgain) { Text(stringResource(R.string.chat_guest_sign_in)) }
                SendBlock.YouBlockedThem -> TextButton(onClick = onUnblock) { Text(stringResource(R.string.moderation_action_unblock)) }
                else -> Unit
            }
        }
    }
}
