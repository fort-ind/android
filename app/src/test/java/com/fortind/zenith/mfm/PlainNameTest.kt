package com.fortind.zenith.mfm

import org.junit.Assert.assertEquals
import org.junit.Test

class PlainNameTest {
    @Test
    fun customEmojiShortcodesAreDropped() {
        assertEquals("kopper", plainDisplayName("kopper :colon_three:", "kopper"))
        assertEquals("a b", plainDisplayName("a :x: b", "user"))
    }

    @Test
    fun aNameOfOnlyCustomEmojiFallsBackToTheUsername() {
        assertEquals("fox", plainDisplayName(":ablobfoxbongohyper:", "fox"))
        assertEquals("fox", plainDisplayName("  ", "fox"))
        assertEquals("fox", plainDisplayName(null, "fox"))
    }

    @Test
    fun textThatIsNotAnEmojiStays() {
        assertEquals("Meet at 12:30:45", plainDisplayName("Meet at 12:30:45", "user"))
        assertEquals("Alice 🦊", plainDisplayName("Alice 🦊", "user"))
        assertEquals("a: b :", plainDisplayName("a: b :", "user"))
    }
}
