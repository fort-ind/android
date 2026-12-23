package com.fortind.zenith

import android.app.assist.AssistContent
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import android.view.Menu
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fortind.zenith.auth.SessionState
import com.fortind.zenith.chat.ConversationKey
import com.fortind.zenith.ui.CustomTabUriHandler
import com.fortind.zenith.ui.StartupLoading
import com.fortind.zenith.ui.ZoomableContent
import com.fortind.zenith.ui.login.LoginScreen
import com.fortind.zenith.ui.nav.AppDestination
import com.fortind.zenith.ui.nav.AppRoute
import com.fortind.zenith.ui.nav.AppShell
import com.fortind.zenith.ui.nav.AppShortcutDispatcher
import com.fortind.zenith.ui.nav.CaptionBarHost
import com.fortind.zenith.ui.nav.MainWindowIntents
import com.fortind.zenith.ui.nav.ShellRequest
import com.fortind.zenith.ui.nav.ShellWindow
import com.fortind.zenith.ui.nav.appRouteForWebLink
import com.fortind.zenith.ui.nav.destinationKeyCode
import com.fortind.zenith.ui.nav.webUrlFor
import com.fortind.zenith.ui.theme.SettingsTheme
import com.fortind.zenith.ui.theme.applySystemBarStyle
import com.fortind.zenith.ui.theme.isThemeDark
import com.fortind.zenith.window.AppWindows
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val requestedDestination = mutableStateOf<AppDestination?>(null)
    private val requestedRoute = mutableStateOf<AppRoute?>(null)
    private var topRoute: AppRoute? = null
    private val requestedThreadId = mutableStateOf<String?>(null)
    private val requestedReplyId = mutableStateOf<String?>(null)
    private val searchRequested = mutableStateOf(false)
    private val requestedGameUrl = mutableStateOf<String?>(null)
    private val shortcuts = AppShortcutDispatcher()

    private val container get() = (application as ZenithApplication).container

    private val poppedOutTab: AppDestination? by lazy { AppWindows.poppedOutTab(intent.data) }
    private val poppedOutConversation: ConversationKey? by lazy { AppWindows.poppedOutConversation(intent.data) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        container.prefetchHomeTimeline()
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent) else restoreRequests(savedInstanceState)
        poppedOutTab?.let { tab ->
            AppWindows.setWindowLabel(this, getString(tab.labelRes))
            lifecycleScope.launch {
                container.sessionService.state.first { it == SessionState.SignedOut }
                finish()
            }
        }
        setContent {
            SettingsTheme(onDarkTheme = { applySystemBarStyle(it) }) {
                ZenithRoot(
                    window = ShellWindow(
                        poppedOutTab = poppedOutTab,
                        poppedOutConversation = poppedOutConversation,
                        onOpenConversationWindow = { key -> AppWindows.openConversation(this, key) },
                        onLeaveTab = ::leaveTab,
                        onOpenTabWindow = { destination, remembered -> AppWindows.openTab(this, destination, remembered = remembered) },
                        onTopRouteChanged = { topRoute = it },
                        onOpenRouteInTabWindow = { destination, route, remembered -> AppWindows.openTab(this, destination, route, remembered) },
                        tabWindowSender = { destination, route -> AppWindows.tabSender(this, destination, route) },
                    ),
                    requestedDestination = requestedDestination.value,
                    onRequestedDestinationHandled = { requestedDestination.value = null },
                    requestedRoute = requestedRoute.value,
                    onRequestedRouteHandled = { requestedRoute.value = null },
                    requestedThreadId = requestedThreadId.value,
                    onRequestedThreadHandled = { requestedThreadId.value = null },
                    requestedReplyId = requestedReplyId.value,
                    onRequestedReplyHandled = { requestedReplyId.value = null },
                    searchRequested = searchRequested.value,
                    onSearchRequestHandled = { searchRequested.value = false },
                    requestedGameUrl = requestedGameUrl.value,
                    onRequestedGameHandled = { requestedGameUrl.value = null },
                    shortcuts = shortcuts,
                )
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) rememberPopOutBounds()
    }

    private fun rememberPopOutBounds() {
        val tab = poppedOutTab.takeIf { poppedOutConversation == null } ?: return
        val bounds = AppWindows.currentBounds(this) ?: return
        container.scope.launch { container.settingsStore.setPopOutBounds(tab.name, bounds) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_DESTINATION, requestedDestination.value?.name)
        outState.putString(STATE_ROUTE, requestedRoute.value?.encode())
        outState.putString(STATE_THREAD_NOTE_ID, requestedThreadId.value)
        outState.putString(STATE_REPLY_NOTE_ID, requestedReplyId.value)
        outState.putBoolean(STATE_SEARCH, searchRequested.value)
        outState.putString(STATE_GAME_URL, requestedGameUrl.value)
    }

    private fun restoreRequests(state: Bundle) {
        requestedDestination.value = state.getString(STATE_DESTINATION)?.let { name -> AppDestination.entries.firstOrNull { it.name == name } }
        requestedRoute.value = state.getString(STATE_ROUTE)?.let(AppRoute::decode)
        requestedThreadId.value = state.getString(STATE_THREAD_NOTE_ID)
        requestedReplyId.value = state.getString(STATE_REPLY_NOTE_ID)
        searchRequested.value = state.getBoolean(STATE_SEARCH)
        requestedGameUrl.value = state.getString(STATE_GAME_URL)
    }

    override fun onProvideAssistContent(outContent: AssistContent) {
        super.onProvideAssistContent(outContent)
        webUrlFor(topRoute.takeUnless { it is AppRoute.Search })?.let { outContent.webUri = it.toUri() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = shortcuts.dispatch(event) || super.onKeyDown(keyCode, event)

    override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>, menu: Menu?, deviceId: Int) {
        val shortcuts = buildList {
            AppDestination.entries.forEach { destination ->
                add(KeyboardShortcutInfo(getString(destination.labelRes), destinationKeyCode(destination), KeyEvent.META_CTRL_ON))
            }
            add(KeyboardShortcutInfo(getString(R.string.feed_compose), KeyEvent.KEYCODE_N, KeyEvent.META_CTRL_ON))
            add(KeyboardShortcutInfo(getString(R.string.feed_compose), KeyEvent.KEYCODE_N, 0))
            add(KeyboardShortcutInfo(getString(R.string.shortcut_search), KeyEvent.KEYCODE_F, KeyEvent.META_CTRL_ON))
            add(KeyboardShortcutInfo(getString(R.string.shortcut_search), KeyEvent.KEYCODE_S, 0))
            add(KeyboardShortcutInfo(getString(R.string.feed_refresh), KeyEvent.KEYCODE_R, KeyEvent.META_CTRL_ON))
            add(KeyboardShortcutInfo(getString(R.string.feed_refresh), KeyEvent.KEYCODE_F5, 0))
            add(KeyboardShortcutInfo(getString(R.string.shortcut_next_tab), KeyEvent.KEYCODE_TAB, KeyEvent.META_CTRL_ON))
            add(KeyboardShortcutInfo(getString(R.string.shortcut_previous_tab), KeyEvent.KEYCODE_TAB, KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON))
            add(KeyboardShortcutInfo(getString(R.string.shortcut_toggle_dark), KeyEvent.KEYCODE_D, 0))
            add(KeyboardShortcutInfo(getString(R.string.shortcut_dismiss), KeyEvent.KEYCODE_ESCAPE, 0))
        }
        val posts = listOf(
            R.string.note_action_reply to KeyEvent.KEYCODE_R,
            R.string.note_action_react to KeyEvent.KEYCODE_E,
            R.string.note_action_like to KeyEvent.KEYCODE_L,
            R.string.note_action_renote to KeyEvent.KEYCODE_Q,
            R.string.note_action_more to KeyEvent.KEYCODE_M,
            R.string.shortcut_open_media to KeyEvent.KEYCODE_O,
            R.string.shortcut_toggle_content to KeyEvent.KEYCODE_V,
            R.string.shortcut_next_post to KeyEvent.KEYCODE_J,
            R.string.shortcut_previous_post to KeyEvent.KEYCODE_K,
            R.string.shortcut_show_new to KeyEvent.KEYCODE_PERIOD,
        ).map { (label, key) -> KeyboardShortcutInfo(getString(label), key, 0) }
        data.add(KeyboardShortcutGroup(getString(R.string.app_name), shortcuts))
        data.add(KeyboardShortcutGroup(getString(R.string.shortcut_group_posts), posts))
    }

    override fun onStart() {
        super.onStart()
        container.foregroundTracker.windowStarted()
        container.scope.launch { container.systemNotifier.clearAll() }
    }

    override fun onStop() {
        super.onStop()
        if (container.foregroundTracker.windowStopped()) {
            container.scope.launch { container.notificationSyncer.acknowledgeSeen() }
        }
    }

    private fun leaveTab(destination: AppDestination, route: AppRoute?) {
        if (destination in AppWindows.PoppableTabs && AppWindows.tabWindowExists(this, destination)) {
            AppWindows.openTab(this, destination, route)
            return
        }
        startActivity(if (route == null) MainWindowIntents.tab(this, destination) else MainWindowIntents.route(this, destination, route))
    }

    private fun handleIntent(intent: Intent?) {
        if (poppedOutTab == null && handleShellRequest(ShellRequest.fromName(intent?.getStringExtra(EXTRA_SHELL_REQUEST)))) return
        val webRoute = intent?.takeIf { it.action == Intent.ACTION_VIEW && poppedOutTab == null }?.dataString?.let(::appRouteForWebLink)
        if (webRoute is AppRoute.Thread) {
            requestedThreadId.value = webRoute.noteId
            return
        }
        if (webRoute != null) {
            requestedRoute.value = webRoute
            requestedDestination.value = AppDestination.HOME
            return
        }
        val gameUrl = intent?.getStringExtra(EXTRA_GAME_URL)?.takeIf { it.isNotEmpty() && it.length <= MAX_GAME_URL_LENGTH }
        if (poppedOutTab == null && gameUrl != null) {
            requestedGameUrl.value = gameUrl
            return
        }
        val route = intent?.getStringExtra(EXTRA_ROUTE)?.let(AppRoute::decode)
        val tab = poppedOutTab ?: intent?.getStringExtra(EXTRA_TAB)?.let { name -> AppDestination.entries.firstOrNull { it.name == name } }
        if (tab != null && (route != null || poppedOutTab == null)) {
            requestedRoute.value = route
            requestedDestination.value = tab
            return
        }
        if (poppedOutTab != null) return
        val noteId = intent?.getStringExtra(EXTRA_THREAD_NOTE_ID)?.takeIf(AppRoute::isValidNoteId)
        if (noteId != null) {
            requestedThreadId.value = noteId
            if (intent.getBooleanExtra(EXTRA_OPEN_REPLY, false)) requestedReplyId.value = noteId
        } else {
            destinationFrom(intent)?.let { requestedDestination.value = it }
        }
    }

    private fun handleShellRequest(request: ShellRequest?): Boolean {
        when (request) {
            ShellRequest.SEARCH -> searchRequested.value = true
            ShellRequest.SIGN_IN -> container.sessionService.leaveGuest()
            null -> return false
        }
        return true
    }

    private fun destinationFrom(intent: Intent?): AppDestination? =
        when (intent?.getStringExtra(EXTRA_DESTINATION)) {
            DESTINATION_NOTIFICATIONS -> AppDestination.NOTIFICATIONS
            else -> null
        }

    companion object {
        const val EXTRA_DESTINATION = "com.fortind.zenith.extra.DESTINATION"
        const val EXTRA_THREAD_NOTE_ID = "com.fortind.zenith.extra.THREAD_NOTE_ID"
        const val EXTRA_OPEN_REPLY = "com.fortind.zenith.extra.OPEN_REPLY"
        const val EXTRA_TAB = "com.fortind.zenith.extra.TAB"
        const val EXTRA_ROUTE = "com.fortind.zenith.extra.ROUTE"
        const val EXTRA_SHELL_REQUEST = "com.fortind.zenith.extra.SHELL_REQUEST"
        const val EXTRA_GAME_URL = "com.fortind.zenith.extra.GAME_URL"
        const val DESTINATION_NOTIFICATIONS = "notifications"
        private const val MAX_GAME_URL_LENGTH = 2048
        private const val STATE_DESTINATION = "requested_destination"
        private const val STATE_ROUTE = "requested_route"
        private const val STATE_THREAD_NOTE_ID = "requested_thread_note_id"
        private const val STATE_REPLY_NOTE_ID = "requested_reply_note_id"
        private const val STATE_SEARCH = "search_requested"
        private const val STATE_GAME_URL = "requested_game_url"
    }
}

@Composable
fun ZenithRoot(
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
    val app = LocalContext.current.applicationContext as ZenithApplication
    val session by app.container.sessionService.state.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val darkTheme = isThemeDark()
    val toolbarColor = MaterialTheme.colorScheme.surface.toArgb()
    val uriHandler = remember(context, darkTheme, toolbarColor) { CustomTabUriHandler(context, darkTheme, toolbarColor) }

    CompositionLocalProvider(LocalUriHandler provides uriHandler) {
        CaptionBarHost(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .semantics { testTagsAsResourceId = true }
        ) {
            ZoomableContent(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.captionBar)
            ) {
                when (session) {
                    SessionState.Restoring -> StartupLoading()
                    SessionState.SignedOut -> if (window.poppedOutTab == null) LoginScreen(
                        onBrowseWithoutSigningIn = app.container.sessionService::browseAsGuest
                    )
                    is SessionState.SignedIn, SessionState.Guest -> AppShell(
                        window = window,
                        requestedDestination = requestedDestination,
                        onRequestedDestinationHandled = onRequestedDestinationHandled,
                        requestedRoute = requestedRoute,
                        onRequestedRouteHandled = onRequestedRouteHandled,
                        requestedThreadId = requestedThreadId,
                        onRequestedThreadHandled = onRequestedThreadHandled,
                        requestedReplyId = requestedReplyId,
                        onRequestedReplyHandled = onRequestedReplyHandled,
                        searchRequested = searchRequested,
                        onSearchRequestHandled = onSearchRequestHandled,
                        requestedGameUrl = requestedGameUrl,
                        onRequestedGameHandled = onRequestedGameHandled,
                        shortcuts = shortcuts,
                    )
                }
            }
        }
    }
}
