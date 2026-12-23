@file:OptIn(
    ExperimentalMaterial3AdaptiveApi::class,
)

package com.fortind.zenith.ui.nav

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isCaptionBarVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.MenuOpen
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.Badge
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDragHandle
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.layout.PaneExpansionState
import androidx.compose.material3.adaptive.layout.PaneMotionDefaults
import androidx.compose.material3.adaptive.layout.ThreePaneScaffoldRole
import androidx.compose.material3.adaptive.layout.ThreePaneScaffoldScope
import androidx.compose.material3.adaptive.layout.rememberPaneExpansionState
import androidx.compose.material3.adaptive.navigation.BackNavigationBehavior
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.LocalListDetailSceneScope
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.adaptive.navigationsuite.rememberNavigationSuiteScaffoldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.scene.Scene
import androidx.navigation3.ui.NavDisplay
import androidx.navigation3.ui.defaultPopTransitionSpec
import androidx.navigation3.ui.defaultPredictivePopTransitionSpec
import androidx.navigation3.ui.defaultTransitionSpec
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.window.core.layout.WindowSizeClass
import com.fortind.zenith.R
import com.fortind.zenith.ZenithApplication
import com.fortind.zenith.chat.ConversationKey
import com.fortind.zenith.net.NetworkId
import com.fortind.zenith.settings.ThemeMode
import com.fortind.zenith.shortcuts.LauncherShortcut
import com.fortind.zenith.shortcuts.LauncherShortcuts
import com.fortind.zenith.shortcuts.ShortcutTarget
import com.fortind.zenith.timeline.TimelineKind
import com.fortind.zenith.ui.Cursors
import com.fortind.zenith.ui.OfflineBanner
import com.fortind.zenith.ui.chat.ChatActions
import com.fortind.zenith.ui.chat.ChatEventsEffect
import com.fortind.zenith.ui.chat.ChatListPage
import com.fortind.zenith.ui.chat.ChatPlaceholder
import com.fortind.zenith.ui.chat.ChatViewModel
import com.fortind.zenith.ui.chat.ConversationPage
import com.fortind.zenith.ui.chat.RoomInfoPage
import com.fortind.zenith.ui.chat.cappedCount
import com.fortind.zenith.ui.contextMenuTrigger
import com.fortind.zenith.ui.discovery.AnnouncementsPage
import com.fortind.zenith.ui.discovery.HashtagsPage
import com.fortind.zenith.ui.discovery.SearchResultsPage
import com.fortind.zenith.ui.discovery.TagPage
import com.fortind.zenith.ui.feed.ThreadPane
import com.fortind.zenith.ui.feed.ThreadPlaceholder
import com.fortind.zenith.ui.feed.ThreadWindowActions
import com.fortind.zenith.ui.feed.TooltipIconButton
import com.fortind.zenith.ui.games.GamesScreen
import com.fortind.zenith.ui.games.GamesViewModel
import com.fortind.zenith.ui.handCursor
import com.fortind.zenith.ui.home.HomeDetailPlaceholder
import com.fortind.zenith.ui.home.HomeScreen
import com.fortind.zenith.ui.motion.EntryVisibilityScope
import com.fortind.zenith.ui.motion.LocalSharedTransitionScope
import com.fortind.zenith.ui.motion.PAGE_MOTION_MS
import com.fortind.zenith.ui.motion.PageSlideDistance
import com.fortind.zenith.ui.motion.fadeThrough
import com.fortind.zenith.ui.motion.pageArrival
import com.fortind.zenith.ui.motion.pageBack
import com.fortind.zenith.ui.motion.pageBackPreview
import com.fortind.zenith.ui.motion.pageForward
import com.fortind.zenith.ui.motion.rememberThreadBounds
import com.fortind.zenith.ui.motion.threadBounds
import com.fortind.zenith.ui.notifications.NotificationsScreen
import com.fortind.zenith.ui.notifications.NotificationsViewModel
import com.fortind.zenith.ui.people.FollowListScreen
import com.fortind.zenith.ui.people.PeopleViewModel
import com.fortind.zenith.ui.people.PersonByHandlePage
import com.fortind.zenith.ui.people.PersonLayout
import com.fortind.zenith.ui.people.PersonListWidth
import com.fortind.zenith.ui.people.PersonPage
import com.fortind.zenith.ui.people.PersonPostsPane
import com.fortind.zenith.ui.people.rememberPersonLayout
import com.fortind.zenith.ui.predictiveBackScale
import com.fortind.zenith.ui.predictiveBackSeekFraction
import com.fortind.zenith.ui.profile.ProfileScreen
import com.fortind.zenith.ui.rememberReduceMotion
import com.fortind.zenith.ui.scheduled.ScheduledScreen
import com.fortind.zenith.ui.settings.SettingsScreen
import com.fortind.zenith.ui.social.LocalNoteEnvironment
import com.fortind.zenith.ui.social.SocialHost
import com.fortind.zenith.ui.social.SocialUi
import com.fortind.zenith.ui.theme.LocalAppSettings
import com.fortind.zenith.window.AppWindows
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

private val ListPaneWidth = 440.dp
private val RoomInfoWidth = 360.dp
private val RailActionMargin = 20.dp
private val CollapsedRailWidth = 96.dp
private val SecondaryRailMinHeight = 720.dp
private val SideColumnTabs = setOf(AppDestination.HOME, AppDestination.NOTIFICATIONS, AppDestination.PROFILE)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppShell(
    window: ShellWindow,
    requestedDestination: AppDestination?,
    onRequestedDestinationHandled: () -> Unit,
    requestedRoute: AppRoute?,
    onRequestedRouteHandled: () -> Unit,
    requestedThreadId: String?,
    onRequestedThreadHandled: () -> Unit,
    requestedReplyId: String?,
    onRequestedReplyHandled: () -> Unit,
    searchRequested: Boolean,
    onSearchRequestHandled: () -> Unit,
    requestedGameUrl: String?,
    onRequestedGameHandled: () -> Unit,
    shortcuts: AppShortcutDispatcher,
) {
    val poppedOut = window.poppedOutTab != null
    val stacks = rememberAppBackStacks(window.poppedOutTab, window.poppedOutConversation?.let(AppRoute::Conversation))
    SideEffect(stacks, window.onLeaveTab) { stacks.onLeaveFixedTab = window.onLeaveTab }
    val topRoute = stacks.current.lastOrNull()
    SideEffect(topRoute) { window.onTopRouteChanged(topRoute) }
    val canPopOut = !poppedOut && WindowInsets.isCaptionBarVisible
    val app = LocalContext.current.applicationContext as ZenithApplication
    val scope = rememberCoroutineScope()
    val settings = LocalAppSettings.current
    val gamesViewModel: GamesViewModel = viewModel(factory = GamesViewModel.Factory)
    val notificationsViewModel: NotificationsViewModel = viewModel(factory = NotificationsViewModel.Factory)
    val unreadCount by notificationsViewModel.unreadCount.collectAsStateWithLifecycle()
    val chatViewModel: ChatViewModel = viewModel(factory = ChatViewModel.Factory)
    val chatInbox = chatViewModel.inbox.collectAsStateWithLifecycle()
    val unreadChats by remember(chatInbox) { computedStateOf { chatInbox.value.unreadCount } }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(chatViewModel, lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { chatViewModel.watch() } }

    val adaptiveInfo = currentWindowAdaptiveInfoV2()
    val sizeClass = adaptiveInfo.windowSizeClass
    val directive = remember(adaptiveInfo) { shellPaneDirective(adaptiveInfo) }
    val bookPosture = adaptiveInfo.isBookPosture()
    val anchoredExpansion = rememberPaneExpansionState(
        anchors = PaneExpansionAnchors,
        initialAnchoredIndex = restoredAnchorIndex(settings.listPaneAnchor),
    )
    val hingeExpansion = rememberPaneExpansionState()
    val paneExpansion = if (bookPosture) hingeExpansion else anchoredExpansion
    LaunchedEffect(anchoredExpansion) {
        snapshotFlow { anchorIndexOf(anchoredExpansion.currentAnchor) }
            .filterNotNull()
            .distinctUntilChanged()
            .collect { app.container.settingsStore.setListPaneAnchor(it) }
    }
    val detailCollapsed = !bookPosture && anchoredExpansion.currentAnchor == DetailCollapsedAnchor
    val twoPane = directive.maxHorizontalPartitions > 1 && !detailCollapsed
    val hasRail = sizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)
    val hasWideRail = sizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_LARGE_LOWER_BOUND)
    val showSideColumn = sizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXTRA_LARGE_LOWER_BOUND) &&
        stacks.tab in SideColumnTabs
    val roomInfoAside = sizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXTRA_LARGE_LOWER_BOUND) && !detailCollapsed
    val composeInRail = !poppedOut && hasRail && sizeClass.isHeightAtLeastBreakpoint(WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND)
    val railExpanded = hasWideRail && !settings.railCollapsed
    val suiteType = when {
        poppedOut -> NavigationSuiteType.None
        railExpanded -> NavigationSuiteType.WideNavigationRailExpanded
        hasRail -> NavigationSuiteType.WideNavigationRailCollapsed
        else -> NavigationSuiteType.ShortNavigationBarCompact
    }

    var shortcutTab by rememberSaveable { mutableStateOf(stacks.tab) }
    LaunchedEffect(requestedDestination, requestedRoute) {
        if (requestedDestination != null) {
            shortcutTab = requestedDestination
            val usedShortcut = (requestedRoute as? AppRoute.Tag)?.let { ShortcutTarget.tagId(it.tag) }
                ?: LauncherShortcut.forDestination(requestedDestination)?.id
            usedShortcut?.let(app.container.launcherShortcuts::reportUsed)
            when {
                requestedRoute == AppRoute.Settings(openEditProfile = true) -> stacks.openEditProfile()
                requestedRoute != null && requestedRoute != requestedDestination.root -> stacks.openIn(requestedDestination, requestedRoute)
                else -> stacks.select(requestedDestination)
            }
            onRequestedRouteHandled()
            onRequestedDestinationHandled()
        }
    }
    SideEffect(requestedThreadId) {
        if (requestedThreadId != null) {
            stacks.openIn(AppDestination.HOME, AppRoute.Thread(requestedThreadId))
            onRequestedThreadHandled()
        }
    }
    LaunchedEffect(requestedGameUrl) {
        if (requestedGameUrl != null) {
            gamesViewModel.requestGame(requestedGameUrl)
            stacks.showRoot(AppDestination.GAMES)
            onRequestedGameHandled()
        }
    }
    LaunchedEffect(stacks.tab) {
        if (stacks.tab != shortcutTab) {
            shortcutTab = stacks.tab
            LauncherShortcut.forDestination(stacks.tab)?.let { app.container.launcherShortcuts.reportUsed(it.id) }
        }
    }
    LifecycleStartEffect(notificationsViewModel) {
        notificationsViewModel.setForeground(true)
        onStopOrDispose { notificationsViewModel.setForeground(false) }
    }

    val navigationState = rememberNavigationSuiteScaffoldState()
    val hideBar = !hasRail && stacks.top.isDetailPage
    LaunchedEffect(hideBar) { if (hideBar) navigationState.hide() else navigationState.show() }

    val captionVisible = WindowInsets.isCaptionBarVisible
    val homeBounds = settings.popOutBounds[AppDestination.HOME.name]
    val threadWindow = remember(captionVisible, window, homeBounds) {
        if (captionVisible && window.poppedOutTab != AppDestination.HOME) {
            ThreadWindowActions(
                open = { noteId -> window.onOpenRouteInTabWindow(AppDestination.HOME, AppRoute.Thread(noteId), homeBounds) },
                sender = { noteId -> window.tabWindowSender(AppDestination.HOME, AppRoute.Thread(noteId)) },
            )
        } else {
            null
        }
    }
    SocialHost(
        threadWindow = threadWindow,
        requestedReplyId = requestedReplyId,
        onRequestedReplyHandled = onRequestedReplyHandled,
        selectedNoteId = stacks.openThreadId?.takeIf { twoPane },
        onOpenThread = { note -> stacks.push(AppRoute.Thread(note.id)) },
        onOpenPerson = { userId -> stacks.push(AppRoute.Person(userId)) },
        onOpenOwnProfile = { stacks.select(AppDestination.PROFILE) },
        onOpenHandle = { handle -> stacks.push(AppRoute.PersonHandle(handle.username, handle.host)) },
        onOpenTag = { tag -> stacks.openTag(tag, app.container.launcherShortcuts) },
        onOpenNoteId = { noteId -> stacks.push(AppRoute.Thread(noteId)) },
        onOpenScheduled = { stacks.openIn(AppDestination.PROFILE, AppRoute.Scheduled) },
        onMessage = { userId -> stacks.push(AppRoute.Conversation(ConversationKey.Person(userId))) },
    ) { ui ->
        val chatActions = remember(ui, stacks, canPopOut, window) {
            ChatActions(
                open = stacks::showConversation,
                openInfo = { roomId ->
                    if (stacks.current.none { it == AppRoute.Conversation(ConversationKey.Room(roomId)) }) {
                        stacks.showConversation(ConversationKey.Room(roomId))
                    }
                    stacks.push(AppRoute.RoomInfo(roomId))
                },
                openPerson = ui.callbacks.openProfile,
                openInWindow = window.onOpenConversationWindow.takeIf { canPopOut },
            )
        }
        ChatEventsEffect(
            chat = chatViewModel,
            snackbar = ui.snackbar,
            onOpen = stacks::showConversation,
            onRoomLeft = stacks::closeRoom,
        )
        val feedUiState = ui.feed.uiState.collectAsStateWithLifecycle()
        val signedIn by remember(feedUiState) { computedStateOf { feedUiState.value.signedIn } }
        val feedActive = stacks.tab == AppDestination.HOME || stacks.current.any { it is AppRoute.Thread }
        LifecycleStartEffect(ui.feed, feedActive) {
            ui.feed.setActive(feedActive)
            onStopOrDispose { ui.feed.setActive(false) }
        }
        var playbackTab by rememberSaveable { mutableStateOf(stacks.tab) }
        SideEffect(stacks.tab) {
            if (stacks.tab != playbackTab) {
                playbackTab = stacks.tab
                ui.playback.stop()
            }
        }
        LaunchedEffect(searchRequested) {
            if (searchRequested) {
                stacks.showRoot(AppDestination.HOME)
                ui.discovery.requestSearch()
                onSearchRequestHandled()
            }
        }
        val openThreadId = stacks.openThreadId
        SideEffect(openThreadId) {
            if (openThreadId != null) ui.feed.openThread(openThreadId) else ui.feed.closeThread()
        }

        val tabBackEnabled = !poppedOut && !stacks.atHomeRoot && stacks.current.size == 1
        val tabBackState = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
        NavigationBackHandler(
            state = tabBackState,
            isBackEnabled = tabBackEnabled,
            onBackCompleted = { stacks.back() },
        )
        val tabBackProgress = (tabBackState.transitionState as? NavigationEventTransitionState.InProgress)?.latestEvent?.progress
        val tabBackPreview = tabBackProgress?.takeIf { tabBackEnabled }?.let(::predictiveBackSeekFraction)

        val systemDark = isSystemInDarkTheme()
        val currentDark by rememberUpdatedState(
            when (settings.themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                else -> systemDark
            },
        )
        DisposableEffect(shortcuts, ui, stacks, notificationsViewModel) {
            shortcuts.handler = handler@{ shortcut ->
                if (ui.viewer.isOpen) {
                    if (shortcut == AppShortcut.Dismiss) ui.viewer.close()
                    return@handler true
                }
                when (shortcut) {
                    is AppShortcut.Destination -> {
                        stacks.select(shortcut.destination)
                        true
                    }
                    AppShortcut.NewPost -> {
                        ui.startNewPost()
                        true
                    }
                    AppShortcut.Refresh -> {
                        val page = ui.pageKeys.target
                        when {
                            page != null -> {
                                page.onRefresh()
                                true
                            }
                            stacks.tab == AppDestination.HOME -> {
                                ui.feed.refresh()
                                true
                            }
                            stacks.tab == AppDestination.NOTIFICATIONS -> {
                                notificationsViewModel.refresh()
                                true
                            }
                            else -> false
                        }
                    }
                    AppShortcut.Find -> {
                        if (stacks.tab == AppDestination.SETTINGS) {
                            false
                        } else {
                            stacks.showRoot(AppDestination.HOME)
                            ui.discovery.requestSearch()
                            true
                        }
                    }
                    AppShortcut.Dismiss -> stacks.pop()
                    AppShortcut.ToggleDarkMode -> {
                        val mode = if (currentDark) ThemeMode.LIGHT else ThemeMode.DARK
                        scope.launch { app.container.settingsStore.setThemeMode(mode) }
                        true
                    }
                    is AppShortcut.MoveTab -> ui.pageKeys.target?.let { page ->
                        page.onMoveTab(shortcut.step)
                        true
                    } ?: false
                }
            }
            onDispose { shortcuts.handler = null }
        }

        NavigationSuiteScaffold(
            navigationSuiteType = suiteType,
            state = navigationState,
            primaryActionContent = {
                if (hasWideRail || composeInRail) {
                    RailActions(
                        expanded = railExpanded,
                        showToggle = hasWideRail,
                        showCompose = composeInRail,
                        onCompose = ui.startNewPost,
                        onToggle = { scope.launch { app.container.settingsStore.setRailCollapsed(railExpanded) } },
                    )
                }
            },
            navigationItems = {
                AppDestination.entries.filter { hasRail || it != AppDestination.GAMES }.forEach { destination ->
                    val selected = stacks.tab == destination ||
                        (!hasRail && destination == AppDestination.HOME && stacks.tab == AppDestination.GAMES)
                    val badgeCount = when (destination) {
                        AppDestination.NOTIFICATIONS -> unreadCount
                        AppDestination.CHAT -> unreadChats
                        else -> 0
                    }
                    val poppable = canPopOut && destination in AppWindows.PoppableTabs
                    var menuOpen by remember { mutableStateOf(false) }
                    NavigationSuiteItem(
                        selected = selected,
                        onClick = { stacks.select(destination) },
                        navigationSuiteType = suiteType,
                        modifier = Modifier
                            .testTag("nav:${destination.name}")
                            .handCursor()
                            .contextMenuTrigger(enabled = poppable) { menuOpen = true },
                        icon = {
                            Box {
                                Icon(
                                    imageVector = if (selected) destination.selectedIcon else destination.icon,
                                    contentDescription = when {
                                        badgeCount == 0 -> stringResource(destination.labelRes)
                                        destination == AppDestination.CHAT -> pluralStringResource(R.plurals.nav_chat_unread, badgeCount, badgeCount)
                                        else -> pluralStringResource(R.plurals.nav_notifications_unread, badgeCount, badgeCount)
                                    },
                                )
                                DropdownMenu(expanded = menuOpen && poppable, onDismissRequest = { menuOpen = false }) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.nav_open_in_new_window)) },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                                        onClick = {
                                            menuOpen = false
                                            window.onOpenTabWindow(destination, settings.popOutBounds[destination.name])
                                        },
                                    )
                                }
                            }
                        },
                        label = {
                            NavLabel(
                                stringResource(
                                    if (destination == AppDestination.NOTIFICATIONS && !railExpanded) {
                                        R.string.nav_notifications_short
                                    } else {
                                        destination.labelRes
                                    },
                                ),
                            )
                        },
                        badge = if (badgeCount > 0) {
                            { Badge { Text(cappedCount(badgeCount)) } }
                        } else {
                            null
                        },
                    )
                }
                if (railExpanded && LocalWindowInfo.current.containerDpSize.height >= SecondaryRailMinHeight) {
                    RailSecondaryItem(R.string.nav_search, Icons.Default.Search, "nav:search", suiteType) {
                        stacks.showRoot(AppDestination.HOME)
                        ui.discovery.requestSearch()
                    }
                    RailSecondaryItem(R.string.nav_lists, Icons.AutoMirrored.Filled.FormatListBulleted, "nav:lists", suiteType) {
                        stacks.showRoot(AppDestination.HOME)
                        ui.feed.select(TimelineKind.Lists)
                    }
                    RailSecondaryItem(R.string.nav_hashtags, Icons.Default.Tag, "nav:hashtags", suiteType) {
                        stacks.openIn(AppDestination.HOME, AppRoute.Hashtags)
                    }
                    if (signedIn) {
                        RailSecondaryItem(R.string.nav_bookmarks, Icons.Default.BookmarkBorder, "nav:bookmarks", suiteType) {
                            ui.pageKeys.bookmarksRequested = true
                            stacks.showRoot(AppDestination.PROFILE)
                        }
                    }
                }
            },
        ) {
            val network by app.container.networks.collectAsStateWithLifecycle(initialValue = NetworkId.Unmonitored)
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                bottomBar = { OfflineBanner(offline = network == null) },
            ) { innerPadding ->
                Box(modifier = Modifier.fillMaxSize()) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            CompositionLocalProvider(LocalTabReselects provides stacks.reselected) {
                                AppNavDisplay(
                                    stacks = stacks,
                                    contentPadding = innerPadding,
                                    ui = ui,
                                    twoPane = twoPane,
                                    panes = PaneSetup(directive, paneExpansion, detailCollapsed, resizable = !bookPosture),
                                    showHomeComposeButton = !composeInRail,
                                    gamesViewModel = gamesViewModel,
                                    notificationsViewModel = notificationsViewModel,
                                    chatPages = ChatPages(chatViewModel, chatActions, roomInfoAside, conversationWindow = window.poppedOutConversation != null),
                                    gamesInHome = !hasRail && !poppedOut,
                                    backPreview = tabBackPreview,
                                )
                            }
                        }
                        if (showSideColumn) {
                            SideColumn(
                                notifications = notificationsViewModel,
                                showNotifications = signedIn && stacks.tab != AppDestination.NOTIFICATIONS,
                                discovery = ui.discovery,
                                snackbar = ui.snackbar,
                                onOpenTag = { tag -> stacks.openTag(tag, app.container.launcherShortcuts) },
                                onOpenNote = { noteId -> stacks.push(AppRoute.Thread(noteId)) },
                                onOpenPerson = { userId ->
                                    if (userId == ui.people.uiState.value.myUserId) {
                                        stacks.select(AppDestination.PROFILE)
                                    } else {
                                        stacks.push(AppRoute.Person(userId))
                                    }
                                },
                                onOpenChat = { stacks.select(AppDestination.CHAT) },
                                onSeeAllNotifications = { stacks.select(AppDestination.NOTIFICATIONS) },
                                modifier = Modifier
                                    .width(SideColumnWidth)
                                    .fillMaxHeight()
                                    .padding(innerPadding),
                            )
                        }
                    }
                    SnackbarHost(ui.snackbar, modifier = Modifier.align(Alignment.BottomCenter).padding(innerPadding))
                }
            }
        }
    }
}

@Composable
private fun RailSecondaryItem(
    @StringRes labelRes: Int,
    icon: ImageVector,
    tag: String,
    suiteType: NavigationSuiteType,
    onClick: () -> Unit,
) {
    NavigationSuiteItem(
        selected = false,
        onClick = onClick,
        navigationSuiteType = suiteType,
        modifier = Modifier.testTag(tag),
        icon = { Icon(imageVector = icon, contentDescription = stringResource(labelRes)) },
        label = { NavLabel(stringResource(labelRes)) },
    )
}

@Composable
private fun NavLabel(text: String) {
    val fullSize = LocalTextStyle.current.fontSize
    val density = LocalDensity.current
    val normalSize = if (fullSize.isSp) with(density) { fullSize.value.dp.toSp() } else fullSize
    if (density.fontScale <= 1f || !fullSize.isSp || normalSize.value >= fullSize.value) {
        Text(text)
        return
    }
    Text(
        text = text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = normalSize, maxFontSize = fullSize),
    )
}

@Composable
private fun RailActions(
    expanded: Boolean,
    showToggle: Boolean,
    showCompose: Boolean,
    onCompose: () -> Unit,
    onToggle: () -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = if (expanded) Alignment.Start else Alignment.CenterHorizontally,
        modifier = Modifier
            .then(if (expanded) Modifier.padding(start = RailActionMargin) else Modifier.width(CollapsedRailWidth))
            .padding(vertical = 8.dp),
    ) {
        if (showToggle) {
            TooltipIconButton(
                label = stringResource(if (expanded) R.string.nav_rail_collapse else R.string.nav_rail_expand),
                icon = if (expanded) Icons.AutoMirrored.Filled.MenuOpen else Icons.Default.Menu,
                onClick = onToggle,
            )
        }
        if (showCompose) {
            val label = stringResource(R.string.feed_compose)
            ExtendedFloatingActionButton(
                onClick = onCompose,
                expanded = expanded,
                icon = { Icon(Icons.Default.Edit, contentDescription = label) },
                text = { Text(label) },
                modifier = Modifier.testTag("nav:compose"),
            )
        }
    }
}

@Composable
private fun ThreePaneScaffoldScope.PaneDragHandle(state: PaneExpansionState) {
    val interactionSource = remember { MutableInteractionSource() }
    VerticalDragHandle(
        modifier = Modifier
            .paneExpansionDraggable(
                state,
                LocalMinimumInteractiveComponentSize.current,
                interactionSource,
            )
            .pointerHoverIcon(Cursors.ResizeHorizontal),
        interactionSource = interactionSource,
    )
}

@Composable
private fun AppNavDisplay(
    stacks: AppBackStacks,
    contentPadding: PaddingValues,
    ui: SocialUi,
    twoPane: Boolean,
    panes: PaneSetup,
    showHomeComposeButton: Boolean,
    gamesViewModel: GamesViewModel,
    notificationsViewModel: NotificationsViewModel,
    chatPages: ChatPages,
    gamesInHome: Boolean,
    backPreview: Float?,
) {
    val holder = rememberSaveableStateHolder()
    val reduceMotion = rememberReduceMotion()
    val previewFraction = backPreview.takeIf { !reduceMotion }
    val tabState = remember { SeekableTransitionState(stacks.tab) }
    var settlingPreview by remember { mutableStateOf(false) }
    LaunchedEffect(stacks.tab, previewFraction) {
        when {
            previewFraction != null -> {
                settlingPreview = true
                tabState.seekTo(fraction = previewFraction, targetState = AppDestination.HOME)
            }
            settlingPreview -> {
                tabState.animateTo(stacks.tab)
                settlingPreview = false
            }
            reduceMotion -> tabState.snapTo(stacks.tab)
            else -> tabState.animateTo(stacks.tab)
        }
    }
    val previewScale by animateFloatAsState(
        targetValue = previewFraction?.let(::predictiveBackScale) ?: 1f,
        label = "tabBackScale",
    )
    val slidesBack = previewFraction != null || settlingPreview
    rememberTransition(tabState, label = "appTab").AnimatedContent(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = previewScale
                scaleY = previewScale
            },
        transitionSpec = {
            when {
                !slidesBack && reduceMotion -> EnterTransition.None togetherWith ExitTransition.None
                !slidesBack -> fadeThrough()
                targetState == AppDestination.HOME ->
                    slideIntoContainer(SlideDirection.End, PaneMotionDefaults.OffsetAnimationSpec) togetherWith
                        slideOutOfContainer(SlideDirection.End, PaneMotionDefaults.OffsetAnimationSpec)
                else ->
                    slideIntoContainer(SlideDirection.Start, PaneMotionDefaults.OffsetAnimationSpec) togetherWith
                        slideOutOfContainer(SlideDirection.Start, PaneMotionDefaults.OffsetAnimationSpec)
            }
        },
    ) { shownTab ->
        CompositionLocalProvider(LocalCaptionClaimsActive provides (slidesBack || shownTab == stacks.tab)) {
            holder.SaveableStateProvider(shownTab.name) {
                TabNavDisplay(
                    tab = shownTab,
                    stacks = stacks,
                    contentPadding = contentPadding,
                    ui = ui,
                    twoPane = twoPane,
                    panes = panes,
                    showHomeComposeButton = showHomeComposeButton,
                    gamesViewModel = gamesViewModel,
                    notificationsViewModel = notificationsViewModel,
                    chatPages = chatPages,
                    gamesInHome = gamesInHome,
                )
            }
        }
    }
}

@Immutable
private data class ChatPages(
    val viewModel: ChatViewModel,
    val actions: ChatActions,
    val infoAside: Boolean,
    val conversationWindow: Boolean,
)

private fun AppBackStacks.openTag(tag: String, shortcuts: LauncherShortcuts) {
    shortcuts.reportUsed(ShortcutTarget.tagId(tag))
    push(AppRoute.Tag(tag))
}

@Composable
private fun TabNavDisplay(
    tab: AppDestination,
    stacks: AppBackStacks,
    contentPadding: PaddingValues,
    ui: SocialUi,
    twoPane: Boolean,
    panes: PaneSetup,
    showHomeComposeButton: Boolean,
    gamesViewModel: GamesViewModel,
    notificationsViewModel: NotificationsViewModel,
    chatPages: ChatPages,
    gamesInHome: Boolean,
) {
    val reduceMotion = rememberReduceMotion()
    val currentPadding by rememberUpdatedState(contentPadding)
    val currentTwoPane by rememberUpdatedState(twoPane)
    val currentGamesInHome by rememberUpdatedState(gamesInHome)
    val currentComposeButton by rememberUpdatedState(showHomeComposeButton)
    val sharedScope = LocalSharedTransitionScope.current.takeIf { !reduceMotion }
    val shortcuts = (LocalContext.current.applicationContext as ZenithApplication).container.launcherShortcuts
    val peopleUiState = ui.people.uiState.collectAsStateWithLifecycle()
    val myUserId by remember(peopleUiState) { computedStateOf { peopleUiState.value.myUserId } }
    val handles by remember(peopleUiState) { computedStateOf { peopleUiState.value.handles } }
    val personLayout = rememberPersonLayout()
    val browseGames = { stacks.select(AppDestination.GAMES) }
    val seeAllFavorites = {
        gamesViewModel.showFavorites()
        stacks.select(AppDestination.GAMES)
    }
    val detailPlaceholder: @Composable ThreePaneScaffoldScope.() -> Unit = {
        Padded(currentPadding) {
            val listRoute = stacks.stack(tab).lastOrNull { it.isListPane }
            val personUserId = when (listRoute) {
                is AppRoute.Person -> listRoute.userId
                is AppRoute.PersonHandle -> handles[PeopleViewModel.handleKey(listRoute.username, listRoute.host)]
                AppRoute.Profile -> myUserId
                else -> null
            }
            when {
                listRoute == AppRoute.Home -> HomeDetailPlaceholder(ui, browseGames, seeAllFavorites)
                listRoute == AppRoute.Chat -> ChatPlaceholder(chatPages.viewModel)
                personLayout == PersonLayout.Split && personUserId != null -> PersonPostsPane(
                    userId = personUserId,
                    ui = ui,
                    isOwn = listRoute == AppRoute.Profile,
                )
                else -> ThreadPlaceholder()
            }
        }
    }
    val listMetadata = ListDetailSceneStrategy.listPane(detailPlaceholder = detailPlaceholder) +
        ListDetailSceneStrategy.preferredPaneSize(width = ListPaneWidth)
    val personMetadata = ListDetailSceneStrategy.listPane(detailPlaceholder = detailPlaceholder) +
        ListDetailSceneStrategy.preferredPaneSize(width = PersonListWidth)
    val listDetailStrategy = rememberListDetailSceneStrategy<AppRoute>(
        backNavigationBehavior = BackNavigationBehavior.PopUntilContentChange,
        directive = panes.directive,
        paneExpansionDragHandle = if (panes.resizable) { state -> PaneDragHandle(state) } else null,
        paneExpansionState = panes.expansion,
    )
    val strategy = remember(listDetailStrategy, panes.detailCollapsed) {
        DetailCollapsedSceneStrategy(listDetailStrategy, panes.detailCollapsed)
    }
    val tracker = remember { PaneArrivals() }
    val stack = stacks.stack(tab).toList()
    val arrivals = remember(stack) { tracker.onStack(stack) }
    val slideDistance = with(LocalDensity.current) { PageSlideDistance.roundToPx() }
    val sharedMotion = LocalNoteEnvironment.current.motion
    val cardTransforms = { scene: Scene<AppRoute> ->
        val noteId = scene.entries.lastOrNull()?.metadata?.get(ThreadNoteIdKey) as? String
        noteId != null && sharedMotion?.hasThreadSource(noteId) == true
    }
    NavDisplay(
        backStack = stacks.stack(tab),
        onBack = { stacks.pop() },
        sceneStrategies = listOf(strategy),
        sharedTransitionScope = sharedScope,
        transitionSpec = {
            when {
                reduceMotion -> EnterTransition.None togetherWith ExitTransition.None
                sameTopEntry() || cardTransforms(targetState) -> defaultTransitionSpec<AppRoute>().invoke(this)
                else -> pageForward(slideDistance)
            }
        },
        popTransitionSpec = {
            when {
                reduceMotion -> EnterTransition.None togetherWith ExitTransition.None
                sameTopEntry() || cardTransforms(initialState) -> defaultPopTransitionSpec<AppRoute>().invoke(this)
                else -> pageBack(slideDistance)
            }
        },
        predictivePopTransitionSpec = { edge ->
            when {
                reduceMotion -> EnterTransition.None togetherWith ExitTransition.None
                cardTransforms(initialState) -> defaultPredictivePopTransitionSpec<AppRoute>().invoke(this, edge)
                else -> pageBackPreview()
            }
        },
        entryProvider = { route ->
            when (route) {
                AppRoute.Home -> NavEntry(
                    key = route,
                    metadata = listMetadata,
                ) {
                    EntryPage(currentPadding, ListDetailPaneScaffoldRole.List, arrivals, route) {
                        HomeScreen(
                            ui = ui,
                            twoPane = currentTwoPane,
                            gamesInHome = currentGamesInHome,
                            showComposeButton = currentComposeButton,
                            onBrowseGames = browseGames,
                            onSeeAllFavorites = seeAllFavorites,
                            onOpenSearch = { query -> stacks.push(AppRoute.Search(query)) },
                            onOpenPeopleSearch = { query -> stacks.push(AppRoute.Search(query, people = true)) },
                            onOpenTag = { tag -> stacks.openTag(tag, shortcuts) },
                            onOpenHandle = { username, host -> stacks.push(AppRoute.PersonHandle(username, host)) },
                        )
                    }
                }
                AppRoute.Chat -> NavEntry(key = route, metadata = listMetadata) {
                    EntryPage(currentPadding, ListDetailPaneScaffoldRole.List, arrivals, route) {
                        ChatListPage(
                            ui = ui,
                            chat = chatPages.viewModel,
                            actions = chatPages.actions,
                            opened = stacks.stack(tab).lastOrNull { it is AppRoute.Conversation }?.let { (it as AppRoute.Conversation).key },
                            twoPane = currentTwoPane,
                            showNewChatButton = currentComposeButton,
                        )
                    }
                }
                is AppRoute.Conversation -> NavEntry(
                    key = route,
                    metadata = if (chatPages.conversationWindow) emptyMap() else ListDetailSceneStrategy.detailPane() + mapOf(DetailPaneMarker to true),
                ) {
                    val alone = !currentTwoPane || chatPages.conversationWindow
                    EntryPage(currentPadding, ListDetailPaneScaffoldRole.Detail.takeUnless { chatPages.conversationWindow }, arrivals, route) {
                        ConversationPage(
                            key = route.key,
                            ui = ui,
                            chat = chatPages.viewModel,
                            actions = chatPages.actions,
                            onBack = if (alone && stack.size > 1) ({ stacks.pop() }) else null,
                        )
                    }
                }
                is AppRoute.RoomInfo -> {
                    val aside = chatPages.infoAside && !chatPages.conversationWindow
                    val role = when {
                        chatPages.conversationWindow -> null
                        aside -> ListDetailPaneScaffoldRole.Extra
                        else -> ListDetailPaneScaffoldRole.Detail
                    }
                    NavEntry(
                        key = route,
                        metadata = when {
                            chatPages.conversationWindow -> emptyMap()
                            aside -> ListDetailSceneStrategy.extraPane() + ListDetailSceneStrategy.preferredPaneSize(width = RoomInfoWidth)
                            else -> ListDetailSceneStrategy.detailPane() + mapOf(DetailPaneMarker to true)
                        },
                    ) {
                        EntryPage(currentPadding, role, arrivals, route) {
                            RoomInfoPage(route.roomId, chatPages.viewModel, chatPages.actions, sidePane = aside, onBack = { stacks.pop() })
                        }
                    }
                }
                AppRoute.Games -> NavEntry(route) {
                    EntryPage(currentPadding, null, arrivals, route) { GamesScreen(viewModel = gamesViewModel) }
                }
                AppRoute.Notifications -> NavEntry(
                    key = route,
                    metadata = listMetadata,
                ) {
                    EntryPage(currentPadding, ListDetailPaneScaffoldRole.List, arrivals, route) {
                        NotificationsScreen(
                            viewModel = notificationsViewModel,
                            onOpenNote = { noteId -> stacks.push(AppRoute.Thread(noteId)) },
                            onOpenPerson = { userId ->
                                if (userId == myUserId) {
                                    stacks.select(AppDestination.PROFILE)
                                } else {
                                    stacks.push(AppRoute.Person(userId))
                                }
                            },
                            onOpenAnnouncements = { stacks.push(AppRoute.Announcements) },
                            onOpenChat = { stacks.select(AppDestination.CHAT) },
                        )
                    }
                }
                AppRoute.Profile -> NavEntry(
                    key = route,
                    metadata = if (myUserId != null) personMetadata else emptyMap(),
                ) {
                    EntryPage(currentPadding, ListDetailPaneScaffoldRole.List, arrivals, route) {
                        ProfileScreen(
                            ui = ui,
                            onEditProfile = stacks::openEditProfile,
                            onOpenList = { userId, kind -> stacks.push(AppRoute.FollowList(userId, kind)) },
                            onOpenScheduled = { stacks.push(AppRoute.Scheduled) },
                        )
                    }
                }
                AppRoute.Announcements -> NavEntry(route) {
                    EntryPage(currentPadding, null, arrivals, route) { AnnouncementsPage(ui = ui, onBack = { stacks.pop() }) }
                }
                AppRoute.Scheduled -> NavEntry(route) {
                    EntryPage(currentPadding, null, arrivals, route) { ScheduledScreen(ui = ui, onBack = { stacks.pop() }) }
                }
                is AppRoute.Settings -> NavEntry(key = route, contentKey = "settings") {
                    EntryPage(currentPadding, null, arrivals, route) {
                        SettingsScreen(
                            editProfileRequested = route.openEditProfile,
                            onEditProfileHandled = stacks::editProfileHandled,
                        )
                    }
                }
                is AppRoute.Person -> NavEntry(key = route, metadata = personMetadata) {
                    EntryPage(currentPadding, ListDetailPaneScaffoldRole.List, arrivals, route) {
                        PersonPage(
                            userId = route.userId,
                            ui = ui,
                            onBack = { stacks.pop() },
                            onOpenList = { kind -> stacks.push(AppRoute.FollowList(route.userId, kind)) },
                        )
                    }
                }
                is AppRoute.PersonHandle -> NavEntry(key = route, metadata = personMetadata) {
                    EntryPage(currentPadding, ListDetailPaneScaffoldRole.List, arrivals, route) {
                        PersonByHandlePage(
                            username = route.username,
                            host = route.host,
                            ui = ui,
                            onBack = { stacks.pop() },
                            onOpenList = { userId, kind -> stacks.push(AppRoute.FollowList(userId, kind)) },
                        )
                    }
                }
                is AppRoute.FollowList -> NavEntry(route) {
                    EntryPage(currentPadding, null, arrivals, route) {
                        FollowListScreen(
                            userId = route.userId,
                            initialKind = route.kind,
                            ui = ui,
                            onBack = { stacks.pop() },
                            onOpenPerson = { detail -> ui.callbacks.openProfile(detail.user) },
                        )
                    }
                }
                is AppRoute.Tag -> NavEntry(key = route, metadata = listMetadata) {
                    EntryPage(currentPadding, ListDetailPaneScaffoldRole.List, arrivals, route) { TagPage(route.tag, ui, onBack = { stacks.pop() }) }
                }
                is AppRoute.Search -> NavEntry(key = route, metadata = listMetadata) {
                    EntryPage(currentPadding, ListDetailPaneScaffoldRole.List, arrivals, route) { SearchResultsPage(route.query, route.people, ui, onBack = { stacks.pop() }, onOpenPerson = { stacks.push(AppRoute.Person(it.id)) }) }
                }
                AppRoute.Hashtags -> NavEntry(route) {
                    EntryPage(currentPadding, null, arrivals, route) {
                        HashtagsPage(
                            discovery = ui.discovery,
                            onOpenTag = { tag -> stacks.openTag(tag, shortcuts) },
                            onBack = { stacks.pop() },
                        )
                    }
                }
                is AppRoute.Thread -> NavEntry(
                    key = route,
                    metadata = ListDetailSceneStrategy.detailPane() + mapOf(DetailPaneMarker to true, ThreadNoteIdKey to route.noteId),
                ) {
                    val feed by ui.feed.uiState.collectAsStateWithLifecycle()
                    EntryPage(currentPadding, ListDetailPaneScaffoldRole.Detail, arrivals, route) {
                        ThreadPane(
                            thread = feed.thread?.takeIf { it.noteId == route.noteId },
                            environment = LocalNoteEnvironment.current,
                            callbacks = ui.callbacks,
                            twoPane = currentTwoPane,
                            onBack = { stacks.pop() },
                            onRetry = { ui.feed.openThread(route.noteId) },
                            onLoadMoreReplies = ui.feed::loadMoreReplies,
                            onToggleBranch = ui.feed::toggleBranch,
                            onLoadMoreBranch = ui.feed::loadMoreBranch,
                            onLoadRenotes = ui.feed::loadThreadRenotes,
                            onLoadReactions = ui.feed::loadThreadReactions,
                            modifier = Modifier.threadBounds(rememberThreadBounds(route.noteId, enabled = !reduceMotion), page = true),
                        )
                    }
                }
            }
        },
    )
}

private fun AnimatedContentTransitionScope<Scene<AppRoute>>.sameTopEntry(): Boolean =
    initialState.entries.lastOrNull()?.contentKey == targetState.entries.lastOrNull()?.contentKey

@Composable
private fun EntryPage(
    contentPadding: PaddingValues,
    paneRole: ThreePaneScaffoldRole?,
    arrivals: PaneArrivals,
    route: AppRoute,
    content: @Composable () -> Unit,
) {
    val pane = remember { CaptionPane() }
    EntryVisibilityScope(paneRole) {
        CompositionLocalProvider(LocalCaptionPane provides pane) {
            Padded(contentPadding, Modifier.captionPane(pane)) { ArrivingPane(arrivals, route, content) }
        }
    }
}

@Composable
private fun ArrivingPane(arrivals: PaneArrivals, route: AppRoute, content: @Composable () -> Unit) {
    val inPane = LocalListDetailSceneScope.current != null
    val reduceMotion = rememberReduceMotion()
    val forward = remember(route) { arrivals.claim(route).takeIf { inPane && !reduceMotion } }
    if (forward == null) {
        content()
        return
    }
    val progress = remember(route) { Animatable(0f) }
    LaunchedEffect(route) { progress.animateTo(1f, tween(PAGE_MOTION_MS, easing = FastOutSlowInEasing)) }
    val distance = with(LocalDensity.current) { PageSlideDistance.toPx() }
    val towardsEnd = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -distance else distance
    val startOffset = if (forward) towardsEnd else -towardsEnd
    Box(Modifier.fillMaxSize().pageArrival({ progress.value }, startOffset)) { content() }
}

@Composable
private fun Padded(contentPadding: PaddingValues, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier = modifier.fillMaxSize().padding(contentPadding).consumeWindowInsets(contentPadding)) { content() }
}
