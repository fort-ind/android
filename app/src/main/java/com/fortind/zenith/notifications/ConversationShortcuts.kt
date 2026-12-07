package com.fortind.zenith.notifications

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.Person
import androidx.core.content.LocusIdCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import com.fortind.zenith.MainActivity
import com.fortind.zenith.shortcuts.ConversationShortcutIds
import com.fortind.zenith.ui.nav.AppDestination
import com.fortind.zenith.ui.nav.AppRoute
import com.fortind.zenith.ui.nav.MainWindowIntents

internal class ConversationShortcuts(context: Context) {
    private val context = context.applicationContext

    fun publish(userId: String, person: Person): ShortcutInfoCompat? {
        val id = ConversationShortcutIds.forPerson(userId)
        val builder = ShortcutInfoCompat.Builder(context, id)
            .setActivity(ComponentName(context, MainActivity::class.java))
            .setShortLabel(person.name ?: return null)
            .setLongLived(true)
            .setPerson(person)
            .setIcon(person.icon)
            .setRank(ConversationShortcutIds.RANK)
            .setLocusId(LocusIdCompat(id))
            .setIntent(
                MainWindowIntents.route(context, AppDestination.NOTIFICATIONS, AppRoute.Person(userId))
                    .setAction(Intent.ACTION_VIEW),
            )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            builder.setExcludedFromSurfaces(ShortcutInfoCompat.SURFACE_LAUNCHER)
        }
        val shortcut = builder.build()
        return try {
            if (ShortcutManagerCompat.pushDynamicShortcut(context, shortcut)) shortcut else null
        } catch (_: IllegalStateException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
