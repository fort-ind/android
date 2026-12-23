@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)

package com.fortind.zenith.ui.chat

import android.content.ClipData
import android.net.Uri
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.fortind.zenith.R
import com.fortind.zenith.chat.ChatRoom
import com.fortind.zenith.chat.ChatRow
import com.fortind.zenith.chat.ConversationKey
import com.fortind.zenith.chat.chatRows
import com.fortind.zenith.timeline.NoteUser
import com.fortind.zenith.timeline.Reactions
import com.fortind.zenith.ui.Avatar
import com.fortind.zenith.ui.DialogSystemBars
import com.fortind.zenith.ui.collectNearListEnd
import com.fortind.zenith.ui.composer.DrivePickerOverlay
import com.fortind.zenith.ui.composer.rememberMediaReceiver
import com.fortind.zenith.ui.composer.stageForComposer
import com.fortind.zenith.ui.feed.FeedLoading
import com.fortind.zenith.ui.feed.ReactionPicker
import com.fortind.zenith.ui.feed.TooltipIconButton
import com.fortind.zenith.ui.handCursor
import com.fortind.zenith.ui.hasHardwareKeyboard
import com.fortind.zenith.ui.nav.claimCaptionBar
import com.fortind.zenith.ui.people.ModerationAction
import com.fortind.zenith.ui.people.PageKeyTarget
import com.fortind.zenith.ui.presenceDot
import com.fortind.zenith.ui.rememberNow
import com.fortind.zenith.ui.rememberReduceMotion
import com.fortind.zenith.ui.scrollbar
import com.fortind.zenith.ui.settings.ReauthorizePrompt
import com.fortind.zenith.ui.social.LocalNoteEnvironment
import com.fortind.zenith.ui.social.SocialUi
import kotlinx.coroutines.launch

private val ConversationMaxWidth = 840.dp
private const val LOAD_OLDER_THRESHOLD = 10
private const val NEAR_LATEST_ITEMS = 2
private const val PICK_FOR_TEXT = "text"

@Composable
fun ConversationPage(
    key: ConversationKey,
    ui: SocialUi,
    chat: ChatViewModel,
    actions: ChatActions,
    onBack: (() -> Unit)?,
) {
    val model = remember(chat, key) { chat.conversation(key) }
    val state by model.state.collectAsStateWithLifecycle()
    val inbox by chat.inbox.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val listState = rememberSaveable(key.encode(), saver = LazyListState.Saver) { LazyListState() }
    val focusRequester = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val environment = LocalNoteEnvironment.current
    var pickFor by rememberSaveable(key.encode()) { mutableStateOf<String?>(null) }
    var pickAnchor by remember { mutableStateOf<Rect?>(null) }
    var deleting by rememberSaveable(key.encode()) { mutableStateOf<String?>(null) }
    var leaving by rememberSaveable(key.encode()) { mutableStateOf(false) }
    var dropping by remember { mutableStateOf(false) }

    val writable = state.status == ConversationStatus.Ready && state.block == null
    LaunchedEffect(model, lifecycle, inbox.access) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.live() } }
    LaunchedEffect(model, lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.keepDraft() } }
    LaunchedEffect(model, lifecycle, writable) { if (writable) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.takeShares() } }
    ConversationEventsEffect(model, ui)
    DisposableEffect(ui.pageKeys, model) {
        val target = PageKeyTarget(onRefresh = model::retryLoad, onMoveTab = {})
        ui.pageKeys.target = target
        onDispose { if (ui.pageKeys.target === target) ui.pageKeys.target = null }
    }
    val hasKeyboard = hasHardwareKeyboard(LocalConfiguration.current)
    LaunchedEffect(model, hasKeyboard, writable) { if (hasKeyboard && writable) focusRequester.requestFocus() }

    val receiver = rememberMediaReceiver(
        reader = chat.reader,
        onMedia = { uris -> uris.firstOrNull()?.let(model::attach) },
        onDragOver = { dropping = it },
    )
    val attachPicked = { uris: List<Uri> ->
        scope.launch { stageForComposer(context, chat.reader, uris.take(1)).firstOrNull()?.let(model::attach) }
        Unit
    }

    val room = state.room
    val user = state.user
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        modifier = Modifier.testTag("chat:conversation").then(if (writable) Modifier.contentReceiver(receiver) else Modifier),
        topBar = {
            ConversationBar(
                user = user,
                room = room,
                onBack = onBack,
                onOpenTitle = when {
                    state.status == ConversationStatus.Gone -> null
                    room != null -> ({ actions.openInfo(room.id) })
                    user != null -> ({ actions.openPerson(user) })
                    else -> null
                },
                actions = {
                    if (state.status != ConversationStatus.Gone) {
                        if (room != null) {
                            TooltipIconButton(label = stringResource(R.string.chat_room_info), icon = Icons.Outlined.Info, onClick = { actions.openInfo(room.id) })
                        }
                        ConversationMenu(key, user, room, state.myUserId, chat, actions, onLeave = { leaving = true })
                    }
                },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            Column(modifier = Modifier.fillMaxSize().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (state.status) {
                        ConversationStatus.Loading -> FeedLoading()
                        ConversationStatus.Failed -> ChatMessagePane(
                            shape = MaterialShapes.Sunny,
                            icon = Icons.Outlined.CloudOff,
                            title = stringResource(R.string.chat_conversation_failed_title),
                            body = stringResource(R.string.chat_failed_body),
                            action = stringResource(R.string.feed_retry),
                            onAction = model::retryLoad,
                        )
                        ConversationStatus.NeedsPermission -> Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.TopCenter) {
                            Box(Modifier.widthIn(max = 480.dp)) { ReauthorizePrompt(R.string.chat_permission_title, R.string.chat_permission_body) }
                        }
                        ConversationStatus.Gone -> ChatMessagePane(
                            shape = MaterialShapes.Cookie9Sided,
                            icon = Icons.Outlined.PersonOff,
                            title = stringResource(R.string.chat_conversation_gone_title),
                            body = stringResource(R.string.chat_conversation_gone_body),
                        )
                        ConversationStatus.Ready -> MessageList(
                            state = state,
                            model = model,
                            listState = listState,
                            ui = ui,
                            canReact = inbox.canWrite,
                            onOpenProfile = actions.openPerson,
                            onPickReaction = { message, at ->
                                pickAnchor = at
                                pickFor = message
                                ui.feed.loadUnicodeEmoji()
                            },
                            onDelete = { deleting = it },
                        )
                    }
                }
                if (state.status == ConversationStatus.Ready) {
                    val block = state.block
                    val width = Modifier.widthIn(max = ConversationMaxWidth)
                    if (block != null) {
                        SendBlockedBar(
                            block = block,
                            onSignInAgain = ui.feed::requestPermission,
                            onUnblock = { state.person?.let { ui.peopleActions.moderate(it, ModerationAction.Unblock) } },
                            modifier = width,
                        )
                    } else {
                        MessageBox(
                            model = model,
                            state = state,
                            name = room?.name ?: user?.displayName,
                            focusRequester = focusRequester,
                            animateMedia = environment.animate,
                            onPickEmoji = { at ->
                                pickAnchor = at
                                pickFor = PICK_FOR_TEXT
                                ui.feed.loadUnicodeEmoji()
                            },
                            onPickFromDrive = { chat.drive.open(model::attachFromDrive) },
                            onPicked = attachPicked,
                            modifier = width,
                        )
                    }
                }
            }
            if (dropping) DropOverlay()
        }
    }

    pickFor?.let { target ->
        ChatEmojiPicker(
            ui = ui,
            anchor = pickAnchor,
            forText = target == PICK_FOR_TEXT,
            onPick = { emoji ->
                if (target == PICK_FOR_TEXT) {
                    model.insert(emoji)
                } else {
                    state.messages.firstOrNull { it.id == target }?.let { model.addReaction(it, emoji) }
                }
            },
            onDismiss = {
                pickFor = null
                if (target == PICK_FOR_TEXT) focusRequester.requestFocus()
            },
        )
    }
    val doomed = deleting?.let { id -> state.messages.firstOrNull { it.id == id } }
    if (doomed != null) {
        ConfirmDialog(
            title = stringResource(R.string.chat_delete_title),
            body = stringResource(R.string.chat_delete_body),
            confirm = stringResource(R.string.chat_delete_confirm),
            onConfirm = { model.delete(doomed) },
            onDismiss = { deleting = null },
        )
    }
    if (leaving && room != null) LeaveRoomDialog(room, owned = state.isRoomOwner, chat = chat, onDismiss = { leaving = false })
    ChatDrivePicker(chat.drive)
}

@Composable
private fun ConversationBar(
    user: NoteUser?,
    room: ChatRoom?,
    onBack: (() -> Unit)?,
    onOpenTitle: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit,
) {
    val navigation: (@Composable () -> Unit)? = onBack?.let { back ->
        { TooltipIconButton(label = stringResource(R.string.person_back), icon = Icons.AutoMirrored.Filled.ArrowBack, onClick = back) }
    }
    val title = @Composable { compact: Boolean -> ConversationTitle(user, room, compact, onOpenTitle) }
    if (claimCaptionBar(navigation = navigation, title = { title(true) }, actions = actions)) return
    TopAppBar(
        title = { title(false) },
        navigationIcon = { navigation?.invoke() },
        actions = actions,
        windowInsets = WindowInsets(0),
    )
}

@Composable
private fun ConversationTitle(user: NoteUser?, room: ChatRoom?, compact: Boolean, onOpen: (() -> Unit)?) {
    val size = if (compact) 28.dp else 40.dp
    val label = stringResource(if (room != null) R.string.chat_room_info else R.string.chat_view_profile)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .clip(MaterialTheme.shapes.large)
            .handCursor()
            .clickable(enabled = onOpen != null, onClickLabel = label, onClick = { onOpen?.invoke() })
            .padding(horizontal = 4.dp, vertical = if (compact) 0.dp else 4.dp)
            .semantics(mergeDescendants = true) { heading() },
    ) {
        when {
            room != null -> {
                RoomAvatar(room, size = size)
                Text(room.name, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            user != null -> {
                Avatar(user.displayName, user.avatarUrl, Modifier.presenceDot(user.onlineStatus, ring = MaterialTheme.colorScheme.surface, diameter = if (compact) 8.dp else 12.dp), size)
                Column {
                    UserNameText(user, MaterialTheme.typography.titleMediumEmphasized)
                    if (!compact) {
                        Text(
                            text = user.handle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationMenu(
    key: ConversationKey,
    user: NoteUser?,
    room: ChatRoom?,
    myUserId: String?,
    chat: ChatViewModel,
    actions: ChatActions,
    onLeave: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    if (user == null && room == null) return
    Box {
        TooltipIconButton(label = stringResource(R.string.chat_more), icon = Icons.Default.MoreVert, onClick = { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ConversationMenuItems(key, user.takeIf { room == null }, room, myUserId, chat, actions, onLeave = { onLeave() }) { open = false }
        }
    }
}

@Composable
private fun ConversationEventsEffect(model: ConversationModel, ui: SocialUi) {
    val resources = LocalResources.current
    LaunchedEffect(model, ui.snackbar, resources) {
        model.events.collect { event ->
            val message = when (event) {
                ConversationEvent.DeleteFailed -> R.string.chat_delete_failed
                ConversationEvent.ReactionFailed -> R.string.chat_reaction_failed
                ConversationEvent.MissingPermission -> R.string.chat_write_permission
                ConversationEvent.MessageNotFound -> R.string.chat_message_not_found
                ConversationEvent.ShareTrimmed -> R.string.chat_share_trimmed
                is ConversationEvent.AttachmentRefused -> R.string.attachment_unreadable
            }
            launch { ui.snackbar.showSnackbar(resources.getString(message)) }
        }
    }
}

@Composable
private fun MessageList(
    state: ConversationUiState,
    model: ConversationModel,
    listState: LazyListState,
    ui: SocialUi,
    canReact: Boolean,
    onOpenProfile: (NoteUser) -> Unit,
    onPickReaction: (String, Rect?) -> Unit,
    onDelete: (String) -> Unit,
) {
    val now by rememberNow()
    val reduceMotion = rememberReduceMotion()
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val uriHandler = LocalUriHandler.current
    val copied = stringResource(R.string.note_text_copied)
    val recent by ui.feed.recentReactions.collectAsStateWithLifecycle(initialValue = emptyList())
    val rows = remember(state.messages, state.outgoing, state.myUserId, state.localKeys) {
        chatRows(state.messages, state.outgoing, state.myUserId, state.localKeys)
    }
    val openProfile by rememberUpdatedState(onOpenProfile)
    val pickReaction by rememberUpdatedState(onPickReaction)
    val askDelete by rememberUpdatedState(onDelete)
    val callbacks = remember(model, ui, uriHandler, clipboard, copied) {
        BubbleCallbacks(
            openProfile = { openProfile(it) },
            openImage = ui.openImage,
            openUrl = uriHandler::openUri,
            pickReaction = { message, at -> pickReaction(message.id, at) },
            react = model::addReaction,
            toggleReaction = model::toggleReaction,
            copy = { message ->
                scope.launch {
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(copied, message.text.orEmpty())))
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) ui.snackbar.showSnackbar(copied)
                }
            },
            delete = { askDelete(it.id) },
            retry = model::retry,
            discard = model::discard,
        )
    }

    LaunchedEffect(listState, model) {
        collectNearListEnd(
            threshold = LOAD_OLDER_THRESHOLD,
            lastVisible = { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 },
            total = { listState.layoutInfo.totalItemsCount },
            onNearEnd = { model.loadOlder() },
        )
    }
    val atLatest by remember(listState) { computedStateOf { listState.firstVisibleItemIndex <= NEAR_LATEST_ITEMS } }
    var unseen by remember(model) { mutableIntStateOf(0) }
    var lastNewest by remember(model) { mutableStateOf<String?>(null) }
    val newest = rows.firstOrNull() as? ChatRow.Bubble
    LaunchedEffect(newest?.key) {
        val before = lastNewest
        lastNewest = newest?.key
        if (before == null || newest == null || rows.none { it.key == before }) return@LaunchedEffect
        when {
            newest.mine || atLatest -> if (reduceMotion) listState.scrollToItem(0) else listState.animateScrollToItem(0)
            else -> unseen += rows.takeWhile { it.key != before }.count { it is ChatRow.Bubble }
        }
    }
    LaunchedEffect(atLatest) { if (atLatest) unseen = 0 }
    LaunchedEffect(state.highlightedId) {
        val index = rows.indexOfFirst { (it as? ChatRow.Bubble)?.message?.id == state.highlightedId }
        if (state.highlightedId != null && index >= 0) {
            if (reduceMotion) listState.scrollToItem(index) else listState.animateScrollToItem(index)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            reverseLayout = true,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            modifier = Modifier.fillMaxSize().scrollbar(listState).testTag("chat:messages"),
        ) {
            items(rows, key = { it.key }, contentType = { if (it is ChatRow.Day) "day" else "bubble" }) { row ->
                ChatRowFrame(ConversationMaxWidth, if (reduceMotion) Modifier else Modifier.animateItem()) {
                    when (row) {
                        is ChatRow.Day -> DayDivider(dayLabel(row.startMillis, now))
                        is ChatRow.Bubble -> ChatBubbleRow(
                            row = row,
                            inRoom = state.room != null,
                            myUserId = state.myUserId,
                            fallbackUser = state.user,
                            highlighted = row.message != null && row.message.id == state.highlightedId,
                            canReact = canReact,
                            recentReactions = recent,
                            callbacks = callbacks,
                        )
                    }
                }
            }
            item(key = "start", contentType = "start") { ListStart(state, onRetry = { model.loadOlder(force = true) }) }
        }
        JumpToLatest(
            visible = !atLatest,
            unseen = unseen,
            reduceMotion = reduceMotion,
            onClick = { scope.launch { if (reduceMotion) listState.scrollToItem(0) else listState.animateScrollToItem(0) } },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
}

@Composable
private fun ListStart(state: ConversationUiState, onRetry: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(16.dp)) {
        val quiet = MaterialTheme.colorScheme.onSurfaceVariant
        val notice = when {
            state.olderFailed -> stringResource(R.string.chat_older_failed)
            state.olderUnavailable -> stringResource(R.string.chat_older_unavailable)
            !state.olderEnded -> null
            state.room != null -> stringResource(R.string.chat_start_room, state.room.name)
            state.user != null -> stringResource(R.string.chat_start_person, state.user.displayName)
            else -> null
        }
        if (state.loadingOlder) LoadingIndicator()
        if (notice != null) Text(notice, style = MaterialTheme.typography.bodyMedium, color = quiet, textAlign = TextAlign.Center)
        if (state.olderFailed) TextButton(onClick = onRetry) { Text(stringResource(R.string.feed_retry)) }
    }
}

@Composable
private fun JumpToLatest(visible: Boolean, unseen: Int, reduceMotion: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val spatial = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val effects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    AnimatedVisibility(
        visible = visible,
        enter = if (reduceMotion) EnterTransition.None else scaleIn(spatial) + fadeIn(effects),
        exit = if (reduceMotion) ExitTransition.None else scaleOut(spatial) + fadeOut(effects),
        modifier = modifier,
    ) {
        BadgedBox(badge = { if (unseen > 0) Badge { Text(cappedCount(unseen)) } }) {
            SmallFloatingActionButton(onClick = onClick, modifier = Modifier.testTag("chat:latest")) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = stringResource(R.string.chat_jump_latest))
            }
        }
    }
}

@Composable
private fun DropOverlay() {
    val colors = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp)
            .background(colors.primaryContainer.copy(alpha = 0.88f), MaterialTheme.shapes.extraLarge)
            .border(3.dp, colors.primary, MaterialTheme.shapes.extraLarge)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Default.AttachFile, contentDescription = null, tint = colors.onPrimaryContainer)
            Text(stringResource(R.string.chat_box_drop), style = MaterialTheme.typography.headlineSmall, color = colors.onPrimaryContainer)
        }
    }
}

@Composable
private fun ChatEmojiPicker(ui: SocialUi, anchor: Rect?, forText: Boolean, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val environment = LocalNoteEnvironment.current
    val emojis by ui.feed.emojis.collectAsStateWithLifecycle()
    val unicode by ui.feed.unicodeEmoji.collectAsStateWithLifecycle()
    val recent by ui.feed.recentReactions.collectAsStateWithLifecycle(initialValue = emptyList())
    LaunchedEffect(ui.feed) { ui.feed.loadUnicodeEmoji() }
    ReactionPicker(
        allowSensitive = true,
        environment = environment,
        emojis = emojis,
        unicode = unicode,
        recent = recent,
        onPick = { picked -> onPick(if (Reactions.isCustom(picked)) ":${Reactions.customName(picked)}:" else picked) },
        onDismiss = onDismiss,
        anchor = anchor,
        title = stringResource(if (forText) R.string.chat_emoji_title else R.string.picker_title),
    )
}

@Composable
private fun ChatDrivePicker(browser: DriveBrowser) {
    val picker by browser.state.collectAsStateWithLifecycle()
    val shown = picker ?: return
    Dialog(onDismissRequest = browser::close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        DialogSystemBars(coversScreen = true)
        DrivePickerOverlay(picker = shown, attachedIds = emptySet(), slots = 1, actions = browser, onClose = browser::close)
    }
}
