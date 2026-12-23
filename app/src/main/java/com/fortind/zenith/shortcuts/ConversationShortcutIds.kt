package com.fortind.zenith.shortcuts

import com.fortind.zenith.chat.ConversationKey

object ConversationShortcutIds {
    const val RANK = 100
    private const val PERSON_PREFIX = "person:"
    private const val CHAT_PREFIX = "chat:"

    fun forPerson(userId: String): String = PERSON_PREFIX + userId

    fun forChat(key: ConversationKey): String = CHAT_PREFIX + key.encode()

    fun chatKey(id: String?): ConversationKey? =
        id?.takeIf { it.startsWith(CHAT_PREFIX) }?.removePrefix(CHAT_PREFIX)?.let(ConversationKey::decode)

    fun isConversation(id: String): Boolean = id.startsWith(PERSON_PREFIX) || id.startsWith(CHAT_PREFIX)
}
