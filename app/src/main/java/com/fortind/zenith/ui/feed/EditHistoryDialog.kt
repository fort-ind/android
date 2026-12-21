package com.fortind.zenith.ui.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.fortind.zenith.R
import com.fortind.zenith.timeline.Note
import com.fortind.zenith.timeline.NoteVersion
import com.fortind.zenith.ui.absoluteTime
import java.io.IOException

private sealed interface HistoryLoad {
    data object Loading : HistoryLoad
    data object Failed : HistoryLoad
    data class Loaded(val versions: List<NoteVersion>) : HistoryLoad
}

private class HistoryEntry(val label: String, val text: String?)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EditHistoryDialog(note: Note, load: suspend () -> List<NoteVersion>, reduceMotion: Boolean, onDismiss: () -> Unit) {
    var attempt by remember { mutableIntStateOf(0) }
    var state by remember(note.id) { mutableStateOf<HistoryLoad>(HistoryLoad.Loading) }
    LaunchedEffect(note.id, attempt) {
        state = HistoryLoad.Loading
        state = try {
            HistoryLoad.Loaded(load())
        } catch (_: IOException) {
            HistoryLoad.Failed
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.note_edit_history_title)) },
        text = {
            when (val current = state) {
                HistoryLoad.Loading -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    if (!reduceMotion) LoadingIndicator() else Text(stringResource(R.string.note_edit_history_loading))
                }
                HistoryLoad.Failed -> Text(stringResource(R.string.note_edit_history_failed))
                is HistoryLoad.Loaded -> HistoryList(entries(note, current.versions))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.note_edit_history_close)) } },
        dismissButton = if (state == HistoryLoad.Failed) {
            { TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.feed_retry)) } }
        } else {
            null
        },
    )
}

@Composable
private fun entries(note: Note, versions: List<NoteVersion>): List<HistoryEntry> {
    val currentLabel = stringResource(R.string.note_edit_history_current, absoluteTime(note.editedAtMillis ?: note.createdAtMillis))
    val unknown = stringResource(R.string.note_edit_history_unknown_time)
    val earlier = versions.map { version ->
        val written = version.writtenAtMillis?.let(::absoluteTime) ?: unknown
        HistoryEntry(stringResource(R.string.note_edit_history_version, written), version.text)
    }
    return listOf(HistoryEntry(currentLabel, note.text)) + earlier
}

@Composable
private fun HistoryList(entries: List<HistoryEntry>) {
    val noText = stringResource(R.string.note_edit_history_no_text)
    SelectionContainer {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.heightIn(max = 420.dp),
        ) {
            itemsIndexed(entries) { index, entry ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = if (index == 0) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            entry.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.takeIf { index != 0 }
                                ?: MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            entry.text?.takeIf(String::isNotBlank) ?: noText,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }
    }
}
