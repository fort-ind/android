package com.fortind.zenith.timeline

import com.fortind.zenith.mfm.MfmText
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContentWarningTest {

    @Test
    fun noForcedWarningKeepsTheNotesOwn() {
        assertNull(mergeContentWarning(null, null))
        assertEquals("spoilers", mergeContentWarning("spoilers", null))
        assertEquals("", mergeContentWarning("", null))
    }

    @Test
    fun emptyOwnWarningTakesTheForcedOne() {
        assertEquals("nsfw", mergeContentWarning(null, "nsfw"))
        assertEquals("nsfw", mergeContentWarning("", "nsfw"))
    }

    @Test
    fun forcedWarningIsAppendedOnce() {
        assertEquals("spoilers, nsfw", mergeContentWarning("spoilers", "nsfw"))
        assertEquals("nsfw, spoilers", mergeContentWarning("nsfw, spoilers", "nsfw"))
        assertEquals("very nsfw", mergeContentWarning("very nsfw", "nsfw"))
    }

    @Test
    fun forcedWarningInsideAWordIsStillAppended() {
        assertEquals("nsfwish, nsfw", mergeContentWarning("nsfwish", "nsfw"))
        assertEquals("nsfw_art, nsfw", mergeContentWarning("nsfw_art", "nsfw"))
        assertEquals("cw-nsfw", mergeContentWarning("cw-nsfw", "nsfw"))
    }

    @Test
    fun parsedNoteShowsTheMergedWarningButKeepsItsOwn() {
        val json = JSONObject()
            .put("id", "n1")
            .put("createdAt", "2026-12-20T00:00:00.000Z")
            .put("text", "hello")
            .put("cw", JSONObject.NULL)
            .put("user", JSONObject().put("id", "u1").put("username", "alice").put("mandatoryCW", "politics"))
        val note = requireNotNull(parseNote(json))
        assertNull(note.cw)
        assertEquals(listOf(MfmText("politics")), note.cwMfm)
        assertEquals("politics", note.user.mandatoryCw)
    }
}
