package com.fortind.zenith.chat

import com.fortind.zenith.auth.ChatAvailability
import com.fortind.zenith.auth.CurrentUser
import com.fortind.zenith.auth.FortInstance
import com.fortind.zenith.auth.SessionState
import com.fortind.zenith.auth.TokenRejectedException
import com.fortind.zenith.auth.UserSessionService
import com.fortind.zenith.net.MissingPermissionException
import com.fortind.zenith.timeline.NoteUser
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ChatAccess { Pending, Guest, NeedsPermission, Unavailable, Ready }

data class ChatInboxState(
    val access: ChatAccess = ChatAccess.Pending,
    val availability: ChatAvailability = ChatAvailability.Available,
    val myUserId: String? = null,
    val people: List<ChatConversation> = emptyList(),
    val rooms: List<ChatConversation> = emptyList(),
    val invitations: List<ChatInvitation> = emptyList(),
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val failed: Boolean = false,
) {
    val unreadPeople: Int get() = people.count { it.unread }

    val unreadRooms: Int get() = rooms.count { it.unread } + invitations.size

    val unreadCount: Int get() = unreadPeople + unreadRooms

    val canWrite: Boolean get() = access == ChatAccess.Ready && availability == ChatAvailability.Available

    fun room(roomId: String): ChatRoom? =
        rooms.firstOrNull { it.key == ConversationKey.Room(roomId) }?.room ?: invitations.firstOrNull { it.room.id == roomId }?.room

    fun user(userId: String): NoteUser? = people.firstOrNull { it.key == ConversationKey.Person(userId) }?.user
}

sealed interface ChatChange {
    data class Incoming(val message: ChatMessage) : ChatChange

    data class Deleted(val messageId: String) : ChatChange

    data class RoomChanged(val room: ChatRoom) : ChatChange

    data class RoomGone(val roomId: String) : ChatChange

    data object SignedOut : ChatChange
}

data class RoomCreation(val room: ChatRoom, val notInvited: List<NoteUser>)

private data class Account(val access: ChatAccess, val token: String? = null, val userId: String? = null)

class ChatInbox(
    private val session: UserSessionService,
    private val api: ChatApi,
    private val stream: ChatStream,
    scope: CoroutineScope,
    private val onRead: (ConversationKey) -> Unit = {},
    private val onCleared: () -> Unit = {},
    private val onRoomGone: (ConversationKey.Room) -> Unit = {},
) {
    private val _state = MutableStateFlow(ChatInboxState())
    val state: StateFlow<ChatInboxState> = _state.asStateFlow()

    val unreadCount: Flow<Int> = _state.map { it.unreadCount }.distinctUntilChanged()

    private val _changes = MutableSharedFlow<ChatChange>(extraBufferCapacity = CHANGE_BUFFER)
    val changes: SharedFlow<ChatChange> = _changes.asSharedFlow()

    private val refreshes = MutableStateFlow(0)
    private val round = AtomicInteger(0)
    private val active = HashMap<ConversationKey, Int>()
    private val seen = LinkedHashSet<String>()

    @Volatile
    private var account = Account(ChatAccess.Pending)

    @Volatile
    private var connectedDuringFirstLoad = false

    private val worker: SharedFlow<Unit> = flow<Unit> {
        accounts().collectLatest { next ->
            adopt(next)
            if (next.access == ChatAccess.Ready && next.token != null) serve(next.token)
        }
    }.shareIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS))

    suspend fun watch() {
        worker.collect { }
    }

    fun refresh() = refreshes.update { it + 1 }

    fun setActive(key: ConversationKey, isActive: Boolean) {
        synchronized(active) {
            val count = (active[key] ?: 0) + if (isActive) 1 else -1
            if (count > 0) active[key] = count else active.remove(key)
        }
        if (isActive) onRead(key)
    }

    fun markRead(key: ConversationKey) {
        setUnread(key, unread = false)
        onRead(key)
    }

    fun offer(message: ChatMessage) {
        val myUserId = account.userId ?: return
        val key = message.conversation(myUserId) ?: return
        val fresh = synchronized(seen) {
            seen.add(message.id).also { while (seen.size > SEEN_LIMIT) seen.remove(seen.first()) }
        }
        val known = _state.value.let { it.people + it.rooms }.any { it.key == key && (it.user ?: it.room) != null }
        val unread = message.fromUserId != myUserId && !isActive(key) && !isMuted(key)
        _state.update { it.withMessage(key, message, myUserId, unread, fresh) }
        _changes.tryEmit(ChatChange.Incoming(message))
        if (!known && message.otherUser(myUserId) == null && message.toRoom == null) refresh()
    }

    fun offerDeleted(messageId: String) {
        val current = _state.value
        _changes.tryEmit(ChatChange.Deleted(messageId))
        if ((current.people + current.rooms).any { it.last?.id == messageId }) refresh()
    }

    suspend fun createRoom(name: String, description: String, invitees: List<NoteUser>): RoomCreation {
        val token = requireToken()
        val room = api.createRoom(token, name, description)
        publishRoom(room)
        val refused = invitees.filterNot { user ->
            try {
                api.invite(token, room.id, user.id)
                true
            } catch (e: TokenRejectedException) {
                throw e
            } catch (_: IOException) {
                false
            }
        }
        return RoomCreation(room, refused)
    }

    suspend fun updateRoom(roomId: String, name: String, description: String) {
        val updated = api.updateRoom(requireToken(), roomId, name, description)
        val muted = _state.value.room(roomId)?.isMuted ?: false
        publishRoom(updated.copy(isMuted = updated.isMuted || muted))
    }

    suspend fun muteRoom(room: ChatRoom, mute: Boolean) {
        api.muteRoom(requireToken(), room.id, mute)
        publishRoom(room.copy(isMuted = mute))
        if (mute) markRead(ConversationKey.Room(room.id))
    }

    suspend fun leaveRoom(roomId: String) {
        api.leaveRoom(requireToken(), roomId)
        publishGone(roomId)
    }

    suspend fun deleteRoom(roomId: String) {
        api.deleteRoom(requireToken(), roomId)
        publishGone(roomId)
    }

    suspend fun join(invitation: ChatInvitation) {
        api.joinRoom(requireToken(), invitation.room.id)
        dropInvitation(invitation)
        publishRoom(invitation.room)
    }

    suspend fun ignore(invitation: ChatInvitation) {
        api.ignoreInvitation(requireToken(), invitation.room.id)
        dropInvitation(invitation)
    }

    fun publishRoom(room: ChatRoom) {
        val key = ConversationKey.Room(room.id)
        _state.update { state ->
            val rows = if (state.rooms.any { it.key == key }) {
                state.rooms.map { if (it.key == key) it.copy(room = room) else it }
            } else {
                state.rooms + ChatConversation(key, user = null, room = room, last = null, unread = false)
            }
            state.copy(rooms = rows.sortedByDescending { it.sortMillis })
        }
        _changes.tryEmit(ChatChange.RoomChanged(room))
    }

    fun publishGone(roomId: String) {
        _state.update { state -> state.copy(rooms = state.rooms.filterNot { it.key == ConversationKey.Room(roomId) }) }
        onRead(ConversationKey.Room(roomId))
        reportMissing(roomId)
        _changes.tryEmit(ChatChange.RoomGone(roomId))
    }

    fun reportMissing(roomId: String) = onRoomGone(ConversationKey.Room(roomId))

    private suspend fun requireToken(): String = session.token() ?: throw MissingPermissionException()

    private fun dropInvitation(invitation: ChatInvitation) =
        _state.update { state -> state.copy(invitations = state.invitations.filterNot { it.id == invitation.id }) }

    private fun isActive(key: ConversationKey): Boolean = synchronized(active) { key in active }

    private fun isMuted(key: ConversationKey): Boolean =
        key is ConversationKey.Room && _state.value.room(key.roomId)?.isMuted == true

    private fun setUnread(key: ConversationKey, unread: Boolean) = _state.update { state ->
        state.copy(people = state.people.withUnread(key, unread), rooms = state.rooms.withUnread(key, unread))
    }

    private fun List<ChatConversation>.withUnread(key: ConversationKey, unread: Boolean): List<ChatConversation> =
        if (none { it.key == key && it.unread != unread }) this else map { if (it.key == key) it.copy(unread = unread) else it }

    private fun ChatInboxState.withMessage(
        key: ConversationKey,
        message: ChatMessage,
        myUserId: String,
        unread: Boolean,
        fresh: Boolean,
    ): ChatInboxState {
        fun List<ChatConversation>.updated(): List<ChatConversation> {
            val old = firstOrNull { it.key == key }
            val newest = old?.last?.takeIf { it.id != message.id && it.createdAtMillis > message.createdAtMillis } ?: message
            val row = ChatConversation(
                key = key,
                user = old?.user ?: if (key is ConversationKey.Person) message.otherUser(myUserId) else null,
                room = old?.room ?: message.toRoom,
                last = newest,
                unread = if (fresh) unread || (old?.unread == true && message.fromUserId != myUserId) else old?.unread ?: false,
            )
            return (filterNot { it.key == key } + row).sortedByDescending { it.sortMillis }
        }
        return if (key is ConversationKey.Person) copy(people = people.updated()) else copy(rooms = rooms.updated())
    }

    private fun accounts(): Flow<Account> =
        combine(session.state, session.credentialsVersion) { state, _ -> state }
            .map { state ->
                when (state) {
                    is SessionState.SignedIn -> signedIn(state.user)
                    SessionState.Guest -> Account(ChatAccess.Guest)
                    SessionState.Restoring, SessionState.SignedOut -> Account(ChatAccess.Pending)
                }
            }
            .distinctUntilChanged()

    private suspend fun signedIn(user: CurrentUser?): Account {
        val token = session.token() ?: return Account(ChatAccess.Pending)
        _state.update { it.copy(availability = user?.chatAvailability ?: ChatAvailability.Available) }
        return when {
            user?.chatAvailability == ChatAvailability.Unavailable -> Account(ChatAccess.Unavailable, token, user.id)
            !session.hasScope(FortInstance.SCOPE_READ_CHAT) -> Account(ChatAccess.NeedsPermission, token, user?.id ?: session.accountId())
            else -> (user?.id ?: session.accountId())?.let { Account(ChatAccess.Ready, token, it) } ?: Account(ChatAccess.Pending)
        }
    }

    private fun adopt(next: Account) {
        val previous = account
        account = next
        if (previous.userId == next.userId && previous.token == next.token) {
            _state.update { it.copy(access = next.access, myUserId = next.userId) }
            return
        }
        round.incrementAndGet()
        synchronized(seen) { seen.clear() }
        connectedDuringFirstLoad = false
        _state.update { ChatInboxState(access = next.access, availability = it.availability, myUserId = next.userId) }
        if (previous.token != null) {
            onCleared()
            _changes.tryEmit(ChatChange.SignedOut)
        }
    }

    private suspend fun serve(token: String) = coroutineScope {
        launch { refreshes.collectLatest { load(token) } }
        stream.inbox(token).collect { event ->
            when (event) {
                ChatStreamEvent.Connected -> if (_state.value.loaded || _state.value.failed) refresh() else connectedDuringFirstLoad = true
                is ChatStreamEvent.Posted -> offer(event.message)
                ChatStreamEvent.Invited -> refresh()
                is ChatStreamEvent.Deleted, is ChatStreamEvent.Reacted -> Unit
            }
        }
    }

    private suspend fun load(token: String) {
        val mine = round.incrementAndGet()
        val myUserId = account.userId ?: return
        _state.update { it.copy(loading = true, failed = false) }
        var failure: IOException? = null
        suspend fun <T> attempt(request: suspend () -> T): T? = try {
            request()
        } catch (e: IOException) {
            if (failure == null || e is TokenRejectedException || e is MissingPermissionException) failure = e
            null
        }
        val (people, roomHistory, rooms, invitations) = coroutineScope {
            val peopleHistory = async { attempt { api.history(token, rooms = false, limit = HISTORY_LIMIT) } }
            val roomsHistory = async { attempt { api.history(token, rooms = true, limit = HISTORY_LIMIT) } }
            val owned = async { attempt { api.ownedRooms(token) } }
            val joined = async { attempt { api.joinedRooms(token) } }
            val inbox = async { attempt { api.invitations(token) } }
            val ownedRooms = owned.await()
            val joinedRooms = joined.await()
            Loaded(
                people = peopleHistory.await(),
                roomHistory = roomsHistory.await(),
                rooms = if (ownedRooms == null || joinedRooms == null) null else ownedRooms + joinedRooms,
                invitations = inbox.await(),
            )
        }
        if (mine != round.get()) return
        when (val error = failure) {
            is TokenRejectedException -> {
                session.signOut()
                return
            }
            is MissingPermissionException -> {
                _state.update { it.copy(access = ChatAccess.NeedsPermission, loading = false) }
                return
            }
            else -> _state.update { state ->
                val roomRows = roomHistory?.let { conversationsOf(it, myUserId) }
                state.copy(
                    people = people?.let { conversationsOf(it, myUserId).settled() } ?: state.people,
                    rooms = if (roomRows == null) {
                        state.rooms
                    } else {
                        roomConversations(roomRows, rooms ?: state.rooms.mapNotNull { it.room }).settled()
                    },
                    invitations = invitations ?: state.invitations,
                    loading = false,
                    loaded = state.loaded || people != null || roomHistory != null,
                    failed = error != null,
                )
            }
        }
        if (failure != null && connectedDuringFirstLoad) {
            connectedDuringFirstLoad = false
            refresh()
        }
    }

    private fun List<ChatConversation>.settled(): List<ChatConversation> =
        map { if (it.unread && isActive(it.key)) it.copy(unread = false) else it }.sortedByDescending { it.sortMillis }

    private data class Loaded(
        val people: List<ChatMessage>?,
        val roomHistory: List<ChatMessage>?,
        val rooms: List<ChatRoom>?,
        val invitations: List<ChatInvitation>?,
    )

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val HISTORY_LIMIT = 50
        const val SEEN_LIMIT = 128
        const val CHANGE_BUFFER = 64
    }
}
