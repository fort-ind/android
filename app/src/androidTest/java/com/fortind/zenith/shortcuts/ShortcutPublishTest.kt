package com.fortind.zenith.shortcuts

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.fortind.zenith.MainActivity
import com.fortind.zenith.R
import com.fortind.zenith.settings.AppIcon
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 25)
class ShortcutPublishTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = AndroidShortcutStore(context)
    private val stamp = ShortcutStamp(AppIcon.entries.first(), "test")
    private val ids: List<String> get() = ShortcutManagerCompat.getDynamicShortcuts(context).map { it.id }

    @Before
    fun setUp() {
        push(CHAT)
        push(OUTDATED)
    }

    @After
    fun tearDown() = ShortcutManagerCompat.removeLongLivedShortcuts(context, listOf(CHAT, OUTDATED))

    @Test
    fun republishingTheMenuKeepsChatsAndDropsOutdatedEntries() {
        val menu = LauncherShortcut.forSession(signedIn = true)

        assertTrue(store.publish(menu, stamp))

        assertTrue(ids.containsAll(menu.map { it.id } + CHAT))
        assertFalse(OUTDATED in ids)
    }

    private fun push(id: String) {
        val shortcut = ShortcutInfoCompat.Builder(context, id)
            .setShortLabel(id)
            .setLongLived(true)
            .setRank(ConversationShortcutIds.RANK)
            .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW))
            .build()
        assertTrue(ShortcutManagerCompat.pushDynamicShortcut(context, shortcut))
    }

    private companion object {
        const val CHAT = "chat:room:publish-test"
        const val OUTDATED = "outdated-menu-entry"
    }
}
