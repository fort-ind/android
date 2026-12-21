package com.fortind.zenith.account

import androidx.lifecycle.viewModelScope
import com.fortind.zenith.auth.UserSessionService
import com.fortind.zenith.net.ApiErrorCodes
import com.fortind.zenith.notifications.FakeTokenStore
import com.fortind.zenith.notifications.FakeUserApi
import com.fortind.zenith.notifications.awaitTrue
import com.fortind.zenith.ui.account.WebhookSaveResult
import com.fortind.zenith.ui.account.WebhooksStatus
import com.fortind.zenith.ui.account.WebhooksViewModel
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private fun webhook(id: String, active: Boolean = true) = Webhook(id, "hook $id", "https://example.com/$id", "s", setOf("note"), active, null, null)

private class FakeWebhooksApi : WebhooksApi {
    var items = listOf(webhook("w1"))
    val calls = CopyOnWriteArrayList<String>()
    @Volatile var failure: IOException? = null

    override suspend fun list(token: String): List<Webhook> = items

    override suspend fun create(token: String, draft: WebhookDraft) = record("create:${draft.name}")

    override suspend fun update(token: String, id: String, draft: WebhookDraft) = record("update:$id")

    override suspend fun setActive(token: String, id: String, active: Boolean) = record("active:$id:$active")

    override suspend fun delete(token: String, id: String) = record("delete:$id")

    private fun record(call: String) {
        calls += call
        failure?.let { throw it }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class WebhooksTest {
    private val models = mutableListOf<WebhooksViewModel>()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() {
        runBlocking { models.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() } }
        Dispatchers.resetMain()
    }

    private fun model(api: FakeWebhooksApi): WebhooksViewModel {
        val session = UserSessionService(FakeTokenStore("token"), FakeUserApi())
        runBlocking { session.restore() }
        return WebhooksViewModel(session, api).also(models::add)
    }

    @Test
    fun aWebhookIsParsedAndAFailedSendIsNoticed() {
        val parsed = requireNotNull(
            parseWebhook(
                JSONObject(
                    """{"id":"w","name":"n","url":"https://a","secret":"s","on":["note","reaction"],"active":false,
                       "latestSentAt":"2026-12-01T00:00:00.000Z","latestStatus":500}""",
                ),
            ),
        )
        assertEquals(setOf("note", "reaction"), parsed.events)
        assertFalse(parsed.active)
        assertTrue(parsed.lastFailed)

        val never = requireNotNull(parseWebhook(JSONObject("""{"id":"w","latestSentAt":null,"latestStatus":null}""")))
        assertNull(never.latestSentAtMillis)
        assertFalse(never.lastFailed)
    }

    @Test
    fun aDraftNeedsANameAWebUrlAndAnOfferedEvent() {
        val ok = WebhookDraft("n", "https://example.com/hook", "", setOf("mention"))
        assertNull(ok.problem())
        assertNull(ok.copy(url = "http://192.168.1.2:8080/x").problem())
        assertEquals(WebhookProblem.NoName, ok.copy(name = "  ").problem())
        assertEquals(WebhookProblem.BadUrl, ok.copy(url = "example.com").problem())
        assertEquals(WebhookProblem.BadUrl, ok.copy(url = "ftp://example.com").problem())
        assertEquals(WebhookProblem.NoEvents, ok.copy(events = setOf("reaction")).problem())
        assertEquals(WebhookProblem.NameTooLong, ok.copy(name = "x".repeat(WEBHOOK_NAME_MAX + 1)).problem())
    }

    @Test
    fun aRefusedPauseIsUndone() = runTest {
        val api = FakeWebhooksApi()
        val model = model(api)
        model.load()
        awaitTrue { model.uiState.value.status == WebhooksStatus.Ready }

        api.failure = IOException("offline")
        model.setActive("w1", false)
        awaitTrue { model.uiState.value.busy.isEmpty() }
        assertTrue(model.uiState.value.items.single().active)
        assertEquals(listOf("active:w1:false"), api.calls.toList())
    }

    @Test
    fun tooManyWebhooksKeepsTheEditorOpen() = runTest {
        val api = FakeWebhooksApi()
        val model = model(api)
        api.failure = WebhookRefusedException(ApiErrorCodes.TOO_MANY_WEBHOOKS)
        assertEquals(WebhookSaveResult.TooMany, model.save(null, WebhookDraft("n", "https://a.example", "", setOf("note"))))

        api.failure = null
        assertEquals(WebhookSaveResult.Saved, model.save(null, WebhookDraft("n", "https://a.example", "", setOf("note"))))
    }

    @Test
    fun deletingRemovesTheRow() = runTest {
        val api = FakeWebhooksApi()
        val model = model(api)
        model.load()
        awaitTrue { model.uiState.value.status == WebhooksStatus.Ready }
        model.delete("w1")
        awaitTrue { model.uiState.value.items.isEmpty() }
    }
}
