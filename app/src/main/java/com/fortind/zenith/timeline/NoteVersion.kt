package com.fortind.zenith.timeline

import com.fortind.zenith.net.objects
import com.fortind.zenith.net.optStringOrNull
import com.fortind.zenith.net.parseTimestamp
import org.json.JSONArray

data class NoteVersion(val text: String?, val writtenAtMillis: Long?, val replacedAtMillis: Long?)

fun parseNoteVersions(array: JSONArray): List<NoteVersion> = array.objects().map { json ->
    NoteVersion(
        text = json.optStringOrNull("text"),
        writtenAtMillis = json.optStringOrNull("oldDate")?.let(::parseTimestamp)?.takeIf { it > 0 },
        replacedAtMillis = json.optStringOrNull("updatedAt")?.let(::parseTimestamp)?.takeIf { it > 0 },
    )
}
