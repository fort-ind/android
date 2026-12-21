package com.fortind.zenith.timeline

import com.fortind.zenith.net.optStringOrNull
import org.json.JSONObject

class UserReaction(val id: String, val reaction: String, val note: Note)

fun parseUserReaction(json: JSONObject): UserReaction? {
    val id = json.optStringOrNull("id") ?: return null
    val reaction = json.optStringOrNull("type")?.takeIf(String::isNotEmpty) ?: return null
    val note = json.optJSONObject("note")?.let { parseNote(it) } ?: return null
    return UserReaction(id, reaction, note)
}
