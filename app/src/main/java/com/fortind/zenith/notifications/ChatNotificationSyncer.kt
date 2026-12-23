package com.fortind.zenith.notifications

import com.fortind.zenith.auth.FortInstance
import com.fortind.zenith.auth.TokenRejectedException
import com.fortind.zenith.auth.UserSessionService
import com.fortind.zenith.chat.CHAT_LIST_LIMIT
import com.fortind.zenith.chat.ChatApi
import com.fortind.zenith.chat.ChatMessage
import com.fortind.zenith.chat.isUnreadFor
import com.fortind.zenith.net.HttpStatusException
import com.fortind.zenith.net.MissingPermissionException
import com.fortind.zenith.net.isRateLimited
import com.fortind.zenith.settings.SettingsStore
import java.io.IOException
import kotlinx.coroutines.flow.first

class ChatNotificationSyncer(
    private val session: UserSessionService,
    private val api: ChatApi,
    private val settings: SettingsStore,
    private val syncStore: NotificationSyncStore,
    private val foreground: AppForegroundTracker,
    private val notifier: ChatNotifier,
) {
    suspend fun sync(): SyncOutcome {
        val current = settings.settings.first()
        if (!current.systemNotifications || NotificationCategory.Chat !in current.notificationCategories) return SyncOutcome.Done
        val token = session.token() ?: return SyncOutcome.Done
        if (!session.hasScope(FortInstance.SCOPE_READ_CHAT)) return SyncOutcome.Done
        val myUserId = session.accountId() ?: return SyncOutcome.Done
        return try {
            val latest = api.history(token, rooms = false, CHAT_LIST_LIMIT) + api.history(token, rooms = true, CHAT_LIST_LIMIT)
            announce(latest, myUserId)
            SyncOutcome.Done
        } catch (_: TokenRejectedException) {
            session.signOut()
            SyncOutcome.Done
        } catch (_: MissingPermissionException) {
            SyncOutcome.Done
        } catch (e: HttpStatusException) {
            if (e.isFinalRefusal() && !e.isRateLimited) SyncOutcome.Done else SyncOutcome.Retry
        } catch (_: IOException) {
            SyncOutcome.Retry
        }
    }

    private suspend fun announce(latest: List<ChatMessage>, myUserId: String) {
        val baseline = syncStore.lastChatMillis()
        val unread = latest.filter { it.isUnreadFor(myUserId) }.mapNotNull { message ->
            message.conversation(myUserId)?.let { ChatAlert(it, message) }
        }
        notifier.keepOnly(unread.mapTo(HashSet()) { it.key })
        syncStore.advanceLastChatMillis(latest.maxOfOrNull { it.createdAtMillis } ?: NOTHING_YET_MILLIS)
        if (baseline == 0L || foreground.inForeground) return
        val fresh = unread.filter { it.message.createdAtMillis > baseline }.sortedBy { it.message.createdAtMillis }.takeLast(MAX_SHOWN)
        if (fresh.isNotEmpty()) notifier.show(fresh, canReply = session.hasScope(FortInstance.SCOPE_WRITE_CHAT))
    }

    private companion object {
        const val NOTHING_YET_MILLIS = 1L
        const val MAX_SHOWN = 10
    }
}
