@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.fortind.zenith.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.core.layout.WindowSizeClass
import com.fortind.zenith.R
import com.fortind.zenith.chat.ChatInboxState
import com.fortind.zenith.chat.MAX_ROOM_DESCRIPTION
import com.fortind.zenith.chat.MAX_ROOM_MEMBERS
import com.fortind.zenith.chat.MAX_ROOM_NAME
import com.fortind.zenith.timeline.NoteUser
import com.fortind.zenith.ui.Avatar
import com.fortind.zenith.ui.DialogSystemBars
import com.fortind.zenith.ui.feed.FeedLoading
import com.fortind.zenith.ui.feed.TooltipIconButton
import com.fortind.zenith.ui.rememberInitialFocus
import com.fortind.zenith.ui.scrollbar

@Composable
fun NewChatDialog(chat: ChatViewModel, inbox: ChatInboxState, onOpen: (NoteUser) -> Unit, onDismiss: () -> Unit) {
    var makingRoom by rememberSaveable { mutableStateOf(false) }
    val uiState by chat.uiState.collectAsStateWithLifecycle()
    val name = rememberTextFieldState()
    val description = rememberTextFieldState()
    val created = uiState.roomCreation == RoomCreationState.Created
    val discard = {
        chat.peopleText.clearText()
        chat.discardRoomDraft()
    }
    LaunchedEffect(created) {
        if (created) {
            chat.peopleText.clearText()
            onDismiss()
        }
    }
    DisposableEffect(chat) {
        onDispose { chat.resetRoomCreation() }
    }
    ChatDialogFrame(
        title = stringResource(if (makingRoom) R.string.chat_new_room else R.string.chat_new),
        onBack = if (makingRoom) ({ makingRoom = false }) else null,
        chat = chat,
        onDismiss = {
            discard()
            onDismiss()
        },
    ) {
        if (makingRoom) {
            NewRoomForm(chat, inbox, uiState, name, description)
        } else {
            PeoplePicker(
                chat = chat,
                inbox = inbox,
                excluded = emptySet(),
                onPick = { user ->
                    discard()
                    onOpen(user)
                },
                header = {
                    SegmentedListItem(
                        onClick = { makingRoom = true },
                        shapes = ListItemDefaults.segmentedShapes(0, 1),
                        leadingContent = { Icon(Icons.Default.GroupAdd, contentDescription = null) },
                        supportingContent = { Text(pluralStringResource(R.plurals.chat_new_room_supporting, MAX_ROOM_MEMBERS + 1, MAX_ROOM_MEMBERS + 1)) },
                        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp).testTag("chat:newRoom"),
                    ) { Text(stringResource(R.string.chat_new_room)) }
                },
            )
        }
    }
}

@Composable
fun InviteDialog(chat: ChatViewModel, inbox: ChatInboxState, excluded: Set<String>, onInvite: (NoteUser) -> Unit, onDismiss: () -> Unit) {
    ChatDialogFrame(title = stringResource(R.string.chat_room_invite_people), onBack = null, chat = chat, onDismiss = onDismiss) {
        PeoplePicker(
            chat = chat,
            inbox = inbox,
            excluded = excluded,
            onPick = { user ->
                chat.peopleText.clearText()
                onInvite(user)
                onDismiss()
            },
        )
    }
}

@Composable
private fun ChatDialogFrame(
    title: String,
    onBack: (() -> Unit)?,
    chat: ChatViewModel,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val size = currentWindowAdaptiveInfoV2().windowSizeClass
    val floating = size.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND) &&
        size.isHeightAtLeastBreakpoint(WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND)
    val close = {
        chat.peopleText.clearText()
        onDismiss()
    }
    Dialog(
        onDismissRequest = { if (onBack != null) onBack() else close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        DialogSystemBars(coversScreen = !floating)
        Box(modifier = if (floating) Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp) else Modifier, contentAlignment = Alignment.Center) {
            Surface(
                shape = if (floating) MaterialTheme.shapes.extraLarge else RectangleShape,
                color = if (floating) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface,
                modifier = if (floating) Modifier.widthIn(max = 560.dp).heightIn(max = 640.dp) else Modifier.fillMaxSize(),
            ) {
                Scaffold(
                    containerColor = Color.Transparent,
                    contentWindowInsets = if (floating) WindowInsets(0) else WindowInsets.safeDrawing,
                    topBar = {
                        TopAppBar(
                            title = { Text(title, modifier = Modifier.semantics { heading() }) },
                            navigationIcon = {
                                TooltipIconButton(
                                    label = stringResource(if (onBack != null) R.string.person_back else R.string.chat_new_close),
                                    icon = if (onBack != null) Icons.AutoMirrored.Filled.ArrowBack else Icons.Default.Close,
                                    onClick = onBack ?: close,
                                )
                            },
                            windowInsets = if (floating) WindowInsets(0) else TopAppBarDefaults.windowInsets,
                            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                        )
                    },
                ) { padding ->
                    Column(modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp), content = content)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.NewRoomForm(
    chat: ChatViewModel,
    inbox: ChatInboxState,
    uiState: ChatUiState,
    name: TextFieldState,
    description: TextFieldState,
) {
    val invitees = uiState.invitees
    val creating = uiState.roomCreation == RoomCreationState.Creating
    val valid = name.text.isNotBlank() && name.text.length <= MAX_ROOM_NAME && description.text.length <= MAX_ROOM_DESCRIPTION
    PeoplePicker(
        chat = chat,
        inbox = inbox,
        excluded = invitees.mapTo(HashSet()) { it.id },
        onPick = chat::addInvitee,
        enabled = invitees.size < MAX_ROOM_MEMBERS,
        focusSearch = false,
        modifier = Modifier.weight(1f),
        aboveSearch = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                OutlinedTextField(
                    state = name,
                    label = { Text(stringResource(R.string.chat_room_name)) },
                    isError = name.text.length > MAX_ROOM_NAME,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    modifier = Modifier.fillMaxWidth().focusRequester(rememberInitialFocus()).testTag("chat:roomName"),
                )
                OutlinedTextField(
                    state = description,
                    label = { Text(stringResource(R.string.chat_room_description)) },
                    isError = description.text.length > MAX_ROOM_DESCRIPTION,
                    lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 4),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(pluralStringResource(R.plurals.chat_room_invite_limit, MAX_ROOM_MEMBERS, MAX_ROOM_MEMBERS), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (invitees.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        invitees.forEach { user ->
                            val remove = stringResource(R.string.chat_room_remove_invitee, user.displayName)
                            InputChip(
                                selected = true,
                                onClick = { chat.removeInvitee(user.id) },
                                label = { Text(user.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                avatar = { Avatar(user.displayName, user.avatarUrl, size = 24.dp) },
                                trailingIcon = { Icon(Icons.Default.Close, contentDescription = null) },
                                modifier = Modifier.widthIn(max = 240.dp).semantics { contentDescription = remove },
                            )
                        }
                    }
                }
            }
        },
    )
    if (uiState.roomCreation == RoomCreationState.Failed) {
        Text(stringResource(R.string.chat_action_failed), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
    }
    BusyButton(
        label = stringResource(R.string.chat_room_create),
        busy = creating || ChatViewModel.CREATE_ROOM in uiState.busy,
        enabled = valid,
        onClick = { chat.createRoom(name.text.toString(), description.text.toString(), invitees) },
        modifier = Modifier.align(Alignment.End).padding(vertical = 16.dp).testTag("chat:createRoom"),
    )
}

@Composable
private fun PeoplePicker(
    chat: ChatViewModel,
    inbox: ChatInboxState,
    excluded: Set<String>,
    onPick: (NoteUser) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    focusSearch: Boolean = true,
    header: (@Composable () -> Unit)? = null,
    aboveSearch: (@Composable () -> Unit)? = null,
) {
    val uiState by chat.uiState.collectAsStateWithLifecycle()
    val search = uiState.people
    val blank = chat.peopleText.text.isBlank()
    val recent = remember(inbox.people) { inbox.people.mapNotNull { it.user } }
    val shown = (if (blank) recent else search.people).filter { it.id !in excluded }
    val listState = rememberLazyListState()
    val focus = if (focusSearch) Modifier.focusRequester(rememberInitialFocus()) else Modifier
    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        contentPadding = PaddingValues(bottom = 24.dp),
        modifier = modifier.fillMaxWidth().scrollbar(listState),
    ) {
        if (aboveSearch != null) item(key = "above", contentType = "above") { aboveSearch() }
        item(key = "search", contentType = "search") {
            TextField(
                state = chat.peopleText,
                enabled = enabled,
                placeholder = { Text(stringResource(R.string.chat_new_people_hint)) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                supportingText = { Text(stringResource(R.string.chat_new_people_help)) },
                lineLimits = TextFieldLineLimits.SingleLine,
                shape = MaterialTheme.shapes.extraLarge,
                colors = pillFieldColors(MaterialTheme.colorScheme.surfaceContainerHighest),
                modifier = Modifier.fillMaxWidth().then(focus).testTag("chat:people"),
            )
        }
        if (blank && header != null) item(key = "header", contentType = "header") { header() }
        if (blank && shown.isNotEmpty()) {
            item(key = "recent", contentType = "title") {
                Text(
                    stringResource(R.string.chat_new_recent),
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(8.dp).semantics { heading() },
                )
            }
        }
        itemsIndexed(shown, key = { _, user -> user.id }, contentType = { _, _ -> "person" }) { index, user ->
            PersonRow(user, index, shown.size, onClick = { if (enabled) onPick(user) })
        }
        if (!blank && shown.isEmpty()) {
            item(key = "status", contentType = "status") {
                when {
                    search.failed -> Text(stringResource(R.string.chat_new_people_failed), modifier = Modifier.padding(16.dp))
                    search.loading || search.query.isEmpty() -> FeedLoading()
                    else -> Text(stringResource(R.string.chat_new_people_empty), modifier = Modifier.padding(16.dp))
                }
            }
        }
    }
}
