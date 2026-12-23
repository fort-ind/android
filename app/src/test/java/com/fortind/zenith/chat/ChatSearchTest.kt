package com.fortind.zenith.chat

import com.fortind.zenith.net.HttpStatusException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatSearchTest {
    private val api = FakeChatApi()
    private val conversations = listOf(ConversationKey.Person(BOB), ConversationKey.Person("amy"), ConversationKey.Room("r1"))

    @Test
    fun aHealthySearchIsOneRequest() = runTest {
        api.timeline = listOf(chatMessage("1", text = "meow"))

        val found = api.searchAround("token", "meow", conversations)

        assertEquals(listOf("1"), found.messages.map { it.id })
        assertFalse(found.incomplete)
        assertEquals(1, api.calls.size)
    }

    @Test
    fun oneUnreadableMessageOnlyCostsItsOwnConversation() = runTest {
        api.timeline = listOf(
            chatMessage("1", from = "amy", text = "meow"),
            chatMessage("2", text = "meow"),
            chatMessage("3", text = "meow"),
            chatMessage("4", from = "amy", text = "meow"),
            chatMessage("5", room = "r1", text = "meow"),
        )
        api.unpackable = "2"

        val found = api.searchAround("token", "meow", conversations)

        assertEquals(listOf("5", "4", "3", "1"), found.messages.map { it.id })
        assertTrue(found.incomplete)
    }

    @Test
    fun aConversationWhoseNewestMatchIsUnreadableIsLeftOut() = runTest {
        api.timeline = listOf(chatMessage("1", from = "amy", text = "meow"), chatMessage("2", text = "meow"))
        api.unpackable = "2"

        val found = api.searchAround("token", "meow", conversations)

        assertEquals(listOf("1"), found.messages.map { it.id })
        assertTrue(found.incomplete)
    }

    @Test
    fun withoutConversationsTheFailureIsShown() {
        api.timeline = listOf(chatMessage("2", text = "meow"))
        api.unpackable = "2"

        assertThrows(HttpStatusException::class.java) { runTest { api.searchAround("token", "meow", emptyList()) } }
    }
}
