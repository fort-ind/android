package com.fortind.zenith.ui.mfm

import com.fortind.zenith.auth.FortInstance
import com.fortind.zenith.mfm.MfmMention
import org.junit.Assert.assertEquals
import org.junit.Test

class MentionUrlTest {
    private val home = "https://${FortInstance.HOST}"

    @Test
    fun aMentionWithoutAHostBelongsToTheAuthorsServer() {
        assertEquals("$home/@alice", mentionUrl(MfmMention("alice", null), authorHost = null))
        assertEquals("$home/@alice@remote.example", mentionUrl(MfmMention("alice", null), authorHost = "remote.example"))
    }

    @Test
    fun aShortMentionOpensThePersonTheServerNamed() {
        val handles = listOf("@name.bsky.social@bsky.brid.gy", "@kel@ohai.example")

        assertEquals(
            "$home/@name.bsky.social@bsky.brid.gy",
            mentionUrl(MfmMention("name.bsky.social", null), authorHost = "wafrn.example", mentionHandles = handles),
        )
    }

    @Test
    fun aShortMentionOfSomeoneHereOpensThemHere() {
        assertEquals("$home/@Bob", mentionUrl(MfmMention("Bob", null), authorHost = "remote.example", mentionHandles = listOf("@bob")))
    }

    @Test
    fun namesakesResolveToTheAuthorsServer() {
        val author = "remote.example"
        val listed = listOf("@alice@other.example", "@alice@Remote.example")
        val unlisted = listOf("@alice@other.example", "@alice@third.example")

        assertEquals("$home/@alice@$author", mentionUrl(MfmMention("alice", null), author, listed))
        assertEquals("$home/@alice@$author", mentionUrl(MfmMention("alice", null), author, unlisted))
    }

    @Test
    fun aWrittenHostWins() {
        assertEquals("$home/@alice@other.example", mentionUrl(MfmMention("alice", "other.example"), authorHost = "remote.example"))
    }
}
