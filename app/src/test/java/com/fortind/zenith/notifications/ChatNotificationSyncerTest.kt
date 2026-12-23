package com.fortind.zenith.notifications

import com.fortind.zenith.auth.InMemoryScopeStampStore
import com.fortind.zenith.auth.ScopeStamp
import com.fortind.zenith.auth.UserSessionService
import com.fortind.zenith.chat.BOB
import com.fortind.zenith.chat.ConversationKey
import com.fortind.zenith.chat.FakeChatApi
import com.fortind.zenith.chat.ME
import com.fortind.zenith.chat.chatMessage
import com.fortind.zenith.net.HttpStatusException
import com.fortind.zenith.settings.AppSettings
import com.fortind.zenith.settings.FakeSettingsStore
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatNotificationSyncerTest {
    private val api = FakeChatApi()
    private val store = FakeNotificationSyncStore()
    private val foreground = AppForegroundTracker()
    private val notifier = FakeChatNotifier()
    private val on = AppSettings(systemNotifications = true)

    private suspend fun syncer(settings: AppSettings = on, granted: Set<String>? = setOf("read:chat", "write:chat")): ChatNotificationSyncer {
        val session = UserSessionService(FakeTokenStore("token"), FakeUserApi(), InMemoryScopeStampStore(ScopeStamp(granted = granted)))
        session.restore()
        return ChatNotificationSyncer(session, api, FakeSettingsStore(settings), store, foreground, notifier)
    }

    @Test
    fun theFirstRunOnlySetsTheBaseline() = runTest {
        api.people = listOf(chatMessage("5", isRead = false))

        syncer().sync()

        assertTrue(notifier.shown.isEmpty())
        assertEquals(5_000L, store.lastChat)
    }

    @Test
    fun onlyUnreadMessagesNewerThanTheBaselineAreShownOldestFirst() = runTest {
        store.lastChat = 3_000L
        api.people = listOf(
            chatMessage("6", isRead = false),
            chatMessage("5", from = "amy", isRead = true),
            chatMessage("2", from = "cat", isRead = false),
            chatMessage("7", from = ME, isRead = false),
        )
        api.roomHistory = listOf(chatMessage("4", room = "r1", isRead = false))

        syncer().sync()

        assertEquals(listOf(ConversationKey.Room("r1"), ConversationKey.Person(BOB)), notifier.shown.map { it.key })
        assertEquals(setOf(ConversationKey.Person(BOB), ConversationKey.Person("cat"), ConversationKey.Room("r1")), notifier.kept)
        assertEquals(true, notifier.canReply)
        assertEquals(7_000L, store.lastChat)
    }

    @Test
    fun theBackgroundCheckNeverOpensAConversation() = runTest {
        store.lastChat = 1L
        api.people = listOf(chatMessage("6", isRead = false))

        syncer().sync()

        assertEquals(listOf("history:false", "history:true"), api.calls.toList())
        assertTrue(api.olderCalls.isEmpty())
        assertTrue(api.newerCalls.isEmpty())
    }

    @Test
    fun nothingIsShownWhileTheAppIsOpenButTheBaselineMoves() = runTest {
        store.lastChat = 1L
        foreground.windowStarted()
        api.people = listOf(chatMessage("6", isRead = false))

        syncer().sync()

        assertTrue(notifier.shown.isEmpty())
        assertEquals(6_000L, store.lastChat)
    }

    @Test
    fun turnedOffOrNotAllowedAsksTheServerNothing() = runTest {
        syncer(AppSettings(systemNotifications = false)).sync()
        syncer(on.copy(notificationCategories = setOf(NotificationCategory.Mentions))).sync()
        syncer(granted = setOf("read:account")).sync()

        assertTrue(api.calls.isEmpty())
    }

    @Test
    fun withoutWriteAccessThereIsNoReply() = runTest {
        store.lastChat = 1L
        api.people = listOf(chatMessage("6", isRead = false))

        syncer(granted = setOf("read:chat")).sync()

        assertEquals(false, notifier.canReply)
    }

    @Test
    fun networkTroubleRetriesAndKeepsTheBaseline() = runTest {
        store.lastChat = 1L
        api.historyFailure = IOException("offline")

        assertEquals(SyncOutcome.Retry, syncer().sync())
        assertEquals(1L, store.lastChat)
        assertNull(notifier.kept)

        api.historyFailure = HttpStatusException(400, "CHAT_DISABLED")
        assertEquals(SyncOutcome.Done, syncer().sync())
    }
}
