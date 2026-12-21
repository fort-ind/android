package com.fortind.zenith.notifications

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationGroupsTest {

    private fun reaction(id: String, noteId: String, person: String, emoji: String = "👍") =
        testNotification(id, NotificationType.Reaction).copy(
            noteId = noteId,
            reaction = emoji,
            actor = NotificationActor(person, person, null, null, null),
        )

    private fun renote(id: String, renoted: String, person: String) =
        testNotification(id, NotificationType.Renote).copy(
            noteId = "renote-$id",
            renotedNoteId = renoted,
            actor = NotificationActor(person, person, null, null, null),
        )

    @Test
    fun reactionsToOneNoteFromTwoPeopleBecomeOneRowAtTheOldestPosition() {
        val items = listOf(
            reaction("5", "a", "bob", "🎉"),
            testNotification("4"),
            reaction("3", "a", "alice"),
            reaction("2", "b", "carol"),
            reaction("1", "a", "dave"),
        )

        val rows = groupNotifications(items, window = 30)

        assertEquals(listOf("4", "2"), rows.filterIsInstance<NotificationRow.Single>().map { it.lead.id })
        val group = rows.last() as NotificationRow.Group
        assertEquals(listOf("5", "3", "1"), group.members.map { it.id })
        assertEquals(listOf("bob", "alice", "dave"), group.people.map { it.id })
        assertEquals(listOf(GroupedReaction("🎉", 1), GroupedReaction("👍", 2)), group.reactions)
        assertEquals("group:1", group.key)
    }

    @Test
    fun renotesGroupByTheRenotedNote() {
        val rows = groupNotifications(listOf(renote("2", "mine", "bob"), renote("1", "mine", "alice")), window = 30)

        val group = rows.single() as NotificationRow.Group
        assertEquals("2", group.lead.id)
    }

    @Test
    fun onePersonIsDrawnAsASingleRow() {
        val rows = groupNotifications(listOf(renote("2", "mine", "bob"), renote("1", "mine", "bob")), window = 30)

        assertEquals(NotificationRow.Single(renote("2", "mine", "bob")), rows.single())
    }

    @Test
    fun groupsDoNotReachAcrossAWindow() {
        val items = listOf(reaction("3", "a", "bob"), reaction("2", "a", "alice"), reaction("1", "a", "carol"))

        val rows = groupNotifications(items, window = 2)

        assertEquals(2, rows.size)
        assertTrue(rows[0] is NotificationRow.Group)
        assertTrue(rows[1] is NotificationRow.Single)
    }

    @Test
    fun theRenotedNoteAndTheAchievementAreParsed() {
        val renoteJson = JSONObject()
            .put("id", "n1")
            .put("type", "renote")
            .put("createdAt", "2026-12-20T00:00:00.000Z")
            .put("note", JSONObject().put("id", "r1").put("renote", JSONObject().put("id", "mine")))
        assertEquals("renote:mine", parseNotification(renoteJson)!!.groupKey)

        val achievementJson = JSONObject()
            .put("id", "n2")
            .put("type", "achievementEarned")
            .put("createdAt", "2026-12-20T00:00:00.000Z")
            .put("achievement", "notes1")
        val parsed = parseNotification(achievementJson)!!
        assertEquals("notes1", parsed.achievement)
        assertNull(parsed.groupKey)
        assertEquals(R_TITLE_NOTES1, achievementText("notes1")?.title)
        assertNull(achievementText("sparkles"))
    }

    private companion object {
        val R_TITLE_NOTES1 = com.fortind.zenith.R.string.achievement_title_notes1
    }
}
