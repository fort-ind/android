package com.fortind.zenith.notifications

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.PendingIntentCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import com.fortind.zenith.R
import com.fortind.zenith.chat.ChatMessage
import com.fortind.zenith.chat.ConversationKey
import com.fortind.zenith.shortcuts.ChatShortcuts
import com.fortind.zenith.ui.chat.summary
import com.fortind.zenith.ui.nav.AppDestination
import com.fortind.zenith.ui.nav.AppRoute
import com.fortind.zenith.ui.nav.MainWindowIntents
import java.util.Objects

data class ChatAlert(val key: ConversationKey, val message: ChatMessage)

interface ChatNotifier {
    suspend fun show(alerts: List<ChatAlert>, canReply: Boolean)

    fun keepOnly(unread: Set<ConversationKey>)

    fun cancel(key: ConversationKey)

    fun showReplySent(key: ConversationKey, text: String)

    fun showReplyFailed(key: ConversationKey)

    fun clearAll()
}

class AndroidChatNotifier(
    private val context: Context,
    private val shortcuts: ChatShortcuts,
    private val avatars: NotificationAvatars,
    private val ensureChannels: () -> Unit,
) : ChatNotifier {
    private val manager = NotificationManagerCompat.from(context)
    private val systemManager = context.getSystemService(NotificationManager::class.java)

    override suspend fun show(alerts: List<ChatAlert>, canReply: Boolean) {
        ensureChannels()
        alerts.forEach { alert ->
            val sender = alert.message.fromUser
            val avatar = avatars.load(sender?.avatarUrl)
            val person = Person.Builder()
                .setKey(alert.message.fromUserId)
                .setName(sender?.displayName ?: context.getString(R.string.notifications_someone))
                .setIcon(avatar?.let(IconCompat::createWithBitmap))
                .build()
            val room = alert.message.toRoom
            val text = alert.message.summary(context.resources)
            val style = (extractStyle(alert.key) ?: NotificationCompat.MessagingStyle(you()))
                .setConversationTitle(room?.name)
                .setGroupConversation(room != null)
                .addMessage(text, alert.message.createdAtMillis, person)
            val builder = NotificationCompat.Builder(context, NotificationCategory.Chat.channelId)
                .setSmallIcon(R.drawable.ic_stat_notification)
                .setContentTitle(room?.name ?: person.name)
                .setContentText(text)
                .setLargeIcon(avatar)
                .setStyle(style)
                .setWhen(alert.message.createdAtMillis)
                .setShowWhen(true)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setPriority(NotificationCategory.Chat.alert.legacyPriority)
                .setDefaults(NotificationCompat.DEFAULT_SOUND)
                .setAutoCancel(true)
                .setContentIntent(openIntent(alert.key))
            shortcuts.publish(alert.key, sender, room)?.let(builder::setShortcutInfo)
            if (canReply) builder.addAction(replyAction(alert.key))
            builder.addAction(readAction(alert.key))
            notifyIfAllowed(alert.key.notificationTag(), builder)
        }
    }

    override fun keepOnly(unread: Set<ConversationKey>) {
        val kept = unread.mapTo(HashSet()) { it.notificationTag() }
        shownTags().filter { it !in kept }.forEach { manager.cancel(it, NOTIFICATION_ID) }
    }

    override fun cancel(key: ConversationKey) = manager.cancel(key.notificationTag(), NOTIFICATION_ID)

    override fun showReplySent(key: ConversationKey, text: String) {
        val active = active(key)
        val style = extractStyle(key)
        if (active == null || style == null) {
            cancel(key)
            return
        }
        style.addMessage(text, System.currentTimeMillis(), null as Person?)
        notifyIfAllowed(
            key.notificationTag(),
            NotificationCompat.Builder(context, active).setStyle(style).setOnlyAlertOnce(true).setSilent(true),
        )
    }

    override fun showReplyFailed(key: ConversationKey) {
        ensureChannels()
        cancel(key)
        val builder = NotificationCompat.Builder(context, NotificationCategory.Chat.channelId)
            .setSmallIcon(R.drawable.ic_stat_notification)
            .setContentTitle(context.getString(R.string.chat_notification_reply_failed_title))
            .setContentText(context.getString(R.string.chat_notification_reply_failed_body))
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setPriority(NotificationCategory.Chat.alert.legacyPriority)
            .setDefaults(NotificationCompat.DEFAULT_SOUND)
            .setAutoCancel(true)
            .setContentIntent(openIntent(key))
        notifyIfAllowed(key.notificationTag(), builder)
    }

    override fun clearAll() = shownTags().forEach { manager.cancel(it, NOTIFICATION_ID) }

    private fun shownTags(): List<String> =
        systemManager.activeNotifications.mapNotNull { it.tag }.filter { it.startsWith(TAG_PREFIX) }

    private fun active(key: ConversationKey) =
        systemManager.activeNotifications.firstOrNull { it.tag == key.notificationTag() && it.id == NOTIFICATION_ID }?.notification

    private fun extractStyle(key: ConversationKey): NotificationCompat.MessagingStyle? =
        active(key)?.let(NotificationCompat.MessagingStyle::extractMessagingStyleFromNotification)

    private fun you(): Person = Person.Builder().setName(context.getString(R.string.notification_you)).build()

    private fun openIntent(key: ConversationKey): PendingIntent = PendingIntent.getActivity(
        context,
        Objects.hash(key.encode(), OPEN),
        MainWindowIntents.route(context, AppDestination.CHAT, AppRoute.Conversation(key)),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun receiverIntent(action: String, key: ConversationKey): Intent =
        Intent(context, NotificationActionReceiver::class.java)
            .setAction(action)
            .putExtra(NotificationActionReceiver.EXTRA_CONVERSATION, key.encode())

    private fun replyAction(key: ConversationKey): NotificationCompat.Action {
        val action = NotificationActionReceiver.ACTION_CHAT_REPLY
        val pending = PendingIntentCompat.getBroadcast(
            context,
            Objects.hash(key.encode(), action),
            receiverIntent(action, key),
            PendingIntent.FLAG_UPDATE_CURRENT,
            true,
        )
        val input = RemoteInput.Builder(NotificationActionReceiver.KEY_REPLY_TEXT)
            .setLabel(context.getString(R.string.notification_reply_label))
            .build()
        return NotificationCompat.Action.Builder(0, context.getString(R.string.notification_action_reply), pending)
            .addRemoteInput(input)
            .setAllowGeneratedReplies(true)
            .setShowsUserInterface(false)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setAuthenticationRequired(true)
            .build()
    }

    private fun readAction(key: ConversationKey): NotificationCompat.Action {
        val action = NotificationActionReceiver.ACTION_CHAT_READ
        val pending = PendingIntent.getBroadcast(
            context,
            Objects.hash(key.encode(), action),
            receiverIntent(action, key),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Action.Builder(0, context.getString(R.string.chat_notification_mark_read), pending)
            .setShowsUserInterface(false)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
            .setAuthenticationRequired(true)
            .build()
    }

    private fun notifyIfAllowed(tag: String, builder: NotificationCompat.Builder) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        manager.notify(tag, NOTIFICATION_ID, builder.build())
    }

    private fun ConversationKey.notificationTag(): String = "$TAG_PREFIX${encode()}"

    private companion object {
        const val TAG_PREFIX = "chat:"
        const val NOTIFICATION_ID = 2
        const val OPEN = "open"
    }
}
