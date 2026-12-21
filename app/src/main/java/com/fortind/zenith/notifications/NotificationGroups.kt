package com.fortind.zenith.notifications

import com.fortind.zenith.timeline.Reactions

sealed interface NotificationRow {
    val key: String
    val lead: FortNotification

    data class Single(override val lead: FortNotification) : NotificationRow {
        override val key: String get() = lead.id
    }

    data class Group(val members: List<FortNotification>, val people: List<NotificationActor>) : NotificationRow {
        override val lead: FortNotification get() = members.first()
        override val key: String get() = "group:${members.last().id}"

        val reactions: List<GroupedReaction>
            get() {
                val counts = LinkedHashMap<String, Int>()
                members.forEach { member ->
                    val reaction = member.reaction?.let(Reactions::keyFor) ?: return@forEach
                    counts[reaction] = (counts[reaction] ?: 0) + 1
                }
                return counts.entries.take(MAX_GROUP_REACTIONS).map { (reaction, count) -> GroupedReaction(reaction, count) }
            }

        val reactionEmojis: Map<String, String>
            get() = members.fold(emptyMap()) { all, member -> all + member.reactionEmojis }
    }
}

data class GroupedReaction(val reaction: String, val count: Int)

const val MAX_GROUP_REACTIONS = 8

fun groupNotifications(items: List<FortNotification>, window: Int): List<NotificationRow> =
    items.chunked(window.coerceAtLeast(1)).flatMap(::groupWindow)

private fun groupWindow(window: List<FortNotification>): List<NotificationRow> {
    val builders = ArrayList<GroupBuilder>()
    val byKey = HashMap<String, GroupBuilder>()
    window.forEachIndexed { index, notification ->
        val key = notification.groupKey
        val builder = key?.let(byKey::get) ?: GroupBuilder().also { builder ->
            builders += builder
            if (key != null) byKey[key] = builder
        }
        builder.members += notification
        builder.oldestIndex = index
    }
    return builders.sortedBy { it.oldestIndex }.map { it.toRow() }
}

private class GroupBuilder {
    val members = ArrayList<FortNotification>()
    var oldestIndex = 0

    fun toRow(): NotificationRow {
        val people = members.mapNotNull { it.actor }.distinctBy { it.id }
        return if (people.size < 2) NotificationRow.Single(members.first()) else NotificationRow.Group(members.toList(), people)
    }
}
