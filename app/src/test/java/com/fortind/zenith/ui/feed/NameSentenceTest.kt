package com.fortind.zenith.ui.feed

import com.fortind.zenith.mfm.MfmEmojiCode
import com.fortind.zenith.mfm.MfmText
import org.junit.Assert.assertEquals
import org.junit.Test

class NameSentenceTest {
    private val name = listOf(MfmText("fox "), MfmEmojiCode("ablobfoxbongohyper"))

    @Test
    fun nameKeepsItsEmojiInsideTheSentence() {
        assertEquals(
            listOf(MfmText("Add "), MfmText("fox "), MfmEmojiCode("ablobfoxbongohyper"), MfmText(" to a list")),
            nameSentenceNodes("Add $NAME_SLOT to a list", name),
        )
    }

    @Test
    fun nameAtEitherEndAddsNoEmptyText() {
        assertEquals(name + MfmText(" is here"), nameSentenceNodes("$NAME_SLOT is here", name))
        assertEquals(listOf(MfmText("Hi ")) + name, nameSentenceNodes("Hi $NAME_SLOT", name))
    }

    @Test
    fun sentenceWithoutTheSlotStaysPlainText() {
        assertEquals(listOf(MfmText("No name")), nameSentenceNodes("No name", name))
    }
}
