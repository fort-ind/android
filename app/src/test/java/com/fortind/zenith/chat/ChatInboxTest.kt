package com.fortind.zenith.chat

import com.fortind.zenith.auth.FortInstance
import com.fortind.zenith.auth.InMemoryScopeStampStore
import com.fortind.zenith.auth.ScopeStamp
import com.fortind.zenith.auth.UserSessionService
import com.fortind.zenith.net.MissingPermissionException
import com.fortind.zenith.notifications.FakeTokenStore
import com.fortind.zenith.notifications.FakeUserApi
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatInboxTest {
    private val api = FakeChatApi()
    private val stream = FakeChatStream()
    private val read = mutableListOf<ConversationKey>()
    private val gone = mutableListOf<ConversationKey>()
    private val bob = ConversationKey.Person(BOB)

    private suspend fun TestScope.inbox(granted: Boolean = true): ChatInbox {
        val session = UserSessionService(
            FakeTokenStore("token"),
            FakeUserApi(),
            InMemoryScopeStampStore(ScopeStamp(granted = if (granted) FortInstance.SCOPES.toSet() else setOf("read:account"))),
        )
        session.restore()
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val inbox = ChatInbox(session, api, stream, scope, onRead = { read += it }, onRoomGone = { gone += it })
        scope.launch { inbox.watch() }
        return inbox
    }

    @Test
    fun unreadCountsConversationsAndWaitingInvitations() = runTest {
        api.people = listOf(chatMessage("3", isRead = false), chatMessage("2", from = ME, isRead = false).copy(toUserId = "amy", toUser = chatUser("amy")))
        api.roomHistory = listOf(chatMessage("4", room = "r1", isRead = false))
        api.waiting = listOf(ChatInvitation("i", 0L, chatUser(ME), chatRoom("r9")))

        val state = inbox().state.value

        assertEquals(ChatAccess.Ready, state.access)
        assertEquals(1, state.unreadPeople)
        assertEquals(2, state.unreadRooms)
        assertEquals(3, state.unreadCount)
    }

    @Test
    fun nothingIsRequestedWithoutTheScope() = runTest {
        val inbox = inbox(granted = false)

        assertEquals(ChatAccess.NeedsPermission, inbox.state.value.access)
        assertTrue(api.calls.isEmpty())
    }

    @Test
    fun leavingOrDeletingARoomReportsItGone() = runTest {
        api.roomHistory = listOf(chatMessage("4", room = "r1"), chatMessage("5", room = "r2"))
        val inbox = inbox()

        inbox.leaveRoom("r1")
        inbox.deleteRoom("r2")

        assertEquals(listOf<ConversationKey>(ConversationKey.Room("r1"), ConversationKey.Room("r2")), gone)
        assertTrue(inbox.state.value.rooms.isEmpty())
    }

    @Test
    fun aRefusedPermissionAsksToSignInAgain() = runTest {
        api.historyFailure = MissingPermissionException()

        assertEquals(ChatAccess.NeedsPermission, inbox().state.value.access)
    }

    @Test
    fun aFailedLoadKeepsTheListAndCanBeRetried() = runTest {
        api.historyFailure = IOException("offline")
        val inbox = inbox()
        assertTrue(inbox.state.value.failed)

        api.historyFailure = null
        api.people = listOf(chatMessage("1"))
        inbox.refresh()

        assertFalse(inbox.state.value.failed)
        assertEquals(1, inbox.state.value.people.size)
    }

    @Test
    fun aFailedFirstLoadIsRepeatedWhenTheConnectionReturns() = runTest {
        api.historyFailure = IOException("offline")
        val inbox = inbox()
        assertTrue(inbox.state.value.failed)

        api.historyFailure = null
        api.people = listOf(chatMessage("1"))
        stream.inbox.emit(ChatStreamEvent.Connected)

        assertFalse(inbox.state.value.failed)
        assertEquals(1, inbox.state.value.people.size)
    }

    @Test
    fun anIncomingMessageMovesItsConversationUpAndMarksItUnread() = runTest {
        api.people = listOf(chatMessage("5", from = "amy"), chatMessage("4"))
        val inbox = inbox()

        stream.inbox.emit(ChatStreamEvent.Posted(chatMessage("6")))

        assertEquals(bob, inbox.state.value.people.first().key)
        assertTrue(inbox.state.value.people.first().unread)
        inbox.markRead(bob)
        assertEquals(0, inbox.state.value.unreadCount)
        assertEquals(listOf<ConversationKey>(bob), read)
    }

    @Test
    fun anOpenConversationAndAMutedRoomNeverGoUnread() = runTest {
        api.joined = listOf(chatRoom("r1", muted = true))
        val inbox = inbox()
        inbox.setActive(bob, true)

        stream.inbox.emit(ChatStreamEvent.Posted(chatMessage("6")))
        stream.inbox.emit(ChatStreamEvent.Posted(chatMessage("7", room = "r1")))
        assertEquals(0, inbox.state.value.unreadCount)

        inbox.setActive(bob, false)
        stream.inbox.emit(ChatStreamEvent.Posted(chatMessage("8")))
        assertEquals(1, inbox.state.value.unreadCount)
    }

    @Test
    fun theSameMessageFromBothChannelsDoesNotMarkAReadChatUnreadAgain() = runTest {
        val inbox = inbox()
        inbox.offer(chatMessage("6"))
        inbox.markRead(bob)

        inbox.offer(chatMessage("6"))

        assertEquals(0, inbox.state.value.unreadCount)
    }

    @Test
    fun creatingARoomReportsWhoCouldNotBeInvited() = runTest {
        val inbox = inbox()
        api.inviteFailures = setOf("amy")

        val created = inbox.createRoom("Club", "", listOf(chatUser(BOB), chatUser("amy")))

        assertEquals(listOf("amy"), created.notInvited.map { it.id })
        assertEquals("Club", inbox.state.value.room("new")?.name)
    }

    @Test
    fun joiningMovesTheInvitationIntoTheRooms() = runTest {
        val invitation = ChatInvitation("i", 0L, chatUser(ME), chatRoom("r9"))
        api.waiting = listOf(invitation)
        val inbox = inbox()

        inbox.join(invitation)

        assertTrue(inbox.state.value.invitations.isEmpty())
        assertEquals(1, inbox.state.value.rooms.size)
    }
}
