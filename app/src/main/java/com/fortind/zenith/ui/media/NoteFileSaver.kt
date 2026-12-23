package com.fortind.zenith.ui.media

import androidx.compose.runtime.saveable.Saver
import com.fortind.zenith.timeline.NoteFile

val NoteFileSaver: Saver<NoteFile?, Any> = Saver(
    save = { file ->
        file?.let {
            arrayListOf(it.id, it.name, it.mimeType, it.url, it.thumbnailUrl, it.blurhash, it.isSensitive, it.altText, it.width, it.height)
        } ?: arrayListOf<Any?>()
    },
    restore = { saved ->
        (saved as List<*>).takeIf { it.size == FIELDS }?.let {
            NoteFile(
                id = it[0] as String,
                name = it[1] as String?,
                mimeType = it[2] as String,
                url = it[3] as String,
                thumbnailUrl = it[4] as String?,
                blurhash = it[5] as String?,
                isSensitive = it[6] as Boolean,
                altText = it[7] as String?,
                width = it[8] as Int?,
                height = it[9] as Int?,
            )
        }
    },
)

private const val FIELDS = 10
