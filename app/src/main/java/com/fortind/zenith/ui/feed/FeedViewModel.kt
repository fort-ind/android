package com.fortind.zenith.ui.feed

import com.fortind.zenith.window.WindowEvent
import com.fortind.zenith.window.WindowLink
import com.fortind.zenith.window.windowLink
import com.fortind.zenith.timeline.Visibility
import com.fortind.zenith.timeline.renoteVisibilities
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fortind.zenith.ZenithApplication
import com.fortind.zenith.account.ModerationApi
import com.fortind.zenith.account.MutedPage
import com.fortind.zenith.account.PatternGuard
import com.fortind.zenith.account.WordMuteFilter
import com.fortind.zenith.account.WordMutes
import com.fortind.zenith.auth.SessionState
import com.fortind.zenith.auth.TokenRejectedException
import com.fortind.zenith.auth.UserSessionService
import com.fortind.zenith.emoji.DEFAULT_LIKE
import com.fortind.zenith.emoji.InstanceInfo
import com.fortind.zenith.emoji.RecentReactionsStore
import com.fortind.zenith.emoji.UnicodeEmojiGroup
import com.fortind.zenith.emoji.UnicodeEmojiSource
import com.fortind.zenith.net.ApiErrorCodes
import com.fortind.zenith.net.HttpStatusException
import com.fortind.zenith.net.MissingPermissionException
import com.fortind.zenith.net.isRateLimited
import com.fortind.zenith.timeline.Note
import com.fortind.zenith.timeline.OldestFirst
import com.fortind.zenith.timeline.NoteCollection
import com.fortind.zenith.timeline.NoteListKey
import com.fortind.zenith.timeline.NoteSource
import com.fortind.zenith.timeline.NoteUpdate
import com.fortind.zenith.timeline.NoteUser
import com.fortind.zenith.timeline.NotesApi
import com.fortind.zenith.timeline.UserNotesTab
import com.fortind.zenith.timeline.NotesApiSource
import com.fortind.zenith.timeline.Reactions
import com.fortind.zenith.timeline.TimelineKind
import com.fortind.zenith.timeline.FilterScope
import com.fortind.zenith.timeline.NoteVersion
import com.fortind.zenith.timeline.TimelineFilter
import com.fortind.zenith.timeline.filterFor
import com.fortind.zenith.settings.SettingsStore
import com.fortind.zenith.timeline.SavedTimelineStore
import com.fortind.zenith.timeline.TimelinePrefetch
import com.fortind.zenith.timeline.TimelineSnapshot
import com.fortind.zenith.timeline.TimelineStream
import com.fortind.zenith.timeline.TimelineStreamEvent
import com.fortind.zenith.timeline.TimelineUnavailableException
import com.fortind.zenith.timeline.acceptsOnlyLike
import com.fortind.zenith.timeline.canRenote
import com.fortind.zenith.timeline.captureIds
import com.fortind.zenith.timeline.contains
import com.fortind.zenith.timeline.evictSecondary
import com.fortind.zenith.timeline.hasVoted
import com.fortind.zenith.timeline.isRenoteOf
import com.fortind.zenith.timeline.mapNote
import com.fortind.zenith.timeline.mergeChronological
import com.fortind.zenith.timeline.mergeNewer
import com.fortind.zenith.timeline.mergeOlder
import com.fortind.zenith.timeline.MyReactions
import com.fortind.zenith.timeline.trimNewest
import com.fortind.zenith.timeline.trimOldest
import com.fortind.zenith.timeline.removeAuthoredBy
import com.fortind.zenith.timeline.removeNote
import com.fortind.zenith.timeline.removePureRenotesBy
import com.fortind.zenith.timeline.withMyReaction
import com.fortind.zenith.timeline.withOtherVote
import com.fortind.zenith.timeline.withReactionCount
import com.fortind.zenith.timeline.withEditFrom
import com.fortind.zenith.timeline.withVotes
import com.fortind.zenith.timeline.withoutVotes
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private class TimelinePage(
    val notes: List<Note>,
    val softMuted: Map<String, List<String>>,
    val cursor: String?,
    val ended: Boolean,
)

private data class StreamTarget(val active: Boolean, val kind: TimelineKind, val collection: NoteCollection?, val filter: TimelineFilter)

private sealed interface FeedAuth {
    data object Pending : FeedAuth
    data object Guest : FeedAuth
    data class SignedIn(val token: String, val userId: String?) : FeedAuth
}

class FeedViewModel(
    private val session: UserSessionService,
    private val api: NotesApi,
    private val stream: TimelineStream,
    private val instance: InstanceInfo,
    private val recents: RecentReactionsStore,
    private val unicode: UnicodeEmojiSource,
    private val moderation: ModerationApi,
    private val reactionDebounceMs: Long = REACTION_DEBOUNCE_MS,
    private val clock: () -> Long = System::currentTimeMillis,
    private val muteDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val windows: WindowLink = WindowLink.Alone,
    private val prefetch: TimelinePrefetch? = null,
    private val savedTimelines: SavedTimelineStore? = null,
    private val settings: SettingsStore? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(FeedUiState())
    val uiState: StateFlow<FeedUiState> = _uiState.asStateFlow()

    private val _events = Channel<FeedEvent>(Channel.BUFFERED)
    val events: Flow<FeedEvent> = _events.receiveAsFlow()

    val emojis = instance.emojis
    val meta = instance.meta
    val recentReactions: Flow<List<String>> = recents.recent
    val scopesOutdated: Flow<Boolean> = session.scopesOutdated

    private val _reactors = MutableStateFlow<Map<ReactorsKey, ReactorsPreview>>(emptyMap())
    val reactors: StateFlow<Map<ReactorsKey, ReactorsPreview>> = _reactors.asStateFlow()

    private val _unicodeEmoji = MutableStateFlow<List<UnicodeEmojiGroup>>(emptyList())
    val unicodeEmoji: StateFlow<List<UnicodeEmojiGroup>> = _unicodeEmoji.asStateFlow()

    private val active = MutableStateFlow(false)
    private val selected = MutableStateFlow(TimelineKind.Home)
    private val collection = MutableStateFlow<NoteCollection?>(null)
    private val filters = MutableStateFlow<Map<FilterScope, TimelineFilter>>(emptyMap())
    private val visible = MutableStateFlow<Set<String>>(emptySet())
    private val atTop = TimelineKind.entries.associateWith { true }.toMutableMap()
    private val loadJobs = HashMap<TimelineKind, Job>()
    private var threadJob: Job? = null
    private var threadPages: CoroutineScope = threadPageScope()
    private val threadCache = object : LinkedHashMap<String, ThreadState>(THREAD_CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ThreadState>?) = size > THREAD_CACHE_SIZE
    }
    private val myReactions = MyReactions(REACTION_SETTLE_MS, clock)
    private val reactionJobs = HashMap<String, Job>()
    private val reactionMutex = Mutex()
    private val voting = HashSet<String>()
    private val deleting = HashSet<String>()
    private val moderating = HashSet<String>()
    private val source: NoteSource = NotesApiSource(api)
    private val listJobs = HashMap<NoteListKey, Job>()
    private val listsUsed = ArrayList<NoteListKey>()
    private var auth: FeedAuth = FeedAuth.Pending
    private var authGeneration = 0
    private val patternGuard = PatternGuard()
    private var muteFilter = WordMuteFilter(WordMutes(), null, patternGuard)
    private var settingsReadAt = clock()
    private var savedShown = false
    private var catchUpAfterSaved = false
    private var freshHomeOwed = false

    private val token: String? get() = (auth as? FeedAuth.SignedIn)?.token

    private val myUserId: String? get() = (auth as? FeedAuth.SignedIn)?.userId

    init {
        instance.ensureFresh()
        viewModelScope.launch {
            var serving: Job? = null
            authStates().collect { next ->
                val previous = auth
                if (next is FeedAuth.SignedIn && next.learnsUserOf(previous)) {
                    adoptUserId(next)
                    return@collect
                }
                serving?.cancelAndJoin()
                val openThreadId = _uiState.value.thread?.noteId
                auth = next
                reset(next)
                if (next != FeedAuth.Pending) {
                    openThreadId?.let(::openThread)
                    serving = launch { serve() }
                }
            }
        }
        viewModelScope.launch { windows.fromOtherWindows.collect(::applyFromOtherWindow) }
    }

    fun setActive(isActive: Boolean) {
        active.value = isActive
        if (isActive) {
            instance.ensureFresh()
            refreshAccountSettingsIfStale()
        }
    }

    suspend fun noteVersions(noteId: String): List<NoteVersion> = api.versions(token, noteId)

    fun setTimelineFilter(scope: FilterScope, filter: TimelineFilter) {
        if (filters.value.filterFor(scope) == filter) return
        filters.update { it + (scope to filter) }
        _uiState.update { it.copy(filters = filters.value) }
        viewModelScope.launch { settings?.setTimelineFilter(scope, filter) }
        if (scope == FilterScope.Home) viewModelScope.launch { savedTimelines?.clear() }
        TimelineKind.entries.filter { FilterScope.of(it, collection.value) == scope }.forEach(::reloadForNewFilter)
    }

    private fun reloadForNewFilter(kind: TimelineKind) {
        if (kind == TimelineKind.Home && savedShown) return
        atTop[kind] = true
        val timeline = _uiState.value.timeline(kind)
        when {
            timeline.status == TimelineStatus.Loading -> loadFirstPage(kind)
            timeline.status != TimelineStatus.Ready -> Unit
            kind == selected.value -> reload(kind)
            else -> updateTimeline(kind) { TimelineState() }
        }
    }

    private fun filterOf(kind: TimelineKind): TimelineFilter = filters.value.filterFor(FilterScope.of(kind, collection.value))

    fun select(kind: TimelineKind) {
        if (auth == FeedAuth.Pending) return
        selected.value = kind
        _uiState.update { it.copy(selected = kind) }
        visible.value = emptySet()
        val timeline = _uiState.value.timeline(kind)
        if (timeline.status == TimelineStatus.Idle) loadFirstPage(kind)
    }

    fun selectCollection(next: NoteCollection?) {
        if (collection.value == next) {
            if (selected.value == TimelineKind.Lists && _uiState.value.timeline(TimelineKind.Lists).status == TimelineStatus.Idle) loadFirstPage(TimelineKind.Lists)
            return
        }
        loadJobs[TimelineKind.Lists]?.cancel()
        collection.value = next
        _uiState.update { it.copy(collection = next) }
        updateTimeline(TimelineKind.Lists) { TimelineState(status = if (token == null) TimelineStatus.SignInRequired else TimelineStatus.Idle) }
        atTop[TimelineKind.Lists] = true
        if (selected.value == TimelineKind.Lists) {
            loadFirstPage(TimelineKind.Lists)
            _events.trySend(FeedEvent.ScrollToTop(TimelineKind.Lists))
        }
    }

    fun refresh() {
        val kind = selected.value
        if (kind == TimelineKind.Home && savedShown) {
            if (myUserId == null) refreshUserForSaved()
            return
        }
        val timeline = _uiState.value.timeline(kind)
        when (timeline.status) {
            TimelineStatus.Ready -> if (!timeline.refreshing) {
                if (timeline.items.isEmpty() || timeline.gap || kind.oneNotePerPerson) reload(kind) else catchUp(kind, toTop = true)
            }
            TimelineStatus.Failed, TimelineStatus.Idle, TimelineStatus.Unavailable -> loadFirstPage(kind)
            TimelineStatus.Loading, TimelineStatus.SignInRequired -> Unit
        }
    }

    fun retry(kind: TimelineKind = selected.value) {
        val timeline = _uiState.value.timeline(kind)
        if (timeline.items.isEmpty()) loadFirstPage(kind) else loadMore(kind, force = true)
    }

    fun loadMore(kind: TimelineKind = selected.value, force: Boolean = false) {
        if (kind == TimelineKind.Home && savedShown) return
        val timeline = _uiState.value.timeline(kind)
        val last = timeline.items.lastOrNull() ?: return
        if (timeline.status != TimelineStatus.Ready || timeline.loadingMore || timeline.endReached || timeline.refreshing) return
        if (timeline.loadMoreFailed && !force) return
        updateTimeline(kind) { it.copy(loadingMore = true, loadMoreFailed = false) }
        val generation = authGeneration
        loadJobs[kind] = viewModelScope.launch {
            try {
                val page = fetchTimeline(kind, untilId = timeline.cursor ?: last.id)
                if (authGeneration != generation) return@launch
                updateTimeline(kind) {
                    val merged = mergeOlder(it.items, page.notes)
                    val windowed = trimNewest(merged, MAX_LOADED)
                    val trimmed = windowed.size < merged.size
                    it.copy(
                        items = windowed,
                        headTrimmed = it.headTrimmed || trimmed,
                        newerCursor = if (trimmed) null else it.newerCursor,
                        loadingMore = false,
                        endReached = page.ended,
                        cursor = page.cursor,
                        softMuted = it.softMuted + page.softMuted,
                    )
                }
            } catch (e: IOException) {
                if (authGeneration == generation) updateTimeline(kind) { it.copy(loadingMore = false, loadMoreFailed = true) }
                handleFailure(e) {}
            }
        }
    }

    fun loadNewer(kind: TimelineKind = selected.value) {
        val timeline = _uiState.value.timeline(kind)
        val head = timeline.items.firstOrNull() ?: return
        if (!timeline.headTrimmed || timeline.loadingNewer || timeline.status != TimelineStatus.Ready || timeline.refreshing) return
        updateTimeline(kind) { it.copy(loadingNewer = true, loadNewerFailed = false) }
        val generation = authGeneration
        val chosen = collection.value
        viewModelScope.launch {
            try {
                var since = timeline.newerCursor ?: timeline.items.firstOrNull { it.id !in timeline.unconfirmed }?.id ?: head.id
                var kept = emptyList<Note>()
                var softMuted = emptyMap<String, List<String>>()
                var reachedHead = false
                for (attempt in 0..HARD_MUTE_EXTRA_PAGES) {
                    val page = rawTimeline(kind, untilId = null, sinceId = since, limit = PAGE_SIZE)
                    if (page.isEmpty()) {
                        reachedHead = true
                        break
                    }
                    since = page.first().id
                    val muted = applyMutes(page)
                    if (muted.kept.isNotEmpty()) {
                        kept = muted.kept
                        softMuted = muted.softMuted
                        break
                    }
                }
                if (authGeneration != generation || collection.value != chosen) return@launch
                updateTimeline(kind) { current ->
                    if (!current.headTrimmed || current.items.firstOrNull()?.id != head.id) return@updateTimeline current.copy(loadingNewer = false)
                    val merged = current.mergedAtHead(kept)
                    val windowed = trimOldest(merged.items, MAX_LOADED)
                    val cut = windowed.size < merged.items.size
                    merged.copy(
                        items = windowed,
                        headTrimmed = !reachedHead,
                        newerCursor = if (reachedHead) null else since,
                        loadingNewer = false,
                        endReached = current.endReached && !cut,
                        cursor = if (cut) null else current.cursor,
                        softMuted = current.softMuted + softMuted,
                    )
                }
            } catch (e: IOException) {
                if (authGeneration == generation) updateTimeline(kind) { it.copy(loadingNewer = false, loadNewerFailed = true) }
                handleFailure(e) {}
            }
        }
    }

    fun showPending(kind: TimelineKind = selected.value) {
        val timeline = _uiState.value.timeline(kind)
        if (timeline.gap || timeline.headTrimmed) {
            reload(kind)
            return
        }
        if (timeline.pending.isEmpty()) return
        mergePending(kind)
        _events.trySend(FeedEvent.ScrollToTop(kind))
    }

    fun setAtTop(kind: TimelineKind, isAtTop: Boolean) {
        val was = atTop[kind] ?: true
        atTop[kind] = isAtTop
        if (isAtTop && !was) {
            val timeline = _uiState.value.timeline(kind)
            if (timeline.pending.isNotEmpty() && !timeline.gap && !timeline.headTrimmed) mergePending(kind)
        }
    }

    private fun mergePending(kind: TimelineKind) =
        updateTimeline(kind) { it.mergedAtHead(it.pending).copy(pending = emptyList()).withinWindow(MAX_LOADED) }

    fun setVisibleNotes(kind: TimelineKind, noteIds: Set<String>) {
        if (kind != selected.value) return
        val items = _uiState.value.timeline(kind).items
        visible.value = items.asSequence()
            .filter { it.id in noteIds }
            .flatMap { it.captureIds }
            .take(MAX_CAPTURED)
            .toSet()
    }

    fun openThread(noteId: String) {
        val existing = _uiState.value.thread
        if (existing?.noteId == noteId && !existing.failed) return
        threadJob?.cancel()
        val cached = threadCache[noteId]
        val seed = cached?.settled() ?: ThreadState(noteId = noteId, note = findAnywhere(noteId), loading = true)
        _uiState.update { it.copy(thread = seed.copy(loading = true, failed = false)) }
        val generation = authGeneration
        threadJob = viewModelScope.launch {
            try {
                coroutineScope {
                    val pendingReplies = async { api.children(token, noteId, sinceId = null, limit = PAGE_SIZE) }
                    val note = api.show(token, noteId)
                    val ancestors = if (note.reply != null) api.conversation(token, noteId, THREAD_ANCESTORS) else emptyList()
                    val replies = pendingReplies.await()
                    if (authGeneration != generation) return@coroutineScope
                    val loaded = ThreadState(
                        noteId = noteId,
                        ancestors = ancestors,
                        note = note,
                        replies = mergeChronological(emptyList(), replies),
                        loading = false,
                        repliesEnd = replies.size < PAGE_SIZE,
                        repliesCursor = replies.lastOrNull()?.id,
                    )
                    val shown = _uiState.value.thread?.takeIf { it.noteId == noteId }
                    val merged = loaded.keepingOpened(shown).withMyReactions()
                    threadCache[noteId] = merged
                    _uiState.update { state -> if (state.thread?.noteId == noteId) state.copy(thread = merged) else state }
                    merged.branches.forEach { (parentId, branch) ->
                        if (branch.expanded && branch.end) branch.cursor?.let { loadBranch(noteId, parentId, sinceId = it) }
                    }
                }
            } catch (e: IOException) {
                _uiState.update { state ->
                    if (state.thread?.noteId == noteId) state.copy(thread = state.thread.copy(loading = false, failed = true)) else state
                }
                handleFailure(e) {
                    if (e is HttpStatusException && e.apiErrorCode == ApiErrorCodes.NO_SUCH_NOTE) _events.trySend(FeedEvent.NoteUnavailable)
                }
            }
        }
    }

    fun closeThread() {
        threadJob?.cancel()
        _uiState.update { it.copy(thread = null) }
    }

    fun loadMoreReplies() {
        val thread = _uiState.value.thread ?: return
        val cursor = thread.repliesCursor ?: return
        if (thread.loading || thread.repliesLoadingMore || thread.repliesEnd) return
        updateReplies(thread.noteId) { it.copy(repliesLoadingMore = true, repliesLoadMoreFailed = false) }
        launchThreadPage { generation ->
            val page = try {
                api.children(token, thread.noteId, sinceId = cursor, limit = PAGE_SIZE)
            } catch (e: IOException) {
                if (authGeneration == generation) updateReplies(thread.noteId) { it.copy(repliesLoadingMore = false, repliesLoadMoreFailed = true) }
                handleFailure(e) {}
                return@launchThreadPage
            }
            if (authGeneration != generation) return@launchThreadPage
            updateReplies(thread.noteId) { current ->
                current.copy(
                    replies = mergeChronological(current.replies, page),
                    repliesLoadingMore = false,
                    repliesEnd = page.size < PAGE_SIZE,
                    repliesCursor = page.lastOrNull()?.id ?: cursor,
                )
            }
        }
    }

    private fun updateReplies(threadId: String, transform: (ThreadState) -> ThreadState) {
        _uiState.update { state ->
            val thread = state.thread
            if (thread?.noteId == threadId) state.copy(thread = transform(thread).withMyReactions()) else state
        }
        threadCache[threadId]?.let { threadCache[threadId] = transform(it).withMyReactions() }
    }

    fun toggleBranch(parentId: String) {
        val thread = _uiState.value.thread ?: return
        val branch = thread.branches[parentId]
        when {
            branch == null || branch.failed || (branch.children.isEmpty() && !branch.end && !branch.loading) -> loadBranch(thread.noteId, parentId, sinceId = null)
            branch.loading -> Unit
            else -> updateBranch(thread.noteId, parentId) { it.copy(expanded = !it.expanded) }
        }
    }

    fun loadMoreBranch(parentId: String) {
        val thread = _uiState.value.thread ?: return
        val branch = thread.branches[parentId] ?: return
        val cursor = branch.cursor ?: return
        if (branch.loading || branch.loadingMore || branch.end) return
        loadBranch(thread.noteId, parentId, sinceId = cursor)
    }

    private fun loadBranch(threadId: String, parentId: String, sinceId: String?) {
        val first = sinceId == null
        updateBranch(threadId, parentId) {
            it.copy(expanded = true, loading = first, loadingMore = !first, failed = false, moreFailed = false)
        }
        launchThreadPage { generation ->
            try {
                val page = api.children(token, parentId, sinceId = sinceId, limit = PAGE_SIZE)
                if (authGeneration != generation) return@launchThreadPage
                updateBranch(threadId, parentId) {
                    it.copy(
                        children = mergeChronological(it.children, page),
                        loading = false,
                        loadingMore = false,
                        end = page.size < PAGE_SIZE,
                        cursor = page.lastOrNull()?.id ?: it.cursor,
                    )
                }
            } catch (e: IOException) {
                if (authGeneration == generation) {
                    updateBranch(threadId, parentId) {
                        it.copy(loading = false, loadingMore = false, failed = first, moreFailed = !first)
                    }
                }
                handleFailure(e) {}
            }
        }
    }

    private fun updateBranch(threadId: String, parentId: String, transform: (ReplyBranch) -> ReplyBranch) {
        val apply = { thread: ThreadState ->
            thread.copy(branches = thread.branches + (parentId to transform(thread.branches[parentId] ?: ReplyBranch()))).withMyReactions()
        }
        _uiState.update { state ->
            val thread = state.thread
            if (thread?.noteId == threadId) state.copy(thread = apply(thread)) else state
        }
        threadCache[threadId]?.let { threadCache[threadId] = apply(it) }
    }

    private fun ThreadState.settled(): ThreadState = copy(
        repliesLoadingMore = false,
        repliesLoadMoreFailed = false,
        branches = branches.mapValues { (_, branch) -> branch.copy(loading = false, loadingMore = false) },
    )

    fun toggleReaction(noteId: String, reaction: String) {
        val note = findAnywhere(noteId) ?: return
        val desired = if (Reactions.sameReaction(note.myReaction, reaction)) null else reaction
        setMyReaction(note, desired)
    }

    fun react(noteId: String, reaction: String) {
        val note = findAnywhere(noteId) ?: return
        val chosen = if (note.acceptsOnlyLike()) defaultLike() else reaction
        if (Reactions.sameReaction(note.myReaction, chosen)) return
        setMyReaction(note, chosen)
        viewModelScope.launch { recents.record(chosen) }
    }

    fun reactDefault(noteId: String) {
        val note = findAnywhere(noteId) ?: return
        val like = defaultLike()
        setMyReaction(note, if (Reactions.sameReaction(note.myReaction, like)) null else like)
    }

    fun checkRenoted(noteId: String) {
        val token = token ?: return
        val userId = myUserId ?: return
        val state = _uiState.value
        if (noteId in state.renoted || noteId in state.renoteChecks) return
        _uiState.update { it.copy(renoteChecks = it.renoteChecks + noteId) }
        viewModelScope.launch {
            try {
                val renoted = api.renotedByMe(token, noteId, userId)
                _uiState.update { it.copy(renoted = if (renoted) it.renoted + noteId else it.renoted) }
            } catch (e: IOException) {
                handleFailure(e) {}
                _uiState.update { it.copy(renoteChecks = it.renoteChecks - noteId) }
            }
        }
    }

    fun renote(noteId: String, visibility: Visibility? = null) {
        val token = token ?: return requireSignIn()
        val note = findAnywhere(noteId) ?: return
        val allowed = note.renoteVisibilities(myUserId)
        val chosen = visibility ?: note.visibility
        if (chosen !in allowed || noteId in _uiState.value.renoted) return
        _uiState.update { it.copy(renoted = it.renoted + noteId) }
        mutateEverywhere(noteId) { it.copy(renoteCount = it.renoteCount + 1) }
        forgetThreadRenotes(noteId)
        viewModelScope.launch {
            try {
                api.renote(token, noteId, chosen, note.localOnly)
                windows.publish(WindowEvent.Renoted(noteId, renoted = true))
            } catch (e: IOException) {
                _uiState.update { it.copy(renoted = it.renoted - noteId) }
                mutateEverywhere(noteId) { it.copy(renoteCount = (it.renoteCount - 1).coerceAtLeast(0)) }
                handleNoteFailure(noteId, e) { _events.trySend(if (e.isRateLimited) FeedEvent.RateLimited else FeedEvent.RenoteFailed) }
            }
        }
    }

    fun toggleThreadMute(noteId: String) {
        val token = token ?: return requireSignIn()
        val muted = noteId in _uiState.value.threadMuted
        _uiState.update { it.copy(threadMuted = if (muted) it.threadMuted - noteId else it.threadMuted + noteId) }
        viewModelScope.launch {
            try {
                if (muted) api.unmuteThread(token, noteId) else api.muteThread(token, noteId)
                windows.publish(WindowEvent.ThreadMuted(noteId, muted = !muted))
                _events.trySend(if (muted) FeedEvent.ThreadUnmuted else FeedEvent.ThreadMuted)
            } catch (e: IOException) {
                _uiState.update { it.copy(threadMuted = if (muted) it.threadMuted + noteId else it.threadMuted - noteId) }
                handleNoteFailure(noteId, e) { _events.trySend(if (e.isRateLimited) FeedEvent.RateLimited else FeedEvent.ThreadMuteFailed) }
            }
        }
    }

    fun togglePin(noteId: String) {
        val token = token ?: return requireSignIn()
        val pinned = noteId in _uiState.value.pinned
        viewModelScope.launch {
            try {
                session.applyUpdatedUser(if (pinned) api.unpin(token, noteId) else api.pin(token, noteId))
                _events.trySend(if (pinned) FeedEvent.NoteUnpinned else FeedEvent.NotePinned)
            } catch (e: HttpStatusException) {
                when (e.apiErrorCode) {
                    ApiErrorCodes.ALREADY_PINNED -> session.refreshUser()
                    ApiErrorCodes.PIN_LIMIT_EXCEEDED -> _events.trySend(FeedEvent.PinLimitReached)
                    else -> handleNoteFailure(noteId, e) { _events.trySend(if (e.isRateLimited) FeedEvent.RateLimited else FeedEvent.PinFailed) }
                }
            } catch (e: IOException) {
                handleFailure(e) { _events.trySend(FeedEvent.PinFailed) }
            }
        }
    }

    fun loadThreadRenotes(more: Boolean = false) {
        val thread = _uiState.value.thread ?: return
        val current = thread.renotes
        if (!canLoadPeople(current, more)) return
        val noteId = thread.noteId
        updateThreadPeople(noteId, null, renotes = true) { it.loadingPage(more) }
        launchThreadPage { generation ->
            try {
                val page = api.renotesOf(token, noteId, current.rows.lastOrNull()?.pagingId.takeIf { more }, THREAD_PEOPLE_PAGE)
                if (authGeneration != generation) return@launchThreadPage
                val rows = page.map { ThreadPerson(it.id, it.user) }
                updateThreadPeople(noteId, null, renotes = true) { it.withPage(rows, more) }
            } catch (e: IOException) {
                if (authGeneration == generation) updateThreadPeople(noteId, null, renotes = true) { it.failedPage() }
                handleFailure(e) {}
            }
        }
    }

    fun loadReactors(key: ReactorsKey) {
        if (!_reactors.value.needsLoad(key)) return
        _reactors.update { it.withPreview(key, ReactorsPreview(loading = true)) }
        viewModelScope.launch {
            val preview = try {
                val type = Reactions.toApi(key.reaction, instance.emojis.value?.names) ?: key.reaction
                ReactorsPreview(users = api.reactionsOn(token, key.noteId, type, null, REACTORS_PREVIEW_LIMIT).map { it.user })
            } catch (_: IOException) {
                ReactorsPreview(failed = true)
            }
            _reactors.update { it.withPreview(key, preview) }
        }
    }

    fun loadThreadReactions(reaction: String?, more: Boolean = false) {
        val thread = _uiState.value.thread ?: return
        val current = thread.reactions[reaction] ?: ThreadPeople()
        if (!canLoadPeople(current, more)) return
        val noteId = thread.noteId
        updateThreadPeople(noteId, reaction, renotes = false) { it.loadingPage(more) }
        launchThreadPage { generation ->
            try {
                val type = reaction?.let { key -> Reactions.toApi(key, instance.emojis.value?.names) ?: key }
                val page = api.reactionsOn(token, noteId, type, current.rows.lastOrNull()?.pagingId.takeIf { more }, THREAD_PEOPLE_PAGE)
                if (authGeneration != generation) return@launchThreadPage
                val rows = page.map { ThreadPerson(it.id, it.user, it.reaction) }
                updateThreadPeople(noteId, reaction, renotes = false) { it.withPage(rows, more) }
            } catch (e: IOException) {
                if (authGeneration == generation) updateThreadPeople(noteId, reaction, renotes = false) { it.failedPage() }
                handleFailure(e) {}
            }
        }
    }

    private fun canLoadPeople(current: ThreadPeople, more: Boolean): Boolean = if (more) {
        current.status == TimelineStatus.Ready && !current.loadingMore && !current.endReached && current.rows.isNotEmpty()
    } else {
        current.status != TimelineStatus.Loading
    }

    private fun ThreadPeople.loadingPage(more: Boolean) =
        if (more) copy(loadingMore = true, loadMoreFailed = false) else copy(status = TimelineStatus.Loading, loadMoreFailed = false)

    private fun ThreadPeople.failedPage() = copy(
        status = if (rows.isEmpty()) TimelineStatus.Failed else TimelineStatus.Ready,
        loadingMore = false,
        loadMoreFailed = rows.isNotEmpty(),
    )

    private fun threadPageScope(): CoroutineScope =
        CoroutineScope(viewModelScope.coroutineContext + SupervisorJob(viewModelScope.coroutineContext[Job]))

    private fun launchThreadPage(block: suspend CoroutineScope.(generation: Int) -> Unit) {
        val generation = authGeneration
        threadPages.launch { block(generation) }
    }

    private fun ThreadPeople.withPage(page: List<ThreadPerson>, more: Boolean): ThreadPeople {
        val known = if (more) rows.mapTo(HashSet()) { it.pagingId } else HashSet()
        val fresh = page.filter { known.add(it.pagingId) }
        return ThreadPeople(
            status = TimelineStatus.Ready,
            rows = if (more) rows + fresh else fresh,
            endReached = page.isEmpty(),
        )
    }

    private fun updateThreadPeople(noteId: String, reaction: String?, renotes: Boolean, transform: (ThreadPeople) -> ThreadPeople) {
        val apply = { thread: ThreadState ->
            if (renotes) {
                thread.copy(renotes = transform(thread.renotes))
            } else {
                thread.copy(reactions = thread.reactions + (reaction to transform(thread.reactions[reaction] ?: ThreadPeople())))
            }
        }
        _uiState.update { state ->
            val thread = state.thread
            if (thread?.noteId == noteId) state.copy(thread = apply(thread)) else state
        }
        threadCache[noteId]?.let { threadCache[noteId] = apply(it) }
    }

    private fun forgetThreadRenotes(noteId: String) {
        val clear = { thread: ThreadState -> thread.copy(renotes = ThreadPeople()) }
        _uiState.update { state ->
            val thread = state.thread
            if (thread?.noteId == noteId) state.copy(thread = clear(thread)) else state
        }
        threadCache[noteId]?.let { threadCache[noteId] = clear(it) }
    }

    private fun forgetThreadReactions(noteId: String) {
        val clear = { thread: ThreadState -> thread.copy(reactions = emptyMap()) }
        _uiState.update { state ->
            val thread = state.thread
            if (thread?.noteId == noteId) state.copy(thread = clear(thread)) else state
        }
        threadCache[noteId]?.let { threadCache[noteId] = clear(it) }
    }

    fun unrenote(noteId: String) {
        val token = token ?: return requireSignIn()
        val userId = myUserId
        if (noteId !in _uiState.value.renoted) return
        dropMyRenotes(noteId, userId)
        viewModelScope.launch {
            try {
                api.unrenote(token, noteId)
                windows.publish(WindowEvent.Renoted(noteId, renoted = false))
            } catch (e: IOException) {
                _uiState.update { it.copy(renoted = it.renoted + noteId) }
                mutateEverywhere(noteId) { it.copy(renoteCount = it.renoteCount + 1) }
                handleNoteFailure(noteId, e) { _events.trySend(if (e.isRateLimited) FeedEvent.RateLimited else FeedEvent.RenoteFailed) }
            }
        }
    }

    private fun dropMyRenotes(noteId: String, userId: String?) {
        _uiState.update { state ->
            state.copy(
                renoted = state.renoted - noteId,
                lists = state.lists.mapValues { (_, timeline) ->
                    if (userId == null) {
                        timeline
                    } else {
                        timeline.copy(
                            items = timeline.items.filterNot { it.isRenoteOf(noteId, userId) },
                            pending = timeline.pending.filterNot { it.isRenoteOf(noteId, userId) },
                        )
                    }
                },
            )
        }
        mutateEverywhere(noteId) { it.copy(renoteCount = (it.renoteCount - 1).coerceAtLeast(0)) }
        forgetThreadRenotes(noteId)
    }

    fun votePoll(noteId: String, choices: List<Int>) {
        val token = token ?: return requireSignIn()
        val poll = findAnywhere(noteId)?.poll ?: return
        val picked = choices.distinct().filter { it in poll.choices.indices }
        if (picked.isEmpty() || poll.hasVoted || (!poll.multiple && picked.size > 1) || !voting.add(noteId)) return
        mutateEverywhere(noteId) { note -> note.copy(poll = note.poll?.withVotes(picked)) }
        viewModelScope.launch {
            val confirmed = mutableSetOf<Int>()
            try {
                picked.forEach { choice ->
                    api.vote(token, noteId, choice)
                    confirmed += choice
                }
                windows.publish(WindowEvent.Voted(noteId, picked))
            } catch (e: IOException) {
                if (confirmed.isNotEmpty()) windows.publish(WindowEvent.Voted(noteId, confirmed.toList()))
                val unconfirmed = picked.filterNot { it in confirmed }
                mutateEverywhere(noteId) { note -> note.copy(poll = note.poll?.withoutVotes(unconfirmed)) }
                handleVoteFailure(e, token, noteId)
            } finally {
                voting.remove(noteId)
            }
        }
    }

    private suspend fun handleVoteFailure(error: IOException, token: String, noteId: String) {
        val code = (error as? HttpStatusException)?.apiErrorCode
        if (code == ApiErrorCodes.ALREADY_VOTED || code == ApiErrorCodes.ALREADY_EXPIRED) {
            refreshPoll(token, noteId)
            if (code == ApiErrorCodes.ALREADY_EXPIRED) _events.trySend(FeedEvent.PollEnded)
        } else {
            handleNoteFailure(noteId, error) { _events.trySend(if (error.isRateLimited) FeedEvent.RateLimited else FeedEvent.PollVoteFailed) }
        }
    }

    private suspend fun refreshPoll(token: String, noteId: String) {
        try {
            val fresh = api.show(token, noteId)
            mutateEverywhere(noteId) { it.copy(poll = fresh.poll) }
        } catch (e: IOException) {
            handleFailure(e) {}
        }
    }

    fun checkBookmarked(noteId: String) {
        val token = token ?: return
        if (noteId in _uiState.value.bookmarkChecks) return
        _uiState.update { it.copy(bookmarkChecks = it.bookmarkChecks + noteId) }
        viewModelScope.launch {
            try {
                val flags = api.noteFlags(token, noteId)
                _uiState.update { state ->
                    state.copy(
                        bookmarked = if (flags.isBookmarked) state.bookmarked + noteId else state.bookmarked - noteId,
                        threadMuted = if (flags.isThreadMuted) state.threadMuted + noteId else state.threadMuted - noteId,
                    )
                }
            } catch (e: IOException) {
                handleFailure(e) {}
            } finally {
                _uiState.update { it.copy(bookmarkChecks = it.bookmarkChecks - noteId) }
            }
        }
    }

    fun toggleBookmark(noteId: String) {
        val token = token ?: return requireSignIn()
        val note = findAnywhere(noteId) ?: return
        val remove = noteId in _uiState.value.bookmarked
        _uiState.update { it.copy(bookmarked = if (remove) it.bookmarked - noteId else it.bookmarked + noteId) }
        viewModelScope.launch {
            try {
                if (remove) unbookmarkTolerant(token, noteId) else bookmarkTolerant(token, noteId)
                updateList(NoteListKey.Bookmarks) { it.withBookmark(note, present = !remove) }
                windows.publish(WindowEvent.Bookmarked(note, present = !remove))
                _events.trySend(if (remove) FeedEvent.BookmarkRemoved else FeedEvent.Bookmarked)
            } catch (e: IOException) {
                _uiState.update { it.copy(bookmarked = if (remove) it.bookmarked + noteId else it.bookmarked - noteId) }
                handleNoteFailure(noteId, e) { _events.trySend(if (e.isRateLimited) FeedEvent.RateLimited else FeedEvent.BookmarkFailed) }
            }
        }
    }

    fun loadBookmarks() = loadList(NoteListKey.Bookmarks)

    fun loadMoreBookmarks() = loadMoreList(NoteListKey.Bookmarks)

    fun loadList(key: NoteListKey) {
        if (key.needsToken && token == null) return
        val current = _uiState.value.list(key)
        if (current.status == TimelineStatus.Loading || current.refreshing) return
        listJobs[key]?.cancel()
        markUsed(key)
        val hasItems = current.items.isNotEmpty()
        updateList(key) {
            it.copy(
                status = if (hasItems) TimelineStatus.Ready else TimelineStatus.Loading,
                refreshing = hasItems,
                loadingMore = false,
                loadMoreFailed = false,
            )
        }
        val generation = authGeneration
        listJobs[key] = viewModelScope.launch {
            try {
                val page = source.page(token, key, cursor = null, limit = PAGE_SIZE)
                if (authGeneration != generation) return@launch
                updateList(key) {
                    TimelineState(items = page.notes, status = TimelineStatus.Ready, endReached = page.notes.isEmpty(), cursor = page.nextCursor)
                }
                onListPage(key, page.notes)
            } catch (e: IOException) {
                handleFailure(e) {}
                updateList(key) {
                    it.copy(status = if (it.items.isEmpty()) TimelineStatus.Failed else TimelineStatus.Ready, refreshing = false)
                }
            }
        }
    }

    fun loadMoreList(key: NoteListKey) {
        if (key.needsToken && token == null) return
        val state = _uiState.value.list(key)
        val cursor = state.cursor ?: return
        if (state.status != TimelineStatus.Ready || state.loadingMore || state.refreshing || state.endReached) return
        updateList(key) { it.copy(loadingMore = true, loadMoreFailed = false) }
        val generation = authGeneration
        listJobs[key] = viewModelScope.launch {
            try {
                val page = source.page(token, key, cursor = cursor, limit = PAGE_SIZE)
                if (authGeneration != generation) return@launch
                updateList(key) {
                    it.copy(
                        items = mergeOlder(it.items, page.notes),
                        loadingMore = false,
                        endReached = page.notes.isEmpty(),
                        cursor = page.nextCursor ?: cursor,
                    )
                }
                onListPage(key, page.notes)
            } catch (e: IOException) {
                handleFailure(e) {}
                updateList(key) { it.copy(loadingMore = false, loadMoreFailed = true) }
            }
        }
    }

    private val NoteListKey.needsToken: Boolean get() = this == NoteListKey.Bookmarks || this is NoteListKey.Search

    private fun onListPage(key: NoteListKey, notes: List<Note>) {
        if (key == NoteListKey.Bookmarks) _uiState.update { state -> state.copy(bookmarked = state.bookmarked + notes.map { it.id }) }
    }

    private fun markUsed(key: NoteListKey) {
        if (key.isPrimary) return
        listsUsed.remove(key)
        listsUsed.add(key)
        _uiState.update { state -> state.copy(lists = evictSecondary(state.lists, listsUsed, MAX_SECONDARY_LISTS) { it.isPrimary }) }
    }

    fun deleteNote(noteId: String) = delete(noteId, redraft = false)

    fun redraftNote(noteId: String) = delete(noteId, redraft = true)

    private fun delete(noteId: String, redraft: Boolean) {
        val token = token ?: return requireSignIn()
        val note = findAnywhere(noteId) ?: return
        if (myUserId == null || note.user.id != myUserId || !deleting.add(noteId)) return
        viewModelScope.launch {
            try {
                try {
                    api.delete(token, noteId)
                } catch (e: HttpStatusException) {
                    if (e.apiErrorCode != ApiErrorCodes.NO_SUCH_NOTE) throw e
                }
                removeEverywhere(noteId)
                windows.publish(WindowEvent.NoteDeleted(noteId))
                _events.trySend(if (redraft) FeedEvent.Redraft(note) else FeedEvent.NoteDeleted)
            } catch (e: IOException) {
                handleFailure(e) { _events.trySend(if (e.isRateLimited) FeedEvent.RateLimited else FeedEvent.DeleteFailed) }
            } finally {
                deleting.remove(noteId)
            }
        }
    }

    fun muteAuthor(noteId: String, durationMillis: Long?) {
        moderate(noteId) { token, user ->
            moderation.mute(token, user.id, durationMillis?.let { clock() + it })
            dropAuthor(user.id)
            windows.publish(WindowEvent.RelationChanged(user.id))
            FeedEvent.UserMuted(user.id, user.displayName)
        }
    }

    fun hideAuthorRenotes(noteId: String) {
        moderate(noteId) { token, user ->
            moderation.hideRenotes(token, user.id)
            dropRenotesBy(user.id)
            windows.publish(WindowEvent.RelationChanged(user.id))
            FeedEvent.RenotesHidden(user.id, user.displayName)
        }
    }

    fun blockAuthor(noteId: String) {
        moderate(noteId) { token, user ->
            moderation.block(token, user.id)
            dropAuthor(user.id)
            windows.publish(WindowEvent.RelationChanged(user.id))
            FeedEvent.UserBlocked(user.id, user.displayName)
        }
    }

    private fun moderate(noteId: String, action: suspend (String, NoteUser) -> FeedEvent) {
        val token = token ?: return requireSignIn()
        val user = findAnywhere(noteId)?.user ?: return
        if (user.id == myUserId || !moderating.add(user.id)) return
        viewModelScope.launch {
            try {
                _events.trySend(action(token, user))
            } catch (e: IOException) {
                handleFailure(e) { _events.trySend(if (e.isRateLimited) FeedEvent.RateLimited else FeedEvent.ModerationFailed) }
            } finally {
                moderating.remove(user.id)
            }
        }
    }

    fun dropAuthor(userId: String) {
        removeAuthorEverywhere(userId)
        windows.publish(WindowEvent.AuthorHidden(userId, renotesOnly = false))
    }

    fun dropRenotesBy(userId: String) {
        removeRenotesEverywhere(userId)
        windows.publish(WindowEvent.AuthorHidden(userId, renotesOnly = true))
    }

    private fun removeAuthorEverywhere(userId: String) {
        _uiState.update { state ->
            state.copy(
                lists = state.lists.mapValues { (key, timeline) ->
                    if (key.ownerId == userId) {
                        timeline
                    } else {
                        timeline.copy(items = timeline.items.removeAuthoredBy(userId), pending = timeline.pending.removeAuthoredBy(userId))
                    }
                },
            )
        }
    }

    private fun removeRenotesEverywhere(userId: String) {
        _uiState.update { state ->
            state.copy(
                lists = state.lists.mapValues { (key, timeline) ->
                    if (key.ownerId == userId) {
                        timeline
                    } else {
                        timeline.copy(items = timeline.items.removePureRenotesBy(userId), pending = timeline.pending.removePureRenotesBy(userId))
                    }
                },
            )
        }
    }

    private suspend fun bookmarkTolerant(token: String, noteId: String) {
        try {
            api.bookmark(token, noteId)
        } catch (e: HttpStatusException) {
            if (e.apiErrorCode != ApiErrorCodes.ALREADY_FAVORITED) throw e
        }
    }

    private suspend fun unbookmarkTolerant(token: String, noteId: String) {
        try {
            api.unbookmark(token, noteId)
        } catch (e: HttpStatusException) {
            if (e.apiErrorCode != ApiErrorCodes.NOT_FAVORITED) throw e
        }
    }

    private fun TimelineState.withBookmark(note: Note, present: Boolean): TimelineState = when {
        !present -> copy(items = items.filterNot { it.id == note.id })
        status == TimelineStatus.Ready && items.none { it.id == note.id } -> copy(items = listOf(note) + items)
        else -> this
    }

    fun seedList(key: NoteListKey, notes: List<Note>) {
        markUsed(key)
        updateList(key) { TimelineState(items = notes, status = TimelineStatus.Ready, endReached = true) }
    }

    private fun addToOwnLists(note: Note) {
        val me = myUserId ?: return
        val isReply = note.reply != null
        val tabs = buildList {
            if (!isReply) add(UserNotesTab.Notes)
            add(UserNotesTab.NotesAndReplies)
            if (!isReply && note.files.isNotEmpty()) add(UserNotesTab.Media)
        }
        tabs.forEach { tab ->
            val key = NoteListKey.UserNotes(me, tab)
            if (_uiState.value.lists[key]?.status == TimelineStatus.Ready) {
                updateList(key) { it.copy(items = mergeNewer(it.items, listOf(note))) }
            }
        }
    }

    fun noteCreated(note: Note) {
        applyCreated(note)
        windows.publish(WindowEvent.NotePosted(note, edited = false))
    }

    private fun applyCreated(note: Note) {
        addToOwnLists(note)
        val parent = note.reply
        if (parent != null) {
            mutateEverywhere(parent.id) { it.copy(repliesCount = it.repliesCount + 1) }
            _uiState.update { state -> state.copy(thread = state.thread?.withReply(note, parent.id)) }
            threadCache.entries.forEach { entry -> entry.setValue(entry.value.withReply(note, parent.id)) }
            return
        }
        note.renote?.let { quoted -> mutateEverywhere(quoted.id) { it.copy(renoteCount = it.renoteCount + 1) } }
        if (_uiState.value.signedIn) showInHome(note)
    }

    private fun showInHome(note: Note) {
        val shown = selected.value == TimelineKind.Home
        if (_uiState.value.timeline(TimelineKind.Home).headTrimmed) {
            if (shown) reload(TimelineKind.Home)
            return
        }
        updateTimeline(TimelineKind.Home) { timeline ->
            val known = timeline.items.any { it.id == note.id } || timeline.pending.any { it.id == note.id }
            if (timeline.status == TimelineStatus.Ready && !known) {
                timeline.copy(items = mergeNewer(timeline.items, listOf(note)), unconfirmed = timeline.unconfirmed + note.id)
            } else {
                timeline
            }
        }
        if (shown) _events.trySend(FeedEvent.ScrollToTop(TimelineKind.Home))
    }

    fun noteEdited(note: Note) {
        applyEdit(note)
        windows.publish(WindowEvent.NotePosted(note, edited = true))
    }

    private fun applyEdit(note: Note) {
        mutateEverywhere(note.id) { it.withEditFrom(note, note.editedAtMillis ?: clock()) }
        viewModelScope.launch { recheckMutes(note.id) }
    }

    private fun applyFromOtherWindow(event: WindowEvent) {
        if (token == null) return
        when (event) {
            is WindowEvent.NotePosted -> if (event.edited) applyEdit(event.note) else applyCreated(event.note)
            is WindowEvent.NoteDeleted -> removeEverywhere(event.noteId)
            is WindowEvent.MyReaction -> if (reactionJobs[event.noteId]?.isActive != true) {
                myReactions.settle(event.noteId, event.reaction)
                mutateEverywhere(event.noteId) { it.withMyReaction(event.reaction) }
                forgetThreadReactions(event.noteId)
            }
            is WindowEvent.Renoted -> if (event.renoted) {
                _uiState.update { it.copy(renoted = it.renoted + event.noteId) }
                mutateEverywhere(event.noteId) { it.copy(renoteCount = it.renoteCount + 1) }
                forgetThreadRenotes(event.noteId)
            } else {
                dropMyRenotes(event.noteId, myUserId)
            }
            is WindowEvent.Voted -> mutateEverywhere(event.noteId) { note ->
                val poll = note.poll
                if (poll == null || poll.hasVoted) note else note.copy(poll = poll.withVotes(event.choices))
            }
            is WindowEvent.Bookmarked -> {
                val noteId = event.note.id
                _uiState.update { it.copy(bookmarked = if (event.present) it.bookmarked + noteId else it.bookmarked - noteId) }
                updateList(NoteListKey.Bookmarks) { it.withBookmark(event.note, event.present) }
            }
            is WindowEvent.ThreadMuted -> _uiState.update {
                it.copy(threadMuted = if (event.muted) it.threadMuted + event.noteId else it.threadMuted - event.noteId)
            }
            is WindowEvent.AuthorHidden -> if (event.renotesOnly) removeRenotesEverywhere(event.userId) else removeAuthorEverywhere(event.userId)
            is WindowEvent.RelationChanged -> Unit
            is WindowEvent.ScheduledChanged -> Unit
        }
    }

    fun requestPermission() {
        _uiState.update { it.copy(needsPermission = true) }
    }

    fun dismissScopeBanner() {
        viewModelScope.launch { session.dismissScopeBanner() }
    }

    fun loadUnicodeEmoji() {
        if (_unicodeEmoji.value.isNotEmpty()) return
        viewModelScope.launch {
            _unicodeEmoji.value = try {
                unicode.groups()
            } catch (_: IOException) {
                emptyList()
            }
        }
    }

    fun logIn() = session.leaveGuest()

    fun permissionPromptHandled() {
        _uiState.update { it.copy(needsPermission = false) }
    }

    private fun authStates(): Flow<FeedAuth> = combine(session.state, session.credentialsVersion) { state, _ -> state }
        .map { state ->
            when (state) {
                is SessionState.SignedIn -> session.token()?.let { FeedAuth.SignedIn(it, state.user?.id) } ?: FeedAuth.Pending
                SessionState.Guest -> FeedAuth.Guest
                SessionState.Restoring, SessionState.SignedOut -> FeedAuth.Pending
            }
        }
        .distinctUntilChanged()

    private fun FeedAuth.SignedIn.learnsUserOf(previous: FeedAuth): Boolean =
        previous is FeedAuth.SignedIn && previous.token == token && previous.userId == null && userId != null

    private fun adoptUserId(next: FeedAuth.SignedIn) {
        auth = next
        val mutes = if (savedShown) wordMutesOf(session.state.value) else muteFilter.mutes
        muteFilter = WordMuteFilter(mutes, next.userId, patternGuard)
        _uiState.update { it.copy(myUserId = next.userId) }
        if (savedShown) replaceSavedPage()
    }

    private fun showSavedPage(next: FeedAuth) {
        savedShown = false
        catchUpAfterSaved = false
        freshHomeOwed = false
        val signedIn = next as? FeedAuth.SignedIn ?: return
        if (signedIn.userId != null) return
        val saved = prefetch?.takeSaved(signedIn.token) ?: return
        savedShown = true
        updateTimeline(TimelineKind.Home) {
            TimelineState(items = saved.notes, status = TimelineStatus.Ready, cursor = saved.notes.last().id, softMuted = saved.softMuted)
        }
    }

    private fun replaceSavedPage() {
        val kind = TimelineKind.Home
        loadJobs[kind]?.cancel()
        val generation = authGeneration
        loadJobs[kind] = viewModelScope.launch {
            try {
                val rechecked = applyMutes(_uiState.value.timeline(kind).items)
                if (authGeneration != generation) return@launch
                updateTimeline(kind) { it.copy(items = rechecked.kept, softMuted = rechecked.softMuted) }
                val snapshot = homeSnapshot()
                val page = fetchTimeline(kind, untilId = null, firstPage = snapshot?.notes)
                if (authGeneration != generation) return@launch
                savedShown = false
                updateTimeline(kind) { it.withFreshHead(page) }
                if (atTop[kind] == true) _events.trySend(FeedEvent.ScrollToTop(kind))
                saveHome(snapshot, page)
                if (catchUpAfterSaved) {
                    catchUpAfterSaved = false
                    catchUp(kind, toTop = false)
                }
            } catch (e: IOException) {
                if (authGeneration == generation) {
                    savedShown = false
                    catchUpAfterSaved = false
                    freshHomeOwed = true
                    updateTimeline(kind) { it.copy(gap = true) }
                    retryFreshHomeLater(generation)
                }
                handleFailure(e) {}
            }
        }
    }

    private fun retryFreshHomeLater(generation: Int) {
        viewModelScope.launch {
            delay(FRESH_HOME_RETRY_MS)
            if (authGeneration == generation) retryFreshHome()
        }
    }

    private fun retryFreshHome() {
        val kind = TimelineKind.Home
        if (freshHomeOwed && atTop[kind] == true && !_uiState.value.timeline(kind).refreshing) reload(kind)
    }

    private fun TimelineState.withFreshHead(page: TimelinePage): TimelineState {
        val fresh = page.toState()
        val oldestFresh = page.notes.lastOrNull() ?: return fresh
        val newestSaved = items.firstOrNull() ?: return fresh
        if (OldestFirst.compare(newestSaved, oldestFresh) < 0) return fresh
        val older = items.filter { OldestFirst.compare(it, oldestFresh) < 0 }
        if (older.isEmpty()) return fresh
        val olderIds = older.mapTo(HashSet()) { it.id }
        val merged = mergeOlder(page.notes, older)
        return fresh.copy(
            items = merged,
            softMuted = page.softMuted + softMuted.filterKeys { it in olderIds },
            cursor = cursor ?: merged.last().id,
            endReached = false,
        )
    }

    private fun refreshUserForSaved() {
        val kind = TimelineKind.Home
        if (_uiState.value.timeline(kind).refreshing) return
        updateTimeline(kind) { it.copy(refreshing = true) }
        val generation = authGeneration
        viewModelScope.launch {
            session.refreshUser()
            if (authGeneration == generation) updateTimeline(kind) { it.copy(refreshing = false) }
        }
    }

    private suspend fun homeSnapshot(): TimelineSnapshot? {
        val signedIn = token ?: return null
        return prefetch?.take(signedIn, TimelineKind.Home, PAGE_SIZE, filterOf(TimelineKind.Home)) ?: networkHomeSnapshot()
    }

    private suspend fun networkHomeSnapshot(): TimelineSnapshot? {
        val signedIn = token ?: return null
        return api.timelineSnapshot(signedIn, TimelineKind.Home, PAGE_SIZE, filterOf(TimelineKind.Home))
    }

    private fun saveHome(snapshot: TimelineSnapshot?, page: TimelinePage) {
        val store = savedTimelines ?: return
        val raw = snapshot?.raw ?: return
        val accountId = myUserId ?: return
        val state = session.state.value
        if ((state as? SessionState.SignedIn)?.user == null || muteFilter.mutes != wordMutesOf(state)) return
        val rawIds = snapshot.notes.mapTo(HashSet()) { it.id }
        if (page.notes.isEmpty() || page.notes.any { it.id !in rawIds }) return
        val kept = page.notes.map { it.id }
        val softMuted = page.softMuted
        viewModelScope.launch { store.write(accountId, raw, kept, softMuted) }
    }

    private fun reset(next: FeedAuth) {
        authGeneration++
        loadJobs.values.forEach { it.cancel() }
        loadJobs.clear()
        threadJob?.cancel()
        threadPages.cancel()
        threadPages = threadPageScope()
        threadCache.clear()
        reactionJobs.values.forEach { it.cancel() }
        reactionJobs.clear()
        myReactions.clear()
        listJobs.values.forEach { it.cancel() }
        listJobs.clear()
        listsUsed.clear()
        TimelineKind.entries.forEach { atTop[it] = true }
        visible.value = emptySet()
        muteFilter = WordMuteFilter(wordMutesOf(session.state.value), (next as? FeedAuth.SignedIn)?.userId, patternGuard)
        collection.value = null
        settingsReadAt = clock()
        val signedIn = next is FeedAuth.SignedIn
        val initial = if (signedIn) TimelineKind.Home else TimelineKind.Local
        selected.value = initial
        _uiState.value = FeedUiState(
            authResolved = next != FeedAuth.Pending,
            signedIn = signedIn,
            myUserId = (next as? FeedAuth.SignedIn)?.userId,
            filters = filters.value,
            selected = initial,
            lists = TimelineKind.entries.associate { kind ->
                NoteListKey.Timeline(kind) to TimelineState(status = if (kind.requiresAuth && !signedIn) TimelineStatus.SignInRequired else TimelineStatus.Idle)
            },
        )
        showSavedPage(next)
    }

    private suspend fun serve() {
        settings?.let { store -> loadStoredFilters(store.settings.first().timelineFilters) }
        loadFirstPage(selected.value)
        coroutineScope {
            launch { watchWordMutes() }
            launch { watchPinned() }
            launch { watchQuotePolicy() }
            launch {
                combine(active, selected, collection, filters) { isActive, kind, chosen, _ -> StreamTarget(isActive, kind, chosen, filterOf(kind)) }
                    .distinctUntilChanged()
                    .collectLatest { target ->
                        if (target.active && canStream(target.kind, target.collection)) listen(target.kind, target.collection, target.filter)
                    }
            }
            launch {
                active.collectLatest { isActive ->
                    if (isActive) stream.updates(token, capturedIds()).collect(::onUpdate)
                }
            }
        }
    }

    private fun canStream(kind: TimelineKind, chosen: NoteCollection?): Boolean = when {
        kind == TimelineKind.Lists -> chosen != null && token != null
        kind.channel == null -> false
        else -> !kind.requiresAuth || token != null
    }

    private fun capturedIds(): Flow<Set<String>> = combine(visible, _uiState.map { state ->
        state.thread?.notes?.flatMap { it.captureIds.toList() }?.toSet().orEmpty()
    }.distinctUntilChanged()) { shown, thread -> (shown + thread).take(MAX_CAPTURED).toSet() }
        .distinctUntilChanged()

    private fun loadStoredFilters(stored: Map<FilterScope, TimelineFilter>) {
        if (stored == filters.value) return
        filters.value = stored
        _uiState.update { it.copy(filters = stored) }
    }

    private suspend fun listen(kind: TimelineKind, chosen: NoteCollection?, filter: TimelineFilter) {
        val events = if (kind == TimelineKind.Lists) {
            stream.collectionEvents(requireNotNull(token), requireNotNull(chosen), filter)
        } else {
            stream.events(token, kind, filter)
        }
        events.collect { event ->
            when (event) {
                TimelineStreamEvent.Connected -> {
                    val timeline = _uiState.value.timeline(kind)
                    when {
                        timeline.status != TimelineStatus.Ready || timeline.items.isEmpty() -> Unit
                        kind == TimelineKind.Home && freshHomeOwed && atTop[kind] == true -> retryFreshHome()
                        else -> catchUp(kind, toTop = false)
                    }
                }
                is TimelineStreamEvent.Posted -> if (filter.accepts(FilterScope.of(kind, chosen) ?: FilterScope.List, event.note)) onPosted(kind, event.note)
            }
        }
    }

    private suspend fun onPosted(kind: TimelineKind, note: Note) {
        if (kind == TimelineKind.Home && savedShown) {
            catchUpAfterSaved = true
            return
        }
        val muted = applyMutes(listOf(note))
        if (muted.kept.isEmpty()) return
        updateTimeline(kind) { current ->
            val timeline = current.copy(softMuted = current.softMuted + muted.softMuted)
            when {
                timeline.status != TimelineStatus.Ready -> current
                timeline.items.any { it.id == note.id } -> timeline.copy(unconfirmed = timeline.unconfirmed - note.id)
                timeline.headTrimmed -> current
                atTop[kind] == true && !timeline.gap -> timeline.mergedAtHead(listOf(note)).withinWindow(MAX_LOADED)
                timeline.pending.size >= MAX_PENDING -> timeline.copy(gap = true)
                else -> timeline.copy(pending = mergeNewer(timeline.pending, listOf(note)))
            }
        }
        if (kind == TimelineKind.Home) retryFreshHome()
    }

    private suspend fun applyMutes(notes: List<Note>): MutedPage {
        val filter = muteFilter
        if (filter.isEmpty) return MutedPage(notes, emptyMap())
        return withContext(muteDispatcher) { filter.apply(notes) }
    }

    private suspend fun rawTimeline(kind: TimelineKind, untilId: String?, sinceId: String?, limit: Int): List<Note> {
        val filter = filterOf(kind)
        if (kind != TimelineKind.Lists) return api.timeline(token, kind, untilId = untilId, sinceId = sinceId, limit = limit, filter = filter)
        val signedIn = token ?: return emptyList()
        val chosen = collection.value ?: return emptyList()
        return api.collectionNotes(signedIn, chosen, untilId, sinceId, limit, filter)
    }

    private suspend fun fetchTimeline(kind: TimelineKind, untilId: String?, firstPage: List<Note>? = null): TimelinePage {
        var cursor = untilId
        var ready = firstPage
        repeat(HARD_MUTE_EXTRA_PAGES + 1) {
            val page = ready ?: rawTimeline(kind, untilId = cursor, sinceId = null, limit = PAGE_SIZE)
            ready = null
            if (page.isEmpty()) return TimelinePage(emptyList(), emptyMap(), cursor, ended = true)
            cursor = page.last().id
            val muted = applyMutes(page)
            if (muted.kept.isNotEmpty()) return TimelinePage(muted.kept, muted.softMuted, cursor, ended = false)
        }
        return TimelinePage(emptyList(), emptyMap(), cursor, ended = true)
    }

    private fun TimelinePage.toState() = TimelineState(
        items = notes,
        status = TimelineStatus.Ready,
        endReached = ended,
        cursor = cursor,
        softMuted = softMuted,
    )

    private fun wordMutesOf(state: SessionState): WordMutes =
        (state as? SessionState.SignedIn)?.user?.settings?.wordMutes ?: WordMutes()

    private suspend fun watchPinned() {
        session.state.map { state -> (state as? SessionState.SignedIn)?.user?.pinnedNoteIds.orEmpty().toSet() }
            .distinctUntilChanged()
            .collect { ids -> _uiState.update { it.copy(pinned = ids) } }
    }

    private suspend fun watchQuotePolicy() {
        session.state.map { state -> (state as? SessionState.SignedIn)?.user?.rejectQuotes != true }
            .distinctUntilChanged()
            .collect { allowed -> _uiState.update { it.copy(canQuote = allowed) } }
    }

    private suspend fun watchWordMutes() {
        session.state.map(::wordMutesOf).distinctUntilChanged().collect { mutes ->
            if (mutes != muteFilter.mutes) {
                muteFilter = WordMuteFilter(mutes, myUserId, patternGuard)
                TimelineKind.entries.forEach(::reloadForNewMutes)
            }
        }
    }

    private fun reloadForNewMutes(kind: TimelineKind) {
        if (kind == TimelineKind.Home && savedShown) return
        val timeline = _uiState.value.timeline(kind)
        when {
            timeline.status == TimelineStatus.Loading -> loadFirstPage(kind)
            timeline.status != TimelineStatus.Ready -> Unit
            kind == selected.value -> reload(kind)
            else -> updateTimeline(kind) { TimelineState() }
        }
    }

    private suspend fun recheckMutes(noteId: String) {
        if (muteFilter.isEmpty) return
        TimelineKind.entries.forEach { kind ->
            val timeline = _uiState.value.timeline(kind)
            val touched = (timeline.items + timeline.pending).filter { it.contains(noteId) }
            if (touched.isEmpty()) return@forEach
            val muted = applyMutes(touched)
            val touchedIds = touched.mapTo(HashSet()) { it.id }
            val dropped = touchedIds - muted.kept.mapTo(HashSet()) { it.id }
            updateTimeline(kind) { current ->
                current.copy(
                    items = current.items.filterNot { it.id in dropped },
                    pending = current.pending.filterNot { it.id in dropped },
                    softMuted = current.softMuted - touchedIds + muted.softMuted,
                )
            }
        }
    }

    private fun refreshAccountSettingsIfStale() {
        val signedIn = auth as? FeedAuth.SignedIn ?: return
        val wait = if (signedIn.userId == null) UNKNOWN_USER_RETRY_MS else SETTINGS_REFRESH_MS
        if (clock() - settingsReadAt < wait) return
        settingsReadAt = clock()
        viewModelScope.launch { session.refreshUser() }
    }

    private fun loadFirstPage(kind: TimelineKind) {
        if (kind == TimelineKind.Home && savedShown) return
        val timeline = _uiState.value.timeline(kind)
        if (timeline.status == TimelineStatus.SignInRequired) return
        if (kind == TimelineKind.Lists && collection.value == null) return
        loadJobs[kind]?.cancel()
        updateTimeline(kind) { it.copy(status = TimelineStatus.Loading, loadingMore = false, loadMoreFailed = false) }
        val generation = authGeneration
        loadJobs[kind] = viewModelScope.launch {
            try {
                val snapshot = if (kind == TimelineKind.Home) homeSnapshot() else null
                val page = fetchTimeline(kind, untilId = null, firstPage = snapshot?.notes)
                if (authGeneration != generation) return@launch
                updateTimeline(kind) { page.toState() }
                saveHome(snapshot, page)
            } catch (_: TimelineUnavailableException) {
                updateTimeline(kind) { it.copy(status = TimelineStatus.Unavailable) }
            } catch (e: IOException) {
                if (authGeneration == generation) updateTimeline(kind) { it.copy(status = TimelineStatus.Failed) }
                handleFailure(e) {}
            }
        }
    }

    private fun reload(kind: TimelineKind) {
        loadJobs[kind]?.cancel()
        updateTimeline(kind) { it.copy(refreshing = true, loadingMore = false) }
        val generation = authGeneration
        loadJobs[kind] = viewModelScope.launch {
            try {
                val snapshot = if (kind == TimelineKind.Home) networkHomeSnapshot() else null
                val page = fetchTimeline(kind, untilId = null, firstPage = snapshot?.notes)
                if (authGeneration != generation) return@launch
                updateTimeline(kind) { page.toState() }
                if (kind == TimelineKind.Home) freshHomeOwed = false
                _events.trySend(FeedEvent.ScrollToTop(kind))
                saveHome(snapshot, page)
            } catch (e: IOException) {
                updateTimeline(kind) { it.copy(refreshing = false) }
                handleFailure(e) {}
            }
        }
    }

    private fun catchUp(kind: TimelineKind, toTop: Boolean) {
        if (kind == TimelineKind.Home && savedShown) {
            catchUpAfterSaved = true
            return
        }
        val timeline = _uiState.value.timeline(kind)
        if (timeline.headTrimmed) {
            if (toTop) reload(kind)
            return
        }
        val newest = (timeline.pending + timeline.items)
            .filterNot { it.id in timeline.unconfirmed }
            .maxWithOrNull(OldestFirst)
            ?: return reload(kind)
        if (toTop) updateTimeline(kind) { it.copy(refreshing = true) }
        val generation = authGeneration
        val chosen = collection.value
        viewModelScope.launch {
            try {
                val page = rawTimeline(kind, untilId = null, sinceId = newest.id, limit = CATCH_UP_LIMIT)
                if (authGeneration != generation || collection.value != chosen) return@launch
                val overflow = page.size >= CATCH_UP_LIMIT
                if (toTop && overflow) {
                    reload(kind)
                    return@launch
                }
                val muted = applyMutes(page)
                if (authGeneration != generation) return@launch
                updateTimeline(kind) { current ->
                    val softMuted = current.softMuted + muted.softMuted
                    if (toTop || (atTop[kind] == true && !current.gap)) {
                        current.mergedAtHead(mergeNewer(current.pending, muted.kept)).copy(
                            pending = emptyList(),
                            refreshing = false,
                            gap = current.gap || overflow,
                            softMuted = softMuted,
                        ).withinWindow(MAX_LOADED)
                    } else {
                        current.copy(
                            pending = mergeNewer(current.pending, muted.kept.filterNot { note -> current.items.any { it.id == note.id } }),
                            gap = current.gap || overflow,
                            refreshing = false,
                            softMuted = softMuted,
                        )
                    }
                }
                if (toTop) _events.trySend(FeedEvent.ScrollToTop(kind))
            } catch (e: IOException) {
                updateTimeline(kind) { it.copy(refreshing = false) }
                handleFailure(e) {}
            }
        }
    }

    private suspend fun onUpdate(update: NoteUpdate) {
        val me = myUserId
        when (update) {
            is NoteUpdate.Reacted -> if (update.userId != me || me == null) {
                mutateEverywhere(update.noteId) { it.withReactionCount(update.reaction, 1, update.emojiUrl) }
            }
            is NoteUpdate.Unreacted -> if (update.userId != me || me == null) {
                mutateEverywhere(update.noteId) { it.withReactionCount(update.reaction, -1) }
            }
            is NoteUpdate.Deleted -> removeEverywhere(update.noteId)
            is NoteUpdate.PollVoted -> if (update.userId != me || me == null) {
                mutateEverywhere(update.noteId) { note -> note.copy(poll = note.poll?.withOtherVote(update.choice)) }
            }
            is NoteUpdate.Updated -> try {
                val fresh = api.show(token, update.noteId)
                mutateEverywhere(update.noteId) { it.withEditFrom(fresh, fresh.editedAtMillis) }
                recheckMutes(update.noteId)
            } catch (e: IOException) {
                handleFailure(e) {}
            }
        }
    }

    private fun setMyReaction(note: Note, desired: String?) {
        val token = token ?: return requireSignIn()
        val noteId = note.id
        val generation = authGeneration
        myReactions.choose(noteId, shown = note.myReaction, desired = desired)
        mutateEverywhere(noteId) { it.withMyReaction(desired) }
        forgetThreadReactions(noteId)
        reactionJobs[noteId]?.cancel()
        reactionJobs[noteId] = viewModelScope.launch {
            delay(reactionDebounceMs)
            reconcileReaction(noteId, token, generation)
        }
    }

    private suspend fun reconcileReaction(noteId: String, token: String, generation: Int) = reactionMutex.withLock {
        val choice = myReactions.unsent(noteId) ?: return@withLock
        val desired = choice.desired
        if (Reactions.sameReaction(choice.confirmed, desired)) {
            myReactions.withdraw(noteId, choice)
            return@withLock
        }
        val apiReaction = desired?.let { Reactions.toApi(it, instance.emojis.value?.names) }
        if (desired != null && apiReaction == null) {
            withdrawReaction(noteId, choice)
            _events.trySend(FeedEvent.ReactionFailed)
            return@withLock
        }
        try {
            withContext(NonCancellable) {
                if (apiReaction != null) reactTolerant(token, noteId, apiReaction) else unreactTolerant(token, noteId)
            }
            if (authGeneration != generation) return@withLock
            myReactions.settle(noteId, desired)
            windows.publish(WindowEvent.MyReaction(noteId, desired))
        } catch (e: IOException) {
            if (authGeneration != generation) return@withLock
            withdrawReaction(noteId, choice)
            handleNoteFailure(noteId, e) { _events.trySend(if (e.isRateLimited) FeedEvent.RateLimited else FeedEvent.ReactionFailed) }
        }
    }

    private fun withdrawReaction(noteId: String, choice: MyReactions.Choice) {
        if (myReactions.withdraw(noteId, choice)) mutateEverywhere(noteId) { it.withMyReaction(choice.confirmed) }
    }

    private suspend fun unreactTolerant(token: String, noteId: String) {
        try {
            api.unreact(token, noteId)
        } catch (e: HttpStatusException) {
            if (e.apiErrorCode != ApiErrorCodes.NOT_REACTED) throw e
        }
    }

    private suspend fun reactTolerant(token: String, noteId: String, reaction: String) {
        try {
            api.react(token, noteId, reaction)
        } catch (e: HttpStatusException) {
            if (e.apiErrorCode != ApiErrorCodes.ALREADY_REACTED) throw e
        }
    }

    private fun defaultLike(): String = instance.meta.value?.defaultLike ?: DEFAULT_LIKE

    fun promptSignIn() = requireSignIn()

    private fun requireSignIn() {
        _events.trySend(FeedEvent.SignInRequired)
    }

    private fun findAnywhere(noteId: String): Note? = _uiState.value.findNote(noteId)

    private fun mutateEverywhere(noteId: String, transform: (Note) -> Note) {
        _uiState.update { state ->
            state.copy(
                lists = state.lists.mapValues { (_, timeline) -> timeline.mapNotes { it.mapNote(noteId, transform) } },
                thread = state.thread?.mapNotes { it.mapNote(noteId, transform) },
            )
        }
        threadCache.entries.forEach { entry -> entry.setValue(entry.value.mapNotes { it.mapNote(noteId, transform) }) }
    }

    private fun removeEverywhere(noteId: String) {
        _uiState.update { state ->
            state.copy(
                lists = state.lists.mapValues { (_, timeline) ->
                    timeline.copy(items = timeline.items.removeNote(noteId), pending = timeline.pending.removeNote(noteId))
                },
                thread = state.thread?.mapNotes { it.removeNote(noteId) },
            )
        }
        threadCache.remove(noteId)
        threadCache.entries.forEach { entry -> entry.setValue(entry.value.mapNotes { it.removeNote(noteId) }) }
    }

    private fun updateTimeline(kind: TimelineKind, transform: (TimelineState) -> TimelineState) =
        updateList(NoteListKey.Timeline(kind), transform)

    private fun updateList(key: NoteListKey, transform: (TimelineState) -> TimelineState) {
        _uiState.update { state -> state.copy(lists = state.lists + (key to transform(state.list(key)).mapNotes(myReactions::applyTo))) }
    }

    private fun ThreadState.withMyReactions(): ThreadState = mapNotes(myReactions::applyTo)

    private fun handleNoteFailure(noteId: String, error: IOException, onOther: () -> Unit) {
        if (error is HttpStatusException && error.apiErrorCode == ApiErrorCodes.NO_SUCH_NOTE) {
            removeEverywhere(noteId)
            _events.trySend(FeedEvent.NoteUnavailable)
        } else {
            handleFailure(error, onOther)
        }
    }

    private fun handleFailure(error: IOException, onOther: () -> Unit) {
        when (error) {
            is MissingPermissionException -> _uiState.update { it.copy(needsPermission = true) }
            is TokenRejectedException -> viewModelScope.launch { session.signOut() }
            else -> onOther()
        }
    }

    companion object {
        const val PAGE_SIZE = 30
        const val CATCH_UP_LIMIT = 100
        const val MAX_LOADED = 150
        const val MAX_PENDING = 200
        const val MAX_CAPTURED = 60
        const val THREAD_ANCESTORS = 30
        const val THREAD_CACHE_SIZE = 8
        const val MAX_SECONDARY_LISTS = 16
        const val REACTION_DEBOUNCE_MS = 600L
        const val REACTION_SETTLE_MS = 10_000L
        const val FRESH_HOME_RETRY_MS = 5_000L
        const val HARD_MUTE_EXTRA_PAGES = 4
        const val THREAD_PEOPLE_PAGE = 20
        const val SETTINGS_REFRESH_MS = 15 * 60 * 1_000L
        const val UNKNOWN_USER_RETRY_MS = 10_000L

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as ZenithApplication
                FeedViewModel(
                    session = app.container.sessionService,
                    api = app.container.notesApi,
                    stream = app.container.timelineStream,
                    instance = app.container.emojiRepository,
                    recents = app.container.recentReactions,
                    unicode = app.container.unicodeEmoji,
                    moderation = app.container.moderationApi,
                    windows = windowLink(app.container.windowEvents),
                    prefetch = app.container.timelinePrefetch,
                    savedTimelines = app.container.savedTimelines,
                    settings = app.container.settingsStore,
                )
            }
        }
    }
}
