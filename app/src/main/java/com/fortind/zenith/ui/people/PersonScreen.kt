package com.fortind.zenith.ui.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.core.layout.WindowSizeClass
import com.fortind.zenith.R
import com.fortind.zenith.people.FollowListKind
import com.fortind.zenith.people.UserDetail
import com.fortind.zenith.timeline.NoteListKey
import com.fortind.zenith.timeline.UserNotesTab
import com.fortind.zenith.ui.PrimaryButton
import com.fortind.zenith.ui.StatusMessage
import com.fortind.zenith.ui.feed.FeedMaxWidth
import com.fortind.zenith.ui.feed.TimelineList
import com.fortind.zenith.ui.feed.TimelineListCallbacks
import com.fortind.zenith.ui.feed.TimelineStatus
import com.fortind.zenith.ui.feed.TooltipIconButton
import com.fortind.zenith.ui.handCursor
import com.fortind.zenith.ui.home.ReauthorizeBanner
import com.fortind.zenith.ui.nav.claimCaptionBar
import com.fortind.zenith.ui.rememberReduceMotion
import com.fortind.zenith.ui.rememberTopBarReveal
import com.fortind.zenith.ui.revealTopBarOnWheel
import com.fortind.zenith.ui.social.LocalNoteEnvironment
import com.fortind.zenith.ui.social.SocialUi
import com.fortind.zenith.ui.verticalScrollWithBar
import com.fortind.zenith.ui.nav.AppDestination
import com.fortind.zenith.ui.nav.OnTabReselected
import com.fortind.zenith.ui.nav.scrollToTop
import com.fortind.zenith.ui.nav.expand
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.ui.graphics.vector.ImageVector
import com.fortind.zenith.ui.SkeletonProfile

val PersonListWidth: Dp = 440.dp

enum class PersonLayout { Stacked, Split }

enum class PersonTab(val labelRes: Int, val descriptionRes: Int, val notesTab: UserNotesTab?) {
    Notes(R.string.person_tab_notes, R.string.person_tab_notes, UserNotesTab.Notes),
    Replies(R.string.person_tab_replies, R.string.person_tab_replies_description, UserNotesTab.NotesAndReplies),
    Media(R.string.person_tab_media, R.string.person_tab_media, UserNotesTab.Media),
    Bookmarks(R.string.person_tab_bookmarks, R.string.person_tab_bookmarks, null),
}

@Composable
fun rememberPersonLayout(): PersonLayout {
    val size = currentWindowAdaptiveInfoV2().windowSizeClass
    return if (size.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_LARGE_LOWER_BOUND)) PersonLayout.Split else PersonLayout.Stacked
}

private fun PersonTab.listKey(userId: String): NoteListKey = when (val tab = notesTab) {
    null -> NoteListKey.Bookmarks
    else -> NoteListKey.UserNotes(userId, tab)
}

private val UserDetail.limited: Boolean get() = isSuspended || hasMoved

@Composable
fun PersonPage(
    userId: String,
    ui: SocialUi,
    onBack: (() -> Unit)?,
    onOpenList: (FollowListKind) -> Unit,
    own: OwnProfileActions? = null,
) {
    val people by ui.people.uiState.collectAsStateWithLifecycle()
    val person = people.person(userId)
    val detail = person.detail
    val user = person.user
    val environment = LocalNoteEnvironment.current
    val reduceMotion = rememberReduceMotion()
    val layout = rememberPersonLayout()
    val wide = currentWindowAdaptiveInfoV2().windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND) && layout == PersonLayout.Stacked
    val listState = rememberSaveable(userId, saver = LazyListState.Saver) { LazyListState() }
    val status = person.status

    SideEffect(ui.people, userId) { ui.people.open(userId) }
    SideEffect(ui.people, userId, status) {
        if (status == PersonStatus.Idle) ui.people.open(userId)
    }
    SideEffect(ui.people, own != null) { if (own != null) ui.people.refreshPending() }

    val refresh: () -> Unit = {
        val target = ui.pageKeys.target
        if (target != null) target.onRefresh() else ui.people.refresh(userId)
    }

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val topBarReveal = rememberTopBarReveal(
        behavior = scrollBehavior,
        reduceMotion = reduceMotion,
        canScrollBack = { listState.canScrollBackward },
    )
    val navigation: (@Composable () -> Unit)? = onBack?.let { back ->
        {
            TooltipIconButton(
                label = stringResource(R.string.person_back),
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                onClick = back,
            )
        }
    }
    val title: @Composable () -> Unit = { user?.let { PersonTitle(it, environment) } }
    val actions: @Composable RowScope.() -> Unit = {
        TooltipIconButton(label = stringResource(R.string.person_refresh), icon = Icons.Default.Refresh, onClick = refresh)
    }
    val inCaptionBar = claimCaptionBar(navigation = navigation, title = title, actions = actions)
    val splitHeaderScroll = rememberScrollState()
    OnTabReselected(AppDestination.PROFILE, enabled = own != null) {
        listState.scrollToTop(animate = !reduceMotion)
        splitHeaderScroll.scrollToTop(animate = !reduceMotion)
        scrollBehavior.state.expand(animate = !reduceMotion)
    }
    Scaffold(
        modifier = Modifier
            .nestedScroll(scrollBehavior.nestedScrollConnection)
            .revealTopBarOnWheel(topBarReveal)
            .testTag("person:page"),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            if (!inCaptionBar) {
                TopAppBar(
                    title = title,
                    navigationIcon = { navigation?.invoke() },
                    actions = actions,
                    windowInsets = WindowInsets(0),
                    scrollBehavior = scrollBehavior,
                )
            }
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when {
                user == null && status == PersonStatus.NotFound -> PersonMessage(
                    icon = Icons.Outlined.PersonOff,
                    title = stringResource(R.string.person_not_found_title),
                    body = stringResource(R.string.person_not_found_body),
                )
                user == null && status == PersonStatus.Failed -> PersonMessage(
                    icon = Icons.Outlined.CloudOff,
                    title = stringResource(R.string.person_failed_title),
                    body = stringResource(R.string.person_failed_body),
                    actionLabel = stringResource(R.string.feed_retry),
                    onAction = { ui.people.refresh(userId) },
                )
                user == null -> SkeletonProfile(Modifier.align(Alignment.TopCenter))
                else -> {
                    val header = @Composable {
                        PersonHeader(
                            user = user,
                            detail = detail,
                            environment = environment,
                            wide = wide,
                            busy = person.busy,
                            own = own,
                            pending = people.pending,
                            actions = ui.peopleActions,
                            onOpenList = onOpenList,
                        )
                    }
                    when {
                        detail != null && detail.limited -> LimitedAccount(header, detail, ui.peopleActions)
                        layout == PersonLayout.Split -> Column(
                            modifier = Modifier.fillMaxSize().verticalScrollWithBar(splitHeaderScroll),
                        ) { header() }
                        else -> PersonNotes(
                            userId = userId,
                            ui = ui,
                            isOwn = own != null,
                            listState = listState,
                            header = header,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PersonPostsPane(userId: String, ui: SocialUi, isOwn: Boolean) {
    val people by ui.people.uiState.collectAsStateWithLifecycle()
    val detail = people.person(userId).detail
    val listState = rememberSaveable(userId, saver = LazyListState.Saver) { LazyListState() }
    val reduceMotion = rememberReduceMotion()
    OnTabReselected(AppDestination.PROFILE, enabled = isOwn) { listState.scrollToTop(animate = !reduceMotion) }
    if (detail?.limited != true) {
        PersonNotes(
            userId = userId,
            ui = ui,
            isOwn = isOwn,
            listState = listState,
            header = null,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun PersonNotes(
    userId: String,
    ui: SocialUi,
    isOwn: Boolean,
    listState: LazyListState,
    header: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val people by ui.people.uiState.collectAsStateWithLifecycle()
    val feed by ui.feed.uiState.collectAsStateWithLifecycle()
    val detail = people.person(userId).detail
    val environment = LocalNoteEnvironment.current
    val reduceMotion = rememberReduceMotion()
    val tabs = remember(isOwn) { if (isOwn) PersonTab.entries.toList() else PersonTab.entries.filter { it != PersonTab.Bookmarks } }
    var tab by rememberSaveable(userId) { mutableStateOf(PersonTab.Notes) }
    val key = tab.listKey(userId)
    val timeline = feed.list(key)
    val pinnedKey = NoteListKey.Pinned(userId)
    val tabsIndex = if (header == null) 0 else 1

    val listIdle = timeline.status == TimelineStatus.Idle
    SideEffect(ui.feed, key, listIdle, feed.signedIn) {
        if (listIdle && (key != NoteListKey.Bookmarks || feed.signedIn)) ui.feed.loadList(key)
    }
    val pinnedIdle = feed.list(pinnedKey).status == TimelineStatus.Idle
    SideEffect(ui.feed, detail?.pinnedNotes, pinnedIdle) {
        detail?.pinnedNotes?.let { ui.feed.seedList(pinnedKey, it) }
    }
    SideEffect(ui.pageKeys.bookmarksRequested, isOwn) {
        if (ui.pageKeys.bookmarksRequested && isOwn) {
            tab = PersonTab.Bookmarks
            ui.pageKeys.bookmarksRequested = false
        }
    }
    LaunchedEffect(tab) {
        if (listState.firstVisibleItemIndex > tabsIndex) listState.scrollToItem(tabsIndex)
    }

    val refresh = {
        ui.people.refresh(userId)
        ui.feed.loadList(key)
    }
    val currentRefresh by rememberUpdatedState(refresh)
    val currentTabs by rememberUpdatedState(tabs)
    val currentTab by rememberUpdatedState(tab)
    val moveTab = { step: Int ->
        val index = currentTabs.indexOf(currentTab)
        tab = currentTabs[(index + step).mod(currentTabs.size)]
    }
    DisposableEffect(ui.pageKeys, userId) {
        val target = PageKeyTarget(onRefresh = { currentRefresh() }, onMoveTab = { moveTab(it) })
        ui.pageKeys.target = target
        onDispose { if (ui.pageKeys.target === target) ui.pageKeys.target = null }
    }

    val listCallbacks = remember(ui.feed, key) {
        TimelineListCallbacks(
            onLoadMore = { ui.feed.loadMoreList(key) },
            onRetry = { ui.feed.loadList(key) },
            onRefresh = { currentRefresh() },
            onShowPending = {},
            onLogIn = ui.feed::logIn,
            onAtTop = {},
            onVisibleNotes = {},
        )
    }
    Box(
        modifier = modifier.onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown && event.isCtrlPressed && event.key == Key.Tab) {
                moveTab(if (event.isShiftPressed) -1 else 1)
                true
            } else {
                false
            }
        },
    ) {
        TimelineList(
            kind = null,
            timeline = timeline,
            listState = listState,
            environment = environment,
            noteCallbacks = ui.callbacks,
            callbacks = listCallbacks,
            reduceMotion = reduceMotion,
            fullHeader = header,
            stickyHeader = {
                PersonTabs(tabs = tabs, selected = tab, onSelect = { tab = it })
            },
            pinned = if (tab == PersonTab.Notes) feed.list(pinnedKey).items else emptyList(),
            banner = if (feed.needsPermission) {
                { ReauthorizeBanner(onDismiss = ui.feed::permissionPromptHandled) }
            } else {
                null
            },
            emptyBody = if (tab == PersonTab.Bookmarks) R.string.bookmarks_empty_body else R.string.person_notes_empty,
        )
    }
}

@Composable
fun PersonTabs(tabs: List<PersonTab>, selected: PersonTab, onSelect: (PersonTab) -> Unit, modifier: Modifier = Modifier) {
    SegmentTabs(
        count = tabs.size,
        isSelected = { tabs[it] == selected },
        onSelect = { onSelect(tabs[it]) },
        label = { stringResource(tabs[it].labelRes) },
        description = { stringResource(tabs[it].descriptionRes) },
        testTag = { "person:tab:${tabs[it].name}" },
        modifier = modifier,
    )
}

@Composable
fun SegmentTabs(
    count: Int,
    isSelected: (Int) -> Boolean,
    onSelect: (Int) -> Unit,
    label: @Composable (Int) -> String,
    description: @Composable (Int) -> String,
    testTag: (Int) -> String,
    modifier: Modifier = Modifier,
) {
    Surface(color = MaterialTheme.colorScheme.surface, modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = FeedMaxWidth)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        ) {
            repeat(count) { index ->
                val spoken = description(index)
                ToggleButton(
                    checked = isSelected(index),
                    onCheckedChange = { onSelect(index) },
                    colors = ToggleButtonDefaults.colors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    shapes = when (index) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        count - 1 -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    contentPadding = ToggleButtonDefaults.contentPaddingFor(ToggleButtonDefaults.MinHeight),
                    modifier = Modifier
                        .weight(1f)
                        .testTag(testTag(index))
                        .handCursor()
                        .semantics {
                            role = Role.RadioButton
                            contentDescription = spoken
                        },
                ) {
                    Text(label(index), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LimitedAccount(header: @Composable () -> Unit, detail: UserDetail, actions: PeopleActions) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScrollWithBar(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(modifier = Modifier.widthIn(max = FeedMaxWidth).fillMaxWidth()) { header() }
        Spacer(Modifier.size(24.dp))
        Box(modifier = Modifier.widthIn(max = 480.dp).padding(horizontal = 16.dp)) {
            StatusMessage(
                shape = MaterialShapes.Slanted,
                icon = Icons.Outlined.PersonOff,
                title = stringResource(if (detail.isSuspended) R.string.person_suspended_title else R.string.person_moved_title),
                body = stringResource(if (detail.isSuspended) R.string.person_suspended_body else R.string.person_moved_body),
            ) {
                PrimaryButton(stringResource(R.string.person_menu_open_browser), { actions.openInBrowser(detail.user.profileUrl) })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PersonMessage(icon: ImageVector, title: String, body: String, actionLabel: String? = null, onAction: () -> Unit = {}) {
    Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        Box(modifier = Modifier.widthIn(max = 480.dp)) {
            StatusMessage(shape = MaterialShapes.Cookie9Sided, icon = icon, title = title, body = body) {
                if (actionLabel != null) PrimaryButton(actionLabel, onAction)
            }
        }
    }
}

@Composable
fun PersonByHandlePage(
    username: String,
    host: String?,
    ui: SocialUi,
    onBack: () -> Unit,
    onOpenList: (String, FollowListKind) -> Unit,
) {
    val people by ui.people.uiState.collectAsStateWithLifecycle()
    val handle = PeopleViewModel.handleKey(username, host)
    val userId = people.handles[handle]
    SideEffect(ui.people, handle) { ui.people.openHandle(username, host) }
    if (userId != null) {
        PersonPage(userId = userId, ui = ui, onBack = onBack, onOpenList = { kind -> onOpenList(userId, kind) })
    } else if (handle in people.failedHandles) {
        PersonMessage(
            icon = Icons.Outlined.PersonOff,
            title = stringResource(R.string.person_not_found_title),
            body = stringResource(R.string.person_not_found_body),
            actionLabel = stringResource(R.string.feed_retry),
            onAction = { ui.people.openHandle(username, host) },
        )
    } else {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) { SkeletonProfile() }
    }
}
