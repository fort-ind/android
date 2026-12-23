package com.fortind.zenith.shortcuts

import com.fortind.zenith.chat.ConversationKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationShortcutIdsTest {
    @Test
    fun aSharedShortcutIdLeadsBackToItsConversation() {
        listOf(ConversationKey.Person("bob"), ConversationKey.Room("r1")).forEach { key ->
            val id = ConversationShortcutIds.forChat(key)
            assertTrue(ConversationShortcutIds.isConversation(id))
            assertEquals(key, ConversationShortcutIds.chatKey(id))
        }
    }

    @Test
    fun otherShortcutsAreNotConversations() {
        assertNull(ConversationShortcutIds.chatKey(null))
        assertNull(ConversationShortcutIds.chatKey(ConversationShortcutIds.forPerson("bob")))
        assertNull(ConversationShortcutIds.chatKey("chat:../x"))
    }
}
