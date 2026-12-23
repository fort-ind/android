package com.fortind.zenith.chat

import com.fortind.zenith.auth.ChatAvailability
import com.fortind.zenith.mfm.toPlainText
import com.fortind.zenith.net.ApiErrorCodes
import com.fortind.zenith.net.HttpStatusException
import com.fortind.zenith.net.MissingPermissionException
import com.fortind.zenith.net.isRateLimited
import com.fortind.zenith.people.UserDetail
import com.fortind.zenith.timeline.NoteFile
import com.fortind.zenith.timeline.NoteUser
import com.fortind.zenith.timeline.Reactions
import java.io.IOException
import java.util.Calendar
import java.util.TimeZone

const val MAX_CHAT_TEXT = 2_000
const val CHAT_COUNTER_FROM = 1_500
const val MAX_ROOM_NAME = 256
const val MAX_ROOM_DESCRIPTION = 1_024
const val MAX_ROOM_MEMBERS = 30
const val CHAT_GROUP_GAP_MS = 5 * 60_000L
private const val PREVIEW_CHARS = 120
private val Whitespace = Regex("\\s+")

fun chatDraftSlot(key: ConversationKey): String = "chat:${key.encode()}"

fun chatLength(text: CharSequence): Int = text.length

fun ChatMessage.previewText(): String? = textMfm.toPlainText().replace(Whitespace, " ").trim().take(PREVIEW_CHARS).ifEmpty { null }

fun List<ChatMessage>.mergedWith(added: List<ChatMessage>): List<ChatMessage> {
    if (added.isEmpty()) return this
    val byId = associateByTo(LinkedHashMap()) { it.id }
    added.forEach { byId[it.id] = it }
    return byId.values.sortedWith(compareBy({ it.createdAtMillis }, { it.id }))
}

fun ChatMessage.withReaction(reaction: ChatReaction, added: Boolean): ChatMessage {
    val present = reactions.any { it.sameAs(reaction) }
    return when {
        added == present -> this
        added -> copy(reactions = reactions + reaction)
        else -> copy(reactions = reactions.filterNot { it.sameAs(reaction) })
    }
}

data class ReactionChip(val reaction: String, val count: Int, val mine: Boolean, val users: List<NoteUser>)

fun ChatMessage.reactionChips(myUserId: String?): List<ReactionChip> =
    reactions.groupBy { Reactions.keyFor(it.reaction) }.map { (_, same) ->
        ReactionChip(
            reaction = same.first().reaction,
            count = same.size,
            mine = if (toRoomId == null) fromUserId != myUserId else same.any { it.user?.id == myUserId },
            users = same.mapNotNull { it.user },
        )
    }

enum class SendBlock { ReadOnly, MissingPermission, TheyCannotChat, TheyBlockedYou, YouBlockedThem, Suspended, FollowersOnly, FollowingOnly, MutualsOnly, NoOne }

fun sendBlock(
    availability: ChatAvailability,
    canWrite: Boolean,
    person: UserDetail?,
    theyWroteBefore: Boolean,
): SendBlock? = when {
    !canWrite -> SendBlock.MissingPermission
    availability != ChatAvailability.Available -> SendBlock.ReadOnly
    person == null -> null
    person.isSuspended -> SendBlock.Suspended
    person.isBlocked -> SendBlock.TheyBlockedYou
    person.isBlocking -> SendBlock.YouBlockedThem
    !person.canChat -> SendBlock.TheyCannotChat
    theyWroteBefore -> null
    else -> person.scopeRefusal()
}

private fun UserDetail.scopeRefusal(): SendBlock? = when (chatScope) {
    ChatScope.Everyone -> null
    ChatScope.Followers -> SendBlock.FollowersOnly.takeUnless { isFollowing }
    ChatScope.Following -> SendBlock.FollowingOnly.takeUnless { isFollowed }
    ChatScope.Mutual -> SendBlock.MutualsOnly.takeUnless { isFollowing && isFollowed }
    ChatScope.None -> SendBlock.NoOne
}

fun canStartChat(person: UserDetail, myUserId: String?, availability: ChatAvailability): Boolean =
    myUserId != null && person.id != myUserId && person.user.host == null && !person.isSuspended &&
        person.canChat && availability == ChatAvailability.Available

enum class SendFailure { Offline, RateLimited, Blocked, Refused, NoSuchUser, NoSuchRoom, FileGone, MissingPermission, TooLong }

fun IOException.toSendFailure(): SendFailure = when {
    this is MissingPermissionException -> SendFailure.MissingPermission
    isRateLimited -> SendFailure.RateLimited
    this !is HttpStatusException -> SendFailure.Offline
    apiErrorCode == ApiErrorCodes.YOU_HAVE_BEEN_BLOCKED -> SendFailure.Blocked
    apiErrorCode == ApiErrorCodes.NO_SUCH_USER -> SendFailure.NoSuchUser
    apiErrorCode == ApiErrorCodes.NO_SUCH_ROOM -> SendFailure.NoSuchRoom
    apiErrorCode == ApiErrorCodes.NO_SUCH_FILE -> SendFailure.FileGone
    apiErrorCode == ApiErrorCodes.INTERNAL_ERROR -> SendFailure.Refused
    code in 500..599 -> SendFailure.Offline
    else -> SendFailure.Refused
}

data class OutgoingMessage(
    val localId: String,
    val createdAtMillis: Long,
    val text: String?,
    val file: NoteFile?,
    val failure: SendFailure? = null,
)

sealed interface ChatRow {
    val key: String

    data class Day(val startMillis: Long) : ChatRow {
        override val key: String get() = "day:$startMillis"
    }

    data class Bubble(
        override val key: String,
        val message: ChatMessage?,
        val outgoing: OutgoingMessage?,
        val mine: Boolean,
        val startsGroup: Boolean,
        val endsGroup: Boolean,
        val createdAtMillis: Long,
    ) : ChatRow
}

private class RowSource(val key: String, val senderId: String?, val at: Long, val message: ChatMessage?, val outgoing: OutgoingMessage?)

fun chatRows(
    messages: List<ChatMessage>,
    outgoing: List<OutgoingMessage>,
    myUserId: String?,
    localKeys: Map<String, String> = emptyMap(),
    zone: TimeZone = TimeZone.getDefault(),
): List<ChatRow> {
    val sources = messages.map { RowSource(localKeys[it.id] ?: it.id, it.fromUserId, it.createdAtMillis, it, null) } +
        outgoing.map { RowSource(it.localId, myUserId, it.createdAtMillis, null, it) }
    val calendar = Calendar.getInstance(zone)
    val days = sources.map { startOfDay(it.at, calendar) }
    val rows = ArrayList<ChatRow>(sources.size + 8)
    for (index in sources.indices.reversed()) {
        val source = sources[index]
        rows += ChatRow.Bubble(
            key = source.key,
            message = source.message,
            outgoing = source.outgoing,
            mine = source.senderId == myUserId,
            startsGroup = index == 0 || days[index - 1] != days[index] || !sameGroup(sources[index - 1], source),
            endsGroup = index == sources.lastIndex || days[index + 1] != days[index] || !sameGroup(source, sources[index + 1]),
            createdAtMillis = source.at,
        )
        if (index == 0 || days[index - 1] != days[index]) rows += ChatRow.Day(days[index])
    }
    return rows
}

private fun sameGroup(earlier: RowSource, later: RowSource): Boolean =
    earlier.senderId == later.senderId && later.at - earlier.at <= CHAT_GROUP_GAP_MS

fun startOfDay(millis: Long, calendar: Calendar = Calendar.getInstance()): Long {
    calendar.timeInMillis = millis
    calendar.set(Calendar.HOUR_OF_DAY, 0)
    calendar.set(Calendar.MINUTE, 0)
    calendar.set(Calendar.SECOND, 0)
    calendar.set(Calendar.MILLISECOND, 0)
    return calendar.timeInMillis
}

data class ChatConversation(
    val key: ConversationKey,
    val user: NoteUser?,
    val room: ChatRoom?,
    val last: ChatMessage?,
    val unread: Boolean,
) {
    val sortMillis: Long get() = last?.createdAtMillis ?: room?.createdAtMillis ?: 0L
}

fun ChatMessage.isUnreadFor(myUserId: String): Boolean = fromUserId != myUserId && isRead == false

fun conversationsOf(history: List<ChatMessage>, myUserId: String): List<ChatConversation> =
    history.mapNotNull { message ->
        val key = message.conversation(myUserId) ?: return@mapNotNull null
        ChatConversation(
            key = key,
            user = if (key is ConversationKey.Person) message.otherUser(myUserId) else null,
            room = message.toRoom,
            last = message,
            unread = message.isUnreadFor(myUserId),
        )
    }.distinctBy { it.key }

fun roomConversations(history: List<ChatConversation>, rooms: List<ChatRoom>): List<ChatConversation> {
    val current = rooms.associateBy { it.id }
    val withMessages = history.map { row -> row.room?.let { row.copy(room = current[it.id] ?: it) } ?: row }
    val shown = withMessages.mapTo(HashSet()) { it.key }
    val silent = rooms.distinctBy { it.id }
        .map { ChatConversation(ConversationKey.Room(it.id), user = null, room = it, last = null, unread = false) }
        .filter { it.key !in shown }
    return (withMessages + silent).sortedByDescending { it.sortMillis }
}
