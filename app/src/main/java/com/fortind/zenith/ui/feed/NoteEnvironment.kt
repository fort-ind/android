package com.fortind.zenith.ui.feed

import com.fortind.zenith.timeline.LinkPreviewSource
import com.fortind.zenith.timeline.Visibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.fortind.zenith.auth.FortInstance
import com.fortind.zenith.timeline.Note
import com.fortind.zenith.timeline.NoteUser
import com.fortind.zenith.ui.handCursor
import androidx.compose.ui.geometry.Rect
import com.fortind.zenith.ui.media.FeedPlayback
import com.fortind.zenith.ui.mfm.MfmEnvironment
import com.fortind.zenith.ui.motion.SharedMotion

class NoteCallbacks(
    val openThread: (Note) -> Unit,
    val reply: (Note) -> Unit,
    val quote: (Note) -> Unit,
    val openProfile: (NoteUser) -> Unit,
    val toggleReaction: (Note, String) -> Unit,
    val openReactionPicker: (Note) -> Unit,
    val reactDefault: (Note) -> Unit,
    val renote: (Note) -> Unit,
    val unrenote: (Note) -> Unit,
    val checkRenoted: (Note) -> Unit,
    val vote: (Note, List<Int>) -> Unit,
    val edit: (Note) -> Unit,
    val delete: (Note) -> Unit,
    val redraft: (Note) -> Unit,
    val toggleBookmark: (Note) -> Unit,
    val checkBookmarked: (Note) -> Unit,
    val openMedia: (Note, Int) -> Unit,
    val openUrl: (String) -> Unit,
    val copyLink: (Note) -> Unit,
    val copyText: (Note) -> Unit,
    val share: (Note) -> Unit,
    val muteAuthor: (Note) -> Unit,
    val hideAuthorRenotes: (Note) -> Unit,
    val blockAuthor: (Note) -> Unit,
    val report: (Note) -> Unit,
    val renoteAs: (Note, Visibility) -> Unit = { _, _ -> },
    val togglePin: (Note) -> Unit = {},
    val toggleThreadMute: (Note) -> Unit = {},
    val startDrag: (Note) -> Unit = {},
    val openInWindow: (Note) -> Unit = openThread,
    val openReactionPickerAt: (Note, Rect) -> Unit = { note, _ -> openReactionPicker(note) },
    val openMediaInWindow: (Note, Int) -> Unit = openMedia,
    val showEditHistory: (Note) -> Unit = {},
)

class NoteEnvironment(
    private val readNow: () -> Long,
    val myUserId: String?,
    val signedIn: Boolean,
    private val readRenoted: () -> Set<String>,
    private val readBookmarked: () -> Set<String>,
    private val readBookmarkChecks: () -> Set<String>,
    val localEmojiNames: Set<String>?,
    val emojiUrl: (String) -> String,
    val mfm: MfmEnvironment,
    private val readSelectedNoteId: () -> String?,
    val playback: FeedPlayback,
    private val readPinned: () -> Set<String> = { emptySet() },
    private val readThreadMuted: () -> Set<String> = { emptySet() },
    val linkPreviews: LinkPreviewSource? = null,
    val motion: SharedMotion? = null,
    val reduceMotion: Boolean = false,
    val canQuote: Boolean = true,
) {
    val animate: Boolean get() = mfm.animate

    val now: Long get() = readNow()

    val selectedNoteId: String? get() = readSelectedNoteId()

    fun isRenoted(noteId: String): Boolean = noteId in readRenoted()

    fun isBookmarked(noteId: String): Boolean = noteId in readBookmarked()

    fun isCheckingBookmark(noteId: String): Boolean = noteId in readBookmarkChecks()

    fun isPinned(noteId: String): Boolean = noteId in readPinned()

    fun isThreadMuted(noteId: String): Boolean = noteId in readThreadMuted()

    fun noteEmoji(note: Note): (String) -> String = { name ->
        note.emojis[name] ?: note.user.host?.let { host -> "https://${FortInstance.HOST}/emoji/$name@$host.webp" } ?: emojiUrl(name)
    }

    fun userEmoji(user: NoteUser): (String) -> String = { name ->
        user.emojis[name] ?: user.host?.let { host -> "https://${FortInstance.HOST}/emoji/$name@$host.webp" } ?: emojiUrl(name)
    }
}

@Composable
fun TooltipIconButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
    enabled: Boolean = true,
) {
    LabelTooltip(label = label, modifier = modifier) {
        IconButton(
            onClick = onClick,
            shapes = IconButtonDefaults.shapes(),
            enabled = enabled,
            modifier = Modifier.handCursor(enabled),
        ) {
            if (tint == Color.Unspecified) {
                Icon(icon, contentDescription = label, modifier = Modifier.size(20.dp))
            } else {
                Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LabelTooltip(label: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier = modifier) {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
            tooltip = { PlainTooltip { Text(label) } },
            state = rememberTooltipState(),
            content = content,
        )
    }
}
