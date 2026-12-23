package com.fortind.zenith.settings

import com.fortind.zenith.notifications.DefaultNotificationCategories
import com.fortind.zenith.notifications.NotificationCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationCategoriesTest {
    private val all = NotificationCategory.entries.map { it.name }.toSet()

    @Test
    fun nothingSavedMeansTheDefaults() {
        assertEquals(DefaultNotificationCategories, categoriesFrom(null, null))
    }

    @Test
    fun aChoiceSavedBeforeChatExistedKeepsItsOffSwitchesAndGetsChat() {
        val categories = categoriesFrom(setOf("Mentions"), null)

        assertEquals(setOf(NotificationCategory.Mentions, NotificationCategory.Chat), categories)
    }

    @Test
    fun turningChatOffStaysOff() {
        assertFalse(NotificationCategory.Chat in categoriesFrom(setOf("Mentions"), all))
        assertTrue(NotificationCategory.Chat in categoriesFrom(setOf("Chat"), all))
        assertTrue(categoriesFrom(emptySet(), all).isEmpty())
    }
}
