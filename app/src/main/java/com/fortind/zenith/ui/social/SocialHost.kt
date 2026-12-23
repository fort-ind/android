package com.fortind.zenith.ui.social

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.content.res.Resources
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isCaptionBarVisible
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fortind.zenith.AppContainer
import com.fortind.zenith.R
import com.fortind.zenith.ZenithApplication
import com.fortind.zenith.account.reportNotePrefix
import com.fortind.zenith.auth.FortInstance
import com.fortind.zenith.composer.SharedContent
import com.fortind.zenith.people.UserDetail
import com.fortind.zenith.people.followState
import com.fortind.zenith.settings.WindowSizeDp
import com.fortind.zenith.shortcuts.LauncherShortcut
import com.fortind.zenith.timeline.MediaKind
import com.fortind.zenith.timeline.Note
import com.fortind.zenith.timeline.NoteFile
import com.fortind.zenith.timeline.NoteUser
import com.fortind.zenith.timeline.Reactions
import com.fortind.zenith.timeline.TimelineKind
import com.fortind.zenith.timeline.acceptsOnlyLike
import com.fortind.zenith.timeline.acceptsSensitiveReactions
import com.fortind.zenith.ui.absoluteTime
import com.fortind.zenith.ui.composer.ComposerEvent
import com.fortind.zenith.ui.composer.ComposerHost
import com.fortind.zenith.ui.composer.ComposerTarget
import com.fortind.zenith.ui.composer.ComposerViewModel
import com.fortind.zenith.ui.composer.ReplacedScheduled
import com.fortind.zenith.ui.composer.messageRes
import com.fortind.zenith.ui.discovery.AddToListSheet
import com.fortind.zenith.ui.discovery.CollectionsEventsEffect
import com.fortind.zenith.ui.discovery.CollectionsViewModel
import com.fortind.zenith.ui.discovery.DiscoveryViewModel
import com.fortind.zenith.ui.feed.ConfirmBlockDialog
import com.fortind.zenith.ui.feed.ConfirmDeleteDialog
import com.fortind.zenith.ui.feed.DeceptiveLinkDialog
import com.fortind.zenith.ui.feed.EditHistoryDialog
import com.fortind.zenith.ui.feed.FeedEvent
import com.fortind.zenith.ui.feed.FeedViewModel
import com.fortind.zenith.ui.feed.FullscreenVideo
import com.fortind.zenith.ui.feed.HostedPopups
import com.fortind.zenith.ui.feed.HostedPopupsLayer
import com.fortind.zenith.ui.feed.HoverCardLayer
import com.fortind.zenith.ui.feed.HoverCards
import com.fortind.zenith.ui.feed.ImageViewer
import com.fortind.zenith.ui.feed.LocalHostedPopups
import com.fortind.zenith.ui.feed.LocalHoverCards
import com.fortind.zenith.ui.feed.MuteDurationDialog
import com.fortind.zenith.ui.feed.NoteCallbacks
import com.fortind.zenith.ui.feed.NoteEnvironment
import com.fortind.zenith.ui.feed.PostDragShadow
import com.fortind.zenith.ui.feed.ReactionPicker
import com.fortind.zenith.ui.feed.ThreadWindowActions
import com.fortind.zenith.ui.feed.startPostDrag
import com.fortind.zenith.ui.media.FeedPlayback
import com.fortind.zenith.ui.media.NoteFileSaver
import com.fortind.zenith.ui.media.PictureInPictureVideo
import com.fortind.zenith.ui.mfm.DeceptiveLink
import com.fortind.zenith.ui.mfm.LocalDeceptiveLinks
import com.fortind.zenith.ui.mfm.rememberMfmEnvironment
import com.fortind.zenith.ui.motion.LocalSharedTransitionScope
import com.fortind.zenith.ui.motion.SharedMotion
import com.fortind.zenith.ui.nav.parseNoteLink
import com.fortind.zenith.ui.people.AchievementsDialog
import com.fortind.zenith.ui.people.ConfirmFollowChangeDialog
import com.fortind.zenith.ui.people.ConfirmRemoveFollowerDialog
import com.fortind.zenith.ui.people.ConfirmUnblockDialog
import com.fortind.zenith.ui.people.FollowFailure
import com.fortind.zenith.ui.people.MemoDialog
import com.fortind.zenith.ui.people.ModerationAction
import com.fortind.zenith.ui.people.PageKeys
import com.fortind.zenith.ui.people.PeopleActions
import com.fortind.zenith.ui.people.PeopleEvent
import com.fortind.zenith.ui.people.PeopleViewModel
import com.fortind.zenith.ui.people.ProfileHandle
import com.fortind.zenith.ui.people.ReportDialog
import com.fortind.zenith.ui.people.ReportFailure
import com.fortind.zenith.ui.people.parseProfileLink
import com.fortind.zenith.ui.people.parseTagLink
import com.fortind.zenith.ui.rememberAnimateMedia
import com.fortind.zenith.ui.rememberNow
import com.fortind.zenith.ui.rememberReduceMotion
import com.fortind.zenith.ui.scheduled.ScheduledViewModel
import com.fortind.zenith.ui.theme.LocalAppSettings
import com.fortind.zenith.window.AppWindows
import com.fortind.zenith.window.ComposerWindowTarget
import com.fortind.zenith.window.WindowEvent
import com.fortind.zenith.window.WindowLink
import com.fortind.zenith.window.rememberMediaWindowOpener
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

val LocalNoteEnvironment = compositionLocalOf<NoteEnvironment> { error("LocalNoteEnvironment is provided by SocialHost") }

@Stable
class SocialUi(
    val feed: FeedViewModel,
    val composer: ComposerViewModel,
    val playback: FeedPlayback,
    val snackbar: SnackbarHostState,
    val listStates: Map<TimelineKind, LazyListState>,
    val callbacks: NoteCallbacks,
    val startNewPost: () -> Unit,
    val people: PeopleViewModel,
    val peopleActions: PeopleActions,
    val pageKeys: PageKeys,
    val collections: CollectionsViewModel,
    val discovery: DiscoveryViewModel,
    val viewer: ViewerControl,
    val openImage: (NoteFile) -> Unit = {},
)

@Stable
class ViewerControl(private val open: State<Boolean>, private val close: State<() -> Unit>) {
    val isOpen: Boolean get() = open.value

    fun close() = close.value()
}

@Composable
fun SocialHost(
    threadWindow: ThreadWindowActions?,
    selectedNoteId: String?,
    onOpenThread: (Note) -> Unit,
    onOpenPerson: (String) -> Unit,
    onOpenOwnProfile: () -> Unit,
    onOpenHandle: (ProfileHandle) -> Unit,
    onOpenTag: (String) -> Unit,
    onOpenNoteId: (String) -> Unit = {},
    onOpenScheduled: () -> Unit = {},
    onMessage: (String) -> Unit = {},
    requestedReplyId: String? = null,
    onRequestedReplyHandled: () -> Unit = {},
    scheduledViewModel: ScheduledViewModel = viewModel(factory = ScheduledViewModel.Factory),
    feedViewModel: FeedViewModel = viewModel(factory = FeedViewModel.Factory),
    collectionsViewModel: CollectionsViewModel = viewModel(factory = CollectionsViewModel.Factory),
    discoveryViewModel: DiscoveryViewModel = viewModel(factory = DiscoveryViewModel.Factory),
    composerViewModel: ComposerViewModel = viewModel(factory = ComposerViewModel.Factory),
    playback: FeedPlayback = viewModel(factory = FeedPlayback.Factory),
    peopleViewModel: PeopleViewModel = viewModel(factory = PeopleViewModel.Factory),
    content: @Composable (SocialUi) -> Unit,
) {
    LifecycleStartEffect(playback) {
        playback.setForeground(true)
        onStopOrDispose { playback.setForeground(false) }
    }
    val feed by feedViewModel.uiState.collectAsStateWithLifecycle()
    val emojis by feedViewModel.emojis.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val reduceMotion = rememberReduceMotion()
    val animateMedia = rememberAnimateMedia(reduceMotion)
    val listStates = rememberTimelineListStates()
    val motion = remember { SharedMotion() }
    val haptics = LocalHapticFeedback.current

    var pickerNoteId by rememberSaveable { mutableStateOf<String?>(null) }
    var pickerAnchor by remember { mutableStateOf<Rect?>(null) }
    val mediaWindowOpener = rememberMediaWindowOpener()
    var viewerNoteId by rememberSaveable { mutableStateOf<String?>(null) }
    var viewerIndex by rememberSaveable { mutableIntStateOf(0) }
    var viewerFile by rememberSaveable(stateSaver = NoteFileSaver) { mutableStateOf<NoteFile?>(null) }
    var deleteTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var historyTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var redraftTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var muteTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var blockTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var followConfirmTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var personMuteTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var personBlockTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var personUnblockTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var removeFollowerTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var memoTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var achievementsTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var reportUserTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var reportNoteTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var addToListTarget by remember { mutableStateOf<NoteUser?>(null) }
    var deceptiveLink by remember { mutableStateOf<DeceptiveLink?>(null) }
    val onDeceptiveLink = remember { { link: DeceptiveLink -> deceptiveLink = link } }
    val people by peopleViewModel.uiState.collectAsStateWithLifecycle()
    val pageKeys = remember { PageKeys() }
    val browser = LocalUriHandler.current
    val openHandle by rememberUpdatedState(onOpenHandle)
    val openTag by rememberUpdatedState(onOpenTag)
    val openNoteId by rememberUpdatedState(onOpenNoteId)
    val linkRouter = remember(browser) {
        object : UriHandler {
            override fun openUri(uri: String) {
                val tag = parseTagLink(uri)
                val handle = parseProfileLink(uri)
                val noteId = parseNoteLink(uri.substringBefore('#').substringBefore('?'))
                when {
                    noteId != null -> openNoteId(noteId)
                    tag != null -> openTag(tag)
                    handle != null -> openHandle(handle)
                    else -> browser.openUri(uri)
                }
            }
        }
    }

    val container = (LocalContext.current.applicationContext as ZenithApplication).container
    val linkPreviews = container.linkPreviews
    val composerWindows = rememberComposerWindows(container)
    val now by rememberNow()
    val renoted by rememberUpdatedState(feed.renoted)
    val bookmarked by rememberUpdatedState(feed.bookmarked)
    val bookmarkChecks by rememberUpdatedState(feed.bookmarkChecks)
    val pinned by rememberUpdatedState(feed.pinned)
    val threadMuted by rememberUpdatedState(feed.threadMuted)
    val selectedNote by rememberUpdatedState(selectedNoteId)
    val emojiUrl = remember(emojis) {
        { name: String -> emojis?.get(name)?.url ?: "https://${FortInstance.HOST}/emoji/$name.webp" }
    }
    val mfm = rememberMfmEnvironment(emojiUrl, animate = animateMedia)
    val environment = remember(
        feed.myUserId,
        feed.signedIn,
        feed.canQuote,
        emojis,
        mfm,
        playback,
        motion,
        reduceMotion,
    ) {
        NoteEnvironment(
            linkPreviews = linkPreviews,
            readPinned = { pinned },
            readThreadMuted = { threadMuted },
            readNow = { now },
            myUserId = feed.myUserId,
            signedIn = feed.signedIn,
            readRenoted = { renoted },
            readBookmarked = { bookmarked },
            readBookmarkChecks = { bookmarkChecks },
            localEmojiNames = emojis?.names,
            emojiUrl = emojiUrl,
            mfm = mfm,
            readSelectedNoteId = { selectedNote },
            playback = playback,
            motion = motion,
            reduceMotion = reduceMotion,
            canQuote = feed.canQuote,
        )
    }
    val noteCallbacks = rememberNoteCallbacks(
        threadWindow = threadWindow,
        feedViewModel = feedViewModel,
        snackbarHostState = snackbarHostState,
        signedIn = feed.signedIn,
        onOpenThread = onOpenThread,
        onOpenPicker = { note, at ->
            pickerAnchor = at
            pickerNoteId = note.id
            feedViewModel.loadUnicodeEmoji()
        },
        onOpenMedia = { note, index ->
            viewerNoteId = note.id
            viewerIndex = index
        },
        onOpenMediaInWindow = { note, index ->
            mediaWindowOpener?.invoke(note.id, index) ?: run {
                viewerNoteId = note.id
                viewerIndex = index
            }
        },
        onReply = { note -> composerViewModel.open(ComposerTarget.Reply(note.id), note) },
        onQuote = { note -> composerViewModel.open(ComposerTarget.Quote(note.id), note) },
        onEdit = { note ->
            if (!composerWindows.open(ComposerWindowTarget.Edit(note.id))) composerViewModel.open(ComposerTarget.Edit(note.id), note)
        },
        onDelete = { note -> deleteTarget = note.id },
        onEditHistory = { note -> historyTarget = note.id },
        onRedraft = { note -> redraftTarget = note.id },
        onMuteAuthor = { note -> muteTarget = note.id },
        onBlockAuthor = { note -> blockTarget = note.id },
        onReport = { note -> reportNoteTarget = note.id },
        onOpenProfile = { user ->
            if (user.id == feed.myUserId) {
                onOpenOwnProfile()
            } else {
                peopleViewModel.seed(user)
                onOpenPerson(user.id)
            }
        },
    )
    val peopleActions = rememberPeopleActions(
        people = peopleViewModel,
        feed = feedViewModel,
        snackbarHostState = snackbarHostState,
        browser = browser,
        onConfirmFollow = { detail -> followConfirmTarget = detail.id },
        onMute = { detail -> personMuteTarget = detail.id },
        onBlock = { detail -> personBlockTarget = detail.id },
        onUnblock = { detail -> personUnblockTarget = detail.id },
        onReport = { detail -> reportUserTarget = detail.id },
        onAddToList = { addToListTarget = it },
        onRemoveFollower = { detail -> removeFollowerTarget = detail.id },
        onEditMemo = { detail -> memoTarget = detail.id },
        onAchievements = { detail -> achievementsTarget = detail.id },
        onMessage = { user -> onMessage(user.id) },
    )
    val signedIn by rememberUpdatedState(feed.signedIn)
    val closeViewer = {
        motion.closeViewer()
        viewerNoteId = null
        viewerFile = null
    }
    val viewerOpenState = rememberUpdatedState(viewerNoteId != null || viewerFile != null)
    val closeViewerState = rememberUpdatedState(closeViewer)
    val viewer = remember { ViewerControl(viewerOpenState, closeViewerState) }
    val ui = remember(feedViewModel, composerViewModel, playback, listStates, noteCallbacks, peopleViewModel, peopleActions, pageKeys, collectionsViewModel, discoveryViewModel) {
        SocialUi(
            feed = feedViewModel,
            composer = composerViewModel,
            playback = playback,
            snackbar = snackbarHostState,
            listStates = listStates,
            callbacks = noteCallbacks,
            startNewPost = {
                if (!signedIn) {
                    feedViewModel.promptSignIn()
                } else {
                    container.launcherShortcuts.reportUsed(LauncherShortcut.NEW_POST.id)
                    if (!composerWindows.open(ComposerWindowTarget.NewPost)) composerViewModel.open(ComposerTarget.NewPost, null)
                }
            },
            people = peopleViewModel,
            peopleActions = peopleActions,
            pageKeys = pageKeys,
            collections = collectionsViewModel,
            discovery = discoveryViewModel,
            viewer = viewer,
            openImage = { file -> viewerFile = file },
        )
    }
    CollectionsEventsEffect(collectionsViewModel, snackbarHostState)
    FeedEventsEffect(feedViewModel, peopleViewModel, snackbarHostState, listStates, reduceMotion, onRedraft = composerViewModel::redraft)
    PeopleEventsEffect(peopleViewModel, feedViewModel, snackbarHostState)
    val openScheduled by rememberUpdatedState(onOpenScheduled)
    ComposerEventsEffect(composerViewModel, feedViewModel, scheduledViewModel, snackbarHostState) { openScheduled() }
    ComposerWindowEventsEffect(composerWindows, snackbarHostState) { openScheduled() }
    if (requestedReplyId != null) LaunchedEffect(requestedReplyId) {
        val noteId = requestedReplyId
        val note = withTimeoutOrNull(REPLY_NOTE_WAIT_MS) {
            feedViewModel.uiState.map { state -> state.thread?.takeIf { it.noteId == noteId }?.note }.filterNotNull().first()
        }
        if (note != null && feedViewModel.uiState.value.signedIn) composerViewModel.openUnsentReply(note)
        onRequestedReplyHandled()
    }

    val viewerShown = viewerNoteId != null || viewerFile != null
    val composerUiState = composerViewModel.uiState.collectAsStateWithLifecycle()
    val composerClosed by remember(composerUiState) { computedStateOf { composerUiState.value == null } }
    val dropToPost = rememberDropToPost(
        activity = LocalActivity.current,
        reader = container.mediaReader,
        enabled = feed.signedIn && !viewerShown && composerClosed,
        onMedia = { uris -> composerViewModel.open(ComposerTarget.NewPost, null, shared = SharedContent("", caretAtStart = false, uris = uris)) },
    )
    val hostedPopups = remember { HostedPopups() }
    val hoverScope = rememberCoroutineScope()
    val hoverCards = remember(hoverScope) { HoverCards(hoverScope) }
    SharedTransitionLayout(modifier = Modifier.fillMaxSize().dropToPost(dropToPost)) {
        CompositionLocalProvider(LocalSharedTransitionScope provides this) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .focusProperties { onEnter = { if (viewerNoteId != null || viewerFile != null) cancelFocusChange() } }
                    .focusGroup()
                    .then(if (viewerShown) Modifier.clearAndSetSemantics {} else Modifier),
            ) {
                CompositionLocalProvider(LocalNoteEnvironment provides environment, LocalUriHandler provides linkRouter, LocalDeceptiveLinks provides onDeceptiveLink, com.fortind.zenith.ui.feed.LocalNoteActionKit provides com.fortind.zenith.ui.feed.rememberNoteActionKit(), LocalHostedPopups provides hostedPopups, LocalHoverCards provides hoverCards) {
                    content(ui)
                    HostedPopupsLayer(hostedPopups)
                    HoverCardLayer(
                        cards = hoverCards,
                        people = peopleViewModel,
                        feed = feedViewModel,
                        environment = environment,
                        peopleActions = peopleActions,
                        onOpenProfile = noteCallbacks.openProfile,
                    )
                }
                DropToPostOverlay(dropToPost)
            }
            val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
            AnimatedContent(
                targetState = viewerNoteId?.let { ViewerRequest(it, viewerIndex) } ?: viewerFile?.let { ViewerRequest(null, 0, it) },
                transitionSpec = {
                    if (reduceMotion) EnterTransition.None togetherWith ExitTransition.None else fadeIn(effects) togetherWith fadeOut(effects)
                },
                modifier = Modifier.fillMaxSize(),
                contentKey = { it?.key },
                label = "imageViewer",
            ) { request ->
                if (request != null) {
                    val note = request.noteId?.let(feed::findNote)
                    val images = remember(note, request.file) {
                        request.file?.let(::listOf) ?: note?.files?.filter { it.kind == MediaKind.Image }.orEmpty()
                    }
                    val uriHandler = LocalUriHandler.current
                    val heroSource = remember(request) { motion.imageSource }
                    val returnFocus = remember(request) { motion.returnFocus }
                    SideEffect(images.isEmpty()) { if (images.isEmpty() && transition.targetState == EnterExitState.Visible) closeViewer() }
                    ImageViewer(
                        files = images,
                        initialIndex = request.index,
                        animate = animateMedia,
                        heroSource = heroSource,
                        returnFocus = returnFocus,
                        visibility = this,
                        onDismiss = closeViewer,
                        onOpenOriginal = uriHandler::openUri,
                        onPopOut = if (mediaWindowOpener != null && request.noteId != null) {
                            { index: Int ->
                                closeViewer()
                                mediaWindowOpener(request.noteId, index)
                            }
                        } else {
                            null
                        },
                    )
                }
            }
            PictureInPictureVideo(playback)
        }
    }

    addToListTarget?.let { user ->
        AddToListSheet(user = user, environment = environment, collections = collectionsViewModel, onDismiss = { addToListTarget = null })
    }

    ComposerHost(
        viewModel = composerViewModel,
        environment = environment,
        onGrantPermission = feedViewModel::requestPermission,
    )

    pickerNoteId?.let { id ->
        val note = feed.findNote(id)
        val unicode by feedViewModel.unicodeEmoji.collectAsStateWithLifecycle()
        val recent by feedViewModel.recentReactions.collectAsStateWithLifecycle(initialValue = emptyList())
        if (note == null) {
            pickerNoteId = null
        } else {
            ReactionPicker(
                allowSensitive = note.acceptsSensitiveReactions(),
                environment = environment,
                emojis = emojis,
                unicode = unicode,
                recent = recent,
                onPick = { reaction ->
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    feedViewModel.react(note.id, reaction)
                },
                onDismiss = { pickerNoteId = null },
                anchor = pickerAnchor,
            )
        }
    }

    ProblemReportPrompt(container.problemReports, snackbarHostState)
    deceptiveLink?.let { link ->
        DeceptiveLinkDialog(
            link = link,
            onOpen = {
                deceptiveLink = null
                linkRouter.openUri(link.url)
            },
            onDismiss = { deceptiveLink = null },
        )
    }
    historyTarget?.let { id ->
        val note = feed.findNote(id)
        if (note == null) {
            SideEffect(id) { historyTarget = null }
        } else {
            EditHistoryDialog(
                note = note,
                load = { feedViewModel.noteVersions(id) },
                reduceMotion = reduceMotion,
                onDismiss = { historyTarget = null },
            )
        }
    }
    deleteTarget?.let { id ->
        ConfirmDeleteDialog(
            redraft = false,
            onConfirm = {
                deleteTarget = null
                feedViewModel.deleteNote(id)
            },
            onDismiss = { deleteTarget = null },
        )
    }
    redraftTarget?.let { id ->
        ConfirmDeleteDialog(
            redraft = true,
            onConfirm = {
                redraftTarget = null
                feedViewModel.redraftNote(id)
            },
            onDismiss = { redraftTarget = null },
        )
    }
    muteTarget?.let { id ->
        val author = feed.findNote(id)?.user
        if (author == null) {
            muteTarget = null
        } else {
            MuteDurationDialog(
                person = author,
                environment = environment,
                onSelect = { duration ->
                    muteTarget = null
                    feedViewModel.muteAuthor(id, duration.millis)
                },
                onDismiss = { muteTarget = null },
            )
        }
    }
    blockTarget?.let { id ->
        val author = feed.findNote(id)?.user
        if (author == null) {
            blockTarget = null
        } else {
            ConfirmBlockDialog(
                person = author,
                environment = environment,
                onConfirm = {
                    blockTarget = null
                    feedViewModel.blockAuthor(id)
                },
                onDismiss = { blockTarget = null },
            )
        }
    }
    followConfirmTarget?.let { id ->
        val detail = people.detailOf(id)
        if (detail == null) {
            followConfirmTarget = null
        } else {
            ConfirmFollowChangeDialog(
                state = detail.followState(people.myUserId),
                person = detail.user,
                environment = environment,
                onConfirm = {
                    followConfirmTarget = null
                    haptics.performHapticFeedback(HapticFeedbackType.ToggleOff)
                    peopleViewModel.toggleFollow(id)
                },
                onDismiss = { followConfirmTarget = null },
            )
        }
    }
    personMuteTarget?.let { id ->
        val detail = people.detailOf(id)
        if (detail == null) {
            personMuteTarget = null
        } else {
            MuteDurationDialog(
                person = detail.user,
                environment = environment,
                onSelect = { duration ->
                    personMuteTarget = null
                    peopleViewModel.moderate(id, ModerationAction.Mute, duration.millis)
                },
                onDismiss = { personMuteTarget = null },
            )
        }
    }
    personBlockTarget?.let { id ->
        val detail = people.detailOf(id)
        if (detail == null) {
            personBlockTarget = null
        } else {
            ConfirmBlockDialog(
                person = detail.user,
                environment = environment,
                onConfirm = {
                    personBlockTarget = null
                    peopleViewModel.moderate(id, ModerationAction.Block)
                },
                onDismiss = { personBlockTarget = null },
            )
        }
    }
    personUnblockTarget?.let { id ->
        val detail = people.detailOf(id)
        if (detail == null) {
            personUnblockTarget = null
        } else {
            ConfirmUnblockDialog(
                person = detail.user,
                environment = environment,
                onConfirm = {
                    personUnblockTarget = null
                    peopleViewModel.moderate(id, ModerationAction.Unblock)
                },
                onDismiss = { personUnblockTarget = null },
            )
        }
    }
    removeFollowerTarget?.let { id ->
        val detail = people.detailOf(id)
        if (detail == null) {
            removeFollowerTarget = null
        } else {
            ConfirmRemoveFollowerDialog(
                person = detail.user,
                environment = environment,
                onConfirm = {
                    removeFollowerTarget = null
                    peopleViewModel.removeFollower(id)
                },
                onDismiss = { removeFollowerTarget = null },
            )
        }
    }
    achievementsTarget?.let { id ->
        val detail = people.detailOf(id)
        if (detail == null) {
            achievementsTarget = null
        } else {
            AchievementsDialog(
                person = detail.user,
                environment = environment,
                load = { peopleViewModel.achievements(id) },
                reduceMotion = reduceMotion,
                onDismiss = { achievementsTarget = null },
                own = id == people.myUserId,
            )
        }
    }
    memoTarget?.let { id ->
        val detail = people.detailOf(id)
        if (detail == null) {
            memoTarget = null
        } else {
            MemoDialog(
                person = detail.user,
                environment = environment,
                initial = detail.memo.orEmpty(),
                onSave = { text ->
                    memoTarget = null
                    peopleViewModel.setMemo(id, text)
                },
                onDismiss = { memoTarget = null },
            )
        }
    }
    reportUserTarget?.let { id ->
        val detail = people.detailOf(id)
        if (detail == null) {
            reportUserTarget = null
        } else {
            ReportDialog(
                person = detail.user,
                environment = environment,
                prefix = "",
                onSend = { text ->
                    reportUserTarget = null
                    peopleViewModel.report(id, text)
                },
                onDismiss = { reportUserTarget = null },
            )
        }
    }
    reportNoteTarget?.let { id ->
        val note = feed.findNote(id)
        if (note == null) {
            reportNoteTarget = null
        } else {
            val prefix = remember(note.id) { reportNotePrefix(note.webUrl, note.remoteUrl) }
            ReportDialog(
                person = note.user,
                environment = environment,
                prefix = prefix,
                onSend = { text ->
                    reportNoteTarget = null
                    peopleViewModel.report(note.user.id, prefix + text)
                },
                onDismiss = { reportNoteTarget = null },
            )
        }
    }
    if (playback.fullscreen && playback.current != null && !playback.pictureInPicture) {
        FullscreenVideo(playback = playback, onDismiss = playback::exitFullscreen)
    }
}

private data class ViewerRequest(val noteId: String?, val index: Int, val file: NoteFile? = null) {
    val key: String? get() = noteId ?: file?.id
}

@Composable
private fun rememberTimelineListStates(): Map<TimelineKind, LazyListState> {
    val home = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val following = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val local = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val social = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val global = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val lists = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    return remember(home, following, local, social, global, lists) {
        mapOf(
            TimelineKind.Home to home,
            TimelineKind.Following to following,
            TimelineKind.Local to local,
            TimelineKind.Social to social,
            TimelineKind.Global to global,
            TimelineKind.Lists to lists,
        )
    }
}

@Composable
private fun FeedEventsEffect(
    feedViewModel: FeedViewModel,
    peopleViewModel: PeopleViewModel,
    snackbarHostState: SnackbarHostState,
    listStates: Map<TimelineKind, LazyListState>,
    reduceMotion: Boolean,
    onRedraft: (Note) -> Unit,
) {
    val resources = LocalResources.current
    val redraft by rememberUpdatedState(onRedraft)
    LaunchedEffect(feedViewModel, reduceMotion) {
        feedViewModel.events.collect { event ->
            when (event) {
                is FeedEvent.ScrollToTop -> listStates[event.kind]?.let { state ->
                    launch { if (reduceMotion) state.scrollToItem(0) else state.animateScrollToItem(0) }
                }
                FeedEvent.SignInRequired -> launch {
                    val result = snackbarHostState.showSnackbar(
                        message = resources.getString(R.string.feed_sign_in_to_interact),
                        actionLabel = resources.getString(R.string.feed_log_in),
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) feedViewModel.logIn()
                }
                FeedEvent.ReactionFailed -> launch { snackbarHostState.showSnackbar(resources.getString(R.string.feed_reaction_failed)) }
                FeedEvent.RenoteFailed -> launch { snackbarHostState.showSnackbar(resources.getString(R.string.feed_renote_failed)) }
                FeedEvent.Bookmarked -> launch { snackbarHostState.showSnackbar(resources.getString(R.string.feed_bookmarked)) }
                FeedEvent.BookmarkRemoved -> launch { snackbarHostState.showSnackbar(resources.getString(R.string.feed_bookmark_removed)) }
                FeedEvent.BookmarkFailed -> launch { snackbarHostState.showSnackbar(resources.getString(R.string.feed_bookmark_failed)) }
                FeedEvent.NoteDeleted -> launch { snackbarHostState.showSnackbar(resources.getString(R.string.feed_note_deleted)) }
                FeedEvent.DeleteFailed -> launch { snackbarHostState.showSnackbar(resources.getString(R.string.feed_delete_failed)) }
                is FeedEvent.Redraft -> redraft(event.note)
                FeedEvent.PollVoteFailed -> launch { snackbarHostState.showSnackbar(resources.getString(R.string.feed_poll_vote_failed)) }
                FeedEvent.PollEnded -> launch { snackbarHostState.showSnackbar(resources.getString(R.string.feed_poll_ended)) }
                is FeedEvent.UserMuted -> {
                    peopleViewModel.relationChanged(event.userId)
                    launch { snackbarHostState.showSnackbar(resources.getString(R.string.feed_user_muted, event.name)) }
                }
                is FeedEvent.RenotesHidden -> {
                    peopleViewModel.relationChanged(event.userId)
                    launch { snackbarHostState.showSnackbar(resources.getString(R.string.feed_renotes_hidden, event.name)) }
                }
                is FeedEvent.UserBlocked -> {
                    peopleViewModel.relationChanged(event.userId)
                    launch { snackbarHostState.showSnackbar(resources.getString(R.string.feed_user_blocked, event.name)) }
                }
                FeedEvent.ModerationFailed -> launch { snackbarHostState.showSnackbar(resources.getString(R.string.feed_moderation_failed)) }
                FeedEvent.RateLimited -> launch { snackbarHostState.showSnackbar(resources.getString(R.string.feed_rate_limited)) }
                FeedEvent.NoteUnavailable -> launch { snackbarHostState.showSnackbar(resources.getString(R.string.feed_note_unavailable)) }
                FeedEvent.ThreadMuted -> launch { snackbarHostState.showSnackbar(resources.getString(R.string.feed_thread_muted)) }
                FeedEvent.ThreadUnmuted -> launch { snackbarHostState.showSnackbar(resources.getString(R.string.feed_thread_unmuted)) }
                FeedEvent.ThreadMuteFailed -> launch { snackbarHostState.showSnackbar(resources.getString(R.string.feed_thread_mute_failed)) }
                FeedEvent.NotePinned -> {
                    peopleViewModel.uiState.value.myUserId?.let(peopleViewModel::refresh)
                    launch { snackbarHostState.showSnackbar(resources.getString(R.string.feed_note_pinned)) }
                }
                FeedEvent.NoteUnpinned -> {
                    peopleViewModel.uiState.value.myUserId?.let(peopleViewModel::refresh)
                    launch { snackbarHostState.showSnackbar(resources.getString(R.string.feed_note_unpinned)) }
                }
                FeedEvent.PinLimitReached -> launch { snackbarHostState.showSnackbar(resources.getString(R.string.feed_pin_limit)) }
                FeedEvent.PinFailed -> launch { snackbarHostState.showSnackbar(resources.getString(R.string.feed_pin_failed)) }
            }
        }
    }
}

@Composable
private fun PeopleEventsEffect(
    peopleViewModel: PeopleViewModel,
    feedViewModel: FeedViewModel,
    snackbarHostState: SnackbarHostState,
) {
    val resources = LocalResources.current
    LaunchedEffect(peopleViewModel, feedViewModel) {
        peopleViewModel.events.collect { event ->
            val message = when (event) {
                PeopleEvent.SignInRequired -> {
                    feedViewModel.promptSignIn()
                    null
                }
                PeopleEvent.PermissionMissing -> {
                    feedViewModel.requestPermission()
                    null
                }
                is PeopleEvent.FollowFailed -> when (event.failure) {
                    FollowFailure.BlockedByThem -> resources.getString(R.string.person_follow_blocked_by_them, event.name)
                    FollowFailure.YouBlocked -> resources.getString(R.string.person_follow_you_blocked, event.name)
                    FollowFailure.RateLimited -> resources.getString(R.string.feed_rate_limited)
                    FollowFailure.Other -> resources.getString(R.string.person_follow_failed)
                }
                is PeopleEvent.RequestFailed -> resources.getString(
                    if (event.accept) R.string.follows_accept_failed else R.string.follows_reject_failed,
                    event.name,
                )
                is PeopleEvent.Moderated -> {
                    when (event.action) {
                        ModerationAction.Mute, ModerationAction.Block -> feedViewModel.dropAuthor(event.userId)
                        ModerationAction.HideRenotes -> feedViewModel.dropRenotesBy(event.userId)
                        else -> Unit
                    }
                    when (event.action) {
                        ModerationAction.Mute -> resources.getString(R.string.feed_user_muted, event.name)
                        ModerationAction.Unmute -> resources.getString(R.string.person_unmuted, event.name)
                        ModerationAction.HideRenotes -> resources.getString(R.string.feed_renotes_hidden, event.name)
                        ModerationAction.ShowRenotes -> resources.getString(R.string.person_renotes_shown, event.name)
                        ModerationAction.Block -> resources.getString(R.string.feed_user_blocked, event.name)
                        ModerationAction.Unblock -> resources.getString(R.string.person_unblocked, event.name)
                    }
                }
                PeopleEvent.ModerationFailed -> resources.getString(R.string.feed_moderation_failed)
                PeopleEvent.Reported -> resources.getString(R.string.report_sent)
                PeopleEvent.FollowerRemoved -> resources.getString(R.string.person_follower_removed)
                PeopleEvent.UpdateFailed -> resources.getString(R.string.person_update_failed)
                PeopleEvent.MemoSaved -> resources.getString(R.string.person_memo_saved)
                is PeopleEvent.ReportFailed -> resources.getString(
                    when (event.failure) {
                        ReportFailure.Yourself -> R.string.report_failed_yourself
                        ReportFailure.Admin -> R.string.report_failed_admin
                        ReportFailure.RateLimited -> R.string.feed_rate_limited
                        ReportFailure.Other -> R.string.report_failed
                    },
                )
            }
            if (message != null) launch { snackbarHostState.showSnackbar(message) }
        }
    }
}

@Composable
private fun rememberPeopleActions(
    people: PeopleViewModel,
    feed: FeedViewModel,
    snackbarHostState: SnackbarHostState,
    browser: UriHandler,
    onConfirmFollow: (UserDetail) -> Unit,
    onMute: (UserDetail) -> Unit,
    onBlock: (UserDetail) -> Unit,
    onUnblock: (UserDetail) -> Unit,
    onReport: (UserDetail) -> Unit,
    onAddToList: (NoteUser) -> Unit,
    onRemoveFollower: (UserDetail) -> Unit,
    onEditMemo: (UserDetail) -> Unit,
    onAchievements: (UserDetail) -> Unit,
    onMessage: (NoteUser) -> Unit,
): PeopleActions {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val linkCopied = stringResource(R.string.note_link_copied)
    val haptics = LocalHapticFeedback.current
    val confirmFollow by rememberUpdatedState(onConfirmFollow)
    val mute by rememberUpdatedState(onMute)
    val block by rememberUpdatedState(onBlock)
    val unblock by rememberUpdatedState(onUnblock)
    val report by rememberUpdatedState(onReport)
    val addToList by rememberUpdatedState(onAddToList)
    val removeFollower by rememberUpdatedState(onRemoveFollower)
    val editMemo by rememberUpdatedState(onEditMemo)
    val achievements by rememberUpdatedState(onAchievements)
    val message by rememberUpdatedState(onMessage)
    return remember(people, feed, browser, context, clipboard, haptics) {
        PeopleActions(
            toggleFollow = { detail ->
                val state = people.uiState.value
                when {
                    !state.signedIn -> feed.promptSignIn()
                    detail.followState(state.myUserId).asksFirst -> confirmFollow(detail)
                    else -> {
                        haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
                        people.toggleFollow(detail.id)
                    }
                }
            },
            moderate = { detail, action ->
                when (action) {
                    ModerationAction.Mute -> mute(detail)
                    ModerationAction.Block -> block(detail)
                    ModerationAction.Unblock -> unblock(detail)
                    else -> people.moderate(detail.id, action)
                }
            },
            report = { report(it) },
            addToList = { addToList(it) },
            followOptions = { detail, notify, replies -> people.setFollowOptions(detail.id, notify, replies) },
            removeFollower = { removeFollower(it) },
            editMemo = { editMemo(it) },
            showAchievements = { achievements(it) },
            message = { message(it) },
            openInBrowser = browser::openUri,
            copyLink = { user ->
                scope.launch {
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(user.handle, user.profileUrl)))
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) snackbarHostState.showSnackbar(linkCopied)
                }
            },
            share = { user ->
                val send = Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, user.profileUrl)
                context.startActivity(Intent.createChooser(send, user.handle))
            },
        )
    }
}

private const val REPLY_NOTE_WAIT_MS = 20_000L

@Stable
private class ComposerWindows(
    private val activity: Activity?,
    private val events: WindowLink,
    val windowId: String,
) {
    var available = false
    var size: WindowSizeDp? = null

    val postedHere: Flow<WindowEvent.NotePosted> =
        events.fromOtherWindows.filterIsInstance<WindowEvent.NotePosted>().filter { it.openerWindowId == windowId }

    val scheduledHere: Flow<WindowEvent.ScheduledChanged> = events.fromOtherWindows
        .filterIsInstance<WindowEvent.ScheduledChanged>()
        .filter { it.openerWindowId == windowId && it.scheduledAtMillis != null }

    fun open(target: ComposerWindowTarget): Boolean {
        val opener = activity ?: return false
        if (!available) return false
        AppWindows.openComposer(opener, target, windowId, size)
        return true
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun rememberComposerWindows(container: AppContainer): ComposerWindows {
    val activity = LocalActivity.current
    val windowId = rememberSaveable { UUID.randomUUID().toString() }
    val windows = remember(activity, windowId) { ComposerWindows(activity, container.windowEvents.link(Any()), windowId) }
    val available = WindowInsets.isCaptionBarVisible
    val size = LocalAppSettings.current.composerWindowSize
    SideEffect(windows, available, size) {
        windows.available = available
        windows.size = size
    }
    return windows
}

@Composable
private fun ComposerWindowEventsEffect(windows: ComposerWindows, snackbarHostState: SnackbarHostState, onOpenScheduled: () -> Unit) {
    val resources = LocalResources.current
    LaunchedEffect(windows) {
        launch {
            windows.postedHere.collect { event ->
                val message = if (event.edited) R.string.composer_saved else R.string.composer_posted
                launch { snackbarHostState.showSnackbar(resources.getString(message)) }
            }
        }
        launch {
            windows.scheduledHere.collect { event ->
                val atMillis = event.scheduledAtMillis ?: return@collect
                launch { snackbarHostState.showScheduled(resources, atMillis, event.replacedStillScheduled, onOpenScheduled) }
            }
        }
    }
}

private suspend fun SnackbarHostState.showScheduled(
    resources: Resources,
    atMillis: Long,
    replacedStillScheduled: Boolean,
    onOpenScheduled: () -> Unit,
) {
    val message = if (replacedStillScheduled) {
        resources.getString(R.string.schedule_scheduled_old_remains)
    } else {
        resources.getString(R.string.schedule_scheduled, absoluteTime(atMillis))
    }
    val result = showSnackbar(message, actionLabel = resources.getString(R.string.schedule_view), duration = SnackbarDuration.Long)
    if (result == SnackbarResult.ActionPerformed) onOpenScheduled()
}

@Composable
private fun ComposerEventsEffect(
    composerViewModel: ComposerViewModel,
    feedViewModel: FeedViewModel,
    scheduledViewModel: ScheduledViewModel,
    snackbarHostState: SnackbarHostState,
    onOpenScheduled: () -> Unit,
) {
    val resources = LocalResources.current
    LaunchedEffect(composerViewModel, feedViewModel, scheduledViewModel) {
        composerViewModel.events.collect { event ->
            when (event) {
                is ComposerEvent.Posted -> {
                    val message = when {
                        event.replaced == ReplacedScheduled.StillScheduled -> {
                            feedViewModel.noteCreated(event.note)
                            R.string.schedule_posted_old_remains
                        }
                        event.target is ComposerTarget.Edit -> {
                            feedViewModel.noteEdited(event.note)
                            R.string.composer_saved
                        }
                        event.target is ComposerTarget.Reply -> {
                            feedViewModel.noteCreated(event.note)
                            R.string.composer_reply_sent
                        }
                        else -> {
                            feedViewModel.noteCreated(event.note)
                            R.string.composer_posted
                        }
                    }
                    if (event.replaced != ReplacedScheduled.None) scheduledViewModel.changed()
                    launch { snackbarHostState.showSnackbar(resources.getString(message)) }
                }
                is ComposerEvent.Scheduled -> {
                    scheduledViewModel.changed()
                    launch {
                        snackbarHostState.showScheduled(
                            resources,
                            event.atMillis,
                            event.replaced == ReplacedScheduled.StillScheduled,
                            onOpenScheduled,
                        )
                    }
                }
                is ComposerEvent.SendFailed -> launch {
                    val result = snackbarHostState.showSnackbar(
                        message = resources.getString(event.messageRes()),
                        actionLabel = resources.getString(R.string.composer_send_failed_open),
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) composerViewModel.reopenUnsent()
                }
                ComposerEvent.StillSending -> launch { snackbarHostState.showSnackbar(resources.getString(R.string.composer_still_sending)) }
            }
        }
    }
}

@Composable
private fun rememberNoteCallbacks(
    threadWindow: ThreadWindowActions?,
    feedViewModel: FeedViewModel,
    snackbarHostState: SnackbarHostState,
    signedIn: Boolean,
    onOpenThread: (Note) -> Unit,
    onOpenPicker: (Note, Rect?) -> Unit,
    onOpenMedia: (Note, Int) -> Unit,
    onOpenMediaInWindow: (Note, Int) -> Unit,
    onReply: (Note) -> Unit,
    onQuote: (Note) -> Unit,
    onEdit: (Note) -> Unit,
    onDelete: (Note) -> Unit,
    onEditHistory: (Note) -> Unit,
    onRedraft: (Note) -> Unit,
    onMuteAuthor: (Note) -> Unit,
    onBlockAuthor: (Note) -> Unit,
    onReport: (Note) -> Unit,
    onOpenProfile: (NoteUser) -> Unit,
): NoteCallbacks {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val linkCopied = stringResource(R.string.note_link_copied)
    val textCopied = stringResource(R.string.note_text_copied)
    val openThread by rememberUpdatedState(onOpenThread)
    val openPicker by rememberUpdatedState(onOpenPicker)
    val openMedia by rememberUpdatedState(onOpenMedia)
    val openMediaInWindow by rememberUpdatedState(onOpenMediaInWindow)
    val reply by rememberUpdatedState(onReply)
    val quote by rememberUpdatedState(onQuote)
    val edit by rememberUpdatedState(onEdit)
    val delete by rememberUpdatedState(onDelete)
    val editHistory by rememberUpdatedState(onEditHistory)
    val redraft by rememberUpdatedState(onRedraft)
    val muteAuthor by rememberUpdatedState(onMuteAuthor)
    val blockAuthor by rememberUpdatedState(onBlockAuthor)
    val reportNote by rememberUpdatedState(onReport)
    val openProfile by rememberUpdatedState(onOpenProfile)
    val isSignedIn by rememberUpdatedState(signedIn)
    val view = LocalView.current
    val haptics = LocalHapticFeedback.current
    val window by rememberUpdatedState(threadWindow)
    val shadowBackground by rememberUpdatedState(MaterialTheme.colorScheme.inverseSurface.toArgb())
    val shadowForeground by rememberUpdatedState(MaterialTheme.colorScheme.inverseOnSurface.toArgb())
    return remember(feedViewModel, context, clipboard, uriHandler, view, haptics) {
        fun feel(type: HapticFeedbackType) {
            if (isSignedIn) haptics.performHapticFeedback(type)
        }
        fun copy(label: String, text: String, message: String) {
            scope.launch {
                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(label, text)))
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) snackbarHostState.showSnackbar(message)
            }
        }
        fun pickReaction(note: Note, at: Rect?) {
            when {
                !isSignedIn -> feedViewModel.promptSignIn()
                note.acceptsOnlyLike() -> {
                    feel(if (note.myReaction == null) HapticFeedbackType.Confirm else HapticFeedbackType.ToggleOff)
                    feedViewModel.reactDefault(note.id)
                }
                else -> openPicker(note, at)
            }
        }
        NoteCallbacks(
            openThread = { openThread(it) },
            reply = { note -> if (isSignedIn) reply(note) else feedViewModel.promptSignIn() },
            quote = { note -> if (isSignedIn) quote(note) else feedViewModel.promptSignIn() },
            openProfile = { openProfile(it) },
            renoteAs = { note, visibility ->
                feel(HapticFeedbackType.Confirm)
                feedViewModel.renote(note.id, visibility)
            },
            togglePin = { note -> feedViewModel.togglePin(note.id) },
            toggleThreadMute = { note -> feedViewModel.toggleThreadMute(note.id) },
            toggleReaction = { note, reaction ->
                val removing = Reactions.sameReaction(note.myReaction, reaction)
                feel(if (removing) HapticFeedbackType.ToggleOff else HapticFeedbackType.Confirm)
                feedViewModel.toggleReaction(note.id, reaction)
            },
            openReactionPicker = { note -> pickReaction(note, null) },
            openReactionPickerAt = { note, at -> pickReaction(note, at) },
            reactDefault = { note ->
                feel(if (note.myReaction == null) HapticFeedbackType.Confirm else HapticFeedbackType.ToggleOff)
                feedViewModel.reactDefault(note.id)
            },
            renote = { note ->
                feel(HapticFeedbackType.Confirm)
                feedViewModel.renote(note.id)
            },
            unrenote = { note ->
                feel(HapticFeedbackType.ToggleOff)
                feedViewModel.unrenote(note.id)
            },
            checkRenoted = { feedViewModel.checkRenoted(it.id) },
            vote = { note, choices ->
                feel(HapticFeedbackType.Confirm)
                feedViewModel.votePoll(note.id, choices)
            },
            edit = { edit(it) },
            delete = { delete(it) },
            showEditHistory = { editHistory(it) },
            redraft = { redraft(it) },
            muteAuthor = { muteAuthor(it) },
            hideAuthorRenotes = { feedViewModel.hideAuthorRenotes(it.id) },
            blockAuthor = { blockAuthor(it) },
            report = { reportNote(it) },
            toggleBookmark = { feedViewModel.toggleBookmark(it.id) },
            checkBookmarked = { feedViewModel.checkBookmarked(it.id) },
            openMedia = { note, index -> openMedia(note, index) },
            openMediaInWindow = { note, index -> openMediaInWindow(note, index) },
            openUrl = { uriHandler.openUri(it) },
            copyLink = { copy(it.user.handle, it.webUrl, linkCopied) },
            copyText = { copy(it.user.handle, it.text.orEmpty(), textCopied) },
            share = { note ->
                val send = Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, note.webUrl)
                context.startActivity(Intent.createChooser(send, note.user.handle))
            },
            startDrag = { note ->
                val shadow = PostDragShadow(note.user.handle, shadowBackground, shadowForeground, view.resources.displayMetrics.density)
                startPostDrag(view, note, window?.sender(note.id), shadow)
            },
            openInWindow = { note -> window?.open(note.id) ?: openThread(note) },
        )
    }
}
