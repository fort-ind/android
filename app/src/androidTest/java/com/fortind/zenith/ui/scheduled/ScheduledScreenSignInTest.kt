package com.fortind.zenith.ui.scheduled

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fortind.zenith.auth.CurrentUser
import com.fortind.zenith.auth.FortInstance
import com.fortind.zenith.auth.InMemoryScopeStampStore
import com.fortind.zenith.auth.ScopeStamp
import com.fortind.zenith.auth.TokenStore
import com.fortind.zenith.auth.UserApi
import com.fortind.zenith.auth.UserSessionService
import com.fortind.zenith.schedule.ScheduleApi
import com.fortind.zenith.schedule.ScheduledNote
import com.fortind.zenith.schedule.parseScheduledNote
import com.fortind.zenith.timeline.NewNote
import com.fortind.zenith.ui.social.SocialHost
import com.fortind.zenith.ui.theme.ZenithTheme
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScheduledScreenSignInTest {

    @get:Rule
    val rule = createComposeRule()

    private class MemoryTokenStore(private var token: String?) : TokenStore {
        override fun read(): String? = token

        override fun write(token: String) {
            this.token = token
        }

        override fun clear() {
            token = null
        }
    }

    private object OneAccount : UserApi {
        override suspend fun fetchCurrentUser(token: String) = CurrentUser("me", "me", null, null, null)
    }

    private object OnePostPerToken : ScheduleApi {
        override suspend fun create(token: String, note: NewNote, scheduledAtMillis: Long) = error("not expected")

        override suspend fun delete(token: String, scheduleId: String) = error("not expected")

        override suspend fun list(token: String, untilId: String?, limit: Int): List<ScheduledNote> {
            val user = JSONObject().put("id", "me").put("username", "me")
            val note = JSONObject()
                .put("id", "n1")
                .put("createdAt", "2026-12-16T12:00:00.000Z")
                .put("user", user)
                .put("text", "seen with $token")
                .put("visibility", "public")
            val post = JSONObject().put("id", "s1").put("scheduledAt", "2027-07-03T12:00:00.000Z").put("note", note)
            return listOfNotNull(parseScheduledNote(post))
        }
    }

    private fun waitForText(text: String) =
        rule.waitUntil(WAIT_MILLIS) { rule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun signingInAgainLoadsThePostsWhileThePageIsOpen() {
        val session = UserSessionService(
            MemoryTokenStore("first"),
            OneAccount,
            InMemoryScopeStampStore(ScopeStamp(granted = FortInstance.SCOPES.toSet())),
        )
        val viewModel = ScheduledViewModel(session, OnePostPerToken)
        rule.setContent {
            ZenithTheme(dynamicColor = false) {
                SocialHost(
                    threadWindow = null,
                    selectedNoteId = null,
                    onOpenThread = {},
                    onOpenPerson = {},
                    onOpenOwnProfile = {},
                    onOpenHandle = {},
                    onOpenTag = {},
                    scheduledViewModel = viewModel,
                ) { ui -> ScheduledScreen(ui = ui, onBack = {}, viewModel = viewModel) }
            }
        }
        waitForText("seen with first")

        runBlocking { session.signIn("second") }

        waitForText("seen with second")
    }

    private companion object {
        const val WAIT_MILLIS = 10_000L
    }
}
