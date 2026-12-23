@file:OptIn(
    ExperimentalMaterial3AdaptiveApi::class,
    ExperimentalMaterial3ExpressiveApi::class,
)

package com.fortind.zenith.ui.home

import com.fortind.zenith.timeline.FilterScope
import com.fortind.zenith.timeline.filterFor
import com.fortind.zenith.ui.feed.TimelineFilterButton
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.ui.graphics.graphicsLayer
import com.fortind.zenith.ui.login.ManualLinkCard
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.SearchBar
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.fortind.zenith.ui.discovery.AnnouncementBars
import com.fortind.zenith.ui.discovery.CollectionTab
import com.fortind.zenith.ui.discovery.CollectionsBar
import com.fortind.zenith.ui.discovery.CollapsedSearchField
import com.fortind.zenith.ui.discovery.CompactSearchFieldHeight
import com.fortind.zenith.ui.discovery.CollectionsEmptyPane
import com.fortind.zenith.ui.discovery.SearchActions
import com.fortind.zenith.ui.discovery.rememberLinkLookup
import com.fortind.zenith.ui.discovery.SearchOverlay
import com.fortind.zenith.ui.discovery.rememberSearchInput
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fortind.zenith.R
import com.fortind.zenith.ui.nav.CaptionCenteredRow
import com.fortind.zenith.ui.nav.claimCaptionBar
import com.fortind.zenith.games.Game
import com.fortind.zenith.timeline.TimelineKind
import com.fortind.zenith.ui.feed.FeedMaxWidth
import com.fortind.zenith.ui.feed.FeedUiState
import com.fortind.zenith.ui.feed.FeedViewModel
import com.fortind.zenith.ui.feed.NewPostsPill
import com.fortind.zenith.ui.feed.NoteCallbacks
import com.fortind.zenith.ui.feed.NoteEnvironment
import com.fortind.zenith.ui.feed.PermissionBanner
import com.fortind.zenith.ui.feed.ThreadPlaceholder
import com.fortind.zenith.ui.feed.TimelineList
import com.fortind.zenith.ui.feed.TimelineListCallbacks
import com.fortind.zenith.ui.feed.isSettled
import com.fortind.zenith.ui.feed.TimelineSwitcher
import com.fortind.zenith.ui.feed.TooltipIconButton
import com.fortind.zenith.ui.games.FavoriteNoticeEffect
import com.fortind.zenith.ui.games.GameActions
import com.fortind.zenith.ui.games.GameItem
import com.fortind.zenith.ui.games.gameActions
import com.fortind.zenith.ui.login.AuthPageEffects
import com.fortind.zenith.ui.login.LoginViewModel
import com.fortind.zenith.ui.pointerHover
import com.fortind.zenith.ui.rememberReduceMotion
import com.fortind.zenith.ui.rememberTopBarReveal
import com.fortind.zenith.ui.revealTopBarOnWheel
import com.fortind.zenith.ui.scrollbar
import com.fortind.zenith.ui.social.LocalNoteEnvironment
import com.fortind.zenith.ui.social.SocialUi
import com.fortind.zenith.ui.nav.AppDestination
import com.fortind.zenith.ui.nav.OnTabReselected
import com.fortind.zenith.ui.nav.scrollToTop
import com.fortind.zenith.ui.nav.expand
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.IntOffset
import com.fortind.zenith.ui.PullThresholdHaptic

private val CaptionSwitcherBottomGap = 12.dp
private val SwitcherTouchInset = 4.dp
private val CaptionSwitcherBarHeight = 40.dp + CaptionSwitcherBottomGap
private val CaptionSearchMaxWidth = 480.dp
private val CaptionDragGap = 48.dp

@Composable
fun HomeScreen(
    ui: SocialUi,
    twoPane: Boolean,
    gamesInHome: Boolean,
    showComposeButton: Boolean,
    onBrowseGames: () -> Unit,
    onSeeAllFavorites: () -> Unit,
    onOpenSearch: (String) -> Unit,
    onOpenPeopleSearch: (String) -> Unit,
    onOpenTag: (String) -> Unit,
    onOpenHandle: (String, String?) -> Unit,
    viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory),
) {
    val homeState by viewModel.uiState.collectAsStateWithLifecycle()
    val favoriteNotice by viewModel.favoriteNotice.collectAsStateWithLifecycle()
    val feed by ui.feed.uiState.collectAsStateWithLifecycle()
    val meta by ui.feed.meta.collectAsStateWithLifecycle()
    val reduceMotion = rememberReduceMotion()
    val gameActions = gameActions(ui.snackbar, onToggleFavorite = viewModel::toggleFavorite)
    val ready = homeState as? HomeUiState.Ready

    FavoriteNoticeEffect(
        notice = favoriteNotice,
        snackbarHostState = ui.snackbar,
        onUndo = viewModel::undoFavorite,
        onShown = viewModel::favoriteNoticeShown,
    )
    val lookup = rememberLinkLookup(ui)
    FeedPane(
        feed = feed,
        listStates = ui.listStates,
        available = availableTimelines(meta?.ltlAvailable ?: true, meta?.gtlAvailable ?: true),
        environment = LocalNoteEnvironment.current,
        noteCallbacks = ui.callbacks,
        feedViewModel = ui.feed,
        reduceMotion = reduceMotion,
        onCompose = ui.startNewPost,
        showComposeButton = showComposeButton,
        ui = ui,
        searchActions = remember(ui, onOpenSearch, onOpenPeopleSearch, onOpenTag, onOpenHandle, lookup) {
            SearchActions(
                openPeople = onOpenPeopleSearch,
                lookup = lookup,
                openTag = onOpenTag,
                openPerson = ui.callbacks.openProfile,
                openHandle = onOpenHandle,
                openNotes = onOpenSearch,
                logIn = ui.feed::logIn,
                people = ui.peopleActions,
            )
        },
        favorites = if (ready != null && !twoPane && (gamesInHome || (ready.showFavorites && ready.favorites.isNotEmpty()))) {
            {
                FavoritesCarousel(
                    favorites = if (ready.showFavorites) ready.favorites else emptyList(),
                    hasMore = ready.hasMoreFavorites || gamesInHome,
                    actions = gameActions,
                    onSeeAll = onSeeAllFavorites,
                    onBrowseGames = onBrowseGames,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
        } else {
            null
        },
    )
}

@Composable
fun HomeDetailPlaceholder(
    ui: SocialUi,
    onBrowseGames: () -> Unit,
    onSeeAllFavorites: () -> Unit,
    viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory),
) {
    val homeState by viewModel.uiState.collectAsStateWithLifecycle()
    val gameActions = gameActions(ui.snackbar, onToggleFavorite = viewModel::toggleFavorite)
    val ready = (homeState as? HomeUiState.Ready)?.takeIf { it.showFavorites }
    if (ready == null) {
        ThreadPlaceholder()
    } else {
        FavoritesPane(
            state = ready,
            actions = gameActions,
            reduceMotion = rememberReduceMotion(),
            onExpandedChange = viewModel::setFavoritesExpanded,
            onBrowseGames = onBrowseGames,
            onSeeAll = onSeeAllFavorites,
        )
    }
}

private fun availableTimelines(local: Boolean, global: Boolean): Set<TimelineKind> = buildSet {
    add(TimelineKind.Home)
    add(TimelineKind.Following)
    if (local) add(TimelineKind.Local)
    if (local) add(TimelineKind.Social)
    if (global) add(TimelineKind.Global)
    add(TimelineKind.Lists)
}

@Composable
private fun FeedPane(
    feed: FeedUiState,
    listStates: Map<TimelineKind, LazyListState>,
    available: Set<TimelineKind>,
    environment: NoteEnvironment,
    noteCallbacks: NoteCallbacks,
    feedViewModel: FeedViewModel,
    reduceMotion: Boolean,
    onCompose: () -> Unit,
    showComposeButton: Boolean,
    ui: SocialUi,
    searchActions: SearchActions,
    favorites: (@Composable () -> Unit)?,
) {
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val collections by ui.collections.uiState.collectAsStateWithLifecycle()
    val discovery by ui.discovery.uiState.collectAsStateWithLifecycle()
    val searchState = rememberSearchBarState()
    val searchText = rememberTextFieldState()
    val density = LocalDensity.current
    var searchWidth by remember { mutableStateOf(Dp.Unspecified) }
    val searchInput = rememberSearchInput(searchState, searchText, feed.signedIn, searchActions)
    val onLists = feed.selected == TimelineKind.Lists
    val chosenCollection = collections.selected

    SideEffect(ui.discovery, feed.signedIn) { ui.discovery.loadAnnouncements() }
    LaunchedEffect(discovery.searchRequested) {
        if (discovery.searchRequested) {
            searchState.animateToExpanded()
            ui.discovery.searchRequestHandled()
        }
    }
    LaunchedEffect(ui.collections, onLists, feed.signedIn) {
        if (onLists && feed.signedIn) ui.collections.load()
    }
    SideEffect(ui.feed, onLists, chosenCollection) {
        if (onLists) ui.feed.selectCollection(chosenCollection)
    }
    val refresh = {
        feedViewModel.refresh()
        ui.discovery.loadAnnouncements(force = true)
        if (onLists) ui.collections.load()
    }
    val selected = feed.selected
    val filterScope = if (feed.signedIn || !selected.requiresAuth) FilterScope.of(selected, chosenCollection) else null
    val filterButton: @Composable () -> Unit = {
        TimelineFilterButton(
            scope = filterScope,
            filter = feed.filters.filterFor(filterScope),
            onChange = feedViewModel::setTimelineFilter,
        )
    }
    val timeline = feed.current
    val scopesOutdated by feedViewModel.scopesOutdated.collectAsStateWithLifecycle(initialValue = false)
    val listCallbacks = remember(feedViewModel) {
        TimelineListCallbacks(
            onLoadMore = { feedViewModel.loadMore() },
            onLoadNewer = { feedViewModel.loadNewer() },
            onRetry = { feedViewModel.retry() },
            onRefresh = feedViewModel::refresh,
            onShowPending = { feedViewModel.showPending() },
            onLogIn = feedViewModel::logIn,
            onAtTop = { feedViewModel.setAtTop(feedViewModel.uiState.value.selected, it) },
            onVisibleNotes = { feedViewModel.setVisibleNotes(feedViewModel.uiState.value.selected, it) },
        )
    }
    val atTopOfSelected by remember(selected, listStates) {
        computedStateOf {
            val state = listStates.getValue(selected)
            state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0
        }
    }

    OnTabReselected(AppDestination.HOME) {
        feedViewModel.showPending()
        val list = listStates.getValue(feedViewModel.uiState.value.selected)
        list.scrollToTop(animate = !reduceMotion)
        scrollBehavior.state.expand(animate = !reduceMotion)
    }

    val listShown = !(onLists && feed.signedIn && (collections.needsPermission || chosenCollection == null))
    ReportDrawnWhen { !listShown || timeline.status.isSettled }
    val topBarReveal = rememberTopBarReveal(
        behavior = scrollBehavior,
        reduceMotion = reduceMotion,
        contentKey = selected to chosenCollection,
        canScrollBack = { listShown && listStates.getValue(selected).canScrollBackward },
    )

    val searchInCaption = claimCaptionBar(
        navigation = null,
        title = {
            CaptionCenteredRow(
                maxCenteredWidth = CaptionSearchMaxWidth,
                spacing = 4.dp,
                endGap = CaptionDragGap,
                modifier = Modifier.fillMaxWidth(),
                centered = {
                    SearchBar(
                        state = searchState,
                        inputField = { CollapsedSearchField(searchState, compact = true) },
                        modifier = Modifier
                            .height(CompactSearchFieldHeight)
                            .systemGestureExclusion()
                            .onSizeChanged { searchWidth = with(density) { it.width.toDp() } },
                    )
                },
                trailing = {
                    Row(Modifier.systemGestureExclusion()) {
                        filterButton()
                        TooltipIconButton(
                            label = stringResource(R.string.feed_refresh),
                            icon = Icons.Default.Refresh,
                            onClick = refresh,
                        )
                    }
                },
            )
        },
        actions = {},
    )

    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection).revealTopBarOnWheel(topBarReveal),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .widthIn(max = FeedMaxWidth)
                            .fillMaxWidth()
                            .padding(bottom = if (searchInCaption) CaptionSwitcherBottomGap else 0.dp),
                    ) {
                        if (!searchInCaption) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                SearchBar(
                                    state = searchState,
                                    inputField = { CollapsedSearchField(searchState) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .onSizeChanged { searchWidth = with(density) { it.width.toDp() } },
                                )
                                filterButton()
                                TooltipIconButton(
                                    label = stringResource(R.string.feed_refresh),
                                    icon = Icons.Default.Refresh,
                                    onClick = refresh,
                                )
                            }
                        }
                        TimelineSwitcher(
                            selected = selected,
                            available = available,
                            onSelect = feedViewModel::select,
                            reduceMotion = reduceMotion,
                            modifier = Modifier
                                .offset(y = if (searchInCaption) -SwitcherTouchInset else 0.dp)
                                .semantics { heading() },
                        )
                    }
                },
                expandedHeight = if (searchInCaption) CaptionSwitcherBarHeight else 128.dp,
                windowInsets = WindowInsets(0),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surface,
                ),
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            if (showComposeButton) {
                val expanded = atTopOfSelected || reduceMotion
                val label = stringResource(R.string.feed_compose)
                ExtendedFloatingActionButton(
                    onClick = onCompose,
                    expanded = expanded,
                    icon = { Icon(Icons.Default.Edit, contentDescription = null) },
                    text = { Text(label) },
                    modifier = Modifier.semantics { contentDescription = label },
                )
            }
        },
    ) { innerPadding ->
        val pullState = rememberPullToRefreshState()
        PullThresholdHaptic(pullState, timeline.refreshing)
        PullToRefreshBox(
            isRefreshing = timeline.refreshing,
            onRefresh = feedViewModel::refresh,
            state = pullState,
            modifier = Modifier.padding(innerPadding).fillMaxSize(),
            indicator = {
                PullToRefreshDefaults.LoadingIndicator(
                    state = pullState,
                    isRefreshing = timeline.refreshing,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            },
        ) {
            val slideSpec = MaterialTheme.motionScheme.defaultEffectsSpec<IntOffset>()
            AnimatedContent(
                targetState = selected,
                modifier = Modifier.clipToBounds(),
                transitionSpec = {
                    if (reduceMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        val direction = if (targetState.ordinal > initialState.ordinal) SlideDirection.Start else SlideDirection.End
                        slideIntoContainer(direction, slideSpec) togetherWith
                            slideOutOfContainer(direction, slideSpec) using null
                    }
                },
                label = "timeline",
            ) { kind ->
                val listsSignedIn = kind == TimelineKind.Lists && feed.signedIn
                if (listsSignedIn && collections.needsPermission) {
                    Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.TopCenter) {
                        ReauthorizeBanner(onDismiss = ui.collections::permissionPromptHandled)
                    }
                } else if (listsSignedIn && chosenCollection == null) {
                    CollectionsEmptyPane(collections, ui.collections)
                } else {
                    TimelineList(
                        kind = kind,
                        timeline = feed.timeline(kind),
                        listState = listStates.getValue(kind),
                        environment = environment,
                        noteCallbacks = noteCallbacks,
                        callbacks = listCallbacks,
                        reduceMotion = reduceMotion,
                        header = favorites.takeIf { kind != TimelineKind.Lists },
                        stickyHeader = if (listsSignedIn) {
                            { CollectionsBar(ui.collections) }
                        } else {
                            null
                        },
                        emptyBody = if (kind == TimelineKind.Lists && collections.tab == CollectionTab.Antennas) R.string.feed_empty_antenna_body else null,
                        banner = when {
                            feed.needsPermission -> {
                                { ReauthorizeBanner(onDismiss = feedViewModel::permissionPromptHandled) }
                            }
                            scopesOutdated -> {
                                { ReauthorizeBanner(onDismiss = feedViewModel::dismissScopeBanner, newPermissions = true) }
                            }
                            discovery.announcements.isNotEmpty() -> {
                                { AnnouncementBars(discovery.announcements, environment.mfm, ui.discovery::dismissAnnouncement) }
                            }
                            else -> null
                        },
                    )
                }
            }
            NewPostsPill(
                pending = timeline.pending,
                gap = timeline.gap,
                visible = timeline.hasPending && !atTopOfSelected,
                reduceMotion = reduceMotion,
                onClick = { feedViewModel.showPending() },
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp),
            )
        }
    }
    SearchOverlay(
        state = searchState,
        text = searchText,
        inputField = searchInput,
        dockedWidth = searchWidth,
        signedIn = feed.signedIn,
        discovery = ui.discovery,
        actions = searchActions,
    )
    }
}

@Composable
fun ReauthorizeBanner(onDismiss: () -> Unit, newPermissions: Boolean = false) {
    val login: LoginViewModel = viewModel(key = "reauthorize", factory = LoginViewModel.Factory)
    val loginState by login.uiState.collectAsStateWithLifecycle()
    AuthPageEffects(login)
    Box(modifier = Modifier.widthIn(max = FeedMaxWidth).fillMaxWidth()) {
        if (loginState.signingIn) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val colors = MaterialTheme.colorScheme
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = colors.tertiaryContainer,
                contentColor = colors.onTertiaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(modifier = Modifier.padding(20.dp), contentAlignment = Alignment.Center) {
                    LoadingIndicator(color = colors.onTertiaryContainer)
                    TextButton(
                        onClick = login::onCancel,
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.onTertiaryContainer),
                        modifier = Modifier.align(Alignment.CenterEnd),
                    ) {
                        Text(stringResource(R.string.login_cancel))
                    }
                }
            }
            loginState.manualUrl?.let { ManualLinkCard(url = it) }
        } else {
            PermissionBanner(onGrant = login::onSignInClick, onDismiss = onDismiss, newPermissions = newPermissions)
        }
    }
}

@Composable
private fun FavoritesPane(
    state: HomeUiState.Ready,
    actions: GameActions,
    reduceMotion: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onBrowseGames: () -> Unit,
    onSeeAll: () -> Unit,
) {
    val listState = rememberLazyListState()
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().scrollbar(listState),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        favoritesSection(
            state = state,
            actions = actions,
            reduceMotion = reduceMotion,
            onExpandedChange = onExpandedChange,
            onBrowseGames = onBrowseGames,
            onSeeAll = onSeeAll,
        )
    }
}

private fun Modifier.homeItemWidth(): Modifier = widthIn(max = FeedMaxWidth).fillMaxWidth()

@Composable
private fun Modifier.homeItemMotion(scope: LazyItemScope, reduceMotion: Boolean): Modifier {
    val motion = MaterialTheme.motionScheme
    return with(scope) {
        if (reduceMotion) {
            animateItem(fadeInSpec = null, placementSpec = null, fadeOutSpec = null)
        } else {
            animateItem(
                fadeInSpec = motion.defaultEffectsSpec(),
                placementSpec = motion.defaultSpatialSpec(),
                fadeOutSpec = motion.fastEffectsSpec(),
            )
        }
    }
}

private fun LazyListScope.favoritesSection(
    state: HomeUiState.Ready,
    actions: GameActions,
    reduceMotion: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onBrowseGames: () -> Unit,
    onSeeAll: () -> Unit,
) {
    item(key = "favorites:header", contentType = "header") {
        FavoritesHeader(
            count = state.favoriteCount,
            expanded = state.favoritesExpanded,
            reduceMotion = reduceMotion,
            onExpandedChange = onExpandedChange,
            modifier = Modifier.homeItemMotion(this, reduceMotion).homeItemWidth(),
        )
    }
    if (!state.favoritesExpanded) return
    if (state.favorites.isEmpty()) {
        item(key = "favorites:empty", contentType = "empty") {
            FavoritesEmpty(
                onBrowseGames = onBrowseGames,
                modifier = Modifier.homeItemMotion(this, reduceMotion).homeItemWidth().padding(top = 8.dp),
            )
        }
        return
    }
    itemsIndexed(state.favorites, key = { _, game -> "favorite:${game.url}" }, contentType = { _, _ -> "game" }) { index, game ->
        FavoriteRow(
            game = game,
            index = index,
            count = state.favorites.size,
            actions = actions,
            modifier = Modifier.homeItemMotion(this, reduceMotion).homeItemWidth(),
        )
    }
    if (state.hasMoreFavorites) {
        item(key = "favorites:see-all", contentType = "see-all") {
            Box(modifier = Modifier.homeItemMotion(this, reduceMotion).homeItemWidth()) {
                TextButton(onClick = onSeeAll, modifier = Modifier.padding(top = 4.dp)) {
                    Text(stringResource(R.string.home_favorites_see_all))
                }
            }
        }
    }
}

@Composable
private fun FavoriteRow(game: Game, index: Int, count: Int, actions: GameActions, modifier: Modifier = Modifier) {
    GameItem(
        game = game,
        favorite = true,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        actions = actions,
        showFavoriteMarker = false,
        modifier = modifier.padding(top = if (index == 0) 8.dp else ListItemDefaults.SegmentedGap),
    )
}

@Composable
private fun FavoritesHeader(
    count: Int,
    expanded: Boolean,
    reduceMotion: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var hovered by remember { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "favoritesChevron",
    )
    val stateLabel = stringResource(if (expanded) R.string.home_favorites_expanded else R.string.home_favorites_collapsed)
    val actionLabel = stringResource(if (expanded) R.string.home_favorites_collapse else R.string.home_favorites_expand)

    Surface(
        onClick = { onExpandedChange(!expanded) },
        shape = MaterialTheme.shapes.large,
        color = if (hovered) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface,
        modifier = modifier
            .pointerHover { hovered = it }
            .semantics { stateDescription = stateLabel },
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 64.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.home_favorites_title),
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    modifier = Modifier.semantics { heading() },
                )
                if (count > 0) {
                    Text(
                        text = pluralStringResource(R.plurals.home_favorites_count, count, count),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Icon(
                imageVector = Icons.Default.ExpandMore,
                contentDescription = actionLabel,
                modifier = Modifier.graphicsLayer { rotationZ = rotation },
            )
        }
    }
}

@Composable
private fun FavoritesEmpty(onBrowseGames: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.home_favorites_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(onClick = onBrowseGames, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.home_favorites_browse))
            }
        }
    }
}
