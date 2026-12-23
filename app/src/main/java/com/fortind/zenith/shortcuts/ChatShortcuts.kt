package com.fortind.zenith.shortcuts

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import androidx.core.content.LocusIdCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import com.fortind.zenith.R
import com.fortind.zenith.chat.ChatRoom
import com.fortind.zenith.chat.ConversationKey
import com.fortind.zenith.notifications.NotificationAvatars
import com.fortind.zenith.timeline.NoteUser
import com.fortind.zenith.ui.avatarInitial
import com.fortind.zenith.ui.nav.AppDestination
import com.fortind.zenith.ui.nav.AppRoute
import com.fortind.zenith.ui.nav.MainWindowIntents

class ChatShortcuts(
    context: Context,
    private val avatars: NotificationAvatars,
    private val launcher: () -> ComponentName,
) {
    private val context = context.applicationContext

    suspend fun publish(key: ConversationKey, user: NoteUser?, room: ChatRoom?): ShortcutInfoCompat? {
        val name = (if (key is ConversationKey.Room) room?.name else user?.displayName)?.takeIf(String::isNotBlank) ?: return null
        val id = ConversationShortcutIds.forChat(key)
        val picture = if (key is ConversationKey.Person) avatars.loadSquare(user?.avatarUrl, INNER_PX) else null
        val icon = IconCompat.createWithAdaptiveBitmap(adaptiveIcon(name, picture))
        val builder = ShortcutInfoCompat.Builder(context, id)
            .setActivity(launcher())
            .setShortLabel(name)
            .setLongLabel(name)
            .setLongLived(true)
            .setIcon(icon)
            .setRank(ConversationShortcutIds.RANK)
            .setLocusId(LocusIdCompat(id))
            .setCategories(setOf(SHARE_CATEGORY))
            .setIntent(MainWindowIntents.route(context, AppDestination.CHAT, AppRoute.Conversation(key)).setAction(Intent.ACTION_VIEW))
        if (key is ConversationKey.Person) {
            builder.setPerson(Person.Builder().setKey(key.userId).setName(name).setIcon(icon).build())
        } else {
            builder.setIsConversation()
        }
        return push(context, builder.build())
    }

    fun remove(key: ConversationKey) = ShortcutManagerCompat.removeLongLivedShortcuts(context, listOf(ConversationShortcutIds.forChat(key)))

    private fun adaptiveIcon(name: String, picture: Bitmap?): Bitmap {
        val output = createBitmap(OUTER_PX, OUTER_PX)
        val canvas = Canvas(output)
        canvas.drawColor(ContextCompat.getColor(context, R.color.shortcut_icon_background))
        if (picture != null) {
            val inset = (OUTER_PX - INNER_PX) / 2f
            canvas.drawBitmap(picture, inset, inset, null)
            return output
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ContextCompat.getColor(context, R.color.shortcut_icon_foreground)
            textAlign = Paint.Align.CENTER
            textSize = INNER_PX / 2f
        }
        val middle = OUTER_PX / 2f
        canvas.drawText(avatarInitial(name), middle, middle - (paint.ascent() + paint.descent()) / 2f, paint)
        return output
    }

    companion object {
        const val SHARE_CATEGORY = "com.fortind.zenith.category.CHAT_SHARE_TARGET"
        private const val OUTER_PX = 216
        private const val INNER_PX = 144

        internal fun push(context: Context, shortcut: ShortcutInfoCompat): ShortcutInfoCompat? = try {
            if (ShortcutManagerCompat.pushDynamicShortcut(context, shortcut)) shortcut else null
        } catch (_: IllegalStateException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
