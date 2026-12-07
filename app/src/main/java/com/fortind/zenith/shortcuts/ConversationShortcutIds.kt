package com.fortind.zenith.shortcuts

object ConversationShortcutIds {
    const val RANK = 100
    private const val PREFIX = "person:"

    fun forPerson(userId: String): String = PREFIX + userId

    fun isConversation(id: String): Boolean = id.startsWith(PREFIX)
}
