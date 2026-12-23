@file:OptIn(ExperimentalLayoutApi::class)

package com.fortind.zenith.ui.chat

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddReaction
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.fortind.zenith.R
import com.fortind.zenith.chat.ChatMessage
import com.fortind.zenith.chat.ChatRow
import com.fortind.zenith.chat.OutgoingMessage
import com.fortind.zenith.chat.ReactionChip
import com.fortind.zenith.chat.reactionChips
import com.fortind.zenith.mfm.MfmNode
import com.fortind.zenith.mfm.MfmParser
import com.fortind.zenith.mfm.MfmText
import com.fortind.zenith.timeline.NoteFile
import com.fortind.zenith.timeline.NoteUser
import com.fortind.zenith.timeline.Reactions
import com.fortind.zenith.ui.Avatar
import com.fortind.zenith.ui.absoluteTime
import com.fortind.zenith.ui.contextMenuTrigger
import com.fortind.zenith.ui.feed.HostedPopup
import com.fortind.zenith.ui.feed.MediaGrid
import com.fortind.zenith.ui.feed.NoteEnvironment
import com.fortind.zenith.ui.feed.PopupAnchor
import com.fortind.zenith.ui.feed.ReactionGlyph
import com.fortind.zenith.ui.feed.TileLongPress
import com.fortind.zenith.ui.feed.TooltipIconButton
import com.fortind.zenith.ui.feed.hostedPopupAnchor
import com.fortind.zenith.ui.focusRing
import com.fortind.zenith.ui.mfm.MfmContent
import com.fortind.zenith.ui.pointerHover
import com.fortind.zenith.ui.social.LocalNoteEnvironment

private val BubbleMaxWidth = 480.dp
private val MediaMaxWidth = 360.dp
private val OppositeGutter = 56.dp
private val AvatarColumn = 40.dp
private val RoundCorner = 20.dp
private val JoinedCorner = 6.dp
private const val QUICK_REACTIONS = 5
private const val HIGHLIGHT_ALPHA = 0.2f

@Stable
class BubbleCallbacks(
    val openProfile: (NoteUser) -> Unit,
    val openImage: (NoteFile) -> Unit,
    val openUrl: (String) -> Unit,
    val pickReaction: (ChatMessage, Rect?) -> Unit,
    val react: (ChatMessage, String) -> Unit,
    val toggleReaction: (ChatMessage, String) -> Unit,
    val copy: (ChatMessage) -> Unit,
    val delete: (ChatMessage) -> Unit,
    val retry: (String) -> Unit,
    val discard: (String) -> Unit,
)

fun bubbleShape(mine: Boolean, startsGroup: Boolean, endsGroup: Boolean): RoundedCornerShape {
    val top = if (startsGroup) RoundCorner else JoinedCorner
    val bottom = if (endsGroup) RoundCorner else JoinedCorner
    return if (mine) {
        RoundedCornerShape(topStart = RoundCorner, topEnd = top, bottomEnd = bottom, bottomStart = RoundCorner)
    } else {
        RoundedCornerShape(topStart = top, topEnd = RoundCorner, bottomEnd = RoundCorner, bottomStart = bottom)
    }
}

@Composable
fun ChatRowFrame(maxWidth: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier = modifier.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = maxWidth).fillMaxWidth()) { content() }
}

@Composable
fun DayDivider(label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
    ) {
        HorizontalDivider(modifier = Modifier.weight(1f))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { heading() },
        )
        HorizontalDivider(modifier = Modifier.weight(1f))
    }
}

@Composable
fun ChatBubbleRow(
    row: ChatRow.Bubble,
    inRoom: Boolean,
    myUserId: String?,
    fallbackUser: NoteUser?,
    highlighted: Boolean,
    canReact: Boolean,
    recentReactions: List<String>,
    callbacks: BubbleCallbacks,
) {
    val message = row.message
    val sender = message?.fromUser ?: fallbackUser.takeIf { !row.mine }
    val environment = LocalNoteEnvironment.current
    var hovered by remember { mutableStateOf(false) }
    val highlight by animateColorAsState(
        targetValue = if (highlighted) MaterialTheme.colorScheme.tertiary.copy(alpha = HIGHLIGHT_ALPHA) else Color.Transparent,
        animationSpec = if (environment.reduceMotion) snap() else MaterialTheme.motionScheme.slowEffectsSpec(),
        label = "message highlight",
    )
    Row(
        horizontalArrangement = if (row.mine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .fillMaxWidth()
            .background(highlight, MaterialTheme.shapes.large)
            .padding(top = if (row.startsGroup) 8.dp else 2.dp)
            .pointerHover(icon = PointerIcon.Default) { hovered = it },
    ) {
        if (!row.mine) SenderAvatar(sender, row.startsGroup, callbacks.openProfile)
        if (row.mine) Spacer(Modifier.width(OppositeGutter))
        Column(
            horizontalAlignment = if (row.mine) Alignment.End else Alignment.Start,
            modifier = Modifier.weight(1f, fill = false).widthIn(max = BubbleMaxWidth),
        ) {
            if (inRoom && !row.mine && row.startsGroup && sender != null) {
                UserNameText(sender, MaterialTheme.typography.labelLarge.copy(color = MaterialTheme.colorScheme.onSurfaceVariant), Modifier.padding(start = 12.dp, bottom = 4.dp))
            }
            BubbleBody(row, sender, canReact, recentReactions, environment, callbacks)
            if (message != null && message.reactions.isNotEmpty()) MessageReactions(message, myUserId, canReact, environment, callbacks)
            BubbleStatus(row, callbacks)
        }
        if (!row.mine) {
            Box(modifier = Modifier.width(OppositeGutter).height(0.dp).wrapContentHeight(Alignment.Top, unbounded = true), contentAlignment = Alignment.TopCenter) {
                if (message != null && canReact) ReactButton(message, visible = hovered, callbacks = callbacks)
            }
        }
    }
}

@Composable
private fun SenderAvatar(sender: NoteUser?, shown: Boolean, onOpen: (NoteUser) -> Unit) {
    if (!shown || sender == null) {
        Spacer(Modifier.width(AvatarColumn + 8.dp))
        return
    }
    val description = stringResource(R.string.chat_view_profile)
    Box(modifier = Modifier.height(0.dp).wrapContentHeight(Alignment.Top, unbounded = true)) {
        IconButton(onClick = { onOpen(sender) }, modifier = Modifier.semantics { contentDescription = "${sender.displayName}, $description" }) {
            Avatar(name = sender.displayName, url = sender.avatarUrl, size = 32.dp)
        }
    }
}

@Composable
private fun ReactButton(message: ChatMessage, visible: Boolean, callbacks: BubbleCallbacks) {
    var focused by remember { mutableStateOf(false) }
    val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    if (!visible && !focused) return
    TooltipIconButton(
        label = stringResource(R.string.chat_message_react),
        icon = Icons.Default.AddReaction,
        onClick = { callbacks.pickReaction(message, coordinates[0]?.takeIf { it.isAttached }?.boundsInWindow()) },
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.onPlaced { coordinates[0] = it }.onFocusChanged { focused = it.hasFocus },
    )
}

@Composable
private fun BubbleBody(
    row: ChatRow.Bubble,
    sender: NoteUser?,
    canReact: Boolean,
    recentReactions: List<String>,
    environment: NoteEnvironment,
    callbacks: BubbleCallbacks,
) {
    val message = row.message
    val colors = MaterialTheme.colorScheme
    val shape = bubbleShape(row.mine, row.startsGroup, row.endsGroup)
    val anchor = remember { PopupAnchor() }
    val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    var menuAt by remember { mutableStateOf<DpOffset?>(null) }
    var showTime by rememberSaveable(row.key) { mutableStateOf(false) }
    val menuLabel = stringResource(R.string.chat_message_menu)
    val reactLabel = stringResource(R.string.chat_message_react)
    val copyLabel = stringResource(R.string.chat_message_copy)
    val deleteLabel = stringResource(R.string.chat_message_delete)
    val outgoingText = row.outgoing?.text
    val nodes: List<MfmNode> = message?.textMfm ?: remember(outgoingText) { outgoingText?.let(MfmParser::parse).orEmpty() }
    val hasText = nodes.isNotEmpty()
    val file = message?.file ?: row.outgoing?.file
    val unavailable = message != null && !hasText && file == null
    val unavailableText = stringResource(R.string.chat_file_unavailable)
    val shownNodes = if (unavailable) remember(unavailableText) { listOf(MfmText(unavailableText)) } else nodes
    val hasMenu = message != null && (hasText || row.mine || canReact)
    val bounds = { coordinates[0]?.takeIf { it.isAttached }?.boundsInWindow() }
    val messageActions = if (message == null) {
        emptyList()
    } else {
        buildList {
            if (canReact && !row.mine) add(CustomAccessibilityAction(reactLabel) { callbacks.pickReaction(message, bounds()); true })
            if (hasText) add(CustomAccessibilityAction(copyLabel) { callbacks.copy(message); true })
            if (row.mine) add(CustomAccessibilityAction(deleteLabel) { callbacks.delete(message); true })
        }
    }
    Box(
        modifier = Modifier
            .hostedPopupAnchor(anchor)
            .onPlaced { coordinates[0] = it }
            .contextMenuTrigger(enabled = hasMenu) { menuAt = it },
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = if (row.mine) Alignment.End else Alignment.Start,
        ) {
            if (file != null) {
                Box(
                    modifier = Modifier
                        .widthIn(max = MediaMaxWidth)
                        .pointerInput(hasMenu) { detectTapGestures(onLongPress = { if (hasMenu) menuAt = DpOffset.Zero }) },
                ) {
                    MediaGrid(
                        ownerId = row.key,
                        files = remember(file) { listOf(file) },
                        environment = environment,
                        onOpenImage = { callbacks.openImage(file) },
                        onOpenImageInWindow = null,
                        onOpenUrl = callbacks.openUrl,
                        longPress = if (hasMenu) TileLongPress(menuLabel) { menuAt = DpOffset.Zero } else null,
                    )
                }
            }
            if (hasText || file == null) {
                val container = if (row.mine) colors.primary else colors.surfaceContainerHigh
                val content = if (row.mine) colors.onPrimary else colors.onSurface
                val written = remember(sender, environment.mfm, row.mine, container, content) {
                    val base = if (sender == null) environment.mfm else environment.mfm.writtenBy(sender, environment.userEmoji(sender))
                    if (row.mine) base.onContainer(content, container) else base
                }
                Surface(
                    shape = shape,
                    color = container,
                    contentColor = content,
                    modifier = Modifier
                        .focusRing(if (row.mine) colors.tertiary else colors.primary, shape)
                        .clip(shape)
                        .combinedClickable(
                            onClickLabel = stringResource(R.string.chat_message_time),
                            onLongClickLabel = menuLabel.takeIf { hasMenu },
                            onLongClick = if (hasMenu) ({ menuAt = DpOffset.Zero }) else null,
                            onClick = { showTime = !showTime },
                        )
                        .semantics { if (messageActions.isNotEmpty()) customActions = messageActions }
                        .testTag("chat:bubble"),
                ) {
                    MfmContent(
                        nodes = shownNodes,
                        environment = written,
                        style = MaterialTheme.typography.bodyLarge.let { if (unavailable) it.copy(fontStyle = FontStyle.Italic) else it },
                        color = content,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }
            if (showTime) {
                Text(
                    text = absoluteTime(row.createdAtMillis),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
        if (message != null) {
            HostedPopup(anchor, hasMenu && menuAt != null) {
                DropdownMenu(expanded = true, onDismissRequest = { menuAt = null }, offset = menuAt ?: DpOffset.Zero) {
                    if (canReact && !row.mine) {
                        QuickReactions(recentReactions, environment) { reaction ->
                            menuAt = null
                            callbacks.react(message, reaction)
                        }
                        MenuItem(reactLabel, Icons.Default.AddReaction) {
                            menuAt = null
                            callbacks.pickReaction(message, bounds())
                        }
                    }
                    if (hasText) {
                        MenuItem(copyLabel, Icons.Default.ContentCopy) {
                            menuAt = null
                            callbacks.copy(message)
                        }
                    }
                    if (row.mine) {
                        MenuItem(deleteLabel, Icons.Default.Delete, colors.error) {
                            menuAt = null
                            callbacks.delete(message)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuItem(label: String, icon: ImageVector, tint: Color = Color.Unspecified, onClick: () -> Unit) {
    val iconTint = if (tint == Color.Unspecified) MaterialTheme.colorScheme.onSurfaceVariant else tint
    DropdownMenuItem(
        text = { Text(label, color = tint) },
        leadingIcon = { Icon(icon, contentDescription = null, tint = iconTint) },
        onClick = onClick,
    )
}

@Composable
private fun QuickReactions(recent: List<String>, environment: NoteEnvironment, onPick: (String) -> Unit) {
    val usable = remember(recent, environment.localEmojiNames) {
        recent.filter { Reactions.toApi(it, environment.localEmojiNames) != null }.take(QUICK_REACTIONS)
    }
    if (usable.isEmpty()) return
    Row(modifier = Modifier.padding(horizontal = 4.dp).focusGroup()) {
        usable.forEach { reaction ->
            val spoken = Reactions.spokenName(reaction)
            IconButton(onClick = { onPick(reaction) }, modifier = Modifier.semantics { contentDescription = spoken }) {
                ReactionGlyph(reaction, emptyMap(), environment, sizeDp = 24)
            }
        }
    }
}

@Composable
private fun MessageReactions(
    message: ChatMessage,
    myUserId: String?,
    canReact: Boolean,
    environment: NoteEnvironment,
    callbacks: BubbleCallbacks,
) {
    val chips = remember(message.reactions, myUserId) { message.reactionChips(myUserId) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        chips.forEach { chip ->
            val usable = canReact && message.fromUserId != myUserId && Reactions.toApi(chip.reaction, environment.localEmojiNames) != null
            MessageReactionChip(chip, usable, environment) { callbacks.toggleReaction(message, chip.reaction) }
        }
    }
}

@Composable
private fun MessageReactionChip(chip: ReactionChip, enabled: Boolean, environment: NoteEnvironment, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val description = stringResource(R.string.note_reaction_description, Reactions.spokenName(chip.reaction), chip.count)
    val content: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.heightIn(min = 32.dp).padding(horizontal = 10.dp),
        ) {
            ReactionGlyph(chip.reaction, emptyMap(), environment, sizeDp = 20)
            if (chip.count > 1) Text(chip.count.toString(), style = MaterialTheme.typography.labelLarge)
        }
    }
    val shape: Shape = CircleShape
    val container = if (chip.mine) colors.primaryContainer else colors.surfaceContainerHigh
    val onContainer = if (chip.mine) colors.onPrimaryContainer else colors.onSurfaceVariant
    val border = if (chip.mine) BorderStroke(1.dp, colors.primary) else null
    val described = Modifier.semantics {
        contentDescription = description
        selected = chip.mine
    }
    if (enabled) {
        Surface(onClick = onClick, shape = shape, color = container, contentColor = onContainer, border = border, modifier = described) { content() }
    } else {
        Surface(shape = shape, color = container, contentColor = onContainer, border = border, modifier = described.padding(vertical = 4.dp)) { content() }
    }
}

@Composable
private fun BubbleStatus(row: ChatRow.Bubble, callbacks: BubbleCallbacks) {
    val outgoing = row.outgoing
    val style = MaterialTheme.typography.labelMedium
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    when {
        outgoing == null -> if (row.endsGroup) {
            Text(clockTime(row.createdAtMillis), style = style, color = quiet, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
        }
        outgoing.failure == null -> if (row.endsGroup) {
            Text(stringResource(R.string.chat_sending), style = style, color = quiet, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
        }
        else -> NotSent(outgoing, callbacks)
    }
}

@Composable
private fun NotSent(outgoing: OutgoingMessage, callbacks: BubbleCallbacks) {
    val failure = outgoing.failure ?: return
    val error = MaterialTheme.colorScheme.error
    Column(horizontalAlignment = Alignment.End) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = error, modifier = Modifier.size(16.dp))
            Text(stringResource(R.string.chat_not_sent, stringResource(failure.messageRes())), style = MaterialTheme.typography.labelMedium, color = error)
        }
        Row {
            TextButton(onClick = { callbacks.discard(outgoing.localId) }) { Text(stringResource(R.string.chat_discard)) }
            TextButton(onClick = { callbacks.retry(outgoing.localId) }) { Text(stringResource(R.string.chat_retry)) }
        }
    }
}
