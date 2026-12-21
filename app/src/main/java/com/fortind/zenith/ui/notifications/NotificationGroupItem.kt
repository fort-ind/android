package com.fortind.zenith.ui.notifications

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.fortind.zenith.R
import com.fortind.zenith.notifications.NotificationRow
import com.fortind.zenith.notifications.NotificationType
import com.fortind.zenith.notifications.previewText
import com.fortind.zenith.timeline.Reactions
import com.fortind.zenith.ui.Avatar
import com.fortind.zenith.ui.contextMenuTrigger
import com.fortind.zenith.ui.feed.HostedPopup
import com.fortind.zenith.ui.feed.PopupAnchor
import com.fortind.zenith.ui.feed.ReactionGlyph
import com.fortind.zenith.ui.feed.hostedPopupAnchor
import com.fortind.zenith.ui.pointerHover
import com.fortind.zenith.ui.relativeTime
import com.fortind.zenith.ui.social.LocalNoteEnvironment

private const val MAX_FACES = 6
private const val GROUP_REACTION_SIZE_DP = 22

@Composable
internal fun NotificationGroupItem(
    group: NotificationRow.Group,
    shapes: ListItemShapes,
    now: Long,
    actions: NotificationActions,
    modifier: Modifier = Modifier,
) {
    val lead = group.lead
    var menuOpen by remember { mutableStateOf(false) }
    var menuOffset by remember { mutableStateOf(DpOffset.Zero) }
    var hovered by remember { mutableStateOf(false) }
    val menuAnchor = remember { PopupAnchor() }
    val showMenu = { offset: DpOffset ->
        menuOffset = offset
        menuOpen = true
    }
    val colors = ListItemDefaults.segmentedColors(
        containerColor = if (hovered) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer,
    )
    Box(modifier = modifier) {
        SegmentedListItem(
            onClick = { actions.open(lead) },
            shapes = shapes,
            onLongClick = { showMenu(DpOffset.Zero) },
            onLongClickLabel = stringResource(R.string.notifications_item_menu_label),
            leadingContent = { NotificationAvatar(lead, onOpenActor = { actions.openActor(lead) }) },
            supportingContent = { GroupDetails(group) },
            trailingContent = {
                Text(
                    text = remember(lead.createdAtMillis, now) { relativeTime(lead.createdAtMillis, now) },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            colors = colors,
            modifier = Modifier
                .fillMaxWidth()
                .hostedPopupAnchor(menuAnchor)
                .pointerHover { hovered = it }
                .contextMenuTrigger(onOpen = showMenu),
        ) {
            Text(text = groupTitle(group), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        HostedPopup(menuAnchor, menuOpen) {
            DropdownMenu(expanded = true, onDismissRequest = { menuOpen = false }, offset = menuOffset) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.notifications_menu_open)) },
                    onClick = {
                        menuOpen = false
                        actions.open(lead)
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.notifications_menu_copy_link)) },
                    onClick = {
                        menuOpen = false
                        actions.copyLink(lead)
                    },
                )
            }
        }
    }
}

@Composable
private fun groupTitle(group: NotificationRow.Group): String {
    val people = group.people
    val renote = group.lead.type == NotificationType.Renote
    val first = people[0].displayName
    val second = people[1].displayName
    val others = people.size - 2
    return when {
        others == 0 -> stringResource(
            if (renote) R.string.notifications_renote_group_two else R.string.notifications_reaction_group_two,
            first,
            second,
        )
        else -> pluralStringResource(
            if (renote) R.plurals.notifications_renote_group_more else R.plurals.notifications_reaction_group_more,
            others,
            first,
            second,
            others,
        )
    }
}

@Composable
private fun GroupDetails(group: NotificationRow.Group) {
    val environment = LocalNoteEnvironment.current
    val preview = group.lead.previewText(LocalResources.current)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val others = group.people.drop(1)
        val facesLabel = others.joinToString(", ") { it.displayName }
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clearAndSetSemantics { contentDescription = facesLabel },
        ) {
            others.take(MAX_FACES).forEach { person -> Avatar(name = person.displayName, url = person.avatarUrl, size = 24.dp) }
            if (others.size > MAX_FACES) {
                Text(
                    stringResource(R.string.notifications_group_more_people, others.size - MAX_FACES),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val reactions = if (group.lead.type == NotificationType.Reaction) group.reactions else emptyList()
        if (reactions.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val emojis = group.reactionEmojis
                reactions.forEach { grouped ->
                    val name = Reactions.spokenName(grouped.reaction)
                    val spoken = if (grouped.count > 1) {
                        pluralStringResource(R.plurals.notifications_group_reaction_count, grouped.count, name, grouped.count)
                    } else {
                        name
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.clearAndSetSemantics { contentDescription = spoken },
                    ) {
                        ReactionGlyph(grouped.reaction, emojis, environment, sizeDp = GROUP_REACTION_SIZE_DP)
                        if (grouped.count > 1) {
                            Text(
                                grouped.count.toString(),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        if (preview != null) {
            Text(
                text = preview,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
