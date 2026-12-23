package com.fortind.zenith.net

import com.fortind.zenith.auth.TokenRejectedException
import java.io.IOException
import org.json.JSONException
import org.json.JSONObject

class HttpStatusException(val code: Int, val apiErrorCode: String? = null) :
    IOException(if (apiErrorCode == null) "HTTP $code" else "HTTP $code $apiErrorCode")

class MissingPermissionException : IOException("The access token lacks a required permission")

object ApiErrorCodes {
    const val PERMISSION_DENIED = "PERMISSION_DENIED"
    const val NO_SUCH_OBJECT = "NO_SUCH_OBJECT"
    const val FEDERATION_NOT_ALLOWED = "FEDERATION_NOT_ALLOWED"
    const val URI_INVALID = "URI_INVALID"
    const val TOO_MANY_WEBHOOKS = "TOO_MANY_WEBHOOKS"
    const val NO_SUCH_WEBHOOK = "NO_SUCH_WEBHOOK"
    const val LTL_DISABLED = "LTL_DISABLED"
    const val GTL_DISABLED = "GTL_DISABLED"
    const val ALREADY_REACTED = "ALREADY_REACTED"
    const val NOT_REACTED = "NOT_REACTED"
    const val RATE_LIMIT_EXCEEDED = "RATE_LIMIT_EXCEEDED"
    const val MAX_LENGTH = "MAX_LENGTH"
    const val MAX_CW_LENGTH = "MAX_CW_LENGTH"
    const val NO_SUCH_NOTE = "NO_SUCH_NOTE"
    const val NO_SUCH_REPLY_TARGET = "NO_SUCH_REPLY_TARGET"
    const val NO_SUCH_RENOTE_TARGET = "NO_SUCH_RENOTE_TARGET"
    const val YOU_HAVE_BEEN_BLOCKED = "YOU_HAVE_BEEN_BLOCKED"
    const val CONTAINS_TOO_MANY_MENTIONS = "CONTAINS_TOO_MANY_MENTIONS"
    const val STL_DISABLED = "STL_DISABLED"
    const val CONTAINS_PROHIBITED_WORDS = "CONTAINS_PROHIBITED_WORDS"
    const val QUOTE_DISABLED_FOR_USER = "QUOTE_DISABLED_FOR_USER"
    const val NO_SUCH_FILE = "NO_SUCH_FILE"
    const val NO_FREE_SPACE = "NO_FREE_SPACE"
    const val FILE_TOO_BIG = "FILE_TOO_BIG"
    const val ALREADY_VOTED = "ALREADY_VOTED"
    const val ALREADY_EXPIRED = "ALREADY_EXPIRED"
    const val ALREADY_FAVORITED = "ALREADY_FAVORITED"
    const val NOT_FAVORITED = "NOT_FAVORITED"
    const val ALREADY_FOLLOWING = "ALREADY_FOLLOWING"
    const val NOT_FOLLOWING = "NOT_FOLLOWING"
    const val FOLLOW_REQUEST_NOT_FOUND = "FOLLOW_REQUEST_NOT_FOUND"
    const val NO_FOLLOW_REQUEST = "NO_FOLLOW_REQUEST"
    const val BLOCKED = "BLOCKED"
    const val BLOCKING = "BLOCKING"
    const val FORBIDDEN = "FORBIDDEN"
    const val NO_SUCH_USER = "NO_SUCH_USER"
    const val FAILED_TO_RESOLVE_REMOTE_USER = "FAILED_TO_RESOLVE_REMOTE_USER"
    const val CANNOT_REPORT_YOURSELF = "CANNOT_REPORT_YOURSELF"
    const val CANNOT_REPORT_THE_ADMIN = "CANNOT_REPORT_THE_ADMIN"
    const val ALREADY_MUTING = "ALREADY_MUTING"
    const val NOT_MUTING = "NOT_MUTING"
    const val ALREADY_BLOCKING = "ALREADY_BLOCKING"
    const val NOT_BLOCKING = "NOT_BLOCKING"
    const val YOUR_NAME_CONTAINS_PROHIBITED_WORDS = "YOUR_NAME_CONTAINS_PROHIBITED_WORDS"
    const val AVATAR_NOT_AN_IMAGE = "AVATAR_NOT_AN_IMAGE"
    const val BANNER_NOT_AN_IMAGE = "BANNER_NOT_AN_IMAGE"
    const val INVALID_REGEXP = "INVALID_REGEXP"
    const val TOO_MANY_MUTED_WORDS = "TOO_MANY_MUTED_WORDS"
    const val ALREADY_ADDED = "ALREADY_ADDED"
    const val ALREADY_PINNED = "ALREADY_PINNED"
    const val PIN_LIMIT_EXCEEDED = "PIN_LIMIT_EXCEEDED"
    const val CANNOT_CREATE_ALREADY_EXPIRED_POLL = "CANNOT_CREATE_ALREADY_EXPIRED_POLL"
    const val CANNOT_CREATE_ALREADY_EXPIRED_SCHEDULE = "CANNOT_CREATE_ALREADY_EXPIRED_SCHEDULE"
    const val SCHEDULE_NOTE_MAX = "SCHEDULE_NOTE_MAX"
    const val TOO_MANY_USERLISTS = "TOO_MANY_USERLISTS"
    const val TOO_MANY_USERS = "TOO_MANY_USERS"
    const val INTERNAL_ERROR = "INTERNAL_ERROR"
    const val NO_SUCH_MESSAGE = "NO_SUCH_MESSAGE"
    const val NO_SUCH_ROOM = "NO_SUCH_ROOM"
    const val CONTENT_REQUIRED = "CONTENT_REQUIRED"
    const val RECIPIENT_IS_YOURSELF = "RECIPIENT_IS_YOURSELF"
}

const val HTTP_TOO_MANY_REQUESTS = 429

fun parseApiErrorCode(body: String?): String? {
    if (body.isNullOrBlank()) return null
    return try {
        JSONObject(body).optJSONObject("error")?.optStringOrNull("code")
    } catch (_: JSONException) {
        null
    }
}

suspend fun <T> translatingAuthErrors(request: suspend () -> T): T = try {
    request()
} catch (e: HttpStatusException) {
    throw translateAuthError(e)
}

fun translateAuthError(e: HttpStatusException): IOException = when {
    e.code == 401 -> TokenRejectedException(e.code)
    e.code == 403 && (e.apiErrorCode == null || e.apiErrorCode == ApiErrorCodes.PERMISSION_DENIED) -> MissingPermissionException()
    else -> e
}

val Throwable.isRateLimited: Boolean
    get() = this is HttpStatusException && (code == HTTP_TOO_MANY_REQUESTS || apiErrorCode == ApiErrorCodes.RATE_LIMIT_EXCEEDED)
