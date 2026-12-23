package com.fortind.zenith.notifications

import android.content.res.Resources
import com.fortind.zenith.R
import com.fortind.zenith.timeline.Reactions

fun FortNotification.titleText(resources: Resources): String {
    val name = actor?.displayName ?: resources.getString(R.string.notifications_someone)
    return when (type) {
        NotificationType.Mention -> resources.getString(R.string.notifications_mention, name)
        NotificationType.Reply -> resources.getString(R.string.notifications_reply, name)
        NotificationType.Quote -> resources.getString(R.string.notifications_quote, name)
        NotificationType.Renote -> resources.getString(R.string.notifications_renote, name)
        NotificationType.Reaction -> resources.getString(R.string.notifications_reaction, name)
        NotificationType.Follow -> resources.getString(R.string.notifications_follow, name)
        NotificationType.FollowRequest -> resources.getString(R.string.notifications_follow_request, name)
        NotificationType.FollowRequestAccepted ->
            resources.getString(R.string.notifications_follow_request_accepted, name)
        NotificationType.Note -> resources.getString(R.string.notifications_note, name)
        NotificationType.Edited -> resources.getString(R.string.notifications_edited, name)
        NotificationType.PollEnded -> resources.getString(R.string.notifications_poll_ended)
        NotificationType.RoleAssigned -> resources.getString(R.string.notifications_role_assigned)
        NotificationType.Achievement -> achievementText(achievement)?.let { resources.getString(R.string.notifications_achievement_named, resources.getString(it.title)) }
            ?: resources.getString(R.string.notifications_achievement)
        NotificationType.Login -> resources.getString(R.string.notifications_login)
        NotificationType.CreateToken -> resources.getString(R.string.notifications_create_token)
        NotificationType.ExportCompleted -> resources.getString(R.string.notifications_export_completed)
        NotificationType.ScheduledNotePosted -> resources.getString(R.string.notifications_scheduled_posted)
        NotificationType.ScheduledNoteFailed -> resources.getString(R.string.notifications_scheduled_failed)
        NotificationType.ChatInvitation -> resources.getString(R.string.notifications_chat_invitation, name)
        NotificationType.Test -> resources.getString(R.string.notifications_test)
        NotificationType.App, NotificationType.Other -> title ?: resources.getString(R.string.notifications_generic)
    }
}

fun FortNotification.achievementDescription(resources: Resources): String? =
    achievementText(achievement)?.description?.let(resources::getString)

fun FortNotification.previewText(resources: Resources): String? = notePreview ?: body ?: achievementDescription(resources)

fun FortNotification.bodyText(): String? = bodyWith(notePreview ?: body)

fun FortNotification.systemBodyText(directBody: String, fallback: String? = null): String? =
    bodyWith(if (isDirect) directBody else notePreview ?: body ?: fallback)

private fun FortNotification.bodyWith(preview: String?): String? {
    val emoji = reaction?.takeIf { type == NotificationType.Reaction }?.let(Reactions::shortText)
    return when {
        emoji != null && preview != null -> "$emoji $preview"
        emoji != null -> emoji
        else -> preview
    }
}
