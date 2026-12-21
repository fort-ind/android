package com.fortind.zenith.account

import com.fortind.zenith.net.FortHttp
import com.fortind.zenith.net.HttpStatusException
import com.fortind.zenith.net.objects
import com.fortind.zenith.net.optStringOrNull
import com.fortind.zenith.net.parseTimestamp
import com.fortind.zenith.net.strings
import com.fortind.zenith.net.translateAuthError
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class WebhookEvent(val apiName: String) {
    Note("note"),
    Reply("reply"),
    Renote("renote"),
    Mention("mention"),
    Follow("follow"),
    Followed("followed"),
    Unfollow("unfollow"),
}

data class Webhook(
    val id: String,
    val name: String,
    val url: String,
    val secret: String,
    val events: Set<String>,
    val active: Boolean,
    val latestSentAtMillis: Long?,
    val latestStatus: Int?,
) {
    val lastFailed: Boolean get() = latestSentAtMillis != null && (latestStatus == null || latestStatus !in 200..299)
}

data class WebhookDraft(
    val name: String,
    val url: String,
    val secret: String,
    val events: Set<String>,
    val active: Boolean = true,
)

enum class WebhookProblem { NoName, NameTooLong, BadUrl, SecretTooLong, NoEvents }

private val WebUrl = Regex("https?://[^\\s/?#]+[^\\s]*", RegexOption.IGNORE_CASE)

const val WEBHOOK_NAME_MAX = 100
const val WEBHOOK_URL_MAX = 1024
const val WEBHOOK_SECRET_MAX = 1024

fun WebhookDraft.problem(): WebhookProblem? = when {
    name.isBlank() -> WebhookProblem.NoName
    name.trim().length > WEBHOOK_NAME_MAX -> WebhookProblem.NameTooLong
    url.trim().length > WEBHOOK_URL_MAX || !WebUrl.matches(url.trim()) -> WebhookProblem.BadUrl
    secret.length > WEBHOOK_SECRET_MAX -> WebhookProblem.SecretTooLong
    WebhookEvent.entries.none { it.apiName in events } -> WebhookProblem.NoEvents
    else -> null
}

class WebhookRefusedException(val code: String?) : IOException("Webhook refused: $code")

fun parseWebhook(json: JSONObject): Webhook? {
    val id = json.optStringOrNull("id") ?: return null
    return Webhook(
        id = id,
        name = json.optStringOrNull("name").orEmpty(),
        url = json.optStringOrNull("url").orEmpty(),
        secret = json.optStringOrNull("secret").orEmpty(),
        events = json.optJSONArray("on")?.strings().orEmpty().toSet(),
        active = json.optBoolean("active", true),
        latestSentAtMillis = json.optStringOrNull("latestSentAt")?.let(::parseTimestamp),
        latestStatus = if (json.isNull("latestStatus") || !json.has("latestStatus")) null else json.optInt("latestStatus"),
    )
}

interface WebhooksApi {
    suspend fun list(token: String): List<Webhook>

    suspend fun create(token: String, draft: WebhookDraft)

    suspend fun update(token: String, id: String, draft: WebhookDraft)

    suspend fun setActive(token: String, id: String, active: Boolean)

    suspend fun delete(token: String, id: String)
}

class HttpWebhooksApi(private val http: FortHttp) : WebhooksApi {
    override suspend fun list(token: String): List<Webhook> {
        val array = call { http.postJsonArray("/api/i/webhooks/list", JSONObject().put("i", token)) }
        return withContext(Dispatchers.Default) { array.objects().mapNotNull(::parseWebhook) }
    }

    override suspend fun create(token: String, draft: WebhookDraft) {
        call { http.postJson("/api/i/webhooks/create", draft.body(token)) }
    }

    override suspend fun update(token: String, id: String, draft: WebhookDraft) {
        call { http.postDiscardingResponse("/api/i/webhooks/update", draft.body(token).put("webhookId", id).put("active", draft.active)) }
    }

    override suspend fun setActive(token: String, id: String, active: Boolean) {
        call { http.postDiscardingResponse("/api/i/webhooks/update", JSONObject().put("i", token).put("webhookId", id).put("active", active)) }
    }

    override suspend fun delete(token: String, id: String) {
        call { http.postDiscardingResponse("/api/i/webhooks/delete", JSONObject().put("i", token).put("webhookId", id)) }
    }

    private fun WebhookDraft.body(token: String): JSONObject = JSONObject()
        .put("i", token)
        .put("name", name.trim())
        .put("url", url.trim())
        .put("secret", secret)
        .put("on", JSONArray(events.toList()))

    private inline fun <T> call(block: () -> T): T = try {
        block()
    } catch (e: HttpStatusException) {
        val translated = translateAuthError(e)
        throw if (translated === e && e.code == 400) WebhookRefusedException(e.apiErrorCode) else translated
    }
}
