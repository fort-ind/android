package com.fortind.zenith.ui.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.fortind.zenith.R
import com.fortind.zenith.timeline.Note
import com.fortind.zenith.timeline.TimelineKind
import com.fortind.zenith.ui.collectNearListEnd
import com.fortind.zenith.ui.scrollbar
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import com.fortind.zenith.ui.SkeletonPosts

private const val LOAD_MORE_THRESHOLD = 5
private const val LOAD_NEWER_THRESHOLD = 5
private const val VISIBLE_DEBOUNCE_MS = 500L
private const val NOTE_PREFIX_EXCLUDED = "feed:"

private fun visibleNoteKeys(items: List<LazyListItemInfo>): Set<String> {
    val keys = LinkedHashSet<String>(items.size)
    for (index in items.indices) {
        val key = items[index].key as? String ?: continue
        if (!key.startsWith(NOTE_PREFIX_EXCLUDED)) keys += key
    }
    return keys
}

class TimelineListCallbacks(
    val onLoadMore: () -> Unit,
    val onRetry: () -> Unit,
    val onRefresh: () -> Unit,
    val onShowPending: () -> Unit,
    val onLogIn: () -> Unit,
    val onAtTop: (Boolean) -> Unit,
    val onVisibleNotes: (Set<String>) -> Unit,
    val onLoadNewer: () -> Unit = {},
)

@OptIn(FlowPreview::class)
@Composable
fun TimelineList(
    kind: TimelineKind?,
    timeline: TimelineState,
    listState: LazyListState,
    environment: NoteEnvironment,
    noteCallbacks: NoteCallbacks,
    callbacks: TimelineListCallbacks,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null,
    banner: (@Composable () -> Unit)? = null,
    fullHeader: (@Composable () -> Unit)? = null,
    stickyHeader: (@Composable () -> Unit)? = null,
    pinned: List<Note> = emptyList(),
    emptyBody: Int? = null,
) {
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val topThreshold = with(LocalDensity.current) { 48.dp.roundToPx() }
    val current by rememberUpdatedState(callbacks)
    val atTop by remember(listState, topThreshold) {
        computedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < topThreshold }
    }
    val newerRowIndex by rememberUpdatedState(listOf(fullHeader, stickyHeader, header, banner).count { it != null } + pinned.size)

    LaunchedEffect(listState) {
        launch { snapshotFlow { atTop }.collect { current.onAtTop(it) } }
        launch {
            collectNearListEnd(
                threshold = LOAD_MORE_THRESHOLD,
                lastVisible = { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 },
                total = { listState.layoutInfo.totalItemsCount },
                onNearEnd = { current.onLoadMore() },
            )
        }
        launch {
            snapshotFlow { listState.firstVisibleItemIndex <= newerRowIndex + LOAD_NEWER_THRESHOLD }
                .filter { it }
                .collect { current.onLoadNewer() }
        }
        launch {
            snapshotFlow { listState.layoutInfo }
                .debounce(VISIBLE_DEBOUNCE_MS)
                .map { info -> visibleNoteKeys(info.visibleItemsInfo) }
                .distinctUntilChanged()
                .collect { current.onVisibleNotes(it) }
        }
    }
    val firstId = timeline.items.firstOrNull()?.id
    val pinnedToTop = atTop && !timeline.headTrimmed
    SideEffect(firstId) {
        if (firstId != null && pinnedToTop) listState.requestScrollToItem(0)
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxSize()
            .scrollbar(listState)
            .testTag("feed:list")
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    event.key == Key.F5 || (event.isCtrlPressed && event.key == Key.R) -> {
                        current.onRefresh()
                        true
                    }
                    event.isCtrlPressed && event.key == Key.MoveHome -> {
                        current.onShowPending()
                        scope.launch { listState.scrollToItem(0) }
                        true
                    }
                    !event.isCtrlPressed && event.key == Key.Period -> {
                        current.onShowPending()
                        true
                    }
                    !event.isCtrlPressed && event.key == Key.J -> focusManager.moveFocus(FocusDirection.Down)
                    !event.isCtrlPressed && event.key == Key.K -> focusManager.moveFocus(FocusDirection.Up)
                    else -> false
                }
            },
    ) {
        if (fullHeader != null) {
            item(key = "feed:fullheader", contentType = "fullheader") {
                Box(modifier = Modifier.widthIn(max = FeedMaxWidth).fillMaxWidth()) { fullHeader() }
            }
        }
        if (stickyHeader != null) {
            stickyHeader(key = "feed:sticky", contentType = "sticky") {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { stickyHeader() }
            }
        }
        if (header != null) {
            item(key = "feed:header", contentType = "header") {
                Box(modifier = Modifier.widthIn(max = FeedMaxWidth).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) { header() }
            }
        }
        if (banner != null) {
            item(key = "feed:banner", contentType = "banner") {
                Box(modifier = Modifier.widthIn(max = FeedMaxWidth).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) { banner() }
            }
        }
        val itemModifier = Modifier.widthIn(max = FeedMaxWidth).fillMaxWidth()
        items(pinned, key = { "feed:pinned:${it.id}" }, contentType = { "pinned" }) { note ->
            Column(modifier = itemModifier) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(start = 28.dp, top = 8.dp),
                ) {
                    Icon(Icons.Default.PushPin, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Text(stringResource(R.string.person_pinned), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                NoteCard(note = note, environment = environment, callbacks = noteCallbacks)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
        }
        when {
            timeline.items.isEmpty() && (timeline.status == TimelineStatus.Loading || timeline.status == TimelineStatus.Idle) ->
                item(key = "feed:loading", contentType = "loading") { SkeletonPosts(rows = 5) }
            timeline.items.isEmpty() -> item(key = "feed:message", contentType = "message") {
                FeedMessage(timeline.status, kind, current.onRetry, current.onLogIn, emptyBody = emptyBody)
            }
            else -> {
                if (timeline.headTrimmed) {
                    item(key = "feed:newer", contentType = "newer") { FeedNewerRow(timeline, current.onLoadNewer) }
                }
                itemsIndexed(timeline.items, key = { _, note -> note.id }, contentType = { _, note -> noteContentType(note) }) { index, note ->
                    Column(modifier = if (reduceMotion) itemModifier else itemModifier.animateItem()) {
                        if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        NoteCard(note = note, environment = environment, callbacks = noteCallbacks, mutedWords = timeline.softMuted[note.id])
                    }
                }
                item(key = "feed:footer", contentType = "footer") { FeedFooter(timeline, current.onRetry) }
            }
        }
    }
}

private fun noteContentType(note: Note): String = when {
    note.isPureRenote -> "renote"
    note.target.files.isNotEmpty() -> "note-media"
    note.target.renote != null -> "quote"
    else -> "note"
}
