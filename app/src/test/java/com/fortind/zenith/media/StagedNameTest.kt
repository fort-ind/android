package com.fortind.zenith.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class StagedNameTest {
    @Test
    fun aStagedCopyKeepsItsOriginalName() {
        val staged = stagedNameOf("chat-test.png")

        assertNotEquals("chat-test.png", staged)
        assertEquals("chat-test.png", originalNameOfStaged(staged))
    }

    @Test
    fun onlyOnePrefixIsRemoved() {
        val inner = stagedNameOf("photo.jpg")

        assertEquals(inner, originalNameOfStaged(stagedNameOf(inner)))
    }

    @Test
    fun otherNamesAreLeftAlone() {
        assertEquals("a-b-c.png", originalNameOfStaged("a-b-c.png"))
    }
}
