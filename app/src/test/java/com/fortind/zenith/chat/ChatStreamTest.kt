package com.fortind.zenith.chat

import com.fortind.zenith.net.ChannelEvent
import com.fortind.zenith.net.StreamFrame
import com.fortind.zenith.net.parseStreamFrame
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatStreamTest {
    private fun event(type: String, body: String): ChatStreamEvent? {
        val frame = parseStreamFrame("""{"type":"channel","body":{"id":"c1","type":"$type","body":$body}}""") as StreamFrame.Channel
        return parseConversationEvent(ChannelEvent.Message(frame.type, frame.body, frame.text))
    }

    @Test
    fun aDeletedMessageArrivesAsABareId() {
        assertEquals(ChatStreamEvent.Deleted("m1"), event("deleted", "\"m1\""))
        assertNull(event("deleted", "{}"))
    }

    @Test
    fun reactionsCarryTheirSenderOnlyInRooms() {
        val direct = event("react", """{"messageId":"m1","reaction":"👍"}""") as ChatStreamEvent.Reacted
        assertNull(direct.reaction.user)
        val room = event("unreact", """{"messageId":"m1","reaction":":a:","user":{"id":"u","username":"u"}}""") as ChatStreamEvent.Reacted
        assertEquals("u", room.reaction.user?.id)
        assertEquals(false, room.added)
    }

    @Test
    fun theMainChannelBringsMessagesAndInvitations() {
        val message = JSONObject("""{"id":"m1","fromUserId":"bob","toUserId":"me","text":"hi"}""")
        assertEquals("m1", (parseInboxEvent(ChannelEvent.Message("newChatMessage", message)) as ChatStreamEvent.Posted).message.id)
        assertEquals(ChatStreamEvent.Invited, parseInboxEvent(ChannelEvent.Message("notification", JSONObject("""{"type":"chatRoomInvitationReceived"}"""))))
        assertNull(parseInboxEvent(ChannelEvent.Message("notification", JSONObject("""{"type":"follow"}"""))))
    }
}
