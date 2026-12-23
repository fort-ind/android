package com.fortind.zenith.notifications

import com.fortind.zenith.auth.FortInstance
import com.fortind.zenith.net.optStringOrNull
import com.fortind.zenith.net.optWebUrlOrNull
import com.fortind.zenith.net.parseTimestamp
import com.fortind.zenith.net.webUrlMap
import org.json.JSONArray
import org.json.JSONObject
import com.fortind.zenith.mfm.plainDisplayName
import com.fortind.zenith.timeline.mergeContentWarning

enum class NotificationType(val apiName: String) {
    Mention("mention"),
    Reply("reply"),
    Quote("quote"),
    Renote("renote"),
    Reaction("reaction"),
    Follow("follow"),
    FollowRequest("receiveFollowRequest"),
    FollowRequestAccepted("followRequestAccepted"),
    Note("note"),
    Edited("edited"),
    PollEnded("pollEnded"),
    RoleAssigned("roleAssigned"),
    Achievement("achievementEarned"),
    App("app"),
    Login("login"),
    CreateToken("createToken"),
    ExportCompleted("exportCompleted"),
    ScheduledNotePosted("scheduledNotePosted"),
    ScheduledNoteFailed("scheduledNoteFailed"),
    ChatInvitation("chatRoomInvitationReceived"),
    Test("test"),
    Other("");

    companion object {
        fun fromApiName(name: String): NotificationType =
            entries.firstOrNull { it != Other && it.apiName == name } ?: Other
    }
}

data class NotificationActor(
    val id: String,
    val username: String,
    val host: String?,
    val name: String?,
    val avatarUrl: String?,
) {
    val displayName: String = plainDisplayName(name, username)

    val handle: String get() = if (host == null) "@$username" else "@$username@$host"

    val profileUrl: String get() = "https://${FortInstance.HOST}/$handle"
}

data class FortNotification(
    val id: String,
    val type: NotificationType,
    val createdAtMillis: Long,
    val actor: NotificationActor?,
    val noteId: String?,
    val notePreview: String?,
    val reaction: String?,
    val reactionEmojis: Map<String, String>,
    val title: String?,
    val body: String?,
    val isDirect: Boolean = false,
    val hasMyReaction: Boolean = false,
    val achievement: String? = null,
    val renotedNoteId: String? = null,
) {
    val groupKey: String?
        get() = when (type) {
            NotificationType.Reaction -> noteId?.let { "reaction:$it" }
            NotificationType.Renote -> (renotedNoteId ?: noteId)?.let { "renote:$it" }
            else -> null
        }

    val webUrl: String?
        get() = when {
            noteId != null -> "https://${FortInstance.HOST}/notes/$noteId"
            actor != null -> actor.profileUrl
            else -> null
        }
}

private const val DIRECT_VISIBILITY = "specified"

fun parseNotifications(array: JSONArray): List<FortNotification> =
    (0 until array.length()).mapNotNull { index -> array.optJSONObject(index)?.let(::parseNotification) }

fun parseNotification(json: JSONObject): FortNotification? {
    val id = json.optStringOrNull("id") ?: return null
    val type = NotificationType.fromApiName(json.optString("type"))
    val note = json.optJSONObject("note")
    val reaction = json.optStringOrNull("reaction")
    return FortNotification(
        id = id,
        type = type,
        createdAtMillis = parseTimestamp(json.optString("createdAt")),
        actor = (json.optJSONObject("user") ?: json.optJSONObject("invitation")?.optJSONObject("user"))?.let(::parseActor),
        noteId = note?.optStringOrNull("id"),
        notePreview = note?.let { it.displayContentWarning() ?: it.optStringOrNull("text") },
        reaction = reaction,
        reactionEmojis = note?.optJSONObject("reactionEmojis")?.webUrlMap().orEmpty(),
        title = json.optStringOrNull("header"),
        body = json.optStringOrNull("body") ?: json.optStringOrNull("reason") ?: json.optStringOrNull("message")
            ?: json.optJSONObject("invitation")?.optJSONObject("room")?.optStringOrNull("name"),
        isDirect = note?.optStringOrNull("visibility") == DIRECT_VISIBILITY,
        hasMyReaction = note?.optStringOrNull("myReaction") != null,
        achievement = json.optStringOrNull("achievement"),
        renotedNoteId = note?.optJSONObject("renote")?.optStringOrNull("id") ?: note?.optStringOrNull("renoteId"),
    )
}

private fun JSONObject.displayContentWarning(): String? =
    mergeContentWarning(optStringOrNull("cw"), optJSONObject("user")?.optStringOrNull("mandatoryCW"))

private fun parseActor(json: JSONObject): NotificationActor? {
    val id = json.optStringOrNull("id") ?: return null
    val username = json.optStringOrNull("username") ?: return null
    return NotificationActor(
        id = id,
        username = username,
        host = json.optStringOrNull("host"),
        name = json.optStringOrNull("name"),
        avatarUrl = json.optWebUrlOrNull("avatarUrl"),
    )
}
