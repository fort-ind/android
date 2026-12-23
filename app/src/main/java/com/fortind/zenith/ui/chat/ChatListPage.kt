@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.fortind.zenith.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fortind.zenith.R
import com.fortind.zenith.chat.ChatAccess
import com.fortind.zenith.chat.ChatConversation
import com.fortind.zenith.chat.ChatInboxState
import com.fortind.zenith.chat.ChatInvitation
import com.fortind.zenith.chat.ChatMessage
import com.fortind.zenith.chat.ChatRoom
import com.fortind.zenith.chat.ConversationKey
import com.fortind.zenith.timeline.NoteUser
import com.fortind.zenith.ui.Avatar
import com.fortind.zenith.ui.PullThresholdHaptic
import com.fortind.zenith.ui.contextMenuTrigger
import com.fortind.zenith.ui.feed.FeedLoading
import com.fortind.zenith.ui.feed.HostedPopup
import com.fortind.zenith.ui.feed.PopupAnchor
import com.fortind.zenith.ui.feed.TooltipIconButton
import com.fortind.zenith.ui.feed.hostedPopupAnchor
import com.fortind.zenith.ui.nav.AppDestination
import com.fortind.zenith.ui.nav.CaptionTopAppBar
import com.fortind.zenith.ui.nav.OnTabReselected
import com.fortind.zenith.ui.nav.scrollToTop
import com.fortind.zenith.ui.people.PageKeyTarget
import com.fortind.zenith.ui.people.SegmentTabs
import com.fortind.zenith.ui.presenceDot
import com.fortind.zenith.ui.rememberNow
import com.fortind.zenith.ui.rememberReduceMotion
import com.fortind.zenith.ui.scrollbar
import com.fortind.zenith.ui.settings.ReauthorizePrompt
import com.fortind.zenith.ui.social.SocialUi

private const val MAX_BADGE_COUNT = 99

enum class ChatTab(val labelRes: Int) { People(R.string.chat_tab_people), Rooms(R.string.chat_tab_rooms) }

@Composable
fun ChatListPage(
    ui: SocialUi,
    chat: ChatViewModel,
    actions: ChatActions,
    opened: ConversationKey?,
    twoPane: Boolean,
    showNewChatButton: Boolean,
) {
    val selected = opened.takeIf { twoPane }
    val inbox by chat.inbox.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(ChatTab.People) }
    var followed by rememberSaveable { mutableStateOf<String?>(null) }
    var newChat by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(opened) {
        val key = opened?.encode()
        if (key == followed) return@LaunchedEffect
        followed = key
        when (opened) {
            is ConversationKey.Person -> tab = ChatTab.People
            is ConversationKey.Room -> tab = ChatTab.Rooms
            null -> Unit
        }
    }
    val peopleList = rememberLazyListState()
    val roomsList = rememberLazyListState()
    val listState = if (tab == ChatTab.People) peopleList else roomsList
    val reduceMotion = rememberReduceMotion()
    val ready = inbox.access == ChatAccess.Ready

    DisposableEffect(ui.pageKeys, chat) {
        val target = PageKeyTarget(
            onRefresh = chat::refresh,
            onMoveTab = { step -> tab = ChatTab.entries[(tab.ordinal + step).mod(ChatTab.entries.size)] },
        )
        ui.pageKeys.target = target
        onDispose { if (ui.pageKeys.target === target) ui.pageKeys.target = null }
    }
    OnTabReselected(AppDestination.CHAT) { listState.scrollToTop(animate = !reduceMotion) }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        modifier = Modifier.testTag("chat:page"),
        topBar = {
            CaptionTopAppBar(
                title = { Text(stringResource(R.string.chat_title), modifier = Modifier.semantics { heading() }) },
                actions = {
                    if (ready) {
                        TooltipIconButton(label = stringResource(R.string.chat_refresh), icon = Icons.Default.Refresh, onClick = chat::refresh)
                        if (!showNewChatButton && inbox.canWrite) {
                            TooltipIconButton(label = stringResource(R.string.chat_new), icon = Icons.Default.EditNote, onClick = { newChat = true })
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (showNewChatButton && inbox.canWrite) {
                val expanded by remember(listState) { computedStateOf { listState.firstVisibleItemIndex == 0 } }
                val label = stringResource(R.string.chat_new)
                ExtendedFloatingActionButton(
                    onClick = { newChat = true },
                    expanded = expanded || reduceMotion,
                    icon = { Icon(Icons.Default.EditNote, contentDescription = null) },
                    text = { Text(label) },
                    modifier = Modifier.semantics { contentDescription = label }.testTag("chat:new"),
                )
            }
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when (inbox.access) {
                ChatAccess.Pending -> FeedLoading()
                ChatAccess.Guest -> ChatMessagePane(
                    shape = MaterialShapes.Pill,
                    icon = Icons.Outlined.ChatBubbleOutline,
                    title = stringResource(R.string.chat_guest_title),
                    body = stringResource(R.string.chat_guest_body),
                    action = stringResource(R.string.chat_guest_sign_in),
                    onAction = chat::logIn,
                )
                ChatAccess.NeedsPermission -> Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.TopCenter) {
                    Box(modifier = Modifier.widthIn(max = 480.dp)) {
                        ReauthorizePrompt(R.string.chat_permission_title, R.string.chat_permission_body)
                    }
                }
                ChatAccess.Unavailable -> ChatMessagePane(
                    shape = MaterialShapes.Cookie9Sided,
                    icon = Icons.Outlined.Lock,
                    title = stringResource(R.string.chat_unavailable_title),
                    body = stringResource(R.string.chat_unavailable_body),
                )
                ChatAccess.Ready -> ReadyInbox(inbox, chat, actions, selected, tab, { tab = it }, listState)
            }
        }
    }
    if (newChat) {
        NewChatDialog(
            chat = chat,
            inbox = inbox,
            onOpen = { user ->
                newChat = false
                actions.open(ConversationKey.Person(user.id))
            },
            onDismiss = { newChat = false },
        )
    }
}

@Composable
fun ChatPlaceholder(chat: ChatViewModel) {
    val inbox by chat.inbox.collectAsStateWithLifecycle()
    if (inbox.access != ChatAccess.Ready) return
    ChatMessagePane(
        shape = MaterialShapes.Pill,
        icon = Icons.Outlined.ChatBubbleOutline,
        title = stringResource(R.string.chat_placeholder_title),
        body = stringResource(R.string.chat_placeholder_body),
    )
}

@Composable
private fun ReadyInbox(
    inbox: ChatInboxState,
    chat: ChatViewModel,
    actions: ChatActions,
    selected: ConversationKey?,
    tab: ChatTab,
    onTab: (ChatTab) -> Unit,
    listState: LazyListState,
) {
    val searching by remember(chat) { computedStateOf { chat.searchText.text.isNotBlank() } }
    Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        SearchField(chat, Modifier.widthIn(max = ChatContentMaxWidth).fillMaxWidth().padding(horizontal = 16.dp))
        if (searching) {
            SearchResults(inbox, chat, actions)
            return@Column
        }
        SegmentTabs(
            count = ChatTab.entries.size,
            isSelected = { ChatTab.entries[it] == tab },
            onSelect = { onTab(ChatTab.entries[it]) },
            label = { index ->
                val label = stringResource(ChatTab.entries[index].labelRes)
                val count = inbox.unreadFor(ChatTab.entries[index])
                if (count == 0) label else stringResource(R.string.chat_tab_with_count, label, cappedCount(count))
            },
            description = { index ->
                val label = stringResource(ChatTab.entries[index].labelRes)
                val count = inbox.unreadFor(ChatTab.entries[index])
                if (count == 0) label else pluralStringResource(R.plurals.chat_tab_unread, count, count, label)
            },
            testTag = { "chat:tab:${ChatTab.entries[it].name}" },
        )
        ConversationList(inbox, chat, actions, selected, tab, listState)
    }
}

private fun ChatInboxState.unreadFor(tab: ChatTab): Int = if (tab == ChatTab.People) unreadPeople else unreadRooms

fun cappedCount(count: Int): String = if (count > MAX_BADGE_COUNT) "$MAX_BADGE_COUNT+" else count.toString()

@Composable
private fun SearchField(chat: ChatViewModel, modifier: Modifier) {
    TextField(
        state = chat.searchText,
        placeholder = { Text(stringResource(R.string.chat_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = if (chat.searchText.text.isEmpty()) {
            null
        } else {
            { TooltipIconButton(label = stringResource(R.string.chat_search_clear), icon = Icons.Default.Close, onClick = { chat.searchText.clearText() }) }
        },
        lineLimits = TextFieldLineLimits.SingleLine,
        shape = MaterialTheme.shapes.extraLarge,
        colors = pillFieldColors(),
        modifier = modifier.testTag("chat:search"),
    )
}

@Composable
fun pillFieldColors(container: Color = MaterialTheme.colorScheme.surfaceContainerHigh) = TextFieldDefaults.colors(
    focusedContainerColor = container,
    unfocusedContainerColor = container,
    disabledContainerColor = container,
    errorContainerColor = container,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    disabledIndicatorColor = Color.Transparent,
    errorIndicatorColor = Color.Transparent,
)

@Composable
private fun ConversationList(
    inbox: ChatInboxState,
    chat: ChatViewModel,
    actions: ChatActions,
    selected: ConversationKey?,
    tab: ChatTab,
    listState: LazyListState,
) {
    val uiState by chat.uiState.collectAsStateWithLifecycle()
    val rows = if (tab == ChatTab.People) inbox.people else inbox.rooms
    val invitations = if (tab == ChatTab.Rooms) inbox.invitations else emptyList()
    val now by rememberNow()
    var leaving by rememberSaveable { mutableStateOf<String?>(null) }
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(inbox.loading) { if (!inbox.loading) pulled = false }
    val pullState = rememberPullToRefreshState()
    val refreshing = pulled && inbox.loading
    PullThresholdHaptic(pullState, refreshing)
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            pulled = true
            chat.refresh()
        },
        state = pullState,
        modifier = Modifier.fillMaxSize(),
        indicator = {
            PullToRefreshDefaults.LoadingIndicator(state = pullState, isRefreshing = refreshing, modifier = Modifier.align(Alignment.TopCenter))
        },
    ) {
        LazyColumn(
            state = listState,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            modifier = Modifier.fillMaxSize().scrollbar(listState).testTag("chat:list"),
        ) {
            invitations(invitations, uiState.busy, chat)
            itemsIndexed(rows, key = { _, row -> row.key.encode() }, contentType = { _, _ -> "conversation" }) { index, row ->
                ConversationRow(
                    row = row,
                    index = index,
                    count = rows.size,
                    selected = row.key == selected,
                    myUserId = inbox.myUserId,
                    now = now,
                    chat = chat,
                    actions = actions,
                    onLeave = { leaving = it.id },
                )
            }
            if (rows.isEmpty() && invitations.isEmpty()) {
                item(key = "status", contentType = "status") { EmptyInbox(inbox, tab, chat) }
            }
        }
    }
    val room = leaving?.let(inbox::room)
    if (room != null) LeaveRoomDialog(room, owned = room.ownerId == inbox.myUserId, chat = chat, onDismiss = { leaving = null })
}

@Composable
private fun LazyItemScope.EmptyInbox(inbox: ChatInboxState, tab: ChatTab, chat: ChatViewModel) {
    Box(modifier = Modifier.fillParentMaxWidth()) {
        when {
            inbox.failed -> ChatMessagePane(
                shape = MaterialShapes.Sunny,
                icon = Icons.Outlined.CloudOff,
                title = stringResource(R.string.chat_failed_title),
                body = stringResource(R.string.chat_failed_body),
                action = stringResource(R.string.feed_retry),
                onAction = chat::refresh,
            )
            !inbox.loaded -> FeedLoading()
            tab == ChatTab.People -> ChatMessagePane(
                shape = MaterialShapes.Pill,
                icon = Icons.Outlined.ChatBubbleOutline,
                title = stringResource(R.string.chat_people_empty_title),
                body = stringResource(R.string.chat_people_empty_body),
            )
            else -> ChatMessagePane(
                shape = MaterialShapes.Cookie9Sided,
                icon = Icons.Outlined.Forum,
                title = stringResource(R.string.chat_rooms_empty_title),
                body = stringResource(R.string.chat_rooms_empty_body),
            )
        }
    }
}

private fun LazyListScope.invitations(invitations: List<ChatInvitation>, busy: Set<String>, chat: ChatViewModel) {
    if (invitations.isEmpty()) return
    item(key = "invitations", contentType = "header") {
        Text(
            text = stringResource(R.string.chat_invitations_title, invitations.size),
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.widthIn(max = ChatContentMaxWidth).fillMaxWidth().padding(8.dp).semantics { heading() },
        )
    }
    itemsIndexed(invitations, key = { _, it -> "invitation:${it.id}" }, contentType = { _, _ -> "invitation" }) { index, invitation ->
        InvitationRow(invitation, index, invitations.size, busy = invitation.id in busy, chat = chat)
    }
    item(key = "invitations:end", contentType = "gap") { Box(Modifier.size(12.dp)) }
}

@Composable
private fun InvitationRow(invitation: ChatInvitation, index: Int, count: Int, busy: Boolean, chat: ChatViewModel) {
    val joinDescription = stringResource(R.string.chat_invitation_join_description, invitation.room.name)
    val ignoreDescription = stringResource(R.string.chat_invitation_ignore_description, invitation.room.name)
    SegmentedListItem(
        shapes = ListItemDefaults.segmentedShapes(index, count),
        leadingContent = { RoomAvatar(invitation.room) },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val from = invitation.user?.let { stringResource(R.string.chat_invitation_from, it.displayName) }
                Text(from ?: stringResource(R.string.chat_invitation_from_unknown))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { chat.join(invitation) },
                        enabled = !busy,
                        modifier = Modifier.semantics { contentDescription = joinDescription },
                    ) { Text(stringResource(R.string.chat_invitation_join)) }
                    TextButton(
                        onClick = { chat.ignore(invitation) },
                        enabled = !busy,
                        modifier = Modifier.semantics { contentDescription = ignoreDescription },
                    ) { Text(stringResource(R.string.chat_invitation_ignore)) }
                }
            }
        },
        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.widthIn(max = ChatContentMaxWidth).fillMaxWidth(),
    ) { Text(invitation.room.name, style = MaterialTheme.typography.titleMedium) }
}

@Composable
private fun ConversationRow(
    row: ChatConversation,
    index: Int,
    count: Int,
    selected: Boolean,
    myUserId: String?,
    now: Long,
    chat: ChatViewModel,
    actions: ChatActions,
    onLeave: (ChatRoom) -> Unit,
) {
    val resources = LocalResources.current
    val anchor = remember { PopupAnchor() }
    var menuAt by remember { mutableStateOf<DpOffset?>(null) }
    val weight = if (row.unread) FontWeight.Bold else null
    val user = row.user
    val room = row.room
    Box(modifier = Modifier.widthIn(max = ChatContentMaxWidth).fillMaxWidth().hostedPopupAnchor(anchor)) {
        SegmentedListItem(
            selected = selected,
            onClick = { actions.open(row.key) },
            shapes = ListItemDefaults.segmentedShapes(index, count),
            onLongClick = { menuAt = DpOffset.Zero },
            onLongClickLabel = stringResource(R.string.chat_row_menu),
            leadingContent = {
                if (room != null) {
                    RoomAvatar(room)
                } else {
                    Avatar(
                        name = user?.displayName.orEmpty(),
                        url = user?.avatarUrl,
                        size = 48.dp,
                        modifier = if (user == null) Modifier else Modifier.presenceDot(user.onlineStatus, ring = MaterialTheme.colorScheme.surfaceContainer),
                    )
                }
            },
            supportingContent = {
                Text(
                    text = remember(row, resources, myUserId) { row.preview(resources, myUserId) },
                    fontWeight = weight,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            trailingContent = {
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.last?.let { Text(conversationTime(it.createdAtMillis, now), style = MaterialTheme.typography.labelMedium) }
                    if (row.unread) {
                        val unread = stringResource(R.string.chat_unread)
                        Badge(containerColor = MaterialTheme.colorScheme.primary, modifier = Modifier.size(10.dp).semantics { contentDescription = unread })
                    } else if (room?.isMuted == true) {
                        Icon(Icons.Default.NotificationsOff, contentDescription = stringResource(R.string.chat_muted), modifier = Modifier.size(16.dp))
                    }
                }
            },
            colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            modifier = Modifier.fillMaxWidth().contextMenuTrigger(onOpen = { menuAt = it }).testTag("chat:row"),
        ) {
            when {
                room != null -> Text(room.name, style = MaterialTheme.typography.titleMedium, fontWeight = weight, maxLines = 1, overflow = TextOverflow.Ellipsis)
                user != null -> UserNameText(user, MaterialTheme.typography.titleMedium.let { if (weight == null) it else it.copy(fontWeight = weight) })
            }
        }
        HostedPopup(anchor, menuAt != null) {
            DropdownMenu(expanded = true, onDismissRequest = { menuAt = null }, offset = menuAt ?: DpOffset.Zero) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.chat_open)) },
                    onClick = {
                        menuAt = null
                        actions.open(row.key)
                    },
                )
                ConversationMenuItems(row.key, user, room, myUserId, chat, actions, onLeave) { menuAt = null }
            }
        }
    }
}

@Composable
fun ConversationMenuItems(
    key: ConversationKey,
    user: NoteUser?,
    room: ChatRoom?,
    myUserId: String?,
    chat: ChatViewModel,
    actions: ChatActions,
    onLeave: (ChatRoom) -> Unit,
    onDismiss: () -> Unit,
) {
    val item = @Composable { label: String, destructive: Boolean, action: () -> Unit ->
        DropdownMenuItem(
            text = { Text(label, color = if (destructive) MaterialTheme.colorScheme.error else Color.Unspecified) },
            onClick = {
                onDismiss()
                action()
            },
        )
    }
    actions.openInWindow?.let { openInWindow ->
        DropdownMenuItem(
            text = { Text(stringResource(R.string.chat_open_window)) },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
            onClick = {
                onDismiss()
                openInWindow(key)
            },
        )
    }
    if (user != null) item(stringResource(R.string.chat_view_profile), false) { actions.openPerson(user) }
    if (room != null) {
        val owned = room.ownerId == myUserId
        item(stringResource(R.string.chat_room_info), false) { actions.openInfo(room.id) }
        if (!owned) {
            item(stringResource(if (room.isMuted) R.string.chat_unmute_room else R.string.chat_mute_room), false) { chat.setMuted(room, !room.isMuted) }
        }
        item(stringResource(if (owned) R.string.chat_delete_room else R.string.chat_leave_room), true) { onLeave(room) }
    }
}

@Composable
private fun SearchResults(inbox: ChatInboxState, chat: ChatViewModel, actions: ChatActions) {
    val uiState by chat.uiState.collectAsStateWithLifecycle()
    val search = uiState.search
    val results = search.results
    val now by rememberNow()
    val listState = rememberLazyListState()
    when {
        search.failed -> ChatMessagePane(
            shape = MaterialShapes.Sunny,
            icon = Icons.Outlined.CloudOff,
            title = stringResource(R.string.chat_search_failed_title),
            body = stringResource(R.string.chat_search_failed_body),
            action = stringResource(R.string.feed_retry),
            onAction = chat::retrySearch,
        )
        search.loading && results == null -> FeedLoading()
        results == null -> Text(
            text = stringResource(R.string.chat_search_short),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(24.dp),
        )
        results.isEmpty() -> ChatMessagePane(
            shape = MaterialShapes.Cookie9Sided,
            icon = Icons.Outlined.SearchOff,
            title = stringResource(R.string.chat_search_empty_title),
            body = stringResource(if (search.incomplete) R.string.chat_search_incomplete else R.string.chat_search_empty_body),
        )
        else -> LazyColumn(
            state = listState,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            modifier = Modifier.fillMaxSize().scrollbar(listState).testTag("chat:results"),
        ) {
            itemsIndexed(results, key = { _, it -> it.id }, contentType = { _, _ -> "result" }) { index, message ->
                SearchResultRow(message, index, results.size, inbox, now) {
                    val key = inbox.myUserId?.let(message::conversation) ?: return@SearchResultRow
                    chat.conversation(key).openAt(message.id)
                    actions.open(key)
                }
            }
            if (search.incomplete) {
                item(key = "incomplete", contentType = "notice") {
                    Text(
                        text = stringResource(R.string.chat_search_incomplete),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = ChatContentMaxWidth).padding(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchResultRow(message: ChatMessage, index: Int, count: Int, inbox: ChatInboxState, now: Long, onOpen: () -> Unit) {
    val resources = LocalResources.current
    val room = message.toRoomId?.let { inbox.room(it) ?: message.toRoom }
    val other = inbox.myUserId?.let(message::otherUser)
    val mine = message.fromUserId == inbox.myUserId
    val summary = remember(message, resources) { message.summary(resources) }
    SegmentedListItem(
        onClick = onOpen,
        shapes = ListItemDefaults.segmentedShapes(index, count),
        leadingContent = {
            if (room != null) RoomAvatar(room, size = 40.dp) else Avatar(name = other?.displayName.orEmpty(), url = other?.avatarUrl)
        },
        supportingContent = {
            val sender = message.fromUser
            Text(
                text = when {
                    mine -> stringResource(R.string.chat_preview_you, summary)
                    room != null && sender != null -> stringResource(R.string.chat_preview_sender, sender.displayName, summary)
                    else -> summary
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = { Text(conversationTime(message.createdAtMillis, now), style = MaterialTheme.typography.labelMedium) },
        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.widthIn(max = ChatContentMaxWidth).fillMaxWidth(),
    ) {
        if (room != null) {
            Text(room.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else if (other != null) {
            UserNameText(other, MaterialTheme.typography.titleSmall)
        }
    }
}
