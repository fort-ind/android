package com.fortind.zenith.chat

import com.fortind.zenith.composer.ComposerDraft
import com.fortind.zenith.composer.DraftStore
import com.fortind.zenith.net.ApiErrorCodes
import com.fortind.zenith.net.HttpStatusException
import com.fortind.zenith.timeline.NoteUser
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.onStart

const val ME = "me"
const val BOB = "bob"

fun chatUser(id: String, host: String? = null) =
    NoteUser(id, id, host, null, emptyList(), null, null, emptyMap(), isBot = false, isCat = false, instance = null)

fun chatMessage(
    id: String,
    from: String = BOB,
    to: String? = if (from == ME) BOB else ME,
    room: String? = null,
    at: Long = id.filter(Char::isDigit).toLongOrNull()?.times(1_000L) ?: 0L,
    text: String? = "text $id",
    isRead: Boolean? = null,
    reactions: List<ChatReaction> = emptyList(),
) = ChatMessage(
    id = id,
    createdAtMillis = at,
    fromUserId = from,
    fromUser = chatUser(from),
    toUserId = if (room == null) to else null,
    toUser = if (room == null) to?.let(::chatUser) else null,
    toRoomId = room,
    toRoom = room?.let(::chatRoom),
    text = text,
    textMfm = emptyList(),
    file = null,
    isRead = isRead,
    reactions = reactions,
)

fun chatRoom(id: String, owner: String = BOB, muted: Boolean = false, at: Long = 0L) =
    ChatRoom(id, at, owner, chatUser(owner), "Room $id", "", muted)

class HeldSearch(val query: String) {
    val reached = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
}

class FakeChatApi : ChatApi {
    @Volatile var people: List<ChatMessage> = emptyList()
    @Volatile var roomHistory: List<ChatMessage> = emptyList()
    @Volatile var owned: List<ChatRoom> = emptyList()
    @Volatile var joined: List<ChatRoom> = emptyList()
    @Volatile var waiting: List<ChatInvitation> = emptyList()
    @Volatile var timeline: List<ChatMessage> = emptyList()
    @Volatile var historyFailure: IOException? = null
    @Volatile var timelineFailure: IOException? = null
    @Volatile var sendFailure: IOException? = null
    @Volatile var reactFailure: IOException? = null
    @Volatile var inviteFailures: Set<String> = emptySet()
    @Volatile var unpackable: String? = null
    @Volatile var holdSend: CompletableDeferred<Unit>? = null
    @Volatile var holdCreate: CompletableDeferred<Unit>? = null
    @Volatile var updateFailure: IOException? = null
    @Volatile var pending: List<ChatInvitation> = emptyList()
    @Volatile var holdSearch: HeldSearch? = null
    val olderCalls = CopyOnWriteArrayList<Pair<String?, Int>>()
    val newerCalls = CopyOnWriteArrayList<String>()
    val sent = CopyOnWriteArrayList<Pair<String?, String?>>()
    val calls = CopyOnWriteArrayList<String>()
    private var nextId = 900

    override suspend fun history(token: String, rooms: Boolean, limit: Int): List<ChatMessage> {
        calls += "history:$rooms"
        historyFailure?.let { throw it }
        return if (rooms) roomHistory else people
    }

    override suspend fun older(token: String, conversation: ConversationKey, untilId: String?, limit: Int): List<ChatMessage> {
        olderCalls += untilId to limit
        timelineFailure?.let { throw it }
        val newestFirst = timeline.sortedByDescending { it.createdAtMillis }
        val page = (if (untilId == null) newestFirst else newestFirst.dropWhile { it.id != untilId }.drop(1)).take(limit)
        if (page.any { it.id == unpackable }) throw HttpStatusException(500, ApiErrorCodes.INTERNAL_ERROR)
        return page
    }

    override suspend fun newer(token: String, conversation: ConversationKey, sinceId: String, limit: Int): List<ChatMessage> {
        newerCalls += sinceId
        timelineFailure?.let { throw it }
        return timeline.sortedBy { it.createdAtMillis }.dropWhile { it.id != sinceId }.drop(1).take(limit)
    }

    override suspend fun send(token: String, conversation: ConversationKey, text: String?, fileId: String?): ChatMessage {
        sent += text to fileId
        holdSend?.await()
        sendFailure?.let { throw it }
        val id = "${nextId++}"
        return if (conversation is ConversationKey.Room) chatMessage(id, from = ME, room = conversation.roomId, text = text) else chatMessage(id, from = ME, text = text)
    }

    override suspend fun delete(token: String, messageId: String) {
        calls += "delete:$messageId"
    }

    override suspend fun react(token: String, messageId: String, reaction: String) {
        reactFailure?.let { throw it }
        calls += "react:$messageId:$reaction"
    }

    override suspend fun unreact(token: String, messageId: String, reaction: String) {
        reactFailure?.let { throw it }
        calls += "unreact:$messageId:$reaction"
    }

    override suspend fun search(token: String, query: String, within: ConversationKey?, limit: Int): List<ChatMessage> {
        calls += "search:${within?.encode()}:$limit"
        holdSearch?.takeIf { it.query == query }?.let {
            it.reached.complete(Unit)
            it.release.await()
        }
        val found = timeline
            .filter { query in it.text.orEmpty() && (within == null || it.conversation(ME) == within) }
            .sortedByDescending { it.createdAtMillis }
            .take(limit)
        if (found.any { it.id == unpackable }) throw HttpStatusException(500, ApiErrorCodes.INTERNAL_ERROR)
        return found
    }

    override suspend fun room(token: String, roomId: String): ChatRoom =
        (owned + joined).firstOrNull { it.id == roomId } ?: throw HttpStatusException(400, ApiErrorCodes.NO_SUCH_ROOM)

    override suspend fun ownedRooms(token: String): List<ChatRoom> = owned

    override suspend fun joinedRooms(token: String): List<ChatRoom> = joined

    override suspend fun createRoom(token: String, name: String, description: String): ChatRoom {
        holdCreate?.await()
        return chatRoom("new", owner = ME).copy(name = name, description = description)
    }

    override suspend fun updateRoom(token: String, roomId: String, name: String, description: String): ChatRoom {
        updateFailure?.let { throw it }
        return chatRoom(roomId, owner = ME).copy(name = name, description = description)
    }

    override suspend fun deleteRoom(token: String, roomId: String) {
        calls += "deleteRoom:$roomId"
    }

    override suspend fun joinRoom(token: String, roomId: String) {
        calls += "join:$roomId"
    }

    override suspend fun leaveRoom(token: String, roomId: String) {
        calls += "leave:$roomId"
    }

    override suspend fun muteRoom(token: String, roomId: String, mute: Boolean) {
        calls += "mute:$roomId:$mute"
    }

    override suspend fun members(token: String, roomId: String, untilId: String?, limit: Int): List<ChatMember> = emptyList()

    override suspend fun invite(token: String, roomId: String, userId: String) {
        if (userId in inviteFailures) throw HttpStatusException(500, ApiErrorCodes.INTERNAL_ERROR)
        calls += "invite:$roomId:$userId"
    }

    override suspend fun ignoreInvitation(token: String, roomId: String) {
        calls += "ignore:$roomId"
    }

    override suspend fun invitations(token: String): List<ChatInvitation> = waiting

    override suspend fun sentInvitations(token: String, roomId: String): List<ChatInvitation> = pending
}

class FakeChatStream : ChatStream {
    val inbox = MutableSharedFlow<ChatStreamEvent>(extraBufferCapacity = 16)
    val conversation = MutableSharedFlow<ChatStreamEvent>(extraBufferCapacity = 16)
    val joins = CopyOnWriteArrayList<ConversationKey>()

    override fun inbox(token: String): Flow<ChatStreamEvent> = inbox

    override fun conversation(token: String, conversation: ConversationKey): Flow<ChatStreamEvent> =
        this.conversation.onStart { joins += conversation }
}

class MemoryDraftStore : DraftStore {
    val drafts = mutableMapOf<String, ComposerDraft>()

    override suspend fun load(key: String): ComposerDraft? = drafts[key]

    override suspend fun save(key: String, draft: ComposerDraft) {
        if (draft.isBlank) drafts.remove(key) else drafts[key] = draft
    }

    override suspend fun clear(key: String) {
        drafts.remove(key)
    }

    override suspend fun adopt(userId: String) = Unit

    override suspend fun forget(userId: String) = Unit
}
