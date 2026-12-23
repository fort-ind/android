package com.fortind.zenith

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.os.Build
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.fortind.zenith.account.AccountApi
import com.fortind.zenith.account.HttpAccountApi
import com.fortind.zenith.account.HttpModerationApi
import com.fortind.zenith.account.HttpReportApi
import com.fortind.zenith.account.HttpWebhooksApi
import com.fortind.zenith.account.ModerationApi
import com.fortind.zenith.account.ReportApi
import com.fortind.zenith.account.WebhooksApi
import com.fortind.zenith.auth.DataStoreAccountIdStore
import com.fortind.zenith.auth.DataStoreScopeStampStore
import com.fortind.zenith.auth.HttpMiAuthApi
import com.fortind.zenith.auth.HttpUserApi
import com.fortind.zenith.auth.KeystoreBlobCipher
import com.fortind.zenith.auth.KeystoreTokenStore
import com.fortind.zenith.auth.MiAuthApi
import com.fortind.zenith.auth.SessionState
import com.fortind.zenith.auth.SignOutWipe
import com.fortind.zenith.auth.UserSessionService
import com.fortind.zenith.autocomplete.HttpSuggestionsApi
import com.fortind.zenith.autocomplete.SuggestionsApi
import com.fortind.zenith.chat.ChatApi
import com.fortind.zenith.chat.ChatInbox
import com.fortind.zenith.chat.ChatStream
import com.fortind.zenith.chat.ChatUploader
import com.fortind.zenith.chat.HttpChatApi
import com.fortind.zenith.chat.PendingChatShares
import com.fortind.zenith.chat.StreamingChatStream
import com.fortind.zenith.composer.DataStoreDraftStore
import com.fortind.zenith.composer.DraftStore
import com.fortind.zenith.composer.SendingPosts
import com.fortind.zenith.diagnostics.CrashRecorder
import com.fortind.zenith.diagnostics.ProblemReports
import com.fortind.zenith.diagnostics.androidExitHistory
import com.fortind.zenith.diagnostics.currentAppEnvironment
import com.fortind.zenith.diagnostics.problemReportStore
import com.fortind.zenith.discovery.CollectionsApi
import com.fortind.zenith.discovery.DataStoreDismissedAnnouncementsStore
import com.fortind.zenith.discovery.DiscoveryApi
import com.fortind.zenith.discovery.DismissedAnnouncementsStore
import com.fortind.zenith.discovery.HttpCollectionsApi
import com.fortind.zenith.discovery.HttpDiscoveryApi
import com.fortind.zenith.drive.DriveApi
import com.fortind.zenith.drive.HttpDriveApi
import com.fortind.zenith.emoji.AssetUnicodeEmojiSource
import com.fortind.zenith.emoji.DEFAULT_LIKE
import com.fortind.zenith.emoji.DEFAULT_MAX_FILE_SIZE_BYTES
import com.fortind.zenith.emoji.DataStoreRecentReactionsStore
import com.fortind.zenith.emoji.EmojiRepository
import com.fortind.zenith.emoji.HttpInstanceApi
import com.fortind.zenith.emoji.RecentReactionsStore
import com.fortind.zenith.emoji.UnicodeEmojiSource
import com.fortind.zenith.games.AssetGameCatalog
import com.fortind.zenith.games.DataStoreFavoritesStore
import com.fortind.zenith.games.FavoritesStore
import com.fortind.zenith.games.GameCatalog
import com.fortind.zenith.media.AndroidMediaCompressor
import com.fortind.zenith.media.AndroidMediaSanitizer
import com.fortind.zenith.media.CacheMediaCleaner
import com.fortind.zenith.media.ContentResolverMediaReader
import com.fortind.zenith.media.LegacyAnimatedDecoder
import com.fortind.zenith.media.LocalMediaCleaner
import com.fortind.zenith.media.MediaCompressor
import com.fortind.zenith.media.MediaReader
import com.fortind.zenith.media.MediaSanitizer
import com.fortind.zenith.net.FortHttp
import com.fortind.zenith.net.MisskeyStreaming
import com.fortind.zenith.net.OkHttpStreamTransport
import com.fortind.zenith.net.defaultNetworkOf
import com.fortind.zenith.notifications.AndroidChatNotifier
import com.fortind.zenith.notifications.AndroidSystemNotifier
import com.fortind.zenith.notifications.AppForegroundTracker
import com.fortind.zenith.notifications.ChatNotificationSyncer
import com.fortind.zenith.notifications.ChatNotifier
import com.fortind.zenith.notifications.ChatQuickActions
import com.fortind.zenith.notifications.DataStoreNotificationSyncStore
import com.fortind.zenith.notifications.HttpNotificationsApi
import com.fortind.zenith.notifications.NotificationAvatars
import com.fortind.zenith.notifications.NotificationQuickActions
import com.fortind.zenith.notifications.NotificationStream
import com.fortind.zenith.notifications.NotificationSyncCoordinator
import com.fortind.zenith.notifications.NotificationSyncStore
import com.fortind.zenith.notifications.NotificationSyncer
import com.fortind.zenith.notifications.NotificationWork
import com.fortind.zenith.notifications.NotificationsApi
import com.fortind.zenith.notifications.StreamingNotificationStream
import com.fortind.zenith.notifications.SystemNotifier
import com.fortind.zenith.notifications.WorkManagerNotificationWork
import com.fortind.zenith.people.FollowApi
import com.fortind.zenith.people.HttpFollowApi
import com.fortind.zenith.people.HttpUsersApi
import com.fortind.zenith.people.UsersApi
import com.fortind.zenith.schedule.HttpScheduleApi
import com.fortind.zenith.schedule.ScheduleApi
import com.fortind.zenith.settings.AppIconSwitcher
import com.fortind.zenith.settings.DataStoreSettingsStore
import com.fortind.zenith.settings.PackageManagerAppIconSwitcher
import com.fortind.zenith.settings.SettingsStore
import com.fortind.zenith.shortcuts.AndroidShortcutStore
import com.fortind.zenith.shortcuts.ChatShortcuts
import com.fortind.zenith.shortcuts.LauncherShortcuts
import com.fortind.zenith.timeline.CachingLinkPreviews
import com.fortind.zenith.timeline.EncryptedSavedTimelineStore
import com.fortind.zenith.timeline.FilterScope
import com.fortind.zenith.timeline.HttpLinkPreviewApi
import com.fortind.zenith.timeline.HttpNotesApi
import com.fortind.zenith.timeline.LinkPreviewSource
import com.fortind.zenith.timeline.NotesApi
import com.fortind.zenith.timeline.SavedTimelineStore
import com.fortind.zenith.timeline.StreamingTimelineStream
import com.fortind.zenith.timeline.TimelineKind
import com.fortind.zenith.timeline.TimelinePrefetch
import com.fortind.zenith.timeline.TimelineStream
import com.fortind.zenith.timeline.filterFor
import com.fortind.zenith.ui.chat.ChatServices
import com.fortind.zenith.ui.feed.FeedViewModel
import com.fortind.zenith.ui.theme.AppNightModeSync
import com.fortind.zenith.widget.DataStoreWidgetRenderStore
import com.fortind.zenith.widget.WidgetUpdater
import com.fortind.zenith.window.RearDisplay
import com.fortind.zenith.window.WindowEvents
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.Dispatcher
import okhttp3.OkHttpClient

class AppContainer(application: Application) {
    private val http = FortHttp()
    val miAuthApi: MiAuthApi = HttpMiAuthApi(http)
    val sessionService = UserSessionService(
        KeystoreTokenStore(application),
        HttpUserApi(http),
        DataStoreScopeStampStore(application),
        accountIds = DataStoreAccountIdStore(application),
    )
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dispatcher(Dispatcher().apply { maxRequestsPerHost = MAX_REQUESTS_PER_HOST })
            .build()
    }
    val networks = defaultNetworkOf(application, scope)
    private val streaming = MisskeyStreaming(OkHttpStreamTransport { okHttpClient }, scope, networks = networks)
    val notificationsApi: NotificationsApi = HttpNotificationsApi(http)
    val notificationStream: NotificationStream = StreamingNotificationStream(streaming)
    val notesApi: NotesApi = HttpNotesApi(http)
    val draftStore: DraftStore = DataStoreDraftStore(application)
    val accountApi: AccountApi = HttpAccountApi(http)
    val moderationApi: ModerationApi = HttpModerationApi(http)
    val webhooksApi: WebhooksApi = HttpWebhooksApi(http)
    val reportApi: ReportApi = HttpReportApi(http)
    val scheduleApi: ScheduleApi = HttpScheduleApi(http)
    val usersApi: UsersApi = HttpUsersApi(http)
    val chatApi: ChatApi = HttpChatApi(http)
    val followApi: FollowApi = HttpFollowApi(http)
    val suggestionsApi: SuggestionsApi = HttpSuggestionsApi(http)
    val collectionsApi: CollectionsApi = HttpCollectionsApi(http)
    val discoveryApi: DiscoveryApi = HttpDiscoveryApi(http)
    val dismissedAnnouncements: DismissedAnnouncementsStore = DataStoreDismissedAnnouncementsStore(application)
    val mediaReader: MediaReader = ContentResolverMediaReader(application.contentResolver) { File(application.cacheDir, "staged") }
    val mediaCleaner: LocalMediaCleaner = CacheMediaCleaner { application.cacheDir }
    val driveApi: DriveApi = HttpDriveApi(http, { okHttpClient }, mediaReader)
    val mediaCompressor: MediaCompressor = AndroidMediaCompressor(application)
    val mediaSanitizer: MediaSanitizer = AndroidMediaSanitizer(application, mediaReader)
    val timelineStream: TimelineStream = StreamingTimelineStream(streaming)
    val timelinePrefetch = TimelinePrefetch(notesApi, scope)
    val savedTimelines: SavedTimelineStore = EncryptedSavedTimelineStore(
        file = { File(application.noBackupFilesDir, EncryptedSavedTimelineStore.FILE_NAME) },
        cipher = KeystoreBlobCipher(EncryptedSavedTimelineStore.KEY_ALIAS),
    )
    val linkPreviews: LinkPreviewSource = CachingLinkPreviews(HttpLinkPreviewApi(http) { Locale.getDefault().toLanguageTag() }, scope)
    val emojiRepository = EmojiRepository(HttpInstanceApi(http), { File(application.cacheDir, "instance") }, scope)
    val unicodeEmoji: UnicodeEmojiSource = AssetUnicodeEmojiSource(application.assets, { File(application.noBackupFilesDir, "emoji-glyphs") })
    val recentReactions: RecentReactionsStore = DataStoreRecentReactionsStore(application)
    val gameCatalog: GameCatalog = AssetGameCatalog(application.assets)
    val favoritesStore: FavoritesStore = DataStoreFavoritesStore(application)
    val settingsStore: SettingsStore = DataStoreSettingsStore(application, scope)
    val appIconSwitcher: AppIconSwitcher = PackageManagerAppIconSwitcher(application, scope)
    val foregroundTracker = AppForegroundTracker()
    val windowEvents = WindowEvents()
    val sendingPosts = SendingPosts()
    private val notificationSyncStore: NotificationSyncStore = DataStoreNotificationSyncStore(application)
    private val launcherComponent = { ComponentName(application.packageName, appIconSwitcher.selected.value.launcherClassName) }
    private val notificationAvatars = NotificationAvatars(application)
    private val androidNotifier = AndroidSystemNotifier(application, notificationAvatars, launcherComponent)
    private val chatShortcuts = ChatShortcuts(application, notificationAvatars, launcherComponent)
    val chatNotifier: ChatNotifier =
        AndroidChatNotifier(application, chatShortcuts, notificationAvatars, androidNotifier::ensureChannels)
    val systemNotifier: SystemNotifier = androidNotifier
    val notificationWork: NotificationWork = WorkManagerNotificationWork(application)
    val quickActions = NotificationQuickActions(
        session = sessionService,
        notes = notesApi,
        drafts = draftStore,
        notifier = systemNotifier,
        defaultLike = { emojiRepository.meta.value?.defaultLike ?: DEFAULT_LIKE },
    )
    val notificationSyncer = NotificationSyncer(
        session = sessionService,
        api = notificationsApi,
        settings = settingsStore,
        syncStore = notificationSyncStore,
        foreground = foregroundTracker,
        notifier = systemNotifier,
    )
    private val chatStream: ChatStream = StreamingChatStream(streaming)
    val chatInbox = ChatInbox(
        session = sessionService,
        api = chatApi,
        stream = chatStream,
        scope = scope,
        onRead = { chatNotifier.cancel(it) },
        onCleared = { chatNotifier.clearAll() },
        onRoomGone = { room -> scope.launch { chatShortcuts.remove(room) } },
    )
    val pendingChatShares = PendingChatShares()
    val chatQuickActions = ChatQuickActions(sessionService, chatApi, draftStore, chatNotifier)
    val chatNotificationSyncer = ChatNotificationSyncer(
        session = sessionService,
        api = chatApi,
        settings = settingsStore,
        syncStore = notificationSyncStore,
        foreground = foregroundTracker,
        notifier = chatNotifier,
    )
    val chatServices = ChatServices(
        session = sessionService,
        api = chatApi,
        stream = chatStream,
        inbox = chatInbox,
        users = usersApi,
        drafts = draftStore,
        uploader = ChatUploader(driveApi, mediaCompressor, mediaSanitizer, mediaCleaner),
        reader = mediaReader,
        compressUploads = { settingsStore.settings.first().compressUploads },
        maxFileSizeBytes = { emojiRepository.meta.value?.maxFileSizeBytes ?: DEFAULT_MAX_FILE_SIZE_BYTES },
        background = scope,
        shares = pendingChatShares,
        onSent = { key, user, room -> scope.launch { chatShortcuts.publish(key, user, room) } },
    )
    val notificationSyncCoordinator = NotificationSyncCoordinator(
        settings = settingsStore,
        session = sessionService,
        work = notificationWork,
        syncStore = notificationSyncStore,
        notifier = systemNotifier,
        clearChats = chatNotifier::clearAll,
    )

    val widgetUpdater = WidgetUpdater(
        context = application,
        session = sessionService,
        appIcons = appIconSwitcher,
        rendered = DataStoreWidgetRenderStore(application),
        appVersion = BuildConfig.VERSION_CODE,
    )

    val appNightMode = AppNightModeSync(application, settingsStore.settings)

    val problemReports = ProblemReports(
        store = problemReportStore(application),
        exits = androidExitHistory(application),
        environment = currentAppEnvironment(),
    )

    val rearDisplay = RearDisplay()
    val launcherShortcuts = LauncherShortcuts(
        store = AndroidShortcutStore(application),
        sessions = sessionService.state,
        appIcon = appIconSwitcher.selected,
        catalog = gameCatalog,
        scope = scope,
        locales = { application.resources.configuration.locales.toLanguageTags() },
    )

    fun prefetchHomeTimeline() {
        if (sessionService.state.value != SessionState.Restoring) return
        scope.launch {
            val token = sessionService.token() ?: return@launch
            if (sessionService.state.value != SessionState.Restoring) return@launch
            val homeFilter = settingsStore.settings.first().timelineFilters.filterFor(FilterScope.Home)
            timelinePrefetch.start(token, TimelineKind.Home, FeedViewModel.PAGE_SIZE, homeFilter)
            val accountId = sessionService.accountId() ?: return@launch
            val saved = savedTimelines.read(accountId) ?: return@launch
            timelinePrefetch.offerSaved(token, saved)
            if (!sessionService.openEarly()) timelinePrefetch.dropSaved()
        }
    }

    init {
        http.onPermissionDenied = { scope.launch { sessionService.markScopesStale() } }
        scope.launch { androidNotifier.ensureChannels() }
        scope.launch { okHttpClient }
    }

    private companion object {
        const val MAX_REQUESTS_PER_HOST = 16
    }
}

class ZenithApplication : Application(), SingletonImageLoader.Factory, Configuration.Provider {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        DebugStrictMode.install()
        CrashRecorder(problemReportStore(this), currentAppEnvironment()).install()
        container = AppContainer(this)
        appScope.launch { container.sessionService.restore() }
        container.notificationSyncCoordinator.start(container.scope)
        container.widgetUpdater.start(container.scope)
        container.launcherShortcuts.start()
        container.appNightMode.start(container.scope)
        SignOutWipe(cacheDir = { cacheDir }, clearImageCaches = ::clearImageCaches, clearSavedTimeline = container.savedTimelines::clear)
            .start(container.scope, container.sessionService.state)
    }

    private fun clearImageCaches() {
        val loader = SingletonImageLoader.get(this)
        loader.memoryCache?.clear()
        loader.diskCache?.clear()
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()

    override fun newImageLoader(context: Context): ImageLoader = ImageLoader.Builder(context)
        .components {
            add(OkHttpNetworkFetcherFactory(callFactory = { container.okHttpClient }))
            add(LegacyAnimatedDecoder.Factory())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                add(AnimatedImageDecoder.Factory())
            } else {
                add(GifDecoder.Factory())
            }
        }
        .build()
}
