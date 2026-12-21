package com.fortind.zenith.ui.discovery

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fortind.zenith.R
import com.fortind.zenith.ui.absoluteTime
import com.fortind.zenith.ui.feed.FeedLoading
import com.fortind.zenith.ui.feed.FeedMaxWidth
import com.fortind.zenith.ui.feed.TooltipIconButton
import com.fortind.zenith.ui.nav.CaptionTopAppBar
import com.fortind.zenith.ui.people.PageKeyTarget
import com.fortind.zenith.ui.people.SegmentTabs
import com.fortind.zenith.ui.scrollbar
import com.fortind.zenith.ui.social.LocalNoteEnvironment
import com.fortind.zenith.ui.social.SocialUi
import com.fortind.zenith.ui.collectNearListEnd

private enum class AnnouncementTab(@param:StringRes val labelRes: Int, val active: Boolean) {
    Current(R.string.announcements_current, true),
    Past(R.string.announcements_past, false),
}

@Composable
fun AnnouncementsPage(ui: SocialUi, onBack: () -> Unit) {
    val state by ui.discovery.uiState.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(AnnouncementTab.Current) }
    val archive = state.archive(tab.active)
    val mfm = LocalNoteEnvironment.current.mfm
    val listState = rememberLazyListState()
    SideEffect(ui.discovery, tab, archive.status) {
        if (archive.status == CollectionsStatus.Idle) ui.discovery.loadArchive(tab.active)
    }
    val currentTab by rememberUpdatedState(tab)
    LaunchedEffect(listState) {
        collectNearListEnd(
            threshold = LOAD_MORE_THRESHOLD,
            lastVisible = { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 },
            total = { listState.layoutInfo.totalItemsCount },
            onNearEnd = { ui.discovery.loadArchive(currentTab.active, more = true) },
        )
    }
    DisposableEffect(ui.pageKeys) {
        val target = PageKeyTarget(
            onRefresh = { ui.discovery.loadArchive(currentTab.active) },
            onMoveTab = { step -> tab = AnnouncementTab.entries[(currentTab.ordinal + step).mod(AnnouncementTab.entries.size)] },
        )
        ui.pageKeys.target = target
        onDispose { if (ui.pageKeys.target === target) ui.pageKeys.target = null }
    }
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            CaptionTopAppBar(
                title = {
                    Text(
                        stringResource(R.string.announcements_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                },
                navigation = {
                    TooltipIconButton(label = stringResource(R.string.person_back), icon = Icons.AutoMirrored.Filled.ArrowBack, onClick = onBack)
                },
                actions = {
                    TooltipIconButton(
                        label = stringResource(R.string.feed_refresh),
                        icon = Icons.Default.Refresh,
                        onClick = { ui.discovery.loadArchive(tab.active) },
                    )
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding), horizontalAlignment = Alignment.CenterHorizontally) {
            SegmentTabs(
                count = AnnouncementTab.entries.size,
                isSelected = { AnnouncementTab.entries[it] == tab },
                onSelect = { tab = AnnouncementTab.entries[it] },
                label = { stringResource(AnnouncementTab.entries[it].labelRes) },
                description = { stringResource(AnnouncementTab.entries[it].labelRes) },
                testTag = { "announcements:tab:${AnnouncementTab.entries[it].name}" },
            )
            when (archive.status) {
                CollectionsStatus.Idle, CollectionsStatus.Loading -> FeedLoading(Modifier.fillMaxWidth().padding(top = 48.dp))
                CollectionsStatus.Failed -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    TextButton(onClick = { ui.discovery.loadArchive(tab.active) }) { Text(stringResource(R.string.announcements_failed)) }
                }
                CollectionsStatus.Ready -> LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize().scrollbar(listState).testTag("announcements:list"),
                ) {
                    if (archive.items.isEmpty()) {
                        item(key = "empty") {
                            Text(
                                text = stringResource(if (tab.active) R.string.announcements_empty_current else R.string.announcements_empty_past),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(32.dp),
                            )
                        }
                    }
                    items(archive.items, key = { it.id }) { announcement ->
                        Box(Modifier.widthIn(max = FeedMaxWidth).fillMaxWidth()) {
                            AnnouncementBar(
                                announcement = announcement,
                                mfm = mfm,
                                onDismiss = null,
                                date = announcement.createdAtMillis.takeIf { it > 0L }?.let(::absoluteTime),
                            )
                        }
                    }
                    if (archive.loadingMore) item(key = "more") { FeedLoading(Modifier.padding(16.dp)) }
                }
            }
        }
    }
}

private const val LOAD_MORE_THRESHOLD = 5
