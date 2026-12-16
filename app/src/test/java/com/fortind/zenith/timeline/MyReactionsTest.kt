package com.fortind.zenith.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MyReactionsTest {
    private var now = 0L
    private val mine = MyReactions(settleMs = 1_000L) { now }

    private fun shown(vararg notes: Note) = mine.applyTo(notes.toList()).map { it.myReaction }

    @Test
    fun anUnsentChoiceCoversTheServersOlderCopy() {
        mine.choose("n1", shown = null, desired = "👍")
        now = 60_000L

        assertEquals(listOf("👍", null), shown(testNote("n1"), testNote("n2")))
    }

    @Test
    fun changingYourMindKeepsWhatTheServerLastHad() {
        mine.choose("n1", shown = "❤", desired = null)
        mine.choose("n1", shown = null, desired = "👍")

        assertEquals("❤", mine.unsent("n1")?.confirmed)
        assertEquals("👍", mine.unsent("n1")?.desired)
    }

    @Test
    fun aSentChoiceCoversStaleCopiesOnlyForAWhile() {
        mine.choose("n1", shown = null, desired = "👍")
        mine.settle("n1", "👍")

        assertNull(mine.unsent("n1"))
        assertEquals(listOf("👍"), shown(testNote("n1")))
        now = 1_001L
        assertEquals(listOf<String?>(null), shown(testNote("n1")))
    }

    @Test
    fun aNewerChoiceSurvivesTheAnswerToAnOlderOne() {
        mine.choose("n1", shown = null, desired = "👍")
        mine.choose("n1", shown = "👍", desired = "🎉")
        mine.settle("n1", "👍")

        assertEquals("👍", mine.unsent("n1")?.confirmed)
        assertEquals("🎉", mine.unsent("n1")?.desired)
    }

    @Test
    fun withdrawingOnlyRemovesTheChoiceThatFailed() {
        mine.choose("n1", shown = null, desired = "👍")
        val failed = mine.unsent("n1")!!
        mine.choose("n1", shown = "👍", desired = "🎉")

        assertFalse(mine.withdraw("n1", failed))
        assertTrue(mine.withdraw("n1", mine.unsent("n1")!!))
        assertEquals(listOf<String?>(null), shown(testNote("n1")))
    }
}
