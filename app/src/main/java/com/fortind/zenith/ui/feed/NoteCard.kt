package com.fortind.zenith.ui.feed

import androidx.annotation.StringRes
import android.content.Context
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import com.fortind.zenith.ui.handCursor
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.PublicOff
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.fortind.zenith.R
import com.fortind.zenith.ui.Cursors
import com.fortind.zenith.mfm.MfmText
import com.fortind.zenith.timeline.Note
import com.fortind.zenith.timeline.Reactions
import com.fortind.zenith.timeline.NoteUser
import androidx.compose.material3.MenuDefaults
import com.fortind.zenith.timeline.Visibility
import com.fortind.zenith.timeline.firstPreviewLink
import com.fortind.zenith.ui.Avatar
import com.fortind.zenith.ui.labelRes
import com.fortind.zenith.ui.presenceDot
import com.fortind.zenith.ui.contextMenuTrigger
import com.fortind.zenith.ui.focusRing
import com.fortind.zenith.ui.mfm.MfmContent
import com.fortind.zenith.ui.mfm.MfmEnvironment
import com.fortind.zenith.ui.motion.rememberThreadBounds
import com.fortind.zenith.ui.motion.threadBounds
import com.fortind.zenith.ui.pointerHover
import com.fortind.zenith.ui.relativeTime
import androidx.compose.animation.animateContentSize
import com.fortind.zenith.ui.PointerClaims
import com.fortind.zenith.ui.LocalPointerClaims
import androidx.compose.runtime.CompositionLocalProvider

private const val LONG_TEXT_CHARS = 500
private const val LONG_TEXT_LINES = 15

internal fun Note.isLong(): Boolean =
    (text?.length ?: 0) > LONG_TEXT_CHARS || (text?.count { it == '\n' } ?: 0) >= LONG_TEXT_LINES

@Composable
fun NoteCard(
    note: Note,
    environment: NoteEnvironment,
    callbacks: NoteCallbacks,
    modifier: Modifier = Modifier,
    focal: Boolean = false,
    showReplyContext: Boolean = true,
    mutedWords: List<String>? = null,
    selectableText: Boolean = false,
) {
    var muteRevealed by rememberSaveable(note.id) { mutableStateOf(false) }
    if (!mutedWords.isNullOrEmpty() && !muteRevealed) {
        MutedNoteRow(words = mutedWords, onShow = { muteRevealed = true }, modifier = modifier)
        return
    }
    val target = note.target
    var hovered by remember { mutableStateOf(false) }
    var cwShown by rememberSaveable(target.id) { mutableStateOf(false) }
    var longExpanded by rememberSaveable(target.id) { mutableStateOf(false) }
    val reveal = NoteReveal(cwShown, { cwShown = !cwShown }, longExpanded, { longExpanded = !longExpanded })
    var menuOpen by remember { mutableStateOf(false) }
    var menuOffset by remember { mutableStateOf(DpOffset.Zero) }
    val popupAnchor = remember { PopupAnchor() }
    val pointerClaims = remember { PointerClaims() }
    val selected = environment.selectedNoteId == target.id
    val colors = MaterialTheme.colorScheme
    val container = when {
        focal -> Color.Transparent
        selected -> colors.surfaceContainerHigh
        hovered -> colors.surfaceContainerLow
        else -> Color.Transparent
    }
    val labels = rememberNoteActionLabels()
    val openMenu = { offset: DpOffset ->
        menuOffset = offset
        menuOpen = true
    }

    val sharedSource = environment.animate && !focal
    ThreadSourceBox(rowId = note.id, noteId = target.id, environment = environment, enabled = sharedSource, modifier = modifier) {
        Surface(
            onClick = {
                if (sharedSource) environment.motion?.armThread(note.id, target.id)
                callbacks.openThread(target)
            },
            enabled = !focal && !target.deleted,
            shape = RectangleShape,
            color = container,
            modifier = Modifier
                .fillMaxWidth()
                .selectedBar(colors.primary, show = selected && !focal)
                .hostedPopupAnchor(popupAnchor)
                .testTag("note")
                .focusRing(MaterialTheme.colorScheme.primary, RectangleShape)
                .pointerHover { hovered = it }
                .contextMenuTrigger(enabled = !target.deleted, claims = pointerClaims, onOpen = openMenu)
                .middleClickOpens(target, callbacks, enabled = !focal && !target.deleted, claims = pointerClaims)
                .onPreviewKeyEvent { event ->
                    val plain = !event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed
                    if (event.type != KeyEventType.KeyDown || !plain || target.deleted || target.isHidden) return@onPreviewKeyEvent false
                    val key = noteKeyFor(event.key, event.isShiftPressed) ?: return@onPreviewKeyEvent false
                    runNoteKey(key, target, environment, callbacks, reveal, collapsible = !focal, renoted = environment.isRenoted(target.id), openMenu = openMenu)
                }
                .semantics {
                    if (selected && !focal) this.selected = true
                    if (!target.deleted) {
                        val renoted = environment.isRenoted(target.id)
                        customActions = listOfNotNull(
                            CustomAccessibilityAction(labels.reply) { callbacks.reply(target); true },
                            CustomAccessibilityAction(labels.like) { callbacks.reactDefault(target); true },
                            CustomAccessibilityAction(labels.react) { callbacks.openReactionPicker(target); true },
                            CustomAccessibilityAction(if (renoted) labels.unrenote else labels.renote) {
                                if (renoted) callbacks.unrenote(target) else callbacks.renote(target)
                                true
                            },
                            if (environment.canQuote) CustomAccessibilityAction(labels.quote) { callbacks.quote(target); true } else null,
                            CustomAccessibilityAction(labels.copyLink) { callbacks.copyLink(target); true },
                            CustomAccessibilityAction(labels.openBrowser) { callbacks.openUrl(target.webUrl); true },
                            CustomAccessibilityAction(labels.more) { openMenu(DpOffset.Zero); true },
                        )
                    }
                },
        ) {
            CompositionLocalProvider(LocalPointerClaims provides pointerClaims) {
                Column(modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 2.dp)) {
                    if (note.isPureRenote) RenoteHeader(note, environment)
                    note.reactedWith?.let { ReactedHeader(it, target, environment) }
                    if (target.deleted) {
                        DeletedStub(R.string.note_deleted)
                    } else if (target.isHidden) {
                        DeletedStub(R.string.note_hidden)
                    } else {
                        NoteMain(target, environment, callbacks, focal, showReplyContext, reveal, selectableText)
                    }
                }
            }
        }
        NoteMenu(
            anchor = popupAnchor,
            note = target,
            expanded = menuOpen,
            offset = menuOffset,
            onDismiss = { menuOpen = false },
            environment = environment,
            callbacks = callbacks,
        )
    }
}

@Composable
private fun ThreadSourceBox(
    rowId: String,
    noteId: String,
    environment: NoteEnvironment,
    enabled: Boolean,
    modifier: Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val armed = enabled && environment.motion?.isThreadSource(rowId, noteId) == true
    val shared = rememberThreadBounds(noteId, armed)
    Box(
        modifier = modifier
            .threadBounds(shared, page = false)
            .then(if (armed) Modifier.background(MaterialTheme.colorScheme.surface) else Modifier),
        content = content,
    )
}

@Composable
private fun MutedNoteRow(words: List<String>, onShow: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("note:muted")
            .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
    ) {
        Text(
            text = stringResource(R.string.note_muted_words, words.joinToString(", ")),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onShow) { Text(stringResource(R.string.note_cw_show)) }
    }
}

@Composable
private fun NoteMain(
    note: Note,
    environment: NoteEnvironment,
    callbacks: NoteCallbacks,
    focal: Boolean,
    showReplyContext: Boolean,
    reveal: NoteReveal,
    selectableText: Boolean,
) {
    val presence = note.user.onlineStatus.labelRes()?.let { stringResource(it) }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Avatar(
            name = note.user.displayName,
            url = note.user.avatarUrl,
            size = if (focal) 48.dp else 40.dp,
            modifier = Modifier
                .presenceDot(note.user.onlineStatus, ring = MaterialTheme.colorScheme.surface, diameter = 10.dp)
                .mousePostDrag(note, callbacks)
                .combinedClickable(
                    onClickLabel = stringResource(R.string.person_menu_view),
                    onLongClickLabel = stringResource(R.string.note_drag_post),
                    onLongClick = { callbacks.startDrag(note) },
                ) { callbacks.openProfile(note.user) }
                .hoverCard(HoverTarget.Profile(note.user))
                .testTag("note:avatar")
                .semantics {
                    contentDescription = note.user.handle
                    if (presence != null) stateDescription = presence
                },
        )
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            NoteHeader(note, environment, callbacks)
            if (note.user.showsTicker()) InstanceTickerChip(note.user)
            if (showReplyContext) note.reply?.let { ReplyContext(it) }
            if (selectableText) {
                SelectionContainer { NoteContent(note, environment, callbacks, focal, reveal) }
            } else {
                NoteContent(note, environment, callbacks, focal, reveal)
            }
            if (note.reactions.isNotEmpty()) ReactionChips(note, environment, callbacks)
            NoteActionBar(note, environment, callbacks)
        }
    }
}

@Composable
private fun ReactedHeader(reaction: String, target: Note, environment: NoteEnvironment) {
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    val spoken = stringResource(R.string.note_reacted_with, Reactions.spokenName(reaction))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(start = 22.dp, bottom = 6.dp).clearAndSetSemantics { contentDescription = spoken },
    ) {
        Text(stringResource(R.string.note_reacted), style = MaterialTheme.typography.labelLarge, color = tint, maxLines = 1)
        ReactionGlyph(reaction, target.reactionEmojis, environment, sizeDp = 20)
    }
}

@Composable
private fun RenoteHeader(note: Note, environment: NoteEnvironment) {
    val nameEnvironment = remember(note.user, environment.mfm) { environment.mfm.writtenBy(note.user, environment.userEmoji(note.user)) }
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(start = 22.dp, bottom = 6.dp),
    ) {
        Icon(Icons.Default.Repeat, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
        MfmContent(
            nodes = note.user.nameMfm.ifEmpty { listOf(MfmText(note.user.username)) },
            environment = nameEnvironment,
            style = MaterialTheme.typography.labelLarge,
            color = tint,
            maxLines = 1,
            modifier = Modifier.weight(1f, fill = false).hoverCard(HoverTarget.Profile(note.user)),
        )
        Text(stringResource(R.string.note_renoted), style = MaterialTheme.typography.labelLarge, color = tint, maxLines = 1)
        Text("·", style = MaterialTheme.typography.labelMedium, color = tint, modifier = Modifier.semantics { hideFromAccessibility() })
        NoteTime(note, environment, style = MaterialTheme.typography.labelMedium, color = tint)
    }
}

@Composable
private fun ReplyContext(parent: Note) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(
            Icons.AutoMirrored.Filled.Reply,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = stringResource(R.string.note_replying_to, parent.user.handle),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun NoteHeader(note: Note, environment: NoteEnvironment, callbacks: NoteCallbacks? = null) {
    val nameEnvironment = remember(note.user, environment.mfm) { environment.mfm.writtenBy(note.user, environment.userEmoji(note.user)) }
    val subtle = MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        MfmContent(
            nodes = note.user.nameMfm.ifEmpty { listOf(MfmText(note.user.username)) },
            environment = nameEnvironment,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            modifier = Modifier.weight(1f, fill = false).then(if (callbacks != null) Modifier.hoverCard(HoverTarget.Profile(note.user)) else Modifier),
        )
        Text(
            text = note.user.handle,
            style = MaterialTheme.typography.bodyMedium,
            color = subtle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (note.user.isBot) {
            Icon(
                Icons.Default.SmartToy,
                contentDescription = stringResource(R.string.note_bot),
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(16.dp),
            )
        }
        VisibilityIcon(note)
        if (note.editedAtMillis != null) {
            val historyLabel = stringResource(R.string.note_edit_history_open)
            Icon(
                Icons.Default.Edit,
                contentDescription = stringResource(R.string.note_edited),
                tint = subtle,
                modifier = Modifier
                    .size(14.dp)
                    .then(
                        if (callbacks != null) {
                            Modifier
                                .handCursor()
                                .clickable(onClickLabel = historyLabel, role = Role.Button) { callbacks.showEditHistory(note) }
                        } else {
                            Modifier
                        },
                    ),
            )
        }
        NoteTime(
            note = note,
            environment = environment,
            style = MaterialTheme.typography.bodyMedium,
            color = subtle,
            modifier = if (callbacks != null) Modifier.mousePostDrag(note, callbacks).pointerHoverIcon(Cursors.Grab).testTag("note:time") else Modifier,
        )
    }
}

@Composable
private fun NoteTime(note: Note, environment: NoteEnvironment, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    Text(text = relativeTime(note.createdAtMillis, environment.now), style = style, color = color, maxLines = 1, modifier = modifier)
}

@Composable
private fun VisibilityIcon(note: Note) {
    val icon: ImageVector? = when (note.visibility) {
        Visibility.Public -> null
        Visibility.Home -> Icons.Default.Home
        Visibility.Followers -> Icons.Default.Lock
        Visibility.Specified -> Icons.Default.Mail
    }
    val label = when (note.visibility) {
        Visibility.Public -> null
        Visibility.Home -> stringResource(R.string.note_visibility_home)
        Visibility.Followers -> stringResource(R.string.note_visibility_followers)
        Visibility.Specified -> stringResource(R.string.note_visibility_specified)
    }
    if (icon != null) {
        Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
    }
    if (note.localOnly) {
        Icon(
            Icons.Default.PublicOff,
            contentDescription = stringResource(R.string.note_local_only),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp),
        )
    }
}

@Composable
private fun NoteContent(note: Note, environment: NoteEnvironment, callbacks: NoteCallbacks, focal: Boolean, reveal: NoteReveal) {
    val cw = note.cwMfm
    if (cw == null) {
        NoteBody(note, environment, callbacks, focal, reveal)
        return
    }
    val textEnvironment = remember(note.id, note.mentionHandles, environment.mfm) { environment.mfm.writtenIn(note, environment.noteEmoji(note)) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (cw.isEmpty()) {
            Text(stringResource(R.string.note_cw_default), style = MaterialTheme.typography.bodyLarge)
        } else {
            MfmContent(cw, textEnvironment, style = MaterialTheme.typography.bodyLarge)
        }
        CwToggle(reveal.cwShown, reveal.toggleCw)
        AnimatedVisibility(visible = reveal.cwShown) {
            NoteBody(note, environment, callbacks, focal, reveal)
        }
    }
}

@Composable
private fun CwToggle(shown: Boolean, onToggle: () -> Unit) {
    Surface(
        onClick = onToggle,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.heightIn(min = 32.dp),
    ) {
        Text(
            text = stringResource(if (shown) R.string.note_cw_hide else R.string.note_cw_show),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun NoteBody(note: Note, environment: NoteEnvironment, callbacks: NoteCallbacks, focal: Boolean, reveal: NoteReveal) {
    val textEnvironment = remember(note.id, note.mentionHandles, environment.mfm) { environment.mfm.writtenIn(note, environment.noteEmoji(note)) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (note.textMfm.isNotEmpty()) {
            if (!focal && note.isLong()) {
                CollapsibleText(note, textEnvironment, reveal.longExpanded, environment.reduceMotion, reveal.toggleLong)
            } else {
                MfmContent(note.textMfm, textEnvironment, style = bodyStyle(focal))
            }
        }
        if (note.files.isNotEmpty()) MediaGrid(note, environment, callbacks)
        note.poll?.let { poll ->
            PollView(
                poll = poll,
                noteId = note.id,
                now = environment.now,
                signedIn = environment.signedIn,
                onVote = { choices -> callbacks.vote(note, choices) },
                reduceMotion = environment.reduceMotion,
            )
        }
        val linkUrl = remember(note.textMfm) { firstPreviewLink(note.textMfm) }
        if (linkUrl != null) LinkPreviewSlot(linkUrl, environment, callbacks)
        val quoted = note.renote
        if (quoted != null && !note.isPureRenote) QuoteCard(quoted, environment, callbacks)
    }
}

@Composable
private fun bodyStyle(focal: Boolean) =
    if (focal) MaterialTheme.typography.bodyLarge.copy(fontSize = MaterialTheme.typography.titleMedium.fontSize) else MaterialTheme.typography.bodyLarge

@Composable
private fun CollapsibleText(note: Note, environment: MfmEnvironment, expanded: Boolean, reduceMotion: Boolean, onToggle: () -> Unit) {
    val surface = MaterialTheme.colorScheme.surface
    val sizing = if (reduceMotion) Modifier else Modifier.animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())
    Column {
        Box(modifier = sizing.then(if (expanded) Modifier else Modifier.heightIn(max = 240.dp).clipToBounds())) {
            MfmContent(note.textMfm, environment, style = MaterialTheme.typography.bodyLarge)
            if (!expanded) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(Brush.verticalGradient(0.6f to surface.copy(alpha = 0f), 1f to surface)),
                )
            }
        }
        TextButton(onClick = onToggle) {
            Text(stringResource(if (expanded) R.string.note_show_less else R.string.note_show_more))
        }
    }
}

@Composable
private fun QuoteCard(quoted: Note, environment: NoteEnvironment, callbacks: NoteCallbacks) {
    var hovered by remember { mutableStateOf(false) }
    val textEnvironment = remember(quoted.id, quoted.mentionHandles, environment.mfm) { environment.mfm.writtenIn(quoted, environment.noteEmoji(quoted)) }
    Surface(
        onClick = { callbacks.openThread(quoted) },
        enabled = !quoted.deleted,
        shape = MaterialTheme.shapes.medium,
        color = if (hovered) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().focusRing(MaterialTheme.colorScheme.primary, MaterialTheme.shapes.medium).pointerHover { hovered = it },
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (quoted.deleted) {
                DeletedStub(R.string.note_deleted)
                return@Column
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Avatar(name = quoted.user.displayName, url = quoted.user.avatarUrl, size = 24.dp)
                Box(modifier = Modifier.weight(1f)) { NoteHeader(quoted, environment) }
            }
            val summary = quoted.cwMfm ?: quoted.textMfm
            if (summary.isNotEmpty()) {
                MfmContent(summary, textEnvironment, style = MaterialTheme.typography.bodyMedium, maxLines = 6)
            }
            if (quoted.files.isNotEmpty() && quoted.cwMfm == null) MediaGrid(quoted, environment, callbacks)
        }
    }
}

@Composable
private fun DeletedStub(messageRes: Int) {
    Text(
        text = stringResource(messageRes),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 8.dp),
    )
}

@Composable
private fun NoteMenu(
    anchor: PopupAnchor,
    note: Note,
    expanded: Boolean,
    offset: DpOffset,
    onDismiss: () -> Unit,
    environment: NoteEnvironment,
    callbacks: NoteCallbacks,
) {
    HostedPopup(anchor, expanded) {
        DropdownMenu(expanded = true, onDismissRequest = onDismiss, offset = offset) {
            NoteMenuItems(note, environment, callbacks, onDismiss)
        }
    }
}

@Composable
fun NoteMenuItems(note: Note, environment: NoteEnvironment, callbacks: NoteCallbacks, onDismiss: () -> Unit) {
    val signedIn = environment.signedIn
    val mine = signedIn && environment.myUserId == note.user.id && !note.deleted
    SideEffect(note.id, signedIn) { if (signedIn) callbacks.checkBookmarked(note) }
    MenuItem(R.string.note_menu_view_thread) {
        onDismiss()
        callbacks.openThread(note)
    }
    if (signedIn) {
        val bookmarked = environment.isBookmarked(note.id)
        MenuItem(
            labelRes = if (bookmarked) R.string.note_menu_unbookmark else R.string.note_menu_bookmark,
            enabled = !environment.isCheckingBookmark(note.id),
        ) {
            onDismiss()
            callbacks.toggleBookmark(note)
        }
    }
    if (mine) {
        MenuItem(R.string.note_menu_edit) {
            onDismiss()
            callbacks.edit(note)
        }
    }
    if (note.editedAtMillis != null && !note.deleted) {
        MenuItem(R.string.note_menu_edit_history) {
            onDismiss()
            callbacks.showEditHistory(note)
        }
    }
    MenuItem(R.string.note_menu_copy_link) {
        onDismiss()
        callbacks.copyLink(note)
    }
    if (!note.text.isNullOrEmpty()) {
        MenuItem(R.string.note_menu_copy_text) {
            onDismiss()
            callbacks.copyText(note)
        }
    }
    MenuItem(R.string.note_menu_share) {
        onDismiss()
        callbacks.share(note)
    }
    MenuItem(R.string.note_menu_open_browser) {
        onDismiss()
        callbacks.openUrl(note.webUrl)
    }
    note.remoteUrl?.let { url ->
        MenuItem(R.string.note_menu_open_original) {
            onDismiss()
            callbacks.openUrl(url)
        }
    }
    if (mine && (note.visibility == Visibility.Public || note.visibility == Visibility.Home)) {
        MenuItem(if (environment.isPinned(note.id)) R.string.note_menu_unpin else R.string.note_menu_pin) {
            onDismiss()
            callbacks.togglePin(note)
        }
    }
    if (signedIn && !note.deleted) {
        MenuItem(
            labelRes = if (environment.isThreadMuted(note.id)) R.string.note_menu_unmute_thread else R.string.note_menu_mute_thread,
            enabled = !environment.isCheckingBookmark(note.id),
        ) {
            onDismiss()
            callbacks.toggleThreadMute(note)
        }
    }
    if (signedIn && !mine && !note.deleted) {
        PersonMenuItem(R.string.note_menu_mute, note.user, environment) {
            onDismiss()
            callbacks.muteAuthor(note)
        }
        PersonMenuItem(R.string.note_menu_hide_renotes, note.user, environment) {
            onDismiss()
            callbacks.hideAuthorRenotes(note)
        }
        PersonMenuItem(R.string.note_menu_block, note.user, environment, destructive = true) {
            onDismiss()
            callbacks.blockAuthor(note)
        }
        MenuItem(R.string.note_menu_report, destructive = true) {
            onDismiss()
            callbacks.report(note)
        }
    }
    if (mine) {
        if (note.visibility != Visibility.Specified) {
            MenuItem(R.string.note_menu_redraft, destructive = true) {
                onDismiss()
                callbacks.redraft(note)
            }
        }
        MenuItem(R.string.note_menu_delete, destructive = true) {
            onDismiss()
            callbacks.delete(note)
        }
    }
}

@Composable
private fun MenuItem(labelRes: Int, enabled: Boolean = true, destructive: Boolean = false, onClick: () -> Unit) {
    MenuItem(stringResource(labelRes), enabled, destructive, onClick)
}

@Composable
private fun MenuItem(label: String, enabled: Boolean = true, destructive: Boolean = false, onClick: () -> Unit) {
    val colors = if (destructive) MenuDefaults.itemColors(textColor = MaterialTheme.colorScheme.error) else MenuDefaults.itemColors()
    DropdownMenuItem(text = { Text(label) }, onClick = onClick, enabled = enabled, colors = colors)
}

@Composable
private fun PersonMenuItem(@StringRes template: Int, person: NoteUser, environment: NoteEnvironment, destructive: Boolean = false, onClick: () -> Unit) {
    val colors = if (destructive) MenuDefaults.itemColors(textColor = MaterialTheme.colorScheme.error) else MenuDefaults.itemColors()
    DropdownMenuItem(text = { PersonNameSentence(template, person, environment) }, onClick = onClick, colors = colors)
}

private val SelectedBarWidth = 4.dp

private fun Modifier.selectedBar(color: Color, show: Boolean): Modifier =
    if (!show) {
        this
    } else {
        drawWithContent {
            drawContent()
            val width = SelectedBarWidth.toPx()
            val left = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
            drawRect(color, topLeft = Offset(left, 0f), size = Size(width, size.height))
        }
    }

fun absoluteTime(context: Context, millis: Long): String =
    DateUtils.formatDateTime(
        context,
        millis,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR,
    )

@Composable
fun rememberAbsoluteTime(millis: Long): String {
    val context = LocalContext.current
    return remember(millis, context) { absoluteTime(context, millis) }
}
