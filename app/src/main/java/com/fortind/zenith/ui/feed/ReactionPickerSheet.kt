package com.fortind.zenith.ui.feed

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.window.core.layout.WindowSizeClass
import kotlin.math.roundToInt
import com.fortind.zenith.R
import com.fortind.zenith.emoji.CustomEmoji
import com.fortind.zenith.emoji.EmojiIndex
import com.fortind.zenith.emoji.UnicodeEmojiGroup
import com.fortind.zenith.emoji.search
import com.fortind.zenith.timeline.Note
import com.fortind.zenith.timeline.Reactions
import com.fortind.zenith.timeline.acceptsSensitiveReactions
import com.fortind.zenith.ui.mfm.CustomEmojiImage
import com.fortind.zenith.ui.pointerHover
import com.fortind.zenith.ui.scrollbar

private sealed interface PickerEntry {
    val reaction: String

    data class Custom(val emoji: CustomEmoji) : PickerEntry {
        override val reaction: String get() = ":${emoji.name}:"
    }

    data class Unicode(val emoji: String, val name: String) : PickerEntry {
        override val reaction: String get() = emoji
    }
}

@Composable
fun ReactionPicker(
    note: Note,
    environment: NoteEnvironment,
    emojis: EmojiIndex?,
    unicode: List<UnicodeEmojiGroup>,
    recent: List<String>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
    anchor: Rect?,
) {
    val wide = currentWindowAdaptiveInfoV2().windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)
    val content: @Composable (Modifier) -> Unit = { modifier ->
        ReactionPickerContent(note, environment, emojis, unicode, recent, onPick, onDismiss, modifier)
    }
    if (wide) {
        ReactionPickerPopup(anchor, onDismiss, content)
    } else {
        ReactionPickerSheet(onDismiss, content)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReactionPickerSheet(onDismiss: () -> Unit, content: @Composable (Modifier) -> Unit) {
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetMaxWidth = 640.dp,
    ) {
        content(Modifier.fillMaxWidth().fillMaxHeight(0.85f).padding(horizontal = 16.dp))
    }
}

@Composable
private fun ReactionPickerPopup(anchor: Rect?, onDismiss: () -> Unit, content: @Composable (Modifier) -> Unit) {
    val density = LocalDensity.current
    val keyboard = WindowInsets.ime.getBottom(density)
    val windowHeight = with(density) { (LocalWindowInfo.current.containerSize.height - keyboard).toDp() }
    val height = minOf(PopupPickerHeight, windowHeight - PopupPickerMargin * 2).coerceAtLeast(PopupPickerMinHeight)
    val margin = with(density) { PopupPickerMargin.roundToPx() }
    val provider = remember(anchor, margin, keyboard) { AnchoredPickerPosition(anchor, margin, keyboard) }
    Popup(
        popupPositionProvider = provider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainer,
            shadowElevation = 6.dp,
            modifier = Modifier.size(PopupPickerWidth, height),
        ) {
            content(Modifier.fillMaxSize().padding(start = PopupPickerInset, end = PopupPickerInset, top = 20.dp))
        }
    }
}

internal class AnchoredPickerPosition(private val anchor: Rect?, private val margin: Int, private val keyboard: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset =
        pickerPosition(anchor, margin, IntSize(windowSize.width, windowSize.height - keyboard), popupContentSize)
}

internal fun pickerPosition(anchor: Rect?, margin: Int, usable: IntSize, popup: IntSize): IntOffset {
    val maxX = maxOf(margin, usable.width - popup.width - margin)
    val maxY = maxOf(margin, usable.height - popup.height - margin)
    if (anchor == null) {
        return IntOffset(((usable.width - popup.width) / 2).coerceIn(margin, maxX), ((usable.height - popup.height) / 2).coerceIn(margin, maxY))
    }
    val x = (anchor.center.x - popup.width / 2f).roundToInt().coerceIn(margin, maxX)
    val below = anchor.bottom.roundToInt() + margin
    val above = anchor.top.roundToInt() - margin - popup.height
    val y = when {
        below + popup.height <= usable.height - margin -> below
        above >= margin -> above
        else -> maxY
    }
    return IntOffset(x, y)
}

private val PopupPickerWidth = 360.dp
private val PopupPickerHeight = 440.dp
private val PopupPickerMargin = 8.dp
private val PopupPickerMinHeight = 200.dp
private val PopupPickerInset = 14.dp

@Composable
private fun ReactionPickerContent(
    note: Note,
    environment: NoteEnvironment,
    emojis: EmojiIndex?,
    unicode: List<UnicodeEmojiGroup>,
    recent: List<String>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val allowSensitive = note.acceptsSensitiveReactions()
    val custom = remember(emojis, allowSensitive) {
        emojis?.emojis?.filter { !it.restricted && (allowSensitive || !it.isSensitive) }.orEmpty()
    }
    val customIndex = remember(custom) { EmojiIndex(custom) }
    val results = remember(query, customIndex, unicode) {
        if (query.isBlank()) {
            emptyList()
        } else {
            customIndex.search(query).map { PickerEntry.Custom(it) } +
                unicode.search(query).map { PickerEntry.Unicode(it.emoji, it.name) }
        }
    }
    val hasKeyboard = LocalConfiguration.current.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(hasKeyboard) { if (hasKeyboard) focusRequester.requestFocus() }
    val recentLabel = stringResource(R.string.picker_recent)
    val otherLabel = stringResource(R.string.picker_other)
    val recentEntries = remember(recent, emojis) { recent.map { reaction -> recentEntry(reaction, emojis) } }
    val sections = remember(emojis, custom, unicode, otherLabel) { pickerSections(emojis, custom, unicode, otherLabel) }
    val pick = { reaction: String ->
        onPick(reaction)
        onDismiss()
    }

    Column(
        modifier = modifier
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                    onDismiss()
                    true
                } else {
                    false
                }
            },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(R.string.picker_title),
            style = MaterialTheme.typography.titleLargeEmphasized,
            modifier = Modifier.semantics { heading() },
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            placeholder = { Text(stringResource(R.string.picker_search)) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { results.firstOrNull()?.let { pick(it.reaction) } }),
            shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && (event.key == Key.Enter || event.key == Key.NumPadEnter)) {
                        results.firstOrNull()?.let { pick(it.reaction) }
                        true
                    } else {
                        false
                    }
                },
        )
        val gridState = rememberLazyGridState()
        LazyVerticalGrid(
            columns = GridCells.Adaptive(52.dp),
            state = gridState,
            modifier = Modifier.weight(1f).scrollbar(gridState),
        ) {
            if (query.isNotBlank()) {
                if (results.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "empty", contentType = "empty") {
                        Text(
                            stringResource(R.string.picker_no_results),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 24.dp),
                        )
                    }
                }
                entries("results", results, environment, pick)
                return@LazyVerticalGrid
            }
            if (recentEntries.isNotEmpty()) {
                header("recent", recentLabel)
                entries("recent", recentEntries, environment, pick)
            }
            sections.forEach { section ->
                header(section.key, section.title)
                entries(section.key, section.entries, environment, pick)
            }
        }
    }
}

private class PickerSection(val key: String, val title: String, val entries: List<PickerEntry>)

private fun pickerSections(
    emojis: EmojiIndex?,
    custom: List<CustomEmoji>,
    unicode: List<UnicodeEmojiGroup>,
    otherLabel: String,
): List<PickerSection> {
    val customNames = custom.mapTo(HashSet()) { it.name }
    val customSections = emojis?.categories.orEmpty().mapNotNull { (category, list) ->
        val visible = list.filter { it.name in customNames }
        if (visible.isEmpty()) null else PickerSection("custom:$category", category ?: otherLabel, visible.map { PickerEntry.Custom(it) })
    }
    val unicodeSections = unicode.map { group ->
        PickerSection("unicode:${group.name}", group.name, group.emoji.map { PickerEntry.Unicode(it.emoji, it.name) })
    }
    return customSections + unicodeSections
}

private fun recentEntry(reaction: String, emojis: EmojiIndex?): PickerEntry {
    val name = Reactions.customName(reaction)
    val emoji = name?.let { emojis?.get(it) }
    return if (emoji != null) PickerEntry.Custom(emoji) else PickerEntry.Unicode(reaction, reaction)
}

private fun LazyGridScope.header(key: String, title: String) {
    item(key = "header:$key", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp).semantics { heading() },
        )
    }
}

private fun LazyGridScope.entries(
    section: String,
    entries: List<PickerEntry>,
    environment: NoteEnvironment,
    onPick: (String) -> Unit,
) {
    items(entries, key = { "$section:${it.reaction}" }, contentType = { if (it is PickerEntry.Custom) "custom" else "unicode" }) { entry ->
        PickerCell(entry, environment, onPick)
    }
}

@Composable
private fun PickerCell(entry: PickerEntry, environment: NoteEnvironment, onPick: (String) -> Unit) {
    var hovered by remember { mutableStateOf(false) }
    val label = when (entry) {
        is PickerEntry.Custom -> Reactions.spokenEmojiName(entry.emoji.name)
        is PickerEntry.Unicode -> entry.name
    }
    Surface(
        onClick = { onPick(entry.reaction) },
        shape = MaterialTheme.shapes.medium,
        color = if (hovered) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .padding(2.dp)
            .size(48.dp)
            .pointerHover { hovered = it }
            .semantics { contentDescription = label },
    ) {
        Box(contentAlignment = Alignment.Center) {
            when (entry) {
                is PickerEntry.Custom -> Box(modifier = Modifier.size(32.dp)) {
                    CustomEmojiImage(entry.emoji.name, entry.emoji.url, environment.animate)
                }
                is PickerEntry.Unicode -> Text(entry.emoji, style = MaterialTheme.typography.headlineSmall)
            }
        }
    }
}
