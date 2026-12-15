package com.fortind.zenith.timeline

import com.fortind.zenith.net.optStringOrNull
import org.json.JSONArray
import org.json.JSONObject

class SavedTimeline(
    val accountId: String,
    val savedAt: Long,
    val notes: List<Note>,
    val softMuted: Map<String, List<String>>,
)

const val SAVED_TIMELINE_VERSION = 1

fun encodeSavedTimeline(
    accountId: String,
    savedAt: Long,
    raw: String,
    kept: List<String>,
    softMuted: Map<String, List<String>>,
): String {
    val header = JSONObject()
        .put("v", SAVED_TIMELINE_VERSION)
        .put("account", accountId)
        .put("savedAt", savedAt)
        .put("kept", JSONArray(kept))
        .put("softMuted", JSONObject().apply { softMuted.forEach { (id, words) -> put(id, JSONArray(words)) } })
    return header.toString() + SECTION_BREAK + raw
}

fun decodeSavedTimeline(text: String, accountId: String, now: Long, maxAgeMs: Long): SavedTimeline? {
    val split = text.indexOf(SECTION_BREAK)
    if (split < 0) return null
    val header = JSONObject(text.substring(0, split))
    if (header.optInt("v") != SAVED_TIMELINE_VERSION) return null
    if (header.optStringOrNull("account") != accountId) return null
    val savedAt = header.optLong("savedAt", 0L)
    if (savedAt <= 0L || now - savedAt > maxAgeMs) return null
    val kept = header.optJSONArray("kept")?.let { ids -> (0 until ids.length()).mapNotNullTo(HashSet()) { ids.optString(it).ifEmpty { null } } }.orEmpty()
    val notes = parseNotes(JSONArray(text.substring(split + 1))).filter { it.id in kept }
    if (notes.isEmpty()) return null
    val ids = notes.mapTo(HashSet()) { it.id }
    return SavedTimeline(accountId, savedAt, notes, parseSoftMuted(header.optJSONObject("softMuted")).filterKeys { it in ids })
}

private fun parseSoftMuted(json: JSONObject?): Map<String, List<String>> {
    if (json == null) return emptyMap()
    return json.keys().asSequence().associateWith { id ->
        val words = json.optJSONArray(id) ?: return@associateWith emptyList()
        (0 until words.length()).mapNotNull { words.optString(it).ifEmpty { null } }
    }
}

private const val SECTION_BREAK = '\n'
