package com.fortind.zenith.chat

import com.fortind.zenith.composer.AttachmentFailure
import com.fortind.zenith.composer.AttachmentPhase
import com.fortind.zenith.drive.DriveApi
import com.fortind.zenith.media.LocalMedia
import com.fortind.zenith.media.LocalMediaCleaner
import com.fortind.zenith.media.LocationNotRemovedException
import com.fortind.zenith.media.MediaCompressor
import com.fortind.zenith.media.MediaSanitizer
import com.fortind.zenith.net.ApiErrorCodes
import com.fortind.zenith.net.HttpStatusException
import com.fortind.zenith.net.MissingPermissionException
import com.fortind.zenith.timeline.NoteFile
import java.io.FileNotFoundException
import java.io.IOException

class UploadTooLargeException : IOException("File too large")

class ChatUploader(
    private val drive: DriveApi,
    private val compressor: MediaCompressor,
    private val sanitizer: MediaSanitizer,
    private val cleaner: LocalMediaCleaner,
) {
    suspend fun upload(
        token: String,
        media: LocalMedia,
        compress: Boolean,
        maxBytes: Long,
        onPhase: (AttachmentPhase, Float) -> Unit,
    ): NoteFile {
        if (!compress && media.sizeBytes > maxBytes) throw UploadTooLargeException()
        val temporaries = mutableListOf<LocalMedia>()
        try {
            var prepared = media
            if (compress) {
                onPhase(AttachmentPhase.Compressing, 0f)
                prepared = compressor.compress(prepared) { onPhase(AttachmentPhase.Compressing, it) }
                if (prepared.uri != media.uri) temporaries += prepared
            }
            prepared = sanitizer.stripLocation(prepared)
            if (prepared.uri != media.uri && temporaries.none { it.uri == prepared.uri }) temporaries += prepared
            if (prepared.sizeBytes > maxBytes) throw UploadTooLargeException()
            onPhase(AttachmentPhase.Uploading, 0f)
            return drive.upload(token, prepared) { onPhase(AttachmentPhase.Uploading, it) }
        } finally {
            temporaries.forEach { cleaner.release(it) }
        }
    }

    suspend fun release(media: LocalMedia) = cleaner.release(media)
}

fun IOException.toUploadFailure(): AttachmentFailure = when {
    this is UploadTooLargeException -> AttachmentFailure.TooLarge
    this is MissingPermissionException -> AttachmentFailure.PermissionMissing
    this is FileNotFoundException -> AttachmentFailure.Unreadable
    this is LocationNotRemovedException -> AttachmentFailure.LocationNotRemoved
    this is HttpStatusException && (code == HTTP_PAYLOAD_TOO_LARGE || apiErrorCode == ApiErrorCodes.FILE_TOO_BIG) -> AttachmentFailure.TooLarge
    this is HttpStatusException && apiErrorCode == ApiErrorCodes.NO_FREE_SPACE -> AttachmentFailure.NoSpace
    else -> AttachmentFailure.Network
}

private const val HTTP_PAYLOAD_TOO_LARGE = 413
