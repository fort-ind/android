package com.fortind.zenith.ui.feed

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.DpOffset
import com.fortind.zenith.timeline.MediaKind
import com.fortind.zenith.timeline.Note
import com.fortind.zenith.timeline.NoteFile
import com.fortind.zenith.timeline.canRenote

class NoteReveal(
    val cwShown: Boolean,
    val toggleCw: () -> Unit,
    val longExpanded: Boolean,
    val toggleLong: () -> Unit,
)

enum class NoteKey { Reply, React, Like, Renote, Menu, OpenMedia, ToggleContent }

fun noteKeyFor(key: Key, shift: Boolean): NoteKey? = when {
    key == Key.Plus || key == Key.NumPadAdd || (shift && key == Key.Equals) -> NoteKey.React
    shift -> null
    key == Key.R -> NoteKey.Reply
    key == Key.E || key == Key.A -> NoteKey.React
    key == Key.L -> NoteKey.Like
    key == Key.Q -> NoteKey.Renote
    key == Key.M -> NoteKey.Menu
    key == Key.O -> NoteKey.OpenMedia
    key == Key.V -> NoteKey.ToggleContent
    else -> null
}

sealed interface MediaToOpen {
    data class Picture(val index: Int) : MediaToOpen

    data class Video(val file: NoteFile, val fullscreen: Boolean) : MediaToOpen
}

fun firstViewableMedia(note: Note): MediaToOpen? {
    val file = note.files.firstOrNull { (it.kind == MediaKind.Image || it.kind == MediaKind.Video) && !it.isSensitive } ?: return null
    if (file.kind == MediaKind.Image) return MediaToOpen.Picture(note.files.filter { it.kind == MediaKind.Image }.indexOf(file))
    return MediaToOpen.Video(file, fullscreen = note.files.count { it.kind != MediaKind.Audio } > 1)
}

internal fun runNoteKey(
    key: NoteKey,
    note: Note,
    environment: NoteEnvironment,
    callbacks: NoteCallbacks,
    reveal: NoteReveal,
    collapsible: Boolean,
    renoted: Boolean,
    openMenu: (DpOffset) -> Unit,
): Boolean = when (key) {
    NoteKey.Reply -> {
        callbacks.reply(note)
        true
    }
    NoteKey.React -> {
        callbacks.openReactionPicker(note)
        true
    }
    NoteKey.Like -> {
        callbacks.reactDefault(note)
        true
    }
    NoteKey.Renote -> if (!renoted && note.canRenote(environment.myUserId)) {
        callbacks.renote(note)
        true
    } else {
        false
    }
    NoteKey.Menu -> {
        openMenu(DpOffset.Zero)
        true
    }
    NoteKey.OpenMedia -> when (val media = firstViewableMedia(note)) {
        null -> false
        is MediaToOpen.Picture -> {
            callbacks.openMedia(note, media.index)
            true
        }
        is MediaToOpen.Video -> {
            if (media.fullscreen) environment.playback.enterFullscreen(media.file) else environment.playback.play(media.file)
            true
        }
    }
    NoteKey.ToggleContent -> when {
        note.cwMfm != null -> {
            reveal.toggleCw()
            true
        }
        collapsible && note.isLong() -> {
            reveal.toggleLong()
            true
        }
        else -> false
    }
}
