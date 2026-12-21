package com.fortind.zenith.timeline

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineFilterTest {

    @Test
    fun theDefaultAsksWhatTheServerDefaultsTo() {
        val body = JSONObject()
        TimelineFilter.Default.putRequest(body, FilterScope.Local)
        assertTrue(body.getBoolean("withRenotes"))
        assertFalse(body.getBoolean("withReplies"))
        assertFalse(body.getBoolean("withFiles"))
        assertTrue(body.getBoolean("withBots"))
        assertTrue(FilterScope.entries.all { TimelineFilter.Default.isDefaultFor(it) })
    }

    @Test
    fun followingUsesItsOwnParameterNames() {
        val body = JSONObject()
        TimelineFilter.Default.with(TimelineOption.Quotes, true).putRequest(body, FilterScope.Following)
        assertTrue(body.getBoolean("includeQuotes"))
        assertFalse(body.getBoolean("includeReplies"))
        assertFalse(body.getBoolean("includeNonPublic"))
        assertFalse(body.getBoolean("filesOnly"))
        assertTrue(body.getBoolean("includeBots"))
        assertFalse(body.has("withRenotes"))
    }

    @Test
    fun aListSendsOnlyWhatItsEndpointTakes() {
        val body = JSONObject()
        TimelineFilter.Default.putRequest(body, FilterScope.List)
        assertEquals(setOf("withRenotes", "withFiles"), body.keys().asSequence().toSet())
    }

    @Test
    fun repliesAndMediaOnlyExcludeEachOther() {
        val replies = TimelineFilter.Default.with(TimelineOption.Replies, true)
        val media = replies.with(TimelineOption.MediaOnly, true)
        assertFalse(media.has(TimelineOption.Replies))
        assertFalse(media.with(TimelineOption.Replies, true).has(TimelineOption.MediaOnly))
        assertFalse(TimelineFilter.decode("Replies,MediaOnly").has(TimelineOption.Replies))
    }

    @Test
    fun encodingRoundTripsAndSkipsUnknownNames() {
        val filter = TimelineFilter.Default.with(TimelineOption.Quotes, true).with(TimelineOption.Bots, false)
        assertEquals(filter, TimelineFilter.decode(filter.encode()))
        assertEquals(TimelineFilter(setOf(TimelineOption.Bots)), TimelineFilter.decode("Bots,Sparkles"))
        assertEquals(TimelineFilter(emptySet()), TimelineFilter.decode(""))
    }

    @Test
    fun streamedNotesAreCheckedAgainstTheFilter() {
        val noBotsNoRenotes = TimelineFilter(emptySet())
        val bot = testNote("n1").copy(user = testUser("b").copy(isBot = true))
        val renote = testNote("n2").copy(text = null, textMfm = emptyList(), renote = testNote("n3"))
        assertFalse(noBotsNoRenotes.accepts(FilterScope.Local, bot))
        assertFalse(noBotsNoRenotes.accepts(FilterScope.Local, renote))
        assertTrue(noBotsNoRenotes.accepts(FilterScope.List, bot))
        val mediaOnly = TimelineFilter.Default.with(TimelineOption.MediaOnly, true)
        assertFalse(mediaOnly.accepts(FilterScope.Home, testNote("n4")))
    }

    @Test
    fun antennasHaveNoFilterScope() {
        assertNull(FilterScope.of(TimelineKind.Lists, NoteCollection(CollectionKind.Antenna, "a")))
        assertNull(FilterScope.of(TimelineKind.Lists, null))
        assertEquals(FilterScope.List, FilterScope.of(TimelineKind.Lists, NoteCollection(CollectionKind.UserList, "l")))
    }
}
