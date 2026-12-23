package com.fortind.zenith.chat

import com.fortind.zenith.auth.ChatAvailability
import com.fortind.zenith.net.ApiErrorCodes
import com.fortind.zenith.net.HttpStatusException
import com.fortind.zenith.people.UserDetail
import java.io.IOException
import java.util.TimeZone
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatRulesTest {
    private val utc = TimeZone.getTimeZone("UTC")
    private val minute = 60_000L
    private val day = 24 * 60 * minute

    @Test
    fun conversationKeysRoundTripAndRejectUnsafeIds() {
        listOf(ConversationKey.Person("abc1"), ConversationKey.Room("abc1")).forEach { assertEquals(it, ConversationKey.decode(it.encode())) }
        assertNull(ConversationKey.decode("room:"))
        assertNull(ConversationKey.decode("../x"))
    }

    @Test
    fun aLiteOneToOneMessageParsesWithoutUsers() {
        val json = """{"id":"m1","createdAt":"2026-12-23T10:00:00.000Z","fromUserId":"bob","toUserId":"me","text":null,
            "fileId":"f","file":{"id":"f","type":"image/png","url":"https://e.x/a.png"},"reactions":[{"reaction":"👍"}]}"""
        val message = parseChatMessage(JSONObject(json))!!

        assertEquals(ConversationKey.Person("bob"), message.conversation("me"))
        assertEquals(ConversationKey.Person("me"), message.copy(fromUserId = "x", toUserId = "me").conversation("x"))
        assertNull(message.text)
        assertNull(message.isRead)
        assertEquals("f", message.file?.id)
        assertEquals("👍", message.reactions.single().reaction)
    }

    @Test
    fun rowsRunNewestFirstWithDayDividersAndGroups() {
        val messages = listOf(
            chatMessage("a", at = day - minute),
            chatMessage("b", at = day + minute),
            chatMessage("c", at = day + 2 * minute),
            chatMessage("d", from = ME, at = day + 3 * minute),
            chatMessage("e", from = ME, at = day + 9 * minute),
        )
        val rows = chatRows(messages, emptyList(), ME, zone = utc)

        assertEquals(listOf("e", "d", "c", "b", "day:$day", "a", "day:0"), rows.map { it.key })
        val bubbles = rows.filterIsInstance<ChatRow.Bubble>().associateBy { it.key }
        assertTrue(bubbles.getValue("b").startsGroup && !bubbles.getValue("b").endsGroup)
        assertTrue(bubbles.getValue("c").endsGroup && !bubbles.getValue("c").startsGroup)
        assertTrue(bubbles.getValue("d").endsGroup && bubbles.getValue("e").startsGroup)
        assertTrue(bubbles.getValue("d").mine)
    }

    @Test
    fun aDeliveredMessageKeepsTheKeyItHadWhileSending() {
        val waiting = chatRows(emptyList(), listOf(OutgoingMessage("local-1", 5L, "hi", null)), ME, zone = utc)
        val sent = chatRows(listOf(chatMessage("9", from = ME)), emptyList(), ME, mapOf("9" to "local-1"), utc)

        assertEquals(waiting.first().key, sent.first().key)
    }

    @Test
    fun reactionsAreASetPerPersonInRoomsAndPerEmojiInOneToOne() {
        val direct = chatMessage("1").withReaction(ChatReaction("👍", null), added = true).withReaction(ChatReaction("👍", null), added = true)
        assertEquals(1, direct.reactions.size)
        assertTrue(direct.reactionChips(ME).single().mine)
        assertFalse(chatMessage("2", from = ME, reactions = listOf(ChatReaction("👍", null))).reactionChips(ME).single().mine)

        val room = chatMessage("3", room = "r")
            .withReaction(ChatReaction("👍", chatUser(BOB)), added = true)
            .withReaction(ChatReaction("👍", chatUser(ME)), added = true)
        assertEquals(2, room.reactionChips(ME).single().count)
        assertTrue(room.reactionChips(ME).single().mine)
        assertFalse(room.withReaction(ChatReaction("👍", chatUser(ME)), added = false).reactionChips(ME).single().mine)
    }

    @Test
    fun theirChatScopeIsCheckedUnlessTheyWroteFirst() {
        fun block(scope: ChatScope, following: Boolean, followed: Boolean, wrote: Boolean = false) = sendBlock(
            ChatAvailability.Available,
            canWrite = true,
            person = UserDetail(chatUser(BOB), chatScope = scope, isFollowing = following, isFollowed = followed),
            theyWroteBefore = wrote,
        )

        assertNull(block(ChatScope.Everyone, following = false, followed = false))
        assertNull(block(ChatScope.Followers, following = true, followed = false))
        assertEquals(SendBlock.FollowersOnly, block(ChatScope.Followers, following = false, followed = true))
        assertNull(block(ChatScope.Following, following = false, followed = true))
        assertEquals(SendBlock.FollowingOnly, block(ChatScope.Following, following = true, followed = false))
        assertEquals(SendBlock.MutualsOnly, block(ChatScope.Mutual, following = true, followed = false))
        assertEquals(SendBlock.NoOne, block(ChatScope.None, following = true, followed = true))
        assertNull(block(ChatScope.None, following = false, followed = false, wrote = true))
    }

    @Test
    fun onlyLocalPeopleWhoCanChatGetTheMessageButton() {
        val bob = UserDetail(chatUser(BOB))
        assertTrue(canStartChat(bob, ME, ChatAvailability.Available))
        assertFalse(canStartChat(bob, BOB, ChatAvailability.Available))
        assertFalse(canStartChat(bob, null, ChatAvailability.Available))
        assertFalse(canStartChat(bob.copy(user = chatUser(BOB, host = "a.b")), ME, ChatAvailability.Available))
        assertFalse(canStartChat(bob.copy(canChat = false), ME, ChatAvailability.Available))
        assertFalse(canStartChat(bob, ME, ChatAvailability.ReadOnly))
    }

    @Test
    fun aPlainServerErrorOnSendingIsReadAsARefusal() {
        assertEquals(SendFailure.Refused, HttpStatusException(500, ApiErrorCodes.INTERNAL_ERROR).toSendFailure())
        assertEquals(SendFailure.Offline, HttpStatusException(502).toSendFailure())
        assertEquals(SendFailure.Offline, IOException().toSendFailure())
        assertEquals(SendFailure.RateLimited, HttpStatusException(429).toSendFailure())
        assertEquals(SendFailure.Blocked, HttpStatusException(400, ApiErrorCodes.YOU_HAVE_BEEN_BLOCKED).toSendFailure())
    }

    @Test
    fun aPageTheServerCannotPackIsNarrowedToWhatItCan() = runTest {
        val api = FakeChatApi()
        api.timeline = (1..40).map { chatMessage("$it") }
        api.unpackable = "30"

        val page = api.readOlder("t", ConversationKey.Room("r"), untilId = null, limit = 30)

        assertTrue(page.olderUnavailable)
        assertEquals((31..40).map { "$it" }.toSet(), page.messages.map { it.id }.toSet())
        assertTrue(api.olderCalls.size <= 6)
    }

    @Test
    fun aPageThatFailsForAnotherReasonIsNotRetried() = runTest {
        val api = FakeChatApi()
        api.timelineFailure = HttpStatusException(502)

        val failure = runCatching { api.readOlder("t", ConversationKey.Room("r"), null, 30) }.exceptionOrNull()

        assertEquals(502, (failure as HttpStatusException).code)
        assertEquals(1, api.olderCalls.size)
    }

    @Test
    fun silentRoomsAreListedBelowRoomsWithMessages() {
        val history = conversationsOf(listOf(chatMessage("5", room = "r1")), ME)
        val rows = roomConversations(history, listOf(chatRoom("r1", muted = true), chatRoom("r2", at = 1_000L), chatRoom("r2", at = 1_000L)))

        assertEquals(listOf("room:r1", "room:r2"), rows.map { it.key.encode() })
        assertTrue(rows.first().room!!.isMuted)
    }
}
