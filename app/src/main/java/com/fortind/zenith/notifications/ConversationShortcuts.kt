package com.fortind.zenith.notifications

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.Person
import androidx.core.content.LocusIdCompat
import androidx.core.content.pm.ShortcutInfoCompat
import com.fortind.zenith.shortcuts.ChatShortcuts
import com.fortind.zenith.shortcuts.ConversationShortcutIds
import com.fortind.zenith.ui.nav.AppDestination
import com.fortind.zenith.ui.nav.AppRoute
import com.fortind.zenith.ui.nav.MainWindowIntents

internal class ConversationShortcuts(context: Context, private val launcher: () -> ComponentName) {
    private val context = context.applicationContext

    fun publish(userId: String, person: Person): ShortcutInfoCompat? {
        val id = ConversationShortcutIds.forPerson(userId)
        val builder = ShortcutInfoCompat.Builder(context, id)
            .setActivity(launcher())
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
        return ChatShortcuts.push(context, builder.build())
    }
}
