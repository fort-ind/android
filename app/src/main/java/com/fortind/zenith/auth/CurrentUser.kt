package com.fortind.zenith.auth

import com.fortind.zenith.net.strings
import com.fortind.zenith.account.AccountSettings
import com.fortind.zenith.account.parseAccountSettings
import com.fortind.zenith.net.FortHttp
import com.fortind.zenith.net.HttpStatusException
import com.fortind.zenith.net.objects
import com.fortind.zenith.net.optIntOrNull
import com.fortind.zenith.net.optStringOrNull
import com.fortind.zenith.net.optWebUrlOrNull
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import com.fortind.zenith.mfm.plainDisplayName

enum class ChatAvailability(private val apiName: String) {
    Available("available"),
    ReadOnly("readonly"),
    Unavailable("unavailable");

    companion object {
        fun fromApiName(name: String?): ChatAvailability = entries.firstOrNull { it.apiName == name } ?: Available
    }
}

data class ProfileField(val name: String, val value: String)

data class CurrentUser(
    val id: String,
    val username: String,
    val name: String?,
    val avatarUrl: String?,
    val bannerUrl: String?,
    val description: String? = null,
    val location: String? = null,
    val birthday: String? = null,
    val fields: List<ProfileField> = emptyList(),
    val settings: AccountSettings = AccountSettings(),
    val pinnedNoteIds: List<String> = emptyList(),
    val scheduleNoteMax: Int? = null,
    val rejectQuotes: Boolean = false,
    val chatAvailability: ChatAvailability = ChatAvailability.Available,
    val hasUnreadChatMessages: Boolean = false,
) {
    val displayName: String = plainDisplayName(name, username)

    val handle: String get() = "@$username@${FortInstance.HOST}"
}

class TokenRejectedException(val code: Int) : IOException("Token rejected (HTTP $code)")

interface UserApi {
    suspend fun fetchCurrentUser(token: String): CurrentUser
}

fun parseCurrentUser(json: JSONObject): CurrentUser {
    val id = json.optString("id")
    val username = json.optString("username")
    if (id.isEmpty() || username.isEmpty()) throw IOException("Malformed user response")
    return CurrentUser(
        id = id,
        username = username,
        name = json.optStringOrNull("name"),
        avatarUrl = json.optWebUrlOrNull("avatarUrl"),
        bannerUrl = json.optWebUrlOrNull("bannerUrl"),
        description = json.optStringOrNull("description"),
        location = json.optStringOrNull("location"),
        birthday = json.optStringOrNull("birthday"),
        fields = json.optJSONArray("fields")?.objects().orEmpty().mapNotNull { entry ->
            val name = entry.optStringOrNull("name") ?: return@mapNotNull null
            ProfileField(name, entry.optStringOrNull("value").orEmpty())
        },
        settings = parseAccountSettings(json),
        pinnedNoteIds = json.optJSONArray("pinnedNoteIds")?.strings().orEmpty(),
        scheduleNoteMax = json.optJSONObject("policies")?.optIntOrNull("scheduleNoteMax")?.takeIf { it > 0 },
        rejectQuotes = json.optBoolean("rejectQuotes"),
        chatAvailability = ChatAvailability.fromApiName(json.optJSONObject("policies")?.optStringOrNull("chatAvailability")),
        hasUnreadChatMessages = json.optBoolean("hasUnreadChatMessages"),
    )
}

class HttpUserApi(private val http: FortHttp) : UserApi {
    override suspend fun fetchCurrentUser(token: String): CurrentUser = try {
        http.postJson("/api/i", JSONObject().put("i", token)).let { withContext(Dispatchers.Default) { parseCurrentUser(it) } }
    } catch (e: HttpStatusException) {
        if (e.code == 401 || e.code == 403) throw TokenRejectedException(e.code) else throw e
    }
}
