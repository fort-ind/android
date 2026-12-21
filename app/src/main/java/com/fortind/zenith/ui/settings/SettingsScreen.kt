@file:OptIn(
    ExperimentalMaterial3AdaptiveApi::class,
    ExperimentalMaterial3ExpressiveApi::class,
)

package com.fortind.zenith.ui.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Webhook
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExpandedDockedSearchBar
import androidx.compose.material3.ExpandedFullScreenSearchBar
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SearchBarState
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Surface
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.navigation.BackNavigationBehavior
import androidx.compose.material3.adaptive.navigation.ThreePaneScaffoldPredictiveBackHandler
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.core.net.toUri
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.window.core.layout.WindowSizeClass
import com.fortind.zenith.BuildConfig
import com.fortind.zenith.R
import com.fortind.zenith.ui.nav.claimCaptionBar
import com.fortind.zenith.notifications.NotificationCategory
import com.fortind.zenith.settings.AppIcon
import androidx.compose.material.icons.filled.Edit
import com.fortind.zenith.settings.AppSettings
import com.fortind.zenith.settings.ThemeMode
import com.fortind.zenith.account.SettingsEditor
import com.fortind.zenith.ui.account.AccountSettingsViewModel
import com.fortind.zenith.ui.feed.TooltipIconButton
import com.fortind.zenith.ui.pointerHover
import com.fortind.zenith.ui.rememberLastNonNull
import com.fortind.zenith.ui.rememberReduceMotion
import com.fortind.zenith.ui.scrollbar
import com.fortind.zenith.ui.verticalScrollWithBar
import kotlinx.coroutines.launch
import com.fortind.zenith.ui.nav.AppDestination
import com.fortind.zenith.ui.nav.OnTabReselected
import com.fortind.zenith.ui.nav.scrollToTop
import com.fortind.zenith.ui.nav.expand

private enum class SettingsPage(
    @param:StringRes val titleRes: Int,
    @param:StringRes val supportingRes: Int,
    val icon: ImageVector,
) {
    ACCOUNT(R.string.settings_category_account, R.string.settings_account_supporting, Icons.Default.AccountCircle),
    APPEARANCE(R.string.settings_category_appearance, R.string.settings_appearance_supporting, Icons.Default.Palette),
    HOME(R.string.settings_category_home, R.string.settings_home_supporting, Icons.Default.Home),
    POSTING(R.string.settings_category_posting, R.string.settings_posting_supporting, Icons.Default.Edit),
    NOTIFICATIONS(
        R.string.settings_category_notifications,
        R.string.settings_notifications_supporting,
        Icons.Default.Notifications,
    ),
    PEN(R.string.settings_category_pen, R.string.settings_pen_supporting, Icons.Default.Draw),
    WEBHOOKS(R.string.settings_category_webhooks, R.string.settings_webhooks_supporting, Icons.Default.Webhook),
    ABOUT(R.string.settings_category_about, R.string.settings_about_supporting, Icons.Default.Info),
}

private enum class SettingsEntry(
    val page: SettingsPage,
    @param:StringRes val titleRes: Int,
    val alsoMatches: List<Int> = emptyList(),
) {
    ACCOUNT_EDIT_PROFILE(
        SettingsPage.ACCOUNT,
        R.string.account_edit_profile_title,
        listOf(
            R.string.account_edit_profile_supporting,
            R.string.account_field_name,
            R.string.account_field_bio,
            R.string.account_field_location,
            R.string.account_field_birthday,
            R.string.account_fields_section,
            R.string.account_change_avatar,
            R.string.account_change_banner,
        ),
    ),
    ACCOUNT_PRIVACY(
        SettingsPage.ACCOUNT,
        R.string.account_privacy_title,
        listOf(
            R.string.account_privacy_supporting,
            R.string.privacy_locked_title,
            R.string.privacy_followed_message_title,
            R.string.privacy_following_visibility,
            R.string.privacy_followers_visibility,
            R.string.privacy_public_reactions_title,
            R.string.privacy_hide_online_title,
            R.string.privacy_explorable_title,
            R.string.privacy_no_crawle_title,
            R.string.privacy_prevent_ai_title,
            R.string.privacy_no_index_title,
            R.string.privacy_rss_title,
            R.string.privacy_require_signin_title,
            R.string.privacy_older_title,
            R.string.privacy_chat_scope,
        ),
    ),
    ACCOUNT_MODERATION(
        SettingsPage.ACCOUNT,
        R.string.account_moderation_title,
        listOf(
            R.string.account_moderation_supporting,
            R.string.moderation_tab_muted,
            R.string.moderation_tab_renotes,
            R.string.moderation_tab_blocked,
            R.string.moderation_action_unblock,
            R.string.moderation_tab_words,
            R.string.moderation_tab_instances,
            R.string.mute_soft_title,
            R.string.mute_hard_title,
        ),
    ),
    THEME(
        SettingsPage.APPEARANCE,
        R.string.settings_theme_section,
        listOf(R.string.settings_theme_system, R.string.settings_theme_light, R.string.settings_theme_dark),
    ),
    DYNAMIC_COLOR(
        SettingsPage.APPEARANCE,
        R.string.settings_dynamic_color_title,
        listOf(R.string.settings_dynamic_color_supporting),
    ),
    APP_ICON(
        SettingsPage.APPEARANCE,
        R.string.settings_icon_section,
        listOf(R.string.settings_icon_default, R.string.settings_icon_fall),
    ),
    HOME_FAVORITES(
        SettingsPage.HOME,
        R.string.settings_home_favorites_title,
        listOf(R.string.settings_home_favorites_supporting, R.string.home_favorites_title),
    ),
    COMPRESS_UPLOADS(
        SettingsPage.POSTING,
        R.string.settings_compress_title,
        listOf(R.string.settings_compress_supporting),
    ),
    POSTING_DEFAULT_CW(
        SettingsPage.POSTING,
        R.string.posting_default_cw_title,
        listOf(R.string.posting_default_cw_body, R.string.posting_cw_priority_title),
    ),
    POSTING_SENSITIVE(
        SettingsPage.POSTING,
        R.string.posting_default_sensitive_title,
        listOf(R.string.posting_always_sensitive_title, R.string.posting_auto_sensitive_title),
    ),
    POSTING_LANGUAGE(
        SettingsPage.POSTING,
        R.string.posting_language_title,
        listOf(R.string.posting_language_body),
    ),
    SYSTEM_NOTIFICATIONS(
        SettingsPage.NOTIFICATIONS,
        R.string.settings_notifications_title,
        listOf(
            R.string.settings_notifications_switch_supporting,
            R.string.settings_notifications_type_mentions,
            R.string.settings_notifications_type_reactions,
            R.string.settings_notifications_type_renotes,
            R.string.settings_notifications_type_follows,
            R.string.settings_notifications_type_other,
        ),
    ),
    NOTIFICATION_FILTERS(
        SettingsPage.NOTIFICATIONS,
        R.string.notification_filters_section,
        listOf(
            R.string.notification_filters_body,
            R.string.notification_filter_follow,
            R.string.notification_filter_mention,
            R.string.notification_filter_reply,
            R.string.notification_filter_renote,
            R.string.notification_filter_quote,
            R.string.notification_filter_reaction,
            R.string.notification_filter_poll,
            R.string.notification_filter_request,
        ),
    ),
    PUSH_DELIVERY(
        SettingsPage.NOTIFICATIONS,
        R.string.settings_notifications_delivery_section,
        listOf(R.string.settings_notifications_delivery_title),
    ),
    NOTIFICATIONS_GROUPING(
        SettingsPage.NOTIFICATIONS,
        R.string.settings_notifications_group_title,
        listOf(R.string.settings_notifications_group_supporting, R.string.settings_notifications_list_section),
    ),
    WEBHOOKS_ADD(SettingsPage.WEBHOOKS, R.string.webhooks_add, listOf(R.string.settings_webhooks_supporting)),
    INK_MOUSE(SettingsPage.PEN, R.string.settings_ink_mouse_title, listOf(R.string.settings_ink_mouse_supporting)),
    INK_TOUCH(SettingsPage.PEN, R.string.settings_ink_touch_title, listOf(R.string.settings_ink_touch_supporting)),
    INK_HANDWRITING(
        SettingsPage.PEN,
        R.string.settings_ink_handwriting_title,
        listOf(R.string.settings_ink_handwriting_section, R.string.settings_ink_handwriting_supporting),
    ),
    VERSION(SettingsPage.ABOUT, R.string.settings_about_version),
    BUILD(SettingsPage.ABOUT, R.string.settings_about_build),
}

internal val ContentMaxWidth = 640.dp

@Composable
fun SettingsScreen(
    editProfileRequested: Boolean,
    onEditProfileHandled: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val appIcon by viewModel.appIcon.collectAsStateWithLifecycle()
    val navigator = rememberListDetailPaneScaffoldNavigator<SettingsPage>()
    val scope = rememberCoroutineScope()
    val searchBarState = rememberSearchBarState()
    var searchRequested by remember { mutableStateOf(false) }

    SideEffect(editProfileRequested) {
        if (editProfileRequested) scope.launch { navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, SettingsPage.ACCOUNT) }
    }

    val reduceMotion = rememberReduceMotion()
    val currentPage = navigator.currentDestination?.contentKey
    val lastPage = rememberLastNonNull(currentPage)

    if (reduceMotion) {
        NavigationBackHandler(
            state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
            isBackEnabled = navigator.canNavigateBack(),
            onBackCompleted = { scope.launch { navigator.navigateBack() } },
        )
    } else {
        ThreePaneScaffoldPredictiveBackHandler(
            navigator = navigator,
            backBehavior = BackNavigationBehavior.PopUntilScaffoldValueChange,
        )
    }

    val directive = remember(navigator.scaffoldDirective) { navigator.scaffoldDirective.withoutAutoFocus() }

    ListDetailPaneScaffold(
        directive = directive,
        scaffoldState = navigator.scaffoldState,
        modifier = modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.isCtrlPressed && event.key == Key.F) {
                    val listVisible = navigator.scaffoldValue[ListDetailPaneScaffoldRole.List] == PaneAdaptedValue.Expanded
                    if (!listVisible) scope.launch { navigator.navigateBack() }
                    searchRequested = true
                    true
                } else {
                    false
                }
            },
        listPane = {
            AnimatedPane {
                SettingsList(
                    selected = currentPage,
                    searchBarState = searchBarState,
                    searchRequested = searchRequested,
                    onSearchHandled = { searchRequested = false },
                    onSelect = { page ->
                        scope.launch { navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, page) }
                    },
                )
            }
        },
        detailPane = {
            AnimatedPane {
                val detailHidden = navigator.scaffoldValue[ListDetailPaneScaffoldRole.Detail] == PaneAdaptedValue.Hidden
                val page = currentPage ?: lastPage.takeIf { detailHidden }
                if (page == null) {
                    EmptyDetail()
                } else {
                    key(page) {
                        SettingsDetail(
                            page = page,
                            settings = settings,
                            appIcon = appIcon,
                            onThemeMode = viewModel::setThemeMode,
                            onDynamicColor = viewModel::setDynamicColor,
                            onAppIcon = viewModel::setAppIcon,
                            onShowHomeFavorites = viewModel::setShowHomeFavorites,
                            onCompressUploads = viewModel::setCompressUploads,
                            onInkDrawWithMouse = viewModel::setInkDrawWithMouse,
                            onInkTouchStopsAfterPen = viewModel::setInkTouchStopsAfterPen,
                            onSystemNotifications = viewModel::setSystemNotifications,
                            onNotificationCategory = viewModel::setNotificationCategory,
                            onGroupNotifications = viewModel::setGroupNotifications,
                            editProfileRequested = editProfileRequested,
                            onEditProfileHandled = onEditProfileHandled,
                            onBack = { scope.launch { navigator.navigateBack() } },
                        )
                    }
                }
            }
        },
    )
}

private fun PaneScaffoldDirective.withoutAutoFocus() = PaneScaffoldDirective(
    maxHorizontalPartitions = maxHorizontalPartitions,
    horizontalPartitionSpacerSize = horizontalPartitionSpacerSize,
    maxVerticalPartitions = maxVerticalPartitions,
    verticalPartitionSpacerSize = verticalPartitionSpacerSize,
    defaultPanePreferredWidth = defaultPanePreferredWidth,
    defaultPanePreferredHeight = defaultPanePreferredHeight,
    excludedBounds = excludedBounds,
    shouldAutoFocusCurrentDestination = false,
)

@Composable
private fun SettingsList(
    selected: SettingsPage?,
    searchBarState: SearchBarState,
    searchRequested: Boolean,
    onSearchHandled: () -> Unit,
    onSelect: (SettingsPage) -> Unit,
) {
    val textFieldState = rememberTextFieldState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var searchBarWidth by remember { mutableStateOf(Dp.Unspecified) }
    val windowSizeClass = currentWindowAdaptiveInfoV2().windowSizeClass
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val resources = LocalResources.current
    val configuration = LocalConfiguration.current
    val labels = remember(resources, configuration) {
        SettingsEntry.entries
            .filter { it != SettingsEntry.DYNAMIC_COLOR || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S }
            .associateWith { entry -> (listOf(entry.titleRes, entry.page.titleRes) + entry.alsoMatches).map(resources::getString) }
    }
    val results by remember(labels) {
        derivedStateOf {
            val query = textFieldState.text.toString().trim()
            labels.keys.filter { entry -> labels.getValue(entry).any { it.contains(query, ignoreCase = true) } }
        }
    }

    val openFromSearch: (SettingsEntry) -> Unit = { entry ->
        onSelect(entry.page)
        textFieldState.clearText()
        scope.launch { searchBarState.animateToCollapsed() }
    }
    val inputField = @Composable {
        SearchBarDefaults.InputField(
            textFieldState = textFieldState,
            searchBarState = searchBarState,
            modifier = Modifier.fillMaxWidth(),
            onSearch = { results.firstOrNull()?.let(openFromSearch) },
            placeholder = {
                Text(
                    text = stringResource(R.string.settings_search_placeholder),
                    modifier = Modifier.clearAndSetSemantics {},
                )
            },
            leadingIcon = { SearchLeadingIcon(searchBarState) },
            trailingIcon = {
                if (textFieldState.text.isNotBlank()) {
                    TooltipIconButton(
                        label = stringResource(R.string.settings_search_clear),
                        icon = Icons.Default.Close,
                        onClick = { textFieldState.clearText() },
                    )
                }
            },
        )
    }

    if (searchRequested) {
        LaunchedEffect(Unit) {
            searchBarState.animateToExpanded()
            onSearchHandled()
        }
    }

    val listScroll = rememberScrollState()
    val reduceMotion = rememberReduceMotion()
    OnTabReselected(AppDestination.SETTINGS) {
        listScroll.scrollToTop(animate = !reduceMotion)
        scrollBehavior.state.expand(animate = !reduceMotion)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            contentWindowInsets = WindowInsets(0),
            topBar = {
                val title = @Composable {
                    Text(
                        text = stringResource(R.string.settings_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                }
                if (!claimCaptionBar(navigation = null, title = title, actions = {})) {
                    LargeFlexibleTopAppBar(
                        title = title,
                        windowInsets = WindowInsets(0),
                        scrollBehavior = scrollBehavior,
                    )
                }
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScrollWithBar(listScroll)
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = ContentMaxWidth)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    SearchBar(
                        state = searchBarState,
                        inputField = inputField,
                        modifier = Modifier
                            .fillMaxWidth()
                            .onSizeChanged { searchBarWidth = with(density) { it.width.toDp() } },
                    )
                    Column(
                        modifier = Modifier.selectableGroup(),
                        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                    ) {
                        SettingsPage.entries.forEachIndexed { index, page ->
                            SettingsRow(
                                shapes = ListItemDefaults.segmentedShapes(index = index, count = SettingsPage.entries.size),
                                action = RowAction.Select(selected = page == selected, onClick = { onSelect(page) }),
                                leading = { IconBadge(page) },
                                headline = { Text(stringResource(page.titleRes)) },
                                supporting = { Text(stringResource(page.supportingRes)) },
                            )
                        }
                    }
                }
            }
        }

        if (!windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)) {
            ExpandedFullScreenSearchBar(state = searchBarState, inputField = inputField) {
                SearchResults(query = textFieldState.text.toString().trim(), results = results, onOpen = openFromSearch)
            }
        } else {
            ExpandedDockedSearchBar(
                state = searchBarState,
                inputField = inputField,
                modifier = if (searchBarWidth.isSpecified) Modifier.width(searchBarWidth) else Modifier,
            ) {
                SearchResults(query = textFieldState.text.toString().trim(), results = results, onOpen = openFromSearch)
            }
        }
    }
}

@Composable
private fun SearchLeadingIcon(searchBarState: SearchBarState) {
    val scope = rememberCoroutineScope()
    if (searchBarState.currentValue == SearchBarValue.Expanded) {
        TooltipIconButton(
            label = stringResource(R.string.settings_search_back),
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            onClick = { scope.launch { searchBarState.animateToCollapsed() } },
        )
    } else {
        Icon(Icons.Default.Search, contentDescription = null)
    }
}

@Composable
private fun SearchResults(query: String, results: List<SettingsEntry>, onOpen: (SettingsEntry) -> Unit) {
    if (results.isEmpty()) {
        Text(
            text = stringResource(R.string.settings_search_no_results, query),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
        )
        return
    }
    val listState = rememberLazyListState()
    LazyColumn(state = listState, modifier = Modifier.fillMaxWidth().scrollbar(listState)) {
        items(results, key = { it.name }, contentType = { "entry" }) { entry ->
            var hovered by remember { mutableStateOf(false) }
            ListItem(
                onClick = { onOpen(entry) },
                leadingContent = { IconBadge(entry.page) },
                supportingContent = { Text(stringResource(entry.page.titleRes)) },
                colors = ListItemDefaults.colors(
                    containerColor = if (hovered) {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    } else {
                        Color.Transparent
                    },
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerHover { hovered = it },
            ) {
                Text(stringResource(entry.titleRes))
            }
        }
    }
}

@Composable
private fun IconBadge(page: SettingsPage) {
    val colors = MaterialTheme.colorScheme
    val container = when (page) {
        SettingsPage.APPEARANCE, SettingsPage.NOTIFICATIONS -> colors.primaryContainer
        SettingsPage.ACCOUNT, SettingsPage.HOME, SettingsPage.PEN -> colors.secondaryContainer
        SettingsPage.POSTING, SettingsPage.ABOUT, SettingsPage.WEBHOOKS -> colors.tertiaryContainer
    }
    val content = when (page) {
        SettingsPage.APPEARANCE, SettingsPage.NOTIFICATIONS -> colors.onPrimaryContainer
        SettingsPage.ACCOUNT, SettingsPage.HOME, SettingsPage.PEN -> colors.onSecondaryContainer
        SettingsPage.POSTING, SettingsPage.ABOUT, SettingsPage.WEBHOOKS -> colors.onTertiaryContainer
    }
    val polygon = when (page) {
        SettingsPage.ACCOUNT -> MaterialShapes.Flower
        SettingsPage.APPEARANCE -> MaterialShapes.Cookie9Sided
        SettingsPage.HOME -> MaterialShapes.Cookie4Sided
        SettingsPage.POSTING -> MaterialShapes.Cookie12Sided
        SettingsPage.NOTIFICATIONS -> MaterialShapes.Cookie7Sided
        SettingsPage.PEN -> MaterialShapes.Clover4Leaf
        SettingsPage.WEBHOOKS -> MaterialShapes.Pentagon
        SettingsPage.ABOUT -> MaterialShapes.Cookie6Sided
    }
    Box(
        modifier = Modifier
            .size(44.dp)
            .background(container, polygon.toShape()),
        contentAlignment = Alignment.Center,
    ) {
        Icon(imageVector = page.icon, contentDescription = null, tint = content)
    }
}

@Composable
private fun SettingsDetail(
    page: SettingsPage,
    settings: AppSettings,
    appIcon: AppIcon,
    onThemeMode: (ThemeMode) -> Unit,
    onDynamicColor: (Boolean) -> Unit,
    onAppIcon: (AppIcon) -> Unit,
    onShowHomeFavorites: (Boolean) -> Unit,
    onCompressUploads: (Boolean) -> Unit,
    onInkDrawWithMouse: (Boolean) -> Unit,
    onInkTouchStopsAfterPen: (Boolean) -> Unit,
    onSystemNotifications: (Boolean) -> Unit,
    onNotificationCategory: (NotificationCategory, Boolean) -> Unit,
    onGroupNotifications: (Boolean) -> Unit,
    editProfileRequested: Boolean,
    onEditProfileHandled: () -> Unit,
    onBack: () -> Unit,
    accountSettings: AccountSettingsViewModel = viewModel(factory = AccountSettingsViewModel.Factory),
) {
    if (page == SettingsPage.ACCOUNT) {
        AccountPage(
            editProfileRequested = editProfileRequested,
            onEditProfileHandled = onEditProfileHandled,
            onBack = onBack,
            settingsViewModel = accountSettings,
        )
        return
    }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val snackbarHostState = remember { SnackbarHostState() }
    val cwEditor = if (page == SettingsPage.POSTING) accountSettings.editor(SettingsEditor.DefaultCw) else null
    var confirmingDiscard by rememberSaveable { mutableStateOf(false) }
    val leavePage = { if (cwEditor?.dirty == true) confirmingDiscard = true else onBack() }

    AccountSettingsEventsEffect(accountSettings, snackbarHostState)
    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = cwEditor?.dirty == true,
        onBackCompleted = { confirmingDiscard = true },
    )
    if (confirmingDiscard) {
        AlertDialog(
            onDismissRequest = { confirmingDiscard = false },
            title = { Text(stringResource(R.string.account_discard_title)) },
            text = { Text(stringResource(R.string.account_discard_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmingDiscard = false
                        cwEditor?.revert()
                        onBack()
                    },
                ) {
                    Text(stringResource(R.string.account_discard_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmingDiscard = false }) { Text(stringResource(R.string.account_discard_keep)) }
            },
        )
    }

    Scaffold(
        modifier = Modifier
            .nestedScroll(scrollBehavior.nestedScrollConnection)
            .onPreviewKeyEvent { event ->
                val keyDown = event.type == KeyEventType.KeyDown
                when {
                    keyDown && event.key == Key.Escape && cwEditor?.dirty == true -> {
                        confirmingDiscard = true
                        true
                    }
                    keyDown && event.key == Key.S && (event.isCtrlPressed || event.isMetaPressed) && cwEditor?.dirty == true -> {
                        accountSettings.save(SettingsEditor.DefaultCw)
                        true
                    }
                    else -> false
                }
            },
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(
                        text = stringResource(page.titleRes),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                },
                subtitle = {
                    Text(text = stringResource(page.supportingRes), maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    TooltipIconButton(label = stringResource(R.string.settings_back), icon = Icons.AutoMirrored.Filled.ArrowBack, onClick = leavePage)
                },
                windowInsets = WindowInsets(0),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScrollWithBar(rememberScrollState())
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = ContentMaxWidth)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                when (page) {
                    SettingsPage.ACCOUNT -> Unit
                    SettingsPage.APPEARANCE -> AppearanceSettings(
                        settings = settings,
                        appIcon = appIcon,
                        onThemeMode = onThemeMode,
                        onDynamicColor = onDynamicColor,
                        onAppIcon = onAppIcon,
                    )
                    SettingsPage.HOME -> HomeSettings(settings = settings, onShowFavorites = onShowHomeFavorites)
                    SettingsPage.POSTING -> {
                        PostingSettings(settings = settings, onCompressUploads = onCompressUploads)
                        PostingAccountDefaults(accountSettings)
                    }
                    SettingsPage.NOTIFICATIONS -> {
                        NotificationSettings(
                            settings = settings,
                            onSystemNotifications = onSystemNotifications,
                            onCategory = onNotificationCategory,
                        )
                        NotificationListSettings(settings = settings, onGroupNotifications = onGroupNotifications)
                        NotificationFilters(accountSettings)
                    }
                    SettingsPage.PEN -> PenSettings(
                        settings = settings,
                        onDrawWithMouse = onInkDrawWithMouse,
                        onTouchStopsAfterPen = onInkTouchStopsAfterPen,
                    )
                    SettingsPage.WEBHOOKS -> WebhooksSettings(snackbarHostState)
                    SettingsPage.ABOUT -> AboutSettings()
                }
            }
        }
    }
}

@Composable
private fun AppearanceSettings(
    settings: AppSettings,
    appIcon: AppIcon,
    onThemeMode: (ThemeMode) -> Unit,
    onDynamicColor: (Boolean) -> Unit,
    onAppIcon: (AppIcon) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(R.string.settings_theme_section)
        ThemeModePicker(selected = settings.themeMode, onSelect = onThemeMode)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            SectionLabel(R.string.settings_color_section)
            SwitchRow(
                checked = settings.dynamicColor,
                onCheckedChange = onDynamicColor,
                titleRes = R.string.settings_dynamic_color_title,
                supportingRes = R.string.settings_dynamic_color_supporting,
            )
        }
        SectionLabel(R.string.settings_icon_section)
        AppIconPicker(selected = appIcon, onSelect = onAppIcon)
    }
}

@Composable
private fun HomeSettings(settings: AppSettings, onShowFavorites: (Boolean) -> Unit) {
    SwitchRow(
        checked = settings.showHomeFavorites,
        onCheckedChange = onShowFavorites,
        titleRes = R.string.settings_home_favorites_title,
        supportingRes = R.string.settings_home_favorites_supporting,
    )
}

@Composable
private fun PostingSettings(settings: AppSettings, onCompressUploads: (Boolean) -> Unit) {
    SwitchRow(
        checked = settings.compressUploads,
        onCheckedChange = onCompressUploads,
        titleRes = R.string.settings_compress_title,
        supportingRes = R.string.settings_compress_supporting,
    )
}

@Composable
private fun PenSettings(settings: AppSettings, onDrawWithMouse: (Boolean) -> Unit, onTouchStopsAfterPen: (Boolean) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(R.string.settings_ink_drawing_section)
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            SwitchRow(
                checked = settings.inkDrawWithMouse,
                onCheckedChange = onDrawWithMouse,
                titleRes = R.string.settings_ink_mouse_title,
                supportingRes = R.string.settings_ink_mouse_supporting,
                shapes = ListItemDefaults.segmentedShapes(index = 0, count = 2),
            )
            SwitchRow(
                checked = settings.inkTouchStopsAfterPen,
                onCheckedChange = onTouchStopsAfterPen,
                titleRes = R.string.settings_ink_touch_title,
                supportingRes = R.string.settings_ink_touch_supporting,
                shapes = ListItemDefaults.segmentedShapes(index = 1, count = 2),
            )
        }
        SectionLabel(R.string.settings_ink_handwriting_section)
        SettingsRow(
            shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
            headline = { Text(stringResource(R.string.settings_ink_handwriting_title)) },
            supporting = {
                Text(
                    stringResource(
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                            R.string.settings_ink_handwriting_supporting
                        } else {
                            R.string.settings_ink_handwriting_unsupported
                        },
                    ),
                )
            },
        )
    }
}

@Composable
private fun SwitchRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    @StringRes titleRes: Int,
    @StringRes supportingRes: Int?,
    shapes: ListItemShapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
) {
    SettingsRow(
        shapes = shapes,
        action = RowAction.Toggle(checked = checked, onCheckedChange = onCheckedChange),
        headline = { Text(stringResource(titleRes)) },
        supporting = supportingRes?.let { { Text(stringResource(it)) } },
        trailing = {
            Switch(
                checked = checked,
                onCheckedChange = null,
                thumbContent = if (checked) {
                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
                } else {
                    null
                },
            )
        },
    )
}

@Composable
private fun AppIconPicker(selected: AppIcon, onSelect: (AppIcon) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AppIcon.entries.forEach { icon ->
            var hovered by remember { mutableStateOf(false) }
            val isSelected = icon == selected
            Surface(
                selected = isSelected,
                onClick = { onSelect(icon) },
                modifier = Modifier
                    .weight(1f)
                    .pointerHover { hovered = it }
                    .semantics { role = Role.RadioButton },
                shape = MaterialTheme.shapes.large,
                color = when {
                    isSelected -> MaterialTheme.colorScheme.secondaryContainer
                    hovered -> MaterialTheme.colorScheme.surfaceContainerHigh
                    else -> MaterialTheme.colorScheme.surfaceContainer
                },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(Color.White),
                    ) {
                        Image(
                            painter = painterResource(icon.previewRes()),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Text(text = stringResource(icon.labelRes()), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

private fun AppIcon.labelRes(): Int = when (this) {
    AppIcon.DEFAULT -> R.string.settings_icon_default
    AppIcon.FALL -> R.string.settings_icon_fall
}

private fun AppIcon.previewRes(): Int = when (this) {
    AppIcon.DEFAULT -> R.drawable.ic_launcher_foreground
    AppIcon.FALL -> R.drawable.ic_launcher_foreground_fall
}

@Composable
private fun ThemeModePicker(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    val modes = ThemeMode.entries
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        modes.forEachIndexed { index, mode ->
            ToggleButton(
                checked = selected == mode,
                onCheckedChange = { if (it) onSelect(mode) },
                modifier = Modifier.weight(1f),
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    modes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
            ) {
                Text(text = stringResource(mode.labelRes()), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun NotificationSettings(
    settings: AppSettings,
    onSystemNotifications: (Boolean) -> Unit,
    onCategory: (NotificationCategory, Boolean) -> Unit,
) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }
    var requestDenied by rememberSaveable { mutableStateOf(false) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        allowed = NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = granted
        requestDenied = !granted
        if (granted) onSystemNotifications(true)
    }

    val openSystemSettings = {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
        } else {
            Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
        }
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
        }
    }

    val onToggle = { enable: Boolean ->
        when {
            !enable -> onSystemNotifications(false)
            allowed -> onSystemNotifications(true)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            else -> {
                requestDenied = true
                onSystemNotifications(true)
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SwitchRow(
            checked = settings.systemNotifications,
            onCheckedChange = onToggle,
            titleRes = R.string.settings_notifications_title,
            supportingRes = R.string.settings_notifications_switch_supporting,
        )
        if (!allowed && (settings.systemNotifications || requestDenied)) {
            SettingsRow(
                shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
                action = RowAction.Click(openSystemSettings),
                leading = { Icon(Icons.Default.NotificationsOff, contentDescription = null) },
                headline = { Text(stringResource(R.string.settings_notifications_blocked_title)) },
                supporting = { Text(stringResource(R.string.settings_notifications_blocked_body)) },
                trailing = {
                    Icon(
                        Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = stringResource(R.string.settings_notifications_open_settings),
                    )
                },
            )
        }
        if (settings.systemNotifications) {
            SectionLabel(R.string.settings_notifications_types_section)
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                NotificationCategory.entries.forEachIndexed { index, category ->
                    SwitchRow(
                        checked = category in settings.notificationCategories,
                        onCheckedChange = { onCategory(category, it) },
                        titleRes = category.labelRes,
                        supportingRes = null,
                        shapes = ListItemDefaults.segmentedShapes(index = index, count = NotificationCategory.entries.size),
                    )
                }
            }
            SectionLabel(R.string.settings_notifications_delivery_section)
            DeliveryRow()
        }
    }
}

@Composable
private fun NotificationListSettings(settings: AppSettings, onGroupNotifications: (Boolean) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(R.string.settings_notifications_list_section)
        SwitchRow(
            checked = settings.groupNotifications,
            onCheckedChange = onGroupNotifications,
            titleRes = R.string.settings_notifications_group_title,
            supportingRes = R.string.settings_notifications_group_supporting,
        )
    }
}

@Composable
private fun DeliveryRow() {
    SettingsRow(
        shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
        leading = { Icon(Icons.Default.Schedule, contentDescription = null) },
        headline = { Text(stringResource(R.string.settings_notifications_delivery_title)) },
        supporting = { Text(stringResource(R.string.settings_notifications_delivery_body)) },
    )
}

@Composable
private fun AboutSettings() {
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        SettingsRow(
            shapes = ListItemDefaults.segmentedShapes(index = 0, count = 2),
            headline = { Text(stringResource(R.string.settings_about_version)) },
            supporting = { Text(BuildConfig.VERSION_NAME) },
        )
        SettingsRow(
            shapes = ListItemDefaults.segmentedShapes(index = 1, count = 2),
            headline = { Text(stringResource(R.string.settings_about_build)) },
            supporting = { Text(BuildConfig.VERSION_CODE.toString()) },
        )
    }
}

internal sealed interface RowAction {
    data object None : RowAction
    data class Select(val selected: Boolean, val onClick: () -> Unit) : RowAction
    data class Toggle(val checked: Boolean, val onCheckedChange: (Boolean) -> Unit, val enabled: Boolean = true) : RowAction
    data class Click(val onClick: () -> Unit, val enabled: Boolean = true) : RowAction
}

@Composable
internal fun SettingsRow(
    shapes: ListItemShapes,
    headline: @Composable () -> Unit,
    action: RowAction = RowAction.None,
    leading: (@Composable () -> Unit)? = null,
    supporting: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    var hovered by remember { mutableStateOf(false) }
    val colors = ListItemDefaults.segmentedColors(
        containerColor = if (hovered && action !is RowAction.None) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
    )
    val modifier = if (action is RowAction.None) {
        Modifier.fillMaxWidth()
    } else {
        Modifier.fillMaxWidth().pointerHover { hovered = it }
    }
    when (action) {
        RowAction.None -> SegmentedListItem(
            shapes = shapes,
            modifier = modifier,
            colors = colors,
            leadingContent = leading,
            supportingContent = supporting,
            trailingContent = trailing,
            content = headline,
        )
        is RowAction.Select -> SegmentedListItem(
            selected = action.selected,
            onClick = action.onClick,
            shapes = shapes,
            modifier = modifier,
            colors = colors,
            leadingContent = leading,
            supportingContent = supporting,
            trailingContent = trailing,
            content = headline,
        )
        is RowAction.Click -> SegmentedListItem(
            onClick = action.onClick,
            enabled = action.enabled,
            shapes = shapes,
            modifier = modifier,
            colors = colors,
            leadingContent = leading,
            supportingContent = supporting,
            trailingContent = trailing,
            content = headline,
        )
        is RowAction.Toggle -> SegmentedListItem(
            checked = action.checked,
            onCheckedChange = action.onCheckedChange,
            enabled = action.enabled,
            shapes = shapes,
            modifier = modifier.semantics { role = Role.Switch },
            colors = colors,
            leadingContent = leading,
            supportingContent = supporting,
            trailingContent = trailing,
            content = headline,
        )
    }
}

@Composable
internal fun SectionLabel(@StringRes textRes: Int) {
    Text(
        text = stringResource(textRes),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = 16.dp, top = 8.dp)
            .semantics { heading() },
    )
}

@Composable
private fun EmptyDetail() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .clip(MaterialShapes.Cookie12Sided.toShape())
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = null,
                modifier = Modifier.size(40.dp),
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        Text(
            text = stringResource(R.string.settings_detail_empty),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

private fun ThemeMode.labelRes(): Int = when (this) {
    ThemeMode.SYSTEM -> R.string.settings_theme_system
    ThemeMode.LIGHT -> R.string.settings_theme_light
    ThemeMode.DARK -> R.string.settings_theme_dark
}
