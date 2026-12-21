package com.fortind.zenith.ui.feed

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material3.CheckableDropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.fortind.zenith.R
import com.fortind.zenith.timeline.FilterScope
import com.fortind.zenith.timeline.TimelineFilter
import com.fortind.zenith.timeline.TimelineOption
import com.fortind.zenith.ui.StandaloneMenuGroup
import com.fortind.zenith.ui.handCursor

@Composable
fun TimelineFilterButton(
    scope: FilterScope?,
    filter: TimelineFilter,
    onChange: (FilterScope, TimelineFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val active = scope != null && !filter.isDefaultFor(scope)
    Box(modifier = modifier) {
        TooltipIconButton(
            label = stringResource(if (active) R.string.feed_filters_active else R.string.feed_filters),
            icon = if (active) Icons.Filled.FilterAlt else Icons.Outlined.FilterAlt,
            tint = if (active) MaterialTheme.colorScheme.primary else Color.Unspecified,
            enabled = scope != null,
            onClick = { open = true },
            modifier = Modifier.testTag("timeline:filters"),
        )
        if (scope != null) {
            DropdownMenuPopup(expanded = open, onDismissRequest = { open = false }) {
                StandaloneMenuGroup {
                    Text(
                        stringResource(R.string.feed_filters_title),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() },
                    )
                    scope.options.forEachIndexed { index, option ->
                        CheckableDropdownMenuItem(
                            checked = filter.has(option),
                            onCheckedChange = { checked -> onChange(scope, filter.with(option, checked)) },
                            text = { Text(stringResource(option.labelRes)) },
                            supportingText = option.hintRes?.let { hint -> { Text(stringResource(hint)) } },
                            shapes = MenuDefaults.itemShape(index, scope.options.size),
                            checkedLeadingIcon = { Icon(Icons.Filled.Check, contentDescription = null) },
                            modifier = Modifier.handCursor().testTag("timeline:filter:${option.name}"),
                        )
                    }
                }
            }
        }
    }
}

@get:StringRes
private val TimelineOption.labelRes: Int
    get() = when (this) {
        TimelineOption.Renotes -> R.string.feed_filter_renotes
        TimelineOption.Replies -> R.string.feed_filter_replies
        TimelineOption.Quotes -> R.string.feed_filter_quotes
        TimelineOption.NonPublic -> R.string.feed_filter_non_public
        TimelineOption.MediaOnly -> R.string.feed_filter_media_only
        TimelineOption.Bots -> R.string.feed_filter_bots
    }

@get:StringRes
private val TimelineOption.hintRes: Int?
    get() = when (this) {
        TimelineOption.Replies -> R.string.feed_filter_replies_hint
        TimelineOption.MediaOnly -> R.string.feed_filter_media_only_hint
        else -> null
    }
