package com.fortind.zenith.ui.chat

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fortind.zenith.ZenithApplication
import com.fortind.zenith.auth.TokenRejectedException
import com.fortind.zenith.autocomplete.SuggestionsApi
import com.fortind.zenith.chat.CHAT_LIST_LIMIT
import com.fortind.zenith.chat.searchAround
import com.fortind.zenith.chat.ChatChange
import com.fortind.zenith.chat.ChatInboxState
import com.fortind.zenith.chat.ChatInvitation
import com.fortind.zenith.chat.ChatMember
import com.fortind.zenith.chat.ChatMessage
import com.fortind.zenith.chat.ChatRoom
import com.fortind.zenith.chat.ConversationKey
import com.fortind.zenith.chat.MAX_ROOM_MEMBERS
import com.fortind.zenith.drive.DriveApi
import com.fortind.zenith.media.MediaReader
import com.fortind.zenith.net.MissingPermissionException
import com.fortind.zenith.net.isRateLimited
import com.fortind.zenith.timeline.NoteUser
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ChatSearchState(
    val query: String = "",
    val loading: Boolean = false,
    val failed: Boolean = false,
    val results: List<ChatMessage>? = null,
    val incomplete: Boolean = false,
)

data class PeopleSearchState(
    val query: String = "",
    val loading: Boolean = false,
    val failed: Boolean = false,
    val people: List<NoteUser> = emptyList(),
)

data class RoomDetailState(
    val members: List<ChatMember> = emptyList(),
    val invited: List<ChatInvitation> = emptyList(),
    val loading: Boolean = false,
    val failed: Boolean = false,
    val loaded: Boolean = false,
)

data class ChatUiState(
    val search: ChatSearchState = ChatSearchState(),
    val people: PeopleSearchState = PeopleSearchState(),
    val rooms: Map<String, RoomDetailState> = emptyMap(),
    val busy: Set<String> = emptySet(),
    val invitees: List<NoteUser> = emptyList(),
    val roomCreation: RoomCreationState = RoomCreationState.Idle,
    val savedRooms: Set<String> = emptySet(),
)

enum class RoomCreationState { Idle, Creating, Created, Failed }

sealed interface ChatEvent {
    data class RoomCreated(val room: ChatRoom, val notInvited: List<NoteUser>) : ChatEvent

    data class Joined(val room: ChatRoom) : ChatEvent

    data class RoomLeft(val roomId: String) : ChatEvent

    data class Invited(val user: NoteUser) : ChatEvent

    data class InviteRefused(val user: NoteUser) : ChatEvent

    data object RoomSaved : ChatEvent

    data object MissingPermission : ChatEvent

    data object RateLimited : ChatEvent

    data object Failed : ChatEvent
}

class ChatViewModel(
    private val services: ChatServices,
    private val suggestions: SuggestionsApi,
    driveApi: DriveApi,
) : ViewModel() {
    val inbox: StateFlow<ChatInboxState> = services.inbox.state

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private val _events = Channel<ChatEvent>(Channel.BUFFERED)
    val events: Flow<ChatEvent> = _events.receiveAsFlow()

    val drive = DriveBrowser(services.session, driveApi, viewModelScope)
    val reader: MediaReader get() = services.reader
    val searchText = TextFieldState()
    val peopleText = TextFieldState()

    private val conversations = LinkedHashMap<ConversationKey, ConversationModel>()
    private val roomLoads = HashMap<String, Job>()
    private val searchAttempts = MutableStateFlow(0)

    init {
        viewModelScope.launch { services.inbox.changes.collect(::onChange) }
        viewModelScope.launch {
            val queries = snapshotFlow { searchText.text.trim().toString() }.distinctUntilChanged()
            combine(queries, searchAttempts) { query, _ -> query }.collectLatest(::searchMessages)
        }
        viewModelScope.launch { snapshotFlow { peopleText.text.trim().toString() }.distinctUntilChanged().collectLatest(::searchPeople) }
    }

    fun conversation(key: ConversationKey): ConversationModel {
        conversations.remove(key)?.let { existing ->
            conversations[key] = existing
            return existing
        }
        val created = ConversationModel(key, services, viewModelScope)
        conversations[key] = created
        while (conversations.size > MAX_OPEN) conversations.remove(conversations.keys.first())?.close()
        return created
    }

    suspend fun watch() = services.inbox.watch()

    fun refresh() = services.inbox.refresh()

    fun logIn() = services.session.leaveGuest()

    fun retrySearch() = searchAttempts.update { it + 1 }

    fun createRoom(name: String, description: String, invitees: List<NoteUser>) = busy(CREATE_ROOM) {
        _uiState.update { it.copy(roomCreation = RoomCreationState.Creating) }
        try {
            val created = services.inbox.createRoom(name.trim(), description.trim(), invitees)
            settleRoomCreation(RoomCreationState.Created)
            _events.trySend(ChatEvent.RoomCreated(created.room, created.notInvited))
        } catch (e: IOException) {
            settleRoomCreation(RoomCreationState.Failed)
            throw e
        }
    }

    private fun settleRoomCreation(outcome: RoomCreationState) =
        _uiState.update { if (it.roomCreation == RoomCreationState.Creating) it.copy(roomCreation = outcome) else it }

    fun discardRoomDraft() = _uiState.update { it.copy(invitees = emptyList(), roomCreation = RoomCreationState.Idle) }

    fun addInvitee(user: NoteUser) {
        _uiState.update { state ->
            val added = state.invitees.any { it.id == user.id } || state.invitees.size >= MAX_ROOM_MEMBERS
            if (added) state else state.copy(invitees = state.invitees + user)
        }
        peopleText.clearText()
    }

    fun removeInvitee(userId: String) = _uiState.update { state -> state.copy(invitees = state.invitees.filterNot { it.id == userId }) }

    fun resetRoomCreation() = _uiState.update { state ->
        if (state.roomCreation == RoomCreationState.Created) {
            state.copy(invitees = emptyList(), roomCreation = RoomCreationState.Idle)
        } else {
            state
        }
    }

    fun saveRoom(room: ChatRoom, name: String, description: String) = busy(room.id) {
        services.inbox.updateRoom(room.id, name.trim(), description.trim())
        _uiState.update { it.copy(savedRooms = it.savedRooms + room.id) }
        _events.trySend(ChatEvent.RoomSaved)
    }

    fun consumeRoomSaved(roomId: String) = _uiState.update { it.copy(savedRooms = it.savedRooms - roomId) }

    fun setMuted(room: ChatRoom, muted: Boolean) = busy(room.id) { services.inbox.muteRoom(room, muted) }

    fun leave(room: ChatRoom) = busy(room.id) { services.inbox.leaveRoom(room.id) }

    fun deleteRoom(room: ChatRoom) = busy(room.id) { services.inbox.deleteRoom(room.id) }

    fun join(invitation: ChatInvitation) = busy(invitation.id) {
        services.inbox.join(invitation)
        _events.trySend(ChatEvent.Joined(invitation.room))
    }

    fun ignore(invitation: ChatInvitation) = busy(invitation.id) { services.inbox.ignore(invitation) }

    fun invite(roomId: String, user: NoteUser) = busy("$roomId:${user.id}") {
        val token = services.session.token() ?: throw MissingPermissionException()
        try {
            services.api.invite(token, roomId, user.id)
        } catch (e: IOException) {
            if (e is MissingPermissionException || e is TokenRejectedException || e.isRateLimited) throw e
            _events.trySend(ChatEvent.InviteRefused(user))
            return@busy
        }
        _events.trySend(ChatEvent.Invited(user))
        loadRoom(roomId, owned = true)
    }

    fun loadRoom(roomId: String, owned: Boolean) {
        roomLoads.remove(roomId)?.cancel()
        roomLoads[roomId] = viewModelScope.launch {
            val token = services.session.token() ?: return@launch
            updateRoomDetail(roomId) { it.copy(loading = true, failed = false) }
            try {
                val members = readMembers(token, roomId)
                val invited = if (owned) services.api.sentInvitations(token, roomId) else emptyList()
                val joined = members.mapTo(HashSet()) { it.user.id }
                updateRoomDetail(roomId) {
                    RoomDetailState(members, invited.filter { invitation -> invitation.user?.id !in joined }, loaded = true)
                }
            } catch (e: IOException) {
                updateRoomDetail(roomId) { it.copy(loading = false, failed = true) }
                if (e is TokenRejectedException) services.session.signOut()
            }
        }
    }

    private suspend fun readMembers(token: String, roomId: String): List<ChatMember> =
        services.api.members(token, roomId, untilId = null, limit = CHAT_LIST_LIMIT)

    private fun updateRoomDetail(roomId: String, transform: (RoomDetailState) -> RoomDetailState) =
        _uiState.update { state -> state.copy(rooms = state.rooms + (roomId to transform(state.rooms[roomId] ?: RoomDetailState()))) }

    private fun onChange(change: ChatChange) {
        when (change) {
            is ChatChange.RoomGone -> _events.trySend(ChatEvent.RoomLeft(change.roomId))
            ChatChange.SignedOut -> {
                conversations.clear()
                roomLoads.values.forEach { it.cancel() }
                roomLoads.clear()
                _uiState.value = ChatUiState()
            }
            is ChatChange.Incoming, is ChatChange.Deleted, is ChatChange.RoomChanged -> Unit
        }
    }

    private suspend fun searchMessages(query: String) {
        if (query.length < MIN_QUERY) {
            _uiState.update { it.copy(search = ChatSearchState(query)) }
            return
        }
        _uiState.update { it.copy(search = it.search.copy(query = query, loading = true, failed = false)) }
        delay(SEARCH_DEBOUNCE_MS)
        try {
            val token = services.session.token() ?: throw MissingPermissionException()
            val conversations = services.inbox.state.value.let { it.people + it.rooms }.map { it.key }
            val found = services.api.searchAround(token, query.take(MAX_QUERY), conversations)
            _uiState.update { it.copy(search = ChatSearchState(query, results = found.messages, incomplete = found.incomplete)) }
        } catch (e: IOException) {
            _uiState.update { it.copy(search = it.search.copy(loading = false, failed = true, results = null)) }
            if (e is TokenRejectedException) services.session.signOut()
        }
    }

    private suspend fun searchPeople(query: String) {
        val username = query.removePrefix("@")
        if (username.isEmpty()) {
            _uiState.update { it.copy(people = PeopleSearchState()) }
            return
        }
        _uiState.update { it.copy(people = it.people.copy(query = query, loading = true, failed = false)) }
        delay(SEARCH_DEBOUNCE_MS)
        try {
            val found = services.users.search(services.session.token(), username, offset = 0, limit = PEOPLE_LIMIT).map { it.user } +
                suggestions.users(services.session.token(), username.substringBefore('@'), PEOPLE_LIMIT)
            val shown = found.filter { it.host == null && it.id != inbox.value.myUserId }.distinctBy { it.id }
            _uiState.update { it.copy(people = PeopleSearchState(query, people = shown)) }
        } catch (e: IOException) {
            _uiState.update { it.copy(people = it.people.copy(loading = false, failed = true)) }
            if (e is TokenRejectedException) services.session.signOut()
        }
    }

    private fun busy(id: String, action: suspend () -> Unit) {
        if (id in _uiState.value.busy) return
        _uiState.update { it.copy(busy = it.busy + id) }
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                when {
                    e is TokenRejectedException -> services.session.signOut()
                    e is MissingPermissionException -> _events.trySend(ChatEvent.MissingPermission)
                    e.isRateLimited -> _events.trySend(ChatEvent.RateLimited)
                    else -> _events.trySend(ChatEvent.Failed)
                }
            } finally {
                _uiState.update { it.copy(busy = it.busy - id) }
            }
        }
    }

    override fun onCleared() {
        conversations.values.forEach { it.close() }
    }

    companion object {
        const val MAX_OPEN = 12
        const val MIN_QUERY = 2
        const val MAX_QUERY = 256
        const val SEARCH_DEBOUNCE_MS = 500L
        const val PEOPLE_LIMIT = 20
        const val CREATE_ROOM = "create-room"

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as ZenithApplication
                ChatViewModel(app.container.chatServices, app.container.suggestionsApi, app.container.driveApi)
            }
        }
    }
}
