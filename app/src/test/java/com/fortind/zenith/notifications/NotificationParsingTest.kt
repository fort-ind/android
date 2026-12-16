package com.fortind.zenith.notifications

import java.time.Instant
import org.json.JSONArray
import com.fortind.zenith.timeline.Reactions
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotificationParsingTest {

    private fun user(id: String = "u1", username: String = "alice", host: String? = null, name: String? = "Alice") =
        JSONObject()
            .put("id", id)
            .put("username", username)
            .put("host", host ?: JSONObject.NULL)
            .put("name", name ?: JSONObject.NULL)
            .put("avatarUrl", "https://cdn.example/$username.png")

    private fun note(id: String = "note1", text: String? = "hello", cw: String? = null) = JSONObject()
        .put("id", id)
        .put("text", text ?: JSONObject.NULL)
        .put("cw", cw ?: JSONObject.NULL)
        .put("reactionEmojis", JSONObject().put("blobcat@remote.example", "https://cdn.example/blobcat.png").put("bad@remote.example", "javascript:1"))

    private fun base(type: String) = JSONObject()
        .put("id", "n1")
        .put("createdAt", "2025-10-28T10:00:00.000Z")
        .put("type", type)

    @Test
    fun aRemoteEmojiReactionCarriesItsImage() {
        val json = base("reaction").put("user", user()).put("note", note()).put("reaction", ":blobcat@remote.example:")

        val parsed = parseNotification(json)!!

        assertEquals(NotificationType.Reaction, parsed.type)
        assertEquals(mapOf("blobcat@remote.example" to "https://cdn.example/blobcat.png"), parsed.reactionEmojis)
        assertEquals("https://cdn.example/blobcat.png", Reactions.emojiUrl(parsed.reaction!!, parsed.reactionEmojis) { "local/$it" })
        assertEquals("note1", parsed.noteId)
        assertEquals("hello", parsed.notePreview)
        assertEquals("Alice", parsed.actor?.displayName)
        assertEquals(Instant.parse("2025-10-28T10:00:00.000Z").toEpochMilli(), parsed.createdAtMillis)
    }

    @Test
    fun aLocalEmojiReactionIsNamedPlainlyAndLoadedFromThisInstance() {
        val sent = note().put("reactionEmojis", JSONObject())
        val parsed = parseNotification(base("reaction").put("user", user()).put("note", sent).put("reaction", ":blobcat@.:"))!!

        assertEquals("local/blobcat", Reactions.emojiUrl(parsed.reaction!!, parsed.reactionEmojis) { "local/$it" })
        assertEquals(":blobcat: hello", parsed.systemBodyText("neutral"))
    }

    @Test
    fun unicodeReactionIsKeptAsSent() {
        val json = base("reaction").put("user", user()).put("note", note()).put("reaction", "👍")

        val parsed = parseNotification(json)!!

        assertEquals("👍", parsed.reaction)
    }

    @Test
    fun aDirectNoteIsRedactedOnlyInSystemNotifications() {
        val json = base("mention").put("user", user()).put("note", note(text = "secret").put("visibility", "specified"))

        val parsed = parseNotification(json)!!

        assertEquals(true, parsed.isDirect)
        assertEquals("secret", parsed.bodyText())
        assertEquals("neutral", parsed.systemBodyText("neutral"))
    }

    @Test
    fun aReactionToADirectNoteKeepsItsEmojiButNotTheText() {
        val json = base("reaction").put("user", user()).put("note", note(text = "secret").put("visibility", "specified")).put("reaction", "👍")

        assertEquals("👍 neutral", parseNotification(json)!!.systemBodyText("neutral"))
    }

    @Test
    fun otherVisibilitiesKeepTheirTextInSystemNotifications() {
        val followers = base("mention").put("user", user()).put("note", note(text = "hi").put("visibility", "followers"))

        assertEquals("hi", parseNotification(followers)!!.systemBodyText("neutral"))
    }

    @Test
    fun aDirectNotesContentWarningIsRedactedToo() {
        val json = base("mention").put("user", user()).put("note", note(text = "secret", cw = "cw").put("visibility", "specified"))

        assertEquals("neutral", parseNotification(json)!!.systemBodyText("neutral"))
    }

    @Test
    fun contentWarningIsPreferredOverTheNoteText() {
        val json = base("mention").put("user", user()).put("note", note(text = "secret", cw = "spoilers"))

        assertEquals("spoilers", parseNotification(json)!!.notePreview)
    }

    @Test
    fun notificationsWithANoteLinkToTheNote() {
        val json = base("reply").put("user", user()).put("note", note(id = "abc123"))

        assertEquals("https://social.fort1nd.com/notes/abc123", parseNotification(json)!!.webUrl)
    }

    @Test
    fun followLinksToTheProfileAndQualifiesRemoteUsers() {
        val local = parseNotification(base("follow").put("user", user()))!!
        val remote = parseNotification(base("follow").put("user", user(username = "bob", host = "example.org")))!!

        assertEquals("https://social.fort1nd.com/@alice", local.webUrl)
        assertEquals("https://social.fort1nd.com/@bob@example.org", remote.webUrl)
    }

    @Test
    fun nullNameFallsBackToTheUsernameInsteadOfTheWordNull() {
        val parsed = parseNotification(base("follow").put("user", user(name = null)))!!

        assertNull(parsed.actor?.name)
        assertEquals("alice", parsed.actor?.displayName)
    }

    @Test
    fun unknownTypesBecomeOtherWithNoLink() {
        val parsed = parseNotification(base("someTypeFromTheFuture"))!!

        assertEquals(NotificationType.Other, parsed.type)
        assertNull(parsed.actor)
        assertNull(parsed.webUrl)
    }

    @Test
    fun appNotificationsCarryTheirHeaderAndBody() {
        val parsed = parseNotification(
            base("app").put("header", "Backup done").put("body", "All saved").put("icon", JSONObject.NULL)
        )!!

        assertEquals(NotificationType.App, parsed.type)
        assertEquals("Backup done", parsed.title)
        assertEquals("All saved", parsed.body)
    }

    @Test
    fun followRequestsKeepTheRequesterForAcceptAndReject() {
        val parsed = parseNotification(base("receiveFollowRequest").put("user", user(id = "requester")))!!

        assertEquals(NotificationType.FollowRequest, parsed.type)
        assertEquals("requester", parsed.actor?.id)
    }

    @Test
    fun entriesWithoutAnIdAreSkipped() {
        val array = JSONArray()
            .put(base("follow").put("user", user()))
            .put(JSONObject().put("type", "follow"))
            .put(base("mention").put("id", "n2").put("user", user()).put("note", note()))

        val parsed = parseNotifications(array)

        assertEquals(listOf("n1", "n2"), parsed.map { it.id })
    }

    @Test
    fun unreadCountPrefersTheNumericField() {
        assertEquals(7, parseUnreadCount(JSONObject().put("unreadNotificationsCount", 7).put("hasUnreadNotification", true)))
    }

    @Test
    fun unreadCountFallsBackToTheBooleanFlag() {
        assertEquals(1, parseUnreadCount(JSONObject().put("hasUnreadNotification", true)))
        assertEquals(0, parseUnreadCount(JSONObject().put("hasUnreadNotification", false)))
        assertEquals(0, parseUnreadCount(JSONObject()))
    }
}
