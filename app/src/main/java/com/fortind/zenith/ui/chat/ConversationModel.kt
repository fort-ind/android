package com.fortind.zenith.ui.chat

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.placeCursorAtEnd
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshotFlow
import com.fortind.zenith.auth.ChatAvailability
import com.fortind.zenith.auth.FortInstance
import com.fortind.zenith.auth.SessionState
import com.fortind.zenith.auth.TokenRejectedException
import com.fortind.zenith.auth.UserSessionService
import com.fortind.zenith.chat.ChatApi
import com.fortind.zenith.chat.ChatChange
import com.fortind.zenith.chat.ChatInbox
import com.fortind.zenith.chat.ChatMessage
import com.fortind.zenith.chat.ChatReaction
import com.fortind.zenith.chat.ChatRoom
import com.fortind.zenith.chat.ChatStream
import com.fortind.zenith.chat.ChatStreamEvent
import com.fortind.zenith.chat.ChatUploader
import com.fortind.zenith.chat.ConversationKey
import com.fortind.zenith.chat.MAX_CHAT_TEXT
import com.fortind.zenith.chat.OutgoingMessage
import com.fortind.zenith.chat.PendingChatShares
import com.fortind.zenith.chat.SendBlock
import com.fortind.zenith.chat.SendFailure
import com.fortind.zenith.chat.chatDraftSlot
import com.fortind.zenith.chat.mergedWith
import com.fortind.zenith.chat.readOlder
import com.fortind.zenith.chat.sendBlock
import com.fortind.zenith.chat.toSendFailure
import com.fortind.zenith.chat.toUploadFailure
import com.fortind.zenith.chat.withReaction
import com.fortind.zenith.composer.Attachment
import com.fortind.zenith.composer.AttachmentFailure
import com.fortind.zenith.composer.AttachmentPhase
import com.fortind.zenith.composer.ComposerDraft
import com.fortind.zenith.composer.DraftStore
import com.fortind.zenith.composer.draftStorageKey
import com.fortind.zenith.composer.toAttachment
import com.fortind.zenith.composer.toDraft
import com.fortind.zenith.composer.toExistingAttachment
import com.fortind.zenith.media.LocalMedia
import com.fortind.zenith.media.MediaReader
import com.fortind.zenith.net.ApiErrorCodes
import com.fortind.zenith.net.HttpStatusException
import com.fortind.zenith.net.MissingPermissionException
import com.fortind.zenith.people.UserDetail
import com.fortind.zenith.people.UsersApi
import com.fortind.zenith.timeline.NoteFile
import com.fortind.zenith.timeline.NoteUser
import com.fortind.zenith.timeline.Reactions
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class ConversationStatus { Loading, Ready, Failed, NeedsPermission, Gone }

data class ConversationUiState(
    val key: ConversationKey,
    val status: ConversationStatus = ConversationStatus.Loading,
    val myUserId: String? = null,
    val person: UserDetail? = null,
    val user: NoteUser? = null,
    val room: ChatRoom? = null,
    val messages: List<ChatMessage> = emptyList(),
    val outgoing: List<OutgoingMessage> = emptyList(),
    val localKeys: Map<String, String> = emptyMap(),
    val loadingOlder: Boolean = false,
    val olderFailed: Boolean = false,
    val olderEnded: Boolean = false,
    val olderUnavailable: Boolean = false,
    val attachment: Attachment? = null,
    val block: SendBlock? = null,
    val seeking: Boolean = false,
    val highlightedId: String? = null,
) {
    val isRoomOwner: Boolean get() = room != null && room.ownerId == myUserId
}

sealed interface ConversationEvent {
    data object DeleteFailed : ConversationEvent

    data object ReactionFailed : ConversationEvent

    data object MissingPermission : ConversationEvent

    data object MessageNotFound : ConversationEvent

    data object ShareTrimmed : ConversationEvent

    data class AttachmentRefused(val failure: AttachmentFailure) : ConversationEvent
}

class ChatServices(
    val session: UserSessionService,
    val api: ChatApi,
    val stream: ChatStream,
    val inbox: ChatInbox,
    val users: UsersApi,
    val drafts: DraftStore,
    val uploader: ChatUploader,
    val reader: MediaReader,
    val compressUploads: suspend () -> Boolean,
    val maxFileSizeBytes: () -> Long,
    val background: CoroutineScope,
    val clock: () -> Long = System::currentTimeMillis,
    val io: CoroutineDispatcher = Dispatchers.IO,
    val shares: PendingChatShares = PendingChatShares(),
    val onSent: (ConversationKey, NoteUser?, ChatRoom?) -> Unit = { _, _, _ -> },
)

class ConversationModel(
    val key: ConversationKey,
    private val services: ChatServices,
    private val scope: CoroutineScope,
) {
    private val session = services.session
    private val api = services.api
    private val inbox = services.inbox
    private var connectedDuringFirstLoad = false

    private val _state = MutableStateFlow(ConversationUiState(key))
    val state: StateFlow<ConversationUiState> = _state.asStateFlow()

    private val _events = Channel<ConversationEvent>(Channel.BUFFERED)
    val events: Flow<ConversationEvent> = _events.receiveAsFlow()

    val text = TextFieldState()

    private val joins = MutableStateFlow(0)
    private val loading = Mutex()
    private val sending = Mutex()
    private var contiguousId: String? = null
    private var catchUpFailed = false
    private var readJob: Job? = null
    private var uploadJob: Job? = null
    private var seekJob: Job? = null
    private var highlightJob: Job? = null
    private var visible = false
    private var draftReady = false
    private var closed = false

    init {
        val known = inbox.state.value
        _state.update {
            it.copy(
                myUserId = known.myUserId,
                user = (key as? ConversationKey.Person)?.let { person -> known.user(person.userId) },
                room = (key as? ConversationKey.Room)?.let { room -> known.room(room.roomId) },
            )
        }
        scope.launch { inbox.changes.collect(::onChange) }
        scope.launch { restoreDraft() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun live() = coroutineScope {
        val token = readyToken() ?: return@coroutineScope
        visible = true
        inbox.setActive(key, true)
        try {
            launch { loadTarget(token) }
            launch { if (_state.value.status == ConversationStatus.Ready) catchUp(token) else loadNewest(token) }
            joins.flatMapLatest { services.stream.conversation(token, key) }.buffer(Channel.UNLIMITED).collect { event ->
                when (event) {
                    ChatStreamEvent.Connected -> when (_state.value.status) {
                        ConversationStatus.Ready -> catchUp(token)
                        ConversationStatus.Failed -> retryLoad()
                        ConversationStatus.Loading -> connectedDuringFirstLoad = true
                        else -> Unit
                    }
                    is ChatStreamEvent.Posted -> {
                        receive(event.message, contiguous = true)
                        inbox.offer(event.message)
                    }
                    is ChatStreamEvent.Deleted -> {
                        remove(event.messageId)
                        inbox.offerDeleted(event.messageId)
                    }
                    is ChatStreamEvent.Reacted -> react(event.messageId, event.reaction, event.added)
                    ChatStreamEvent.Invited -> Unit
                }
            }
        } finally {
            visible = false
            inbox.setActive(key, false)
        }
    }

    fun retryLoad() {
        _state.update { it.copy(status = ConversationStatus.Loading) }
        scope.launch {
            val token = readyToken() ?: return@launch
            launch { loadTarget(token) }
            loadNewest(token)
        }
    }

    fun loadOlder(force: Boolean = false) {
        val current = _state.value
        if (current.loadingOlder || current.seeking || (current.olderFailed && !force)) return
        scope.launch { readOlderPage() }
    }

    fun openAt(messageId: String) {
        seekJob?.cancel()
        seekJob = scope.launch {
            _state.update { it.copy(seeking = true) }
            try {
                _state.first { it.status != ConversationStatus.Loading }
                var pages = 0
                while (_state.value.messages.none { it.id == messageId } && pages < SEEK_PAGES && readOlderPage()) pages++
                if (_state.value.messages.any { it.id == messageId }) highlight(messageId) else _events.trySend(ConversationEvent.MessageNotFound)
            } finally {
                _state.update { it.copy(seeking = false) }
            }
        }
    }

    fun insert(snippet: String) = text.edit {
        val start = selection.min
        replace(start, selection.max, snippet)
        placeCursorBeforeCharAt(start + snippet.length)
    }

    fun send() {
        val current = _state.value
        val body = text.text.toString().trim()
        val attachment = current.attachment
        if (current.block != null || body.length > MAX_CHAT_TEXT || (attachment != null && !attachment.isReady)) return
        val file = attachment?.remote
        if (body.isEmpty() && file == null) return
        text.clearText()
        _state.update { it.copy(attachment = null) }
        attachment?.let(::releaseLocal)
        val latest = maxOf(
            current.messages.lastOrNull()?.createdAtMillis ?: 0L,
            current.outgoing.lastOrNull()?.createdAtMillis ?: 0L,
        )
        val message = OutgoingMessage(
            localId = "local-${UUID.randomUUID()}",
            createdAtMillis = maxOf(services.clock(), latest),
            text = body.ifEmpty { null },
            file = file,
        )
        _state.update { it.copy(outgoing = it.outgoing + message) }
        services.background.launch { saveDraft() }
        deliver(message)
    }

    fun retry(localId: String) {
        val message = _state.value.outgoing.firstOrNull { it.localId == localId && it.failure != null } ?: return
        _state.update { state -> state.copy(outgoing = state.outgoing.map { if (it.localId == localId) it.copy(failure = null) else it }) }
        deliver(message)
    }

    fun discard(localId: String) = _state.update { state -> state.copy(outgoing = state.outgoing.filterNot { it.localId == localId }) }

    fun delete(message: ChatMessage) {
        scope.launch {
            val token = writeToken() ?: return@launch
            try {
                api.delete(token, message.id)
                remove(message.id)
                inbox.offerDeleted(message.id)
            } catch (e: IOException) {
                report(e, ConversationEvent.DeleteFailed)
            }
        }
    }

    fun toggleReaction(message: ChatMessage, reaction: String) {
        val current = _state.value
        val mine = ChatReaction(reaction, myReactor(current))
        val present = message.reactions.any { it.sameAs(mine) }
        setReaction(message, reaction, add = !present)
    }

    fun addReaction(message: ChatMessage, reaction: String) = setReaction(message, reaction, add = true)

    fun attach(uri: String) {
        scope.launch {
            val media = withContext(services.io) { services.reader.describe(uri) }
            if (media == null) {
                _events.trySend(ConversationEvent.AttachmentRefused(AttachmentFailure.Unreadable))
                return@launch
            }
            replaceAttachment(Attachment(localId = UUID.randomUUID().toString(), media = media, phase = AttachmentPhase.Uploading))
            startUpload(media)
        }
    }

    fun attachFromDrive(file: NoteFile) {
        replaceAttachment(file.toExistingAttachment())
        scope.launch { saveDraft() }
    }

    fun retryUpload(compress: Boolean = false) {
        val attachment = _state.value.attachment?.takeIf { it.phase == AttachmentPhase.Failed } ?: return
        startUpload(attachment.media, forceCompress = compress)
    }

    fun removeAttachment() {
        replaceAttachment(null)
        scope.launch { saveDraft() }
    }

    fun offerShared(shared: String) {
        if (shared.isBlank()) return
        scope.launch {
            snapshotReady()
            text.edit {
                if (length > 0) append("\n")
                append(shared)
                placeCursorAtEnd()
            }
        }
    }

    suspend fun takeShares() {
        services.shares.waiting(key).collect { waiting ->
            if (!waiting) return@collect
            snapshotReady()
            val share = services.shares.take(key) ?: return@collect
            offerShared(share.text)
            share.stagedUri?.let(::attach)
            if (share.leftOut) _events.trySend(ConversationEvent.ShareTrimmed)
        }
    }

    suspend fun saveDraft() = withContext(NonCancellable) {
        if (!draftReady) return@withContext
        val draft = ComposerDraft(
            text = text.text.toString(),
            attachments = listOfNotNull(_state.value.attachment?.toDraft()),
        )
        services.drafts.save(draftKey(), draft)
    }

    @OptIn(FlowPreview::class)
    suspend fun keepDraft() {
        try {
            snapshotReady()
            snapshotFlow { text.text.toString() }.drop(1).distinctUntilChanged().debounce(DRAFT_DEBOUNCE_MS).collect { saveDraft() }
        } finally {
            saveDraft()
        }
    }

    private suspend fun snapshotReady() {
        while (!draftReady) delay(DRAFT_POLL_MS)
    }

    private suspend fun draftKey(): String = draftStorageKey(session.accountId(), chatDraftSlot(key))

    private suspend fun restoreDraft() {
        val saved = services.drafts.load(draftKey())
        if (saved != null) {
            if (text.text.isEmpty()) text.setTextAndPlaceCursorAtEnd(saved.text)
            _state.update { it.copy(attachment = it.attachment ?: saved.attachments.firstOrNull()?.toAttachment()) }
        }
        draftReady = true
    }

    private suspend fun readyToken(): String? {
        val token = session.token()
        val allowed = token != null && session.hasScope(FortInstance.SCOPE_READ_CHAT)
        if (!allowed) {
            _state.update { it.copy(status = ConversationStatus.NeedsPermission) }
            return null
        }
        if (_state.value.status == ConversationStatus.NeedsPermission) _state.update { it.copy(status = ConversationStatus.Loading) }
        val myUserId = session.accountId()
        _state.update { it.copy(myUserId = myUserId ?: it.myUserId) }
        return token
    }

    private suspend fun writeToken(): String? {
        val token = session.token()
        if (token == null || !session.hasScope(FortInstance.SCOPE_WRITE_CHAT)) {
            _events.trySend(ConversationEvent.MissingPermission)
            return null
        }
        return token
    }

    private suspend fun loadTarget(token: String) {
        try {
            when (key) {
                is ConversationKey.Person -> {
                    val person = services.users.show(token, key.userId)
                    _state.update { it.copy(person = person, user = person.user) }
                }
                is ConversationKey.Room -> {
                    val room = api.room(token, key.roomId)
                    _state.update { it.copy(room = room) }
                }
            }
        } catch (e: IOException) {
            val code = (e as? HttpStatusException)?.apiErrorCode
            if (code == ApiErrorCodes.NO_SUCH_ROOM) {
                _state.update { it.copy(status = ConversationStatus.Gone) }
                if (key is ConversationKey.Room) inbox.reportMissing(key.roomId)
            }
            if (e is TokenRejectedException) session.signOut()
        }
        refreshBlock()
    }

    private suspend fun refreshBlock() {
        val canWrite = session.hasScope(FortInstance.SCOPE_WRITE_CHAT)
        val availability = (session.state.value as? SessionState.SignedIn)?.user?.chatAvailability ?: ChatAvailability.Available
        _state.update { state ->
            val theyWrote = key is ConversationKey.Person && state.messages.any { it.fromUserId == key.userId }
            state.copy(block = sendBlock(availability, canWrite, state.person, theyWrote))
        }
    }

    private suspend fun loadNewest(token: String) {
        loading.withLock {
            if (_state.value.status == ConversationStatus.Ready) return@withLock
            try {
                val page = api.readOlder(token, key, untilId = null, limit = PAGE_SIZE)
                contiguousId = page.messages.newestId()
                _state.update { state ->
                    val merged = state.messages.mergedWith(page.messages)
                    state.copy(
                        status = ConversationStatus.Ready,
                        messages = merged,
                        olderEnded = page.messages.size < PAGE_SIZE && !page.olderUnavailable,
                        olderUnavailable = page.olderUnavailable,
                    )
                }
                inbox.markRead(key)
            } catch (e: IOException) {
                onLoadFailure(e)
            }
        }
        refreshBlock()
    }

    private suspend fun onLoadFailure(e: IOException) {
        val status = when {
            e is TokenRejectedException -> {
                session.signOut()
                return
            }
            e is MissingPermissionException -> ConversationStatus.NeedsPermission
            e is HttpStatusException && e.apiErrorCode in GoneCodes -> ConversationStatus.Gone
            else -> ConversationStatus.Failed
        }
        _state.update { if (it.status == ConversationStatus.Ready || it.status == ConversationStatus.Gone) it else it.copy(status = status) }
        if (_state.value.status == ConversationStatus.Failed && connectedDuringFirstLoad) {
            connectedDuringFirstLoad = false
            retryLoad()
        }
    }

    private suspend fun readOlderPage(): Boolean = loading.withLock {
        val current = _state.value
        val oldest = current.messages.firstOrNull() ?: return@withLock false
        if (current.status != ConversationStatus.Ready || current.olderEnded || current.olderUnavailable) return@withLock false
        val token = session.token() ?: return@withLock false
        _state.update { it.copy(loadingOlder = true, olderFailed = false) }
        try {
            val page = api.readOlder(token, key, untilId = oldest.id, limit = PAGE_SIZE)
            _state.update { state ->
                state.copy(
                    messages = state.messages.mergedWith(page.messages),
                    olderEnded = page.messages.isEmpty() && !page.olderUnavailable,
                    olderUnavailable = page.olderUnavailable,
                )
            }
            page.messages.isNotEmpty()
        } catch (e: IOException) {
            _state.update { it.copy(olderFailed = true) }
            if (e is TokenRejectedException) session.signOut()
            false
        } finally {
            _state.update { it.copy(loadingOlder = false) }
        }
    }

    private suspend fun catchUp(token: String) = loading.withLock {
        val from = contiguousId
        if (from == null) {
            catchUpEmpty(token)
            return@withLock
        }
        var cursor: String = from
        try {
            for (page in 0 until CATCH_UP_PAGES) {
                val newer = api.newer(token, key, cursor, PAGE_SIZE)
                _state.update { it.copy(messages = it.messages.mergedWith(newer)).withoutDelivered(newer) }
                cursor = newer.newestId() ?: break
                contiguousId = cursor
                if (newer.size < PAGE_SIZE) break
            }
            catchUpFailed = false
            inbox.markRead(key)
        } catch (e: IOException) {
            catchUpFailed = true
            if (e is TokenRejectedException) session.signOut()
        }
    }

    private suspend fun catchUpEmpty(token: String) {
        try {
            val page = api.readOlder(token, key, untilId = null, limit = PAGE_SIZE)
            contiguousId = page.messages.newestId()
            _state.update { it.copy(messages = it.messages.mergedWith(page.messages)) }
        } catch (e: IOException) {
            if (e is TokenRejectedException) session.signOut()
        }
    }

    private fun List<ChatMessage>.newestId(): String? = maxWithOrNull(compareBy({ it.createdAtMillis }, { it.id }))?.id

    private fun ConversationUiState.withoutDelivered(delivered: List<ChatMessage>): ConversationUiState {
        val mine = delivered.filter { it.fromUserId == myUserId && it.id !in localKeys }
        if (mine.isEmpty() || outgoing.isEmpty()) return this
        var state = this
        mine.forEach { message ->
            val match = state.outgoing.firstOrNull { it.failure == null && it.text == message.text && it.file?.id == message.file?.id }
            if (match != null) {
                state = state.copy(outgoing = state.outgoing - match, localKeys = state.localKeys + (message.id to match.localId))
            }
        }
        return state
    }

    private suspend fun onChange(change: ChatChange) {
        when (change) {
            is ChatChange.Incoming -> {
                val myUserId = _state.value.myUserId ?: return
                if (change.message.conversation(myUserId) == key) receive(change.message, contiguous = false)
            }
            is ChatChange.Deleted -> remove(change.messageId)
            is ChatChange.RoomChanged -> if (key == ConversationKey.Room(change.room.id)) _state.update { it.copy(room = change.room) }
            is ChatChange.RoomGone -> if (key == ConversationKey.Room(change.roomId)) _state.update { it.copy(status = ConversationStatus.Gone) }
            ChatChange.SignedOut -> Unit
        }
    }

    private suspend fun receive(message: ChatMessage, contiguous: Boolean) {
        if (_state.value.status == ConversationStatus.Gone || _state.value.status == ConversationStatus.NeedsPermission) return
        val known = _state.value.messages.any { it.id == message.id }
        if (contiguous && !catchUpFailed) contiguousId = message.id
        if (known) return
        _state.update { it.copy(messages = it.messages.mergedWith(listOf(message))).withoutDelivered(listOf(message)) }
        if (message.fromUserId == _state.value.myUserId) return
        if (_state.value.block != null) refreshBlock()
        if (visible) markReadSoon()
    }

    private fun markReadSoon() {
        inbox.markRead(key)
        readJob?.cancel()
        readJob = scope.launch {
            delay(READ_DELAY_MS)
            if (!visible) return@launch
            val token = session.token() ?: return@launch
            try {
                api.older(token, key, untilId = null, limit = 1)
            } catch (_: IOException) {
            }
        }
    }

    private fun remove(messageId: String) = _state.update { state ->
        if (state.messages.none { it.id == messageId }) state else state.copy(messages = state.messages.filterNot { it.id == messageId })
    }

    private fun react(messageId: String, reaction: ChatReaction, added: Boolean) = _state.update { state ->
        state.copy(messages = state.messages.map { if (it.id == messageId) it.withReaction(reaction, added) else it })
    }

    private fun myReactor(state: ConversationUiState): NoteUser? {
        if (key is ConversationKey.Person) return null
        val me = (session.state.value as? SessionState.SignedIn)?.user
        return NoteUser(
            id = state.myUserId.orEmpty(),
            username = me?.username.orEmpty(),
            host = null,
            name = me?.name,
            nameMfm = emptyList(),
            avatarUrl = me?.avatarUrl,
            avatarBlurhash = null,
            emojis = emptyMap(),
            isBot = false,
            isCat = false,
            instance = null,
        )
    }

    private fun setReaction(message: ChatMessage, reaction: String, add: Boolean) {
        val requestKey = if (Reactions.isCustom(reaction)) ":${Reactions.customName(reaction)}:" else Reactions.normalizeUnicode(reaction)
        val change = ChatReaction(requestKey, myReactor(_state.value))
        val shown = _state.value.messages.firstOrNull { it.id == message.id } ?: return
        if (shown.fromUserId == _state.value.myUserId || shown.reactions.any { it.sameAs(change) } == add) return
        react(message.id, change, add)
        scope.launch {
            val token = writeToken()
            if (token == null) {
                react(message.id, change, !add)
                return@launch
            }
            try {
                if (add) api.react(token, message.id, requestKey) else api.unreact(token, message.id, requestKey)
            } catch (e: IOException) {
                react(message.id, change, !add)
                report(e, ConversationEvent.ReactionFailed)
            }
        }
    }

    private suspend fun report(e: IOException, other: ConversationEvent) {
        when (e) {
            is TokenRejectedException -> session.signOut()
            is MissingPermissionException -> _events.trySend(ConversationEvent.MissingPermission)
            else -> _events.trySend(other)
        }
    }

    private fun deliver(message: OutgoingMessage) {
        services.background.launch(Dispatchers.Main.immediate) {
            sending.withLock {
                val firstToThem = key is ConversationKey.Person && _state.value.messages.none { it.fromUserId == _state.value.myUserId }
                try {
                    val token = session.token()
                    if (token == null || !session.hasScope(FortInstance.SCOPE_WRITE_CHAT)) throw MissingPermissionException()
                    val sent = api.send(token, key, message.text, message.file?.id)
                    onSent(message, sent)
                    services.onSent(key, _state.value.user, _state.value.room)
                    if (firstToThem) joins.update { it + 1 }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: TokenRejectedException) {
                    fail(message.localId, SendFailure.MissingPermission)
                    session.signOut()
                } catch (e: IOException) {
                    fail(message.localId, e.toSendFailure())
                }
            }
        }
    }

    private fun onSent(outgoing: OutgoingMessage, sent: ChatMessage) {
        val complete = sent.copy(file = sent.file ?: outgoing.file)
        _state.update { state ->
            val waiting = state.outgoing.any { it.localId == outgoing.localId }
            state.copy(
                messages = state.messages.mergedWith(listOf(complete)),
                outgoing = state.outgoing.filterNot { it.localId == outgoing.localId },
                localKeys = if (waiting) state.localKeys + (sent.id to outgoing.localId) else state.localKeys,
            )
        }
        inbox.offer(complete.copy(toUser = complete.toUser ?: _state.value.user, toRoom = complete.toRoom ?: _state.value.room))
    }

    private suspend fun fail(localId: String, failure: SendFailure) {
        _state.update { state ->
            state.copy(outgoing = state.outgoing.map { if (it.localId == localId) it.copy(failure = failure) else it })
        }
        if (closed) keepUnsent()
    }

    fun close() {
        closed = true
        uploadJob?.cancel()
        services.background.launch { keepUnsent() }
    }

    private suspend fun keepUnsent() {
        val unsent = _state.value.outgoing.filter { it.failure != null }
        if (unsent.isEmpty()) return
        _state.update { it.copy(outgoing = it.outgoing - unsent.toSet()) }
        val stored = services.drafts.load(draftKey()) ?: ComposerDraft()
        val file = unsent.firstNotNullOfOrNull { it.file }?.toExistingAttachment()?.toDraft()
        services.drafts.save(
            draftKey(),
            stored.copy(
                text = (listOf(stored.text) + unsent.map { it.text.orEmpty() }).filter(String::isNotBlank).joinToString("\n"),
                attachments = stored.attachments.ifEmpty { listOfNotNull(file) },
            ),
        )
    }

    private fun replaceAttachment(next: Attachment?) {
        uploadJob?.cancel()
        val previous = _state.value.attachment
        _state.update { it.copy(attachment = next) }
        previous?.let(::releaseLocal)
    }

    private fun releaseLocal(attachment: Attachment) {
        services.background.launch { services.uploader.release(attachment.media) }
    }

    private fun startUpload(media: LocalMedia, forceCompress: Boolean = false) {
        uploadJob?.cancel()
        updateAttachment(media) { it.copy(phase = AttachmentPhase.Uploading, progress = 0f, failure = null) }
        uploadJob = scope.launch {
            try {
                val token = session.token() ?: throw MissingPermissionException()
                val remote = services.uploader.upload(
                    token = token,
                    media = media,
                    compress = forceCompress || services.compressUploads(),
                    maxBytes = services.maxFileSizeBytes(),
                ) { phase, progress ->
                    updateAttachment(media) {
                        if (it.phase == phase && progress < 1f && progress - it.progress in 0f..PROGRESS_STEP) it else it.copy(phase = phase, progress = progress)
                    }
                }
                updateAttachment(media) { it.copy(phase = AttachmentPhase.Ready, progress = 1f, remote = remote) }
                saveDraft()
            } catch (e: TokenRejectedException) {
                failUpload(media, AttachmentFailure.PermissionMissing)
                session.signOut()
            } catch (e: IOException) {
                failUpload(media, e.toUploadFailure())
            } catch (_: SecurityException) {
                failUpload(media, AttachmentFailure.Unreadable)
            }
        }
    }

    private fun failUpload(media: LocalMedia, failure: AttachmentFailure) =
        updateAttachment(media) { it.copy(phase = AttachmentPhase.Failed, failure = failure) }

    private fun updateAttachment(media: LocalMedia, transform: (Attachment) -> Attachment) = _state.update { state ->
        val attachment = state.attachment
        if (attachment == null || attachment.media.uri != media.uri) state else state.copy(attachment = transform(attachment))
    }

    private fun highlight(messageId: String) {
        highlightJob?.cancel()
        _state.update { it.copy(highlightedId = messageId) }
        highlightJob = scope.launch {
            delay(HIGHLIGHT_MS)
            _state.update { if (it.highlightedId == messageId) it.copy(highlightedId = null) else it }
        }
    }

    companion object {
        const val PAGE_SIZE = 30
        const val CATCH_UP_PAGES = 10
        const val SEEK_PAGES = 20
        const val READ_DELAY_MS = 700L
        const val HIGHLIGHT_MS = 2_500L
        const val DRAFT_DEBOUNCE_MS = 400L
        private const val DRAFT_POLL_MS = 20L
        private const val PROGRESS_STEP = 0.02f
        private val GoneCodes = setOf(ApiErrorCodes.NO_SUCH_ROOM, ApiErrorCodes.NO_SUCH_USER)
    }
}
