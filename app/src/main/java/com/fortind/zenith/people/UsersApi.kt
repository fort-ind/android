package com.fortind.zenith.people

import com.fortind.zenith.net.FortHttp
import com.fortind.zenith.net.HttpStatusException
import com.fortind.zenith.net.objects
import com.fortind.zenith.net.optStringOrNull
import com.fortind.zenith.net.translateAuthError
import com.fortind.zenith.timeline.Note
import com.fortind.zenith.timeline.parseNote
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class FollowListKind(val path: String?, val userKey: String) {
    Following("/api/users/following", "followee"),
    Followers("/api/users/followers", "follower"),
    Requests(null, "follower"),
    Sent(null, "followee"),
    Search(null, ""),
}

data class UserListRow(val pagingId: String, val detail: UserDetail)

sealed interface LookupResult {
    data class Person(val detail: UserDetail) : LookupResult

    data class Post(val note: Note) : LookupResult
}

class LookupFailedException(val code: String?) : IOException("Lookup failed: $code")

interface UsersApi {
    suspend fun show(token: String?, userId: String): UserDetail

    suspend fun showByHandle(token: String?, username: String, host: String?): UserDetail

    suspend fun follows(token: String?, userId: String, kind: FollowListKind, untilId: String?, limit: Int): List<UserListRow>

    suspend fun followRequests(token: String, untilId: String?, limit: Int): List<UserListRow>

    suspend fun sentRequests(token: String, untilId: String?, limit: Int): List<UserListRow>

    suspend fun search(token: String?, query: String, offset: Int, limit: Int): List<UserDetail>

    suspend fun lookup(token: String, uri: String): LookupResult

    suspend fun updateMemo(token: String, userId: String, memo: String?)

    suspend fun achievements(token: String?, userId: String): List<UserAchievement>
}

class UserAchievement(val id: String, val unlockedAtMillis: Long)

fun parseUserAchievements(array: JSONArray): List<UserAchievement> = array.objects()
    .mapNotNull { entry ->
        val id = entry.optStringOrNull("name")?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
        UserAchievement(id, entry.optLong("unlockedAt"))
    }
    .sortedByDescending { it.unlockedAtMillis }

class HttpUsersApi(private val http: FortHttp) : UsersApi {

    override suspend fun show(token: String?, userId: String): UserDetail =
        showRequest(request(token).put("userId", userId))

    override suspend fun showByHandle(token: String?, username: String, host: String?): UserDetail =
        showRequest(request(token).put("username", username).put("host", host ?: JSONObject.NULL))

    override suspend fun follows(token: String?, userId: String, kind: FollowListKind, untilId: String?, limit: Int): List<UserListRow> {
        val path = requireNotNull(kind.path)
        val body = request(token).put("userId", userId).put("limit", limit)
        untilId?.let { body.put("untilId", it) }
        return rows(call { http.postJsonArray(path, body) }, kind.userKey)
    }

    override suspend fun followRequests(token: String, untilId: String?, limit: Int): List<UserListRow> {
        val body = request(token).put("limit", limit)
        untilId?.let { body.put("untilId", it) }
        return rows(call { http.postJsonArray("/api/following/requests/list", body) }, FollowListKind.Requests.userKey)
    }

    override suspend fun sentRequests(token: String, untilId: String?, limit: Int): List<UserListRow> {
        val body = request(token).put("limit", limit)
        untilId?.let { body.put("untilId", it) }
        return rows(call { http.postJsonArray("/api/following/requests/sent", body) }, FollowListKind.Sent.userKey)
    }

    override suspend fun search(token: String?, query: String, offset: Int, limit: Int): List<UserDetail> {
        val body = request(token).put("query", query).put("offset", offset).put("limit", limit).put("origin", "combined").put("detail", true)
        val array = call { http.postJsonArray("/api/users/search", body) }
        return withContext(Dispatchers.Default) { array.objects().mapNotNull(::parseUserDetail) }
    }

    override suspend fun lookup(token: String, uri: String): LookupResult {
        val json = try {
            http.postJson("/api/ap/show", request(token).put("uri", uri))
        } catch (e: HttpStatusException) {
            val translated = translateAuthError(e)
            throw if (translated === e) LookupFailedException(e.apiErrorCode) else translated
        }
        val target = json.optJSONObject("object") ?: throw LookupFailedException(null)
        return withContext(Dispatchers.Default) {
            when (json.optStringOrNull("type")) {
                "User" -> parseUserDetail(target)?.let(LookupResult::Person)
                "Note" -> parseNote(target)?.let(LookupResult::Post)
                else -> null
            }
        } ?: throw LookupFailedException(null)
    }

    override suspend fun updateMemo(token: String, userId: String, memo: String?) {
        call { http.postDiscardingResponse("/api/users/update-memo", request(token).put("userId", userId).put("memo", memo ?: JSONObject.NULL)) }
    }

    override suspend fun achievements(token: String?, userId: String): List<UserAchievement> {
        val array = call { http.postJsonArray("/api/users/achievements", request(token).put("userId", userId)) }
        return withContext(Dispatchers.Default) { parseUserAchievements(array) }
    }

    private suspend fun showRequest(body: JSONObject): UserDetail {
        val json = call { http.postJson("/api/users/show", body) }
        return withContext(Dispatchers.Default) { parseUserDetail(json) } ?: throw IOException("Malformed user")
    }

    private suspend fun rows(array: JSONArray, userKey: String): List<UserListRow> = withContext(Dispatchers.Default) {
        array.objects().mapNotNull { entry ->
            val id = entry.optStringOrNull("id") ?: return@mapNotNull null
            val detail = entry.optJSONObject(userKey)?.let(::parseUserDetail) ?: return@mapNotNull null
            UserListRow(id, detail)
        }
    }

    private fun request(token: String?): JSONObject = JSONObject().apply { token?.let { put("i", it) } }

    private inline fun <T> call(block: () -> T): T = try {
        block()
    } catch (e: HttpStatusException) {
        throw translateAuthError(e)
    }
}
