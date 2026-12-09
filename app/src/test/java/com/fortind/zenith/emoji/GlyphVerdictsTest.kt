package com.fortind.zenith.emoji

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GlyphVerdictsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val groups = listOf(
        UnicodeEmojiGroup("Smileys", listOf(UnicodeEmoji("\uD83D\uDE00", "grinning"), UnicodeEmoji("\uD83E\uDEE8", "shaking face"))),
        UnicodeEmojiGroup("Flags", listOf(UnicodeEmoji("\uD83C\uDDFA\uD83C\uDDF3", "flag: United Nations"))),
    )

    @Test
    fun probesOnceAndReusesTheVerdictsForTheSameBuild() {
        val file = File(folder.root, "glyphs")
        var probes = 0
        val probe = { { emoji: String -> probes++; emoji == "\uD83D\uDE00" } }

        val first = undrawableEmoji(groups, file, "build-1", probe)
        val second = undrawableEmoji(groups, file, "build-1", probe)

        assertEquals(setOf("\uD83E\uDEE8", "\uD83C\uDDFA\uD83C\uDDF3"), first)
        assertEquals(first, second)
        assertEquals(3, probes)
    }

    @Test
    fun aNewBuildOrANewEmojiListProbesAgain() {
        val file = File(folder.root, "glyphs")
        var probes = 0
        val probe = { { _: String -> probes++; true } }

        undrawableEmoji(groups, file, "build-1", probe)
        undrawableEmoji(groups, file, "build-2", probe)
        undrawableEmoji(groups.take(1), file, "build-2", probe)

        assertEquals(3 + 3 + 2, probes)
        assertNotEquals(glyphVerdictStamp(groups, "b"), glyphVerdictStamp(groups.take(1), "b"))
    }

    @Test
    fun aMissingOrForeignFileReadsAsNothing() {
        val file = File(folder.root, "glyphs")
        assertNull(readGlyphVerdicts(file, "stamp"))
        file.writeText("other\nx")
        assertNull(readGlyphVerdicts(file, "stamp"))
    }

    @Test
    fun withoutAFileEveryCallProbes() {
        var probes = 0
        val probe = { { _: String -> probes++; false } }

        undrawableEmoji(groups, null, "build-1", probe)
        undrawableEmoji(groups, null, "build-1", probe)

        assertEquals(6, probes)
    }
}
