package com.fortind.zenith.ui.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.unit.dp
import com.fortind.zenith.R
import com.fortind.zenith.notifications.achievementText
import com.fortind.zenith.people.UserAchievement
import com.fortind.zenith.timeline.NoteUser
import com.fortind.zenith.ui.absoluteTime
import com.fortind.zenith.ui.feed.NoteEnvironment
import com.fortind.zenith.ui.feed.PersonNameSentence
import java.io.IOException

private sealed interface AchievementsLoad {
    data object Loading : AchievementsLoad
    data object Failed : AchievementsLoad
    data class Loaded(val achievements: List<UserAchievement>) : AchievementsLoad
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AchievementsDialog(
    person: NoteUser,
    environment: NoteEnvironment,
    load: suspend () -> List<UserAchievement>,
    reduceMotion: Boolean,
    onDismiss: () -> Unit,
    own: Boolean = false,
) {
    var attempt by remember { mutableIntStateOf(0) }
    var state by remember(person.id) { mutableStateOf<AchievementsLoad>(AchievementsLoad.Loading) }
    LaunchedEffect(person.id, attempt) {
        state = AchievementsLoad.Loading
        state = try {
            AchievementsLoad.Loaded(load())
        } catch (_: IOException) {
            AchievementsLoad.Failed
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.EmojiEvents, contentDescription = null) },
        title = {
            if (own) Text(stringResource(R.string.person_achievements_own_title)) else PersonNameSentence(R.string.person_achievements_title, person, environment)
        },
        text = {
            when (val current = state) {
                AchievementsLoad.Loading -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    if (!reduceMotion) LoadingIndicator() else Text(stringResource(R.string.search_loading))
                }
                AchievementsLoad.Failed -> Text(stringResource(R.string.person_achievements_failed))
                is AchievementsLoad.Loaded -> if (current.achievements.isEmpty()) {
                    Text(stringResource(R.string.person_achievements_empty))
                } else {
                    AchievementList(current.achievements)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.note_edit_history_close)) } },
        dismissButton = if (state == AchievementsLoad.Failed) {
            { TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.feed_retry)) } }
        } else {
            null
        },
    )
}

@Composable
private fun AchievementList(achievements: List<UserAchievement>) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.heightIn(max = 420.dp)) {
        items(achievements, key = { it.id }) { achievement ->
            val text = achievementText(achievement.id)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                Icon(
                    Icons.Filled.EmojiEvents,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(24.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = text?.let { stringResource(it.title) } ?: achievement.id,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.semantics { heading() },
                    )
                    text?.description?.let {
                        Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (achievement.unlockedAtMillis > 0L) {
                        Text(
                            stringResource(R.string.person_achievement_unlocked, absoluteTime(achievement.unlockedAtMillis)),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
