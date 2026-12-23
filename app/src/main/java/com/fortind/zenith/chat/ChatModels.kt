package com.fortind.zenith.chat

import com.fortind.zenith.mfm.MfmNode
import com.fortind.zenith.mfm.MfmParser
import com.fortind.zenith.net.objects
import com.fortind.zenith.net.optStringOrNull
import com.fortind.zenith.net.parseTimestamp
import com.fortind.zenith.timeline.NoteFile
import com.fortind.zenith.timeline.NoteUser
import com.fortind.zenith.timeline.Reactions
import com.fortind.zenith.timeline.parseNoteFile
import com.fortind.zenith.timeline.parseNoteUser
import org.json.JSONArray
import org.json.JSONObject

enum class ChatScope(val apiName: String) {
    Everyone("everyone"),
    Followers("followers"),
    Following("following"),
    Mutual("mutual"),
    None("none");

    companion object {
        fun fromApiName(name: String?): ChatScope = entries.firstOrNull { it.apiName == name } ?: Everyone
    }
}

sealed interface ConversationKey {
    fun encode(): String

    data class Person(val userId: String) : ConversationKey {
        override fun encode() = userId
    }

    data class Room(val roomId: String) : ConversationKey {
        override fun encode() = "$ROOM_PREFIX$roomId"
    }

    companion object {
        private const val ROOM_PREFIX = "room:"
        private val Id = Regex("[A-Za-z0-9]{1,64}")

        fun decode(encoded: String): ConversationKey? {
            val id = encoded.removePrefix(ROOM_PREFIX).takeIf(Id::matches) ?: return null
            return if (encoded.startsWith(ROOM_PREFIX)) Room(id) else Person(id)
        }
    }
}

data class ChatReaction(val reaction: String, val user: NoteUser?) {
    fun sameAs(other: ChatReaction): Boolean =
        Reactions.sameReaction(reaction, other.reaction) && user?.id == other.user?.id
}

data class ChatRoom(
    val id: String,
    val createdAtMillis: Long,
    val ownerId: String,
    val owner: NoteUser?,
    val name: String,
    val description: String,
    val isMuted: Boolean,
)

data class ChatMessage(
    val id: String,
    val createdAtMillis: Long,
    val fromUserId: String,
    val fromUser: NoteUser?,
    val toUserId: String?,
    val toUser: NoteUser?,
    val toRoomId: String?,
    val toRoom: ChatRoom?,
    val text: String?,
    val textMfm: List<MfmNode>,
    val file: NoteFile?,
    val isRead: Boolean?,
    val reactions: List<ChatReaction>,
) {
    fun conversation(myUserId: String): ConversationKey? = when {
        toRoomId != null -> ConversationKey.Room(toRoomId)
        fromUserId == myUserId -> toUserId?.let(ConversationKey::Person)
        else -> ConversationKey.Person(fromUserId)
    }

    fun otherUser(myUserId: String): NoteUser? = if (fromUserId == myUserId) toUser else fromUser
}

data class ChatInvitation(val id: String, val createdAtMillis: Long, val user: NoteUser?, val room: ChatRoom)

data class ChatMember(val pagingId: String, val user: NoteUser)

fun parseChatRoom(json: JSONObject): ChatRoom? {
    val id = json.optStringOrNull("id") ?: return null
    return ChatRoom(
        id = id,
        createdAtMillis = parseTimestamp(json.optStringOrNull("createdAt")),
        ownerId = json.optStringOrNull("ownerId") ?: json.optJSONObject("owner")?.optStringOrNull("id") ?: return null,
        owner = json.optJSONObject("owner")?.let(::parseNoteUser),
        name = json.optStringOrNull("name").orEmpty(),
        description = json.optStringOrNull("description").orEmpty(),
        isMuted = json.optBoolean("isMuted"),
    )
}

fun parseChatMessage(json: JSONObject): ChatMessage? {
    val id = json.optStringOrNull("id") ?: return null
    val fromUser = json.optJSONObject("fromUser")?.let(::parseNoteUser)
    val toRoom = json.optJSONObject("toRoom")?.let(::parseChatRoom)
    val toUser = json.optJSONObject("toUser")?.let(::parseNoteUser)
    val text = json.optStringOrNull("text")
    return ChatMessage(
        id = id,
        createdAtMillis = parseTimestamp(json.optStringOrNull("createdAt")),
        fromUserId = json.optStringOrNull("fromUserId") ?: fromUser?.id ?: return null,
        fromUser = fromUser,
        toUserId = json.optStringOrNull("toUserId") ?: toUser?.id,
        toUser = toUser,
        toRoomId = json.optStringOrNull("toRoomId") ?: toRoom?.id,
        toRoom = toRoom,
        text = text,
        textMfm = text?.let(MfmParser::parse).orEmpty(),
        file = json.optJSONObject("file")?.let(::parseNoteFile),
        isRead = if (json.isNull("isRead")) null else json.optBoolean("isRead"),
        reactions = json.optJSONArray("reactions")?.objects().orEmpty().mapNotNull(::parseChatReaction),
    )
}

fun parseChatReaction(json: JSONObject): ChatReaction? {
    val reaction = json.optStringOrNull("reaction") ?: return null
    return ChatReaction(reaction, json.optJSONObject("user")?.let(::parseNoteUser))
}

fun parseChatMessages(array: JSONArray): List<ChatMessage> = array.objects().mapNotNull(::parseChatMessage)

fun parseChatInvitation(json: JSONObject): ChatInvitation? {
    val id = json.optStringOrNull("id") ?: return null
    val room = json.optJSONObject("room")?.let(::parseChatRoom) ?: return null
    return ChatInvitation(id, parseTimestamp(json.optStringOrNull("createdAt")), json.optJSONObject("user")?.let(::parseNoteUser), room)
}

fun parseChatMember(json: JSONObject): ChatMember? {
    val id = json.optStringOrNull("id") ?: return null
    return json.optJSONObject("user")?.let(::parseNoteUser)?.let { ChatMember(id, it) }
}
