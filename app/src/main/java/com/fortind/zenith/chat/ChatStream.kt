package com.fortind.zenith.chat

import com.fortind.zenith.net.ChannelEvent
import com.fortind.zenith.net.MisskeyStreaming
import com.fortind.zenith.net.optStringOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapNotNull
import org.json.JSONObject

sealed interface ChatStreamEvent {
    data object Connected : ChatStreamEvent

    data class Posted(val message: ChatMessage) : ChatStreamEvent

    data class Deleted(val messageId: String) : ChatStreamEvent

    data class Reacted(val messageId: String, val reaction: ChatReaction, val added: Boolean) : ChatStreamEvent

    data object Invited : ChatStreamEvent
}

interface ChatStream {
    fun inbox(token: String): Flow<ChatStreamEvent>

    fun conversation(token: String, conversation: ConversationKey): Flow<ChatStreamEvent>
}

const val INVITATION_NOTIFICATION = "chatRoomInvitationReceived"

fun parseInboxEvent(event: ChannelEvent): ChatStreamEvent? = when (event) {
    ChannelEvent.Connected -> ChatStreamEvent.Connected
    is ChannelEvent.Message -> when (event.type) {
        "newChatMessage" -> event.body?.let(::parseChatMessage)?.let(ChatStreamEvent::Posted)
        "notification" -> ChatStreamEvent.Invited.takeIf { event.body?.optStringOrNull("type") == INVITATION_NOTIFICATION }
        else -> null
    }
}

fun parseConversationEvent(event: ChannelEvent): ChatStreamEvent? = when (event) {
    ChannelEvent.Connected -> ChatStreamEvent.Connected
    is ChannelEvent.Message -> when (event.type) {
        "message" -> event.body?.let(::parseChatMessage)?.let(ChatStreamEvent::Posted)
        "deleted" -> event.text?.takeIf(String::isNotEmpty)?.let(ChatStreamEvent::Deleted)
        "react" -> event.body?.let { reactionEvent(it, added = true) }
        "unreact" -> event.body?.let { reactionEvent(it, added = false) }
        else -> null
    }
}

private fun reactionEvent(body: JSONObject, added: Boolean): ChatStreamEvent? {
    val messageId = body.optStringOrNull("messageId") ?: return null
    return parseChatReaction(body)?.let { ChatStreamEvent.Reacted(messageId, it, added) }
}

class StreamingChatStream(private val streaming: MisskeyStreaming) : ChatStream {
    override fun inbox(token: String): Flow<ChatStreamEvent> =
        streaming.connection(token).main.mapNotNull(::parseInboxEvent).flowOn(Dispatchers.Default)

    override fun conversation(token: String, conversation: ConversationKey): Flow<ChatStreamEvent> {
        val (channel, params) = when (conversation) {
            is ConversationKey.Person -> "chatUser" to JSONObject().put("otherId", conversation.userId)
            is ConversationKey.Room -> "chatRoom" to JSONObject().put("roomId", conversation.roomId)
        }
        return streaming.connection(token).channel(channel, params).mapNotNull(::parseConversationEvent).flowOn(Dispatchers.Default)
    }
}
