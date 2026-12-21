package com.fortind.zenith.ui.people

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.fortind.zenith.R
import com.fortind.zenith.people.UserDetail
import com.fortind.zenith.people.UserRole
import com.fortind.zenith.ui.feed.NoteEnvironment
import com.fortind.zenith.ui.mfm.MfmContent
import java.text.DateFormat
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val RoleColor = Regex("#[0-9a-fA-F]{6}")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PersonAboutContent(detail: UserDetail, environment: NoteEnvironment, modifier: Modifier = Modifier, onAchievements: (() -> Unit)? = null) {
    val textEnvironment = remember(detail.user, environment.mfm) { environment.mfm.writtenBy(detail.user, environment.userEmoji(detail.user)) }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        detail.memo?.let { memo -> MemoCard(memo) }
        if (detail.bioMfm.isNotEmpty()) {
            SelectionContainer {
                MfmContent(detail.bioMfm, textEnvironment, style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (detail.roles.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                detail.roles.forEach { RoleTag(it) }
            }
        }
        detail.location?.let { AboutLine(stringResource(R.string.person_about_location), it) }
        remember(detail.birthday) { detail.birthday?.let(::monthAndDay) }?.let { AboutLine(stringResource(R.string.person_about_birthday), it) }
        if (detail.createdAtMillis > 0L) {
            val joined = remember(detail.createdAtMillis) { DateFormat.getDateInstance(DateFormat.LONG).format(Date(detail.createdAtMillis)) }
            AboutLine(stringResource(R.string.person_about_joined), joined)
        }
        if (onAchievements != null && detail.user.host == null) {
            TextButton(
                onClick = onAchievements,
                contentPadding = ButtonDefaults.TextButtonWithIconContentPadding,
                modifier = Modifier
                    .offset(x = -ButtonDefaults.TextButtonWithIconContentPadding.calculateStartPadding(LayoutDirection.Ltr))
                    .testTag("person:achievements"),
            ) {
                Icon(Icons.Filled.EmojiEvents, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.person_achievements))
            }
        }
        detail.fields.forEach { field ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                MfmContent(
                    field.nameMfm,
                    textEnvironment,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (detail.isVerified(field)) {
                        Icon(
                            imageVector = Icons.Filled.Verified,
                            contentDescription = stringResource(R.string.person_field_verified),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    SelectionContainer(modifier = Modifier.weight(1f, fill = false)) {
                        MfmContent(field.valueMfm, textEnvironment, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun MemoCard(memo: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().testTag("person:memo:card"),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stringResource(R.string.person_memo_heading),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SelectionContainer {
                Text(memo, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun AboutLine(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoleTag(role: UserRole) {
    val outline = MaterialTheme.colorScheme.outlineVariant
    val edge = remember(role.color, outline) { role.color?.takeIf(RoleColor::matches)?.let(::parseRoleColor) ?: outline }
    val tag = @Composable {
        Surface(shape = MaterialTheme.shapes.small, border = BorderStroke(1.dp, edge), color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                role.iconUrl?.takeIf { it.startsWith("https://") }?.let { url ->
                    AsyncImage(model = url, contentDescription = null, modifier = Modifier.size(16.dp))
                }
                Text(role.name, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
    val description = role.description?.takeIf { it.isNotBlank() }
    if (description == null) {
        tag()
    } else {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
            tooltip = { PlainTooltip { Text(description) } },
            state = rememberTooltipState(),
        ) { tag() }
    }
}

private fun parseRoleColor(hex: String): Color = Color(hex.removePrefix("#").toInt(16).toLong() or 0xFF000000L)

private fun monthAndDay(birthday: String): String? = try {
    val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(birthday) ?: return null
    val pattern = android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), "MMMMd")
    SimpleDateFormat(pattern, Locale.getDefault()).format(parsed)
} catch (_: ParseException) {
    null
}
