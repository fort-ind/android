package com.fortind.zenith.notifications

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.RemoteInput
import androidx.core.content.edit
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.fortind.zenith.ZenithApplication
import com.fortind.zenith.chat.ConversationKey
import com.fortind.zenith.chat.MAX_CHAT_TEXT
import com.fortind.zenith.net.HttpStatusException
import com.fortind.zenith.net.isRateLimited
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

interface NotificationWork {
    fun schedulePolling()
    fun cancelPolling()
    fun cancelActions()
    fun enqueueFollowRequestResponse(notificationId: String, userId: String, accept: Boolean)
    fun enqueueMarkAllRead()
    fun enqueueQuickReply(noteId: String, text: String)
    fun enqueueQuickLike(noteId: String)
    fun enqueueChatReply(key: ConversationKey, text: String)
    fun enqueueChatRead(key: ConversationKey)
}

class WorkManagerNotificationWork(private val context: Context) : NotificationWork {
    private val workManager get() = WorkManager.getInstance(context)
    private val needsNetwork = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    private val marks by lazy { context.getSharedPreferences(MARKS_NAME, Context.MODE_PRIVATE) }

    override fun schedulePolling() {
        mark(MAY_POLL, true)
        workManager.cancelUniqueWork(LEGACY_POLL_WORK_NAME)
        val request = PeriodicWorkRequestBuilder<NotificationSyncWorker>(POLL_INTERVAL_MINUTES, TimeUnit.MINUTES)
            .setConstraints(PollConstraints)
            .build()
        workManager.enqueueUniquePeriodicWork(POLL_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    override fun cancelPolling() {
        if (!marks.getBoolean(MAY_POLL, true)) return
        workManager.cancelUniqueWork(POLL_WORK_NAME)
        workManager.cancelUniqueWork(LEGACY_POLL_WORK_NAME)
        mark(MAY_POLL, false)
    }

    override fun cancelActions() {
        if (!marks.getBoolean(MAY_HAVE_ACTIONS, true)) return
        workManager.cancelAllWorkByTag(ACTION_TAG)
        mark(MAY_HAVE_ACTIONS, false)
    }

    private fun mark(key: String, value: Boolean) {
        if (marks.getBoolean(key, !value) != value) marks.edit { putBoolean(key, value) }
    }

    private fun enqueueAction(request: OneTimeWorkRequest) {
        mark(MAY_HAVE_ACTIONS, true)
        workManager.enqueue(request)
    }

    override fun enqueueFollowRequestResponse(notificationId: String, userId: String, accept: Boolean) {
        enqueueAction(
            OneTimeWorkRequestBuilder<FollowRequestWorker>()
                .addTag(ACTION_TAG)
                .setConstraints(needsNetwork)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
                .setInputData(
                    Data.Builder()
                        .putString(FollowRequestWorker.KEY_NOTIFICATION_ID, notificationId)
                        .putString(FollowRequestWorker.KEY_USER_ID, userId)
                        .putBoolean(FollowRequestWorker.KEY_ACCEPT, accept)
                        .build()
                )
                .build()
        )
    }

    override fun enqueueMarkAllRead() {
        enqueueAction(
            OneTimeWorkRequestBuilder<MarkAllReadWorker>()
                .addTag(ACTION_TAG)
                .setConstraints(needsNetwork)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
                .build()
        )
    }

    override fun enqueueQuickReply(noteId: String, text: String) {
        enqueueAction(
            OneTimeWorkRequestBuilder<QuickReplyWorker>()
                .addTag(ACTION_TAG)
                .setConstraints(needsNetwork)
                .setInputData(
                    Data.Builder()
                        .putString(QuickReplyWorker.KEY_NOTE_ID, noteId)
                        .putString(QuickReplyWorker.KEY_TEXT, text)
                        .build()
                )
                .build()
        )
    }

    override fun enqueueQuickLike(noteId: String) {
        enqueueAction(
            OneTimeWorkRequestBuilder<QuickLikeWorker>()
                .addTag(ACTION_TAG)
                .setConstraints(needsNetwork)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
                .setInputData(Data.Builder().putString(QuickLikeWorker.KEY_NOTE_ID, noteId).build())
                .build()
        )
    }

    override fun enqueueChatReply(key: ConversationKey, text: String) {
        enqueueAction(
            OneTimeWorkRequestBuilder<ChatReplyWorker>()
                .addTag(ACTION_TAG)
                .setConstraints(needsNetwork)
                .setInputData(
                    Data.Builder()
                        .putString(ChatReplyWorker.KEY_CONVERSATION, key.encode())
                        .putString(ChatReplyWorker.KEY_TEXT, text)
                        .build()
                )
                .build()
        )
    }

    override fun enqueueChatRead(key: ConversationKey) {
        enqueueAction(
            OneTimeWorkRequestBuilder<ChatReadWorker>()
                .addTag(ACTION_TAG)
                .setConstraints(needsNetwork)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
                .setInputData(Data.Builder().putString(ChatReplyWorker.KEY_CONVERSATION, key.encode()).build())
                .build()
        )
    }

    private companion object {
        const val POLL_WORK_NAME = "notification-poll-battery"
        const val LEGACY_POLL_WORK_NAME = "notification-poll"
        const val ACTION_TAG = "notification-action"
        const val MARKS_NAME = "notification_work"
        const val MAY_POLL = "may_poll"
        const val MAY_HAVE_ACTIONS = "may_have_actions"
        const val POLL_INTERVAL_MINUTES = 15L
        const val BACKOFF_SECONDS = 30L
    }
}

internal val PollConstraints: Constraints = Constraints.Builder()
    .setRequiredNetworkType(NetworkType.CONNECTED)
    .setRequiresBatteryNotLow(true)
    .build()

private val Context.container get() = (applicationContext as ZenithApplication).container

class NotificationSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = applicationContext.container
        val outcomes = listOf(container.notificationSyncer.sync(), container.chatNotificationSyncer.sync())
        return pollResult(if (SyncOutcome.Retry in outcomes) SyncOutcome.Retry else SyncOutcome.Done, runAttemptCount)
    }
}

internal fun pollResult(outcome: SyncOutcome, runAttemptCount: Int): ListenableWorker.Result = when (outcome) {
    SyncOutcome.Done -> ListenableWorker.Result.success()
    SyncOutcome.Retry -> if (runAttemptCount < POLL_RETRIES) ListenableWorker.Result.retry() else ListenableWorker.Result.success()
}

private const val POLL_RETRIES = 1

class FollowRequestWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val notificationId = inputData.getString(KEY_NOTIFICATION_ID) ?: return Result.failure()
        val userId = inputData.getString(KEY_USER_ID) ?: return Result.failure()
        val container = applicationContext.container
        val token = container.sessionService.token() ?: return Result.failure()
        return try {
            container.notificationsApi.respondToFollowRequest(token, userId, inputData.getBoolean(KEY_ACCEPT, false))
            container.systemNotifier.cancel(notificationId)
            Result.success()
        } catch (e: HttpStatusException) {
            if (e.isFinalRefusal()) {
                container.systemNotifier.cancel(notificationId)
                Result.failure()
            } else {
                retryOrFail()
            }
        } catch (_: IOException) {
            retryOrFail()
        }
    }

    private fun retryOrFail(): Result = if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()

    companion object {
        const val KEY_NOTIFICATION_ID = "notification_id"
        const val KEY_USER_ID = "user_id"
        const val KEY_ACCEPT = "accept"
        private const val MAX_ATTEMPTS = 3
    }
}

internal fun HttpStatusException.isFinalRefusal(): Boolean = code in CLIENT_ERROR_RANGE && !isRateLimited

private val CLIENT_ERROR_RANGE = 400..499

class MarkAllReadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = applicationContext.container
        val token = container.sessionService.token() ?: return Result.failure()
        return try {
            container.notificationsApi.markAllAsRead(token)
            container.systemNotifier.clearAll()
            Result.success()
        } catch (_: IOException) {
            if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
        }
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}

class QuickReplyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val noteId = inputData.getString(KEY_NOTE_ID) ?: return Result.failure()
        val text = inputData.getString(KEY_TEXT) ?: return Result.failure()
        applicationContext.container.quickActions.reply(noteId, text)
        return Result.success()
    }

    companion object {
        const val KEY_NOTE_ID = "note_id"
        const val KEY_TEXT = "text"
    }
}

class QuickLikeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val noteId = inputData.getString(KEY_NOTE_ID) ?: return Result.failure()
        val actions = applicationContext.container.quickActions
        return when (actions.like(noteId)) {
            QuickOutcome.Done -> Result.success()
            QuickOutcome.Retry -> if (runAttemptCount < MAX_ATTEMPTS) {
                Result.retry()
            } else {
                actions.likeGaveUp(noteId)
                Result.failure()
            }
        }
    }

    companion object {
        const val KEY_NOTE_ID = "note_id"
        private const val MAX_ATTEMPTS = 3
    }
}

class ChatReplyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val key = inputData.getString(KEY_CONVERSATION)?.let(ConversationKey::decode) ?: return Result.failure()
        val text = inputData.getString(KEY_TEXT) ?: return Result.failure()
        applicationContext.container.chatQuickActions.reply(key, text)
        return Result.success()
    }

    companion object {
        const val KEY_CONVERSATION = "conversation"
        const val KEY_TEXT = "text"
    }
}

class ChatReadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val key = inputData.getString(ChatReplyWorker.KEY_CONVERSATION)?.let(ConversationKey::decode) ?: return Result.failure()
        return when (applicationContext.container.chatQuickActions.markRead(key)) {
            QuickOutcome.Done -> Result.success()
            QuickOutcome.Retry -> if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
        }
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}

class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        context.container.scope.launch(Dispatchers.IO) {
            try {
                handle(context, intent)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun handle(context: Context, intent: Intent) {
        val work = context.container.notificationWork
        val notificationId = intent.getStringExtra(EXTRA_NOTIFICATION_ID)
        val userId = intent.getStringExtra(EXTRA_USER_ID)
        val noteId = intent.getStringExtra(EXTRA_NOTE_ID)
        val conversation = intent.getStringExtra(EXTRA_CONVERSATION)?.let(ConversationKey::decode)
        val held = lockScreenUngated(Build.VERSION.SDK_INT) && deviceLocked(context)
        if (conversation != null) {
            handleChat(context, intent, conversation, held)
            return
        }
        if (held) {
            holdUntilUnlocked(context, intent, notificationId, noteId)
            return
        }
        when (intent.action) {
            ACTION_ACCEPT -> if (notificationId != null && userId != null) {
                work.enqueueFollowRequestResponse(notificationId, userId, accept = true)
            }
            ACTION_REJECT -> if (notificationId != null && userId != null) {
                work.enqueueFollowRequestResponse(notificationId, userId, accept = false)
            }
            ACTION_MARK_READ -> work.enqueueMarkAllRead()
            ACTION_REPLY -> if (notificationId != null && noteId != null) reply(context, intent, notificationId, noteId)
            ACTION_LIKE -> if (notificationId != null && noteId != null) {
                context.container.systemNotifier.cancel(notificationId)
                work.enqueueQuickLike(noteId)
            }
        }
    }

    private suspend fun handleChat(context: Context, intent: Intent, key: ConversationKey, held: Boolean) {
        val container = context.container
        if (intent.action == ACTION_CHAT_READ) {
            if (held) return
            container.chatNotifier.cancel(key)
            container.notificationWork.enqueueChatRead(key)
            return
        }
        val typed = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_REPLY_TEXT)?.toString()?.trim()
        when {
            intent.action != ACTION_CHAT_REPLY -> Unit
            typed.isNullOrEmpty() -> container.chatNotifier.cancel(key)
            held || typed.length > MAX_CHAT_TEXT -> container.chatQuickActions.keepAsDraft(key, typed)
            else -> {
                container.chatNotifier.showReplySent(key, typed)
                container.notificationWork.enqueueChatReply(key, typed)
            }
        }
    }

    private fun deviceLocked(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == true

    private suspend fun holdUntilUnlocked(context: Context, intent: Intent, notificationId: String?, noteId: String?) {
        if (notificationId == null || noteId == null) return
        val container = context.container
        when (intent.action) {
            ACTION_REPLY -> {
                val typed = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_REPLY_TEXT)?.toString()?.trim()
                container.systemNotifier.cancel(notificationId)
                if (typed.isNullOrEmpty()) return
                container.quickActions.keepReplyAsDraft(noteId, typed)
            }
            ACTION_LIKE -> {
                container.systemNotifier.cancel(notificationId)
                container.systemNotifier.showActionFailed(QuickAction.Like, noteId)
            }
        }
    }

    private suspend fun reply(context: Context, intent: Intent, notificationId: String, noteId: String) {
        val container = context.container
        val typed = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_REPLY_TEXT)?.toString()?.trim()
        if (typed.isNullOrEmpty()) {
            container.systemNotifier.cancel(notificationId)
            return
        }
        if (typed.length <= MAX_QUEUED_REPLY) {
            container.systemNotifier.showReplySent(notificationId, typed)
            container.notificationWork.enqueueQuickReply(noteId, typed)
            return
        }
        container.systemNotifier.cancel(notificationId)
        container.quickActions.keepReplyAsDraft(noteId, typed)
    }

    companion object {
        const val ACTION_ACCEPT = "com.fortind.zenith.action.ACCEPT_FOLLOW_REQUEST"
        const val ACTION_REJECT = "com.fortind.zenith.action.REJECT_FOLLOW_REQUEST"
        const val ACTION_MARK_READ = "com.fortind.zenith.action.MARK_ALL_READ"
        const val ACTION_REPLY = "com.fortind.zenith.action.QUICK_REPLY"
        const val ACTION_LIKE = "com.fortind.zenith.action.QUICK_LIKE"
        const val ACTION_CHAT_REPLY = "com.fortind.zenith.action.CHAT_REPLY"
        const val ACTION_CHAT_READ = "com.fortind.zenith.action.CHAT_READ"
        const val EXTRA_CONVERSATION = "conversation"
        const val EXTRA_NOTE_ID = "note_id"
        const val KEY_REPLY_TEXT = "reply_text"
        private const val MAX_QUEUED_REPLY = 3_000
        const val EXTRA_NOTIFICATION_ID = "notification_id"
        const val EXTRA_USER_ID = "user_id"
    }
}

fun lockScreenUngated(sdkInt: Int): Boolean = sdkInt < Build.VERSION_CODES.S
