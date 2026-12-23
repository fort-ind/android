package com.fortind.zenith.chat

import com.fortind.zenith.net.ApiErrorCodes
import com.fortind.zenith.net.FortHttp
import com.fortind.zenith.net.HttpStatusException
import com.fortind.zenith.net.objects
import com.fortind.zenith.net.translatingAuthErrors
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

interface ChatApi {
    suspend fun history(token: String, rooms: Boolean, limit: Int): List<ChatMessage>

    suspend fun older(token: String, conversation: ConversationKey, untilId: String?, limit: Int): List<ChatMessage>

    suspend fun newer(token: String, conversation: ConversationKey, sinceId: String, limit: Int): List<ChatMessage>

    suspend fun send(token: String, conversation: ConversationKey, text: String?, fileId: String?): ChatMessage

    suspend fun delete(token: String, messageId: String)

    suspend fun react(token: String, messageId: String, reaction: String)

    suspend fun unreact(token: String, messageId: String, reaction: String)

    suspend fun search(token: String, query: String, within: ConversationKey?, limit: Int): List<ChatMessage>

    suspend fun room(token: String, roomId: String): ChatRoom

    suspend fun ownedRooms(token: String): List<ChatRoom>

    suspend fun joinedRooms(token: String): List<ChatRoom>

    suspend fun createRoom(token: String, name: String, description: String): ChatRoom

    suspend fun updateRoom(token: String, roomId: String, name: String, description: String): ChatRoom

    suspend fun deleteRoom(token: String, roomId: String)

    suspend fun joinRoom(token: String, roomId: String)

    suspend fun leaveRoom(token: String, roomId: String)

    suspend fun muteRoom(token: String, roomId: String, mute: Boolean)

    suspend fun members(token: String, roomId: String, untilId: String?, limit: Int): List<ChatMember>

    suspend fun invite(token: String, roomId: String, userId: String)

    suspend fun ignoreInvitation(token: String, roomId: String)

    suspend fun invitations(token: String): List<ChatInvitation>

    suspend fun sentInvitations(token: String, roomId: String): List<ChatInvitation>
}

const val CHAT_LIST_LIMIT = 100

class HttpChatApi(private val http: FortHttp) : ChatApi {

    override suspend fun history(token: String, rooms: Boolean, limit: Int): List<ChatMessage> =
        messages("/api/chat/history", request(token).put("room", rooms).put("limit", limit))

    override suspend fun older(token: String, conversation: ConversationKey, untilId: String?, limit: Int): List<ChatMessage> {
        val body = timelineRequest(token, conversation, limit)
        untilId?.let { body.put("untilId", it) }
        return messages(conversation.timelinePath, body)
    }

    override suspend fun newer(token: String, conversation: ConversationKey, sinceId: String, limit: Int): List<ChatMessage> =
        messages(conversation.timelinePath, timelineRequest(token, conversation, limit).put("sinceId", sinceId))

    override suspend fun send(token: String, conversation: ConversationKey, text: String?, fileId: String?): ChatMessage {
        val body = request(token)
        text?.let { body.put("text", it) }
        fileId?.let { body.put("fileId", it) }
        val json = when (conversation) {
            is ConversationKey.Person -> translatingAuthErrors {
                http.postJson("/api/chat/messages/create-to-user", body.put("toUserId", conversation.userId))
            }
            is ConversationKey.Room -> translatingAuthErrors {
                http.postJson("/api/chat/messages/create-to-room", body.put("toRoomId", conversation.roomId))
            }
        }
        return withContext(Dispatchers.Default) { parseChatMessage(json) } ?: throw IOException("Malformed chat message")
    }

    override suspend fun delete(token: String, messageId: String) =
        discarding("/api/chat/messages/delete", request(token).put("messageId", messageId), done = ApiErrorCodes.NO_SUCH_MESSAGE)

    override suspend fun react(token: String, messageId: String, reaction: String) =
        discarding("/api/chat/messages/react", request(token).put("messageId", messageId).put("reaction", reaction))

    override suspend fun unreact(token: String, messageId: String, reaction: String) =
        discarding("/api/chat/messages/unreact", request(token).put("messageId", messageId).put("reaction", reaction))

    override suspend fun search(token: String, query: String, within: ConversationKey?, limit: Int): List<ChatMessage> {
        val body = request(token).put("query", query).put("limit", limit)
        when (within) {
            null -> Unit
            is ConversationKey.Person -> body.put("userId", within.userId)
            is ConversationKey.Room -> body.put("roomId", within.roomId)
        }
        return messages("/api/chat/messages/search", body)
    }

    override suspend fun room(token: String, roomId: String): ChatRoom = parseRoom("/api/chat/rooms/show", roomRequest(token, roomId))

    override suspend fun ownedRooms(token: String): List<ChatRoom> =
        array("/api/chat/rooms/owned", listRequest(token)) { it.objects().mapNotNull(::parseChatRoom) }

    override suspend fun joinedRooms(token: String): List<ChatRoom> = array("/api/chat/rooms/joining", listRequest(token)) { rows ->
        rows.objects().mapNotNull { row -> row.optJSONObject("room")?.let(::parseChatRoom) }
    }

    override suspend fun createRoom(token: String, name: String, description: String): ChatRoom =
        parseRoom("/api/chat/rooms/create", request(token).put("name", name).put("description", description))

    override suspend fun updateRoom(token: String, roomId: String, name: String, description: String): ChatRoom =
        parseRoom("/api/chat/rooms/update", roomRequest(token, roomId).put("name", name).put("description", description))

    override suspend fun deleteRoom(token: String, roomId: String) =
        discarding("/api/chat/rooms/delete", roomRequest(token, roomId), done = ApiErrorCodes.NO_SUCH_ROOM)

    override suspend fun joinRoom(token: String, roomId: String) = discarding("/api/chat/rooms/join", roomRequest(token, roomId))

    override suspend fun leaveRoom(token: String, roomId: String) =
        discarding("/api/chat/rooms/leave", roomRequest(token, roomId), done = ApiErrorCodes.NO_SUCH_ROOM)

    override suspend fun muteRoom(token: String, roomId: String, mute: Boolean) =
        discarding("/api/chat/rooms/mute", roomRequest(token, roomId).put("mute", mute))

    override suspend fun members(token: String, roomId: String, untilId: String?, limit: Int): List<ChatMember> {
        val body = roomRequest(token, roomId).put("limit", limit)
        untilId?.let { body.put("untilId", it) }
        return array("/api/chat/rooms/members", body) { it.objects().mapNotNull(::parseChatMember) }
    }

    override suspend fun invite(token: String, roomId: String, userId: String) =
        discarding("/api/chat/rooms/invitations/create", roomRequest(token, roomId).put("userId", userId))

    override suspend fun ignoreInvitation(token: String, roomId: String) =
        discarding("/api/chat/rooms/invitations/ignore", roomRequest(token, roomId))

    override suspend fun invitations(token: String): List<ChatInvitation> =
        array("/api/chat/rooms/invitations/inbox", listRequest(token)) { it.objects().mapNotNull(::parseChatInvitation) }

    override suspend fun sentInvitations(token: String, roomId: String): List<ChatInvitation> =
        array("/api/chat/rooms/invitations/outbox", roomRequest(token, roomId).put("limit", CHAT_LIST_LIMIT)) {
            it.objects().mapNotNull(::parseChatInvitation)
        }

    private val ConversationKey.timelinePath: String
        get() = when (this) {
            is ConversationKey.Person -> "/api/chat/messages/user-timeline"
            is ConversationKey.Room -> "/api/chat/messages/room-timeline"
        }

    private fun timelineRequest(token: String, conversation: ConversationKey, limit: Int): JSONObject {
        val body = request(token).put("limit", limit)
        return when (conversation) {
            is ConversationKey.Person -> body.put("userId", conversation.userId)
            is ConversationKey.Room -> body.put("roomId", conversation.roomId)
        }
    }

    private fun request(token: String): JSONObject = JSONObject().put("i", token)

    private fun listRequest(token: String): JSONObject = request(token).put("limit", CHAT_LIST_LIMIT)

    private fun roomRequest(token: String, roomId: String): JSONObject = request(token).put("roomId", roomId)

    private suspend fun messages(path: String, body: JSONObject): List<ChatMessage> = array(path, body, ::parseChatMessages)

    private suspend fun <T> array(path: String, body: JSONObject, parse: (JSONArray) -> T): T {
        val rows = translatingAuthErrors { http.postJsonArray(path, body) }
        return withContext(Dispatchers.Default) { parse(rows) }
    }

    private suspend fun parseRoom(path: String, body: JSONObject): ChatRoom {
        val json = translatingAuthErrors { http.postJson(path, body) }
        return parseChatRoom(json) ?: throw IOException("Malformed chat room")
    }

    private suspend fun discarding(path: String, body: JSONObject, done: String? = null) = translatingAuthErrors {
        try {
            http.postDiscardingResponse(path, body)
        } catch (e: HttpStatusException) {
            if (done == null || e.apiErrorCode != done) throw e
        }
    }
}

data class ChatPage(val messages: List<ChatMessage>, val olderUnavailable: Boolean)

suspend fun ChatApi.readOlder(token: String, conversation: ConversationKey, untilId: String?, limit: Int): ChatPage {
    val failure = try {
        return ChatPage(older(token, conversation, untilId, limit), olderUnavailable = false)
    } catch (e: HttpStatusException) {
        if (!e.isUnpackablePage) throw e
        e
    }
    var works = 0
    var fails = limit
    var best = emptyList<ChatMessage>()
    while (fails - works > 1) {
        val attempt = (works + fails) / 2
        try {
            best = older(token, conversation, untilId, attempt)
            works = attempt
        } catch (e: HttpStatusException) {
            if (!e.isUnpackablePage) throw e
            fails = attempt
        }
    }
    if (works == 0 && untilId == null) throw failure
    return ChatPage(best, olderUnavailable = true)
}

private val HttpStatusException.isUnpackablePage: Boolean
    get() = code == 500 && apiErrorCode == ApiErrorCodes.INTERNAL_ERROR
