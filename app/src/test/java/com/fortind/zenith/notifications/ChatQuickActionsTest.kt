package com.fortind.zenith.notifications

import com.fortind.zenith.auth.InMemoryScopeStampStore
import com.fortind.zenith.auth.ScopeStamp
import com.fortind.zenith.auth.UserSessionService
import com.fortind.zenith.chat.BOB
import com.fortind.zenith.chat.ConversationKey
import com.fortind.zenith.chat.FakeChatApi
import com.fortind.zenith.chat.MemoryDraftStore
import com.fortind.zenith.composer.ComposerDraft
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatQuickActionsTest {
    private val api = FakeChatApi()
    private val drafts = MemoryDraftStore()
    private val notifier = FakeChatNotifier()
    private val bob = ConversationKey.Person(BOB)
    private val slot = "me/chat:$BOB"

    private suspend fun actions(granted: Set<String> = setOf("read:chat", "write:chat")): ChatQuickActions {
        val session = UserSessionService(FakeTokenStore("token"), FakeUserApi(), InMemoryScopeStampStore(ScopeStamp(granted = granted)))
        session.restore()
        return ChatQuickActions(session, api, drafts, notifier)
    }

    @Test
    fun aReplyIsSentOnceAndMarksTheConversationRead() = runTest {
        actions().reply(bob, "on my way")

        assertEquals(listOf("on my way" to null), api.sent.toList())
        assertEquals(listOf(null to 1), api.olderCalls.toList())
        assertTrue(notifier.failed.isEmpty())
        assertTrue(drafts.drafts.isEmpty())
    }

    @Test
    fun aFailedReplyIsKeptBehindTheExistingDraftAndNotRetried() = runTest {
        drafts.save(slot, ComposerDraft(text = "started"))
        api.sendFailure = IOException("timeout")

        actions().reply(bob, "typed")

        assertEquals(1, api.sent.size)
        assertEquals("started\ntyped", drafts.drafts[slot]?.text)
        assertEquals(listOf<ConversationKey>(bob), notifier.failed.toList())
    }

    @Test
    fun withoutWriteAccessNothingIsSent() = runTest {
        actions(setOf("read:chat")).reply(bob, "typed")

        assertTrue(api.sent.isEmpty())
        assertEquals("typed", drafts.drafts[slot]?.text)
    }

    @Test
    fun aFailedReadMarkDoesNotUndoTheReply() = runTest {
        api.timelineFailure = IOException("offline")

        actions().reply(bob, "hi")

        assertTrue(notifier.failed.isEmpty())
        assertEquals(QuickOutcome.Retry, actions().markRead(bob))
    }
}
