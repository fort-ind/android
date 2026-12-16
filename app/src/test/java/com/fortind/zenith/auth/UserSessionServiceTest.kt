package com.fortind.zenith.auth

import com.fortind.zenith.notifications.FakeTokenStore
import com.fortind.zenith.notifications.FakeUserApi
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserSessionServiceTest {

    private class FlakyUserApi(private val failures: Int, private val error: IOException = IOException("offline")) : UserApi {
        var calls = 0
        private val real = FakeUserApi()

        override suspend fun fetchCurrentUser(token: String): CurrentUser {
            calls++
            if (calls <= failures) throw error
            return real.fetchCurrentUser(token)
        }
    }

    private fun session(api: UserApi, token: String? = "token") =
        UserSessionService(FakeTokenStore(token), api, restoreRetryDelaysMs = listOf(10L, 20L, 40L))

    @Test
    fun anOfflineRestoreKeepsTryingUntilTheProfileArrives() = runTest {
        val api = FlakyUserApi(failures = 2)
        val session = session(api)

        session.restore()

        assertEquals("me", (session.state.value as SessionState.SignedIn).user?.id)
        assertEquals(3, api.calls)
    }

    @Test
    fun itGivesUpAfterTheLastDelayAndStaysSignedIn() = runTest {
        val api = FlakyUserApi(failures = 100)
        val session = session(api)

        session.restore()

        assertEquals(SessionState.SignedIn(user = null), session.state.value)
        assertEquals(4, api.calls)
    }

    @Test
    fun aRejectedTokenDuringTheRetriesSignsOut() = runTest {
        val store = FakeTokenStore("token")
        val session = UserSessionService(store, object : UserApi {
            var first = true
            override suspend fun fetchCurrentUser(token: String): CurrentUser {
                if (first) {
                    first = false
                    throw IOException("offline")
                }
                throw TokenRejectedException(401)
            }
        }, restoreRetryDelaysMs = listOf(10L))

        session.restore()

        assertEquals(SessionState.SignedOut, session.state.value)
        assertNull(store.token)
    }

    @Test
    fun theAccountIsKnownBeforeTheProfileLoads() = runTest {
        val ids = InMemoryAccountIdStore()
        UserSessionService(FakeTokenStore("token"), FakeUserApi(), accountIds = ids).restore()

        val offline = UserSessionService(FakeTokenStore("token"), FlakyUserApi(failures = 100), restoreRetryDelaysMs = emptyList(), accountIds = ids)
        assertEquals("me", offline.accountId())
        offline.restore()

        assertEquals(SessionState.SignedIn(user = null), offline.state.value)
        assertEquals("me", offline.accountId())
    }

    @Test
    fun signingOutForgetsTheAccount() = runTest {
        val ids = InMemoryAccountIdStore()
        val session = UserSessionService(FakeTokenStore("token"), FakeUserApi(), accountIds = ids)
        session.restore()

        session.signOut()

        assertNull(session.accountId())
        assertNull(ids.read())
    }

    @Test
    fun noTokenMeansNoAccountEvenIfOneWasRemembered() = runTest {
        val ids = InMemoryAccountIdStore("restored-from-backup")
        val session = UserSessionService(FakeTokenStore(null), FakeUserApi(), accountIds = ids)

        assertNull(session.accountId())
        session.restore()

        assertNull(ids.read())
    }

    @Test
    fun signingOutBumpsTheCredentialsVersion() = runTest {
        val session = UserSessionService(FakeTokenStore("token"), FakeUserApi())
        session.restore()
        val before = session.credentialsVersion.value

        session.signOut()

        assertEquals(before + 1, session.credentialsVersion.value)
    }

    private class RejectingUserApi : UserApi {
        override suspend fun fetchCurrentUser(token: String): CurrentUser = throw TokenRejectedException(401)
    }

    @Test
    fun openingEarlyOnlyWorksWhileRestoringAndRestoreThenFillsInTheProfile() = runTest {
        val session = session(FakeUserApi())

        assertTrue(session.openEarly())
        assertEquals(SessionState.SignedIn(user = null), session.state.value)
        assertFalse(session.openEarly())

        session.restore()

        assertEquals("me", (session.state.value as SessionState.SignedIn).user?.id)
        assertEquals(0, session.credentialsVersion.value)
    }

    @Test
    fun aTokenRejectedAfterOpeningEarlySignsOutAndResetsWhatLoaded() = runTest {
        val store = FakeTokenStore("token")
        val session = UserSessionService(store, RejectingUserApi())
        session.openEarly()

        session.restore()

        assertEquals(SessionState.SignedOut, session.state.value)
        assertEquals(1, session.credentialsVersion.value)
        assertNull(store.read())
    }

    @Test
    fun aTokenRejectedWhileStillRestoringDoesNotBumpTheVersion() = runTest {
        val session = UserSessionService(FakeTokenStore("token"), RejectingUserApi())

        session.restore()

        assertEquals(SessionState.SignedOut, session.state.value)
        assertEquals(0, session.credentialsVersion.value)
    }

    @Test
    fun aSignOutWhileTheProfileIsLoadingIsNotUndone() = runTest {
        val gate = CompletableDeferred<Unit>()
        val session = UserSessionService(FakeTokenStore("token"), object : UserApi {
            override suspend fun fetchCurrentUser(token: String): CurrentUser {
                gate.await()
                return FakeUserApi().fetchCurrentUser(token)
            }
        })
        session.openEarly()
        val restoring = launch { session.restore() }

        session.signOut()
        gate.complete(Unit)
        restoring.join()

        assertEquals(SessionState.SignedOut, session.state.value)
    }

    @Test
    fun aRefreshThatFinishesAfterSignOutDoesNotSignBackIn() = runTest {
        val gate = CompletableDeferred<Unit>()
        val real = FakeUserApi()
        var gated = false
        val ids = InMemoryAccountIdStore()
        val session = UserSessionService(FakeTokenStore("token"), object : UserApi {
            override suspend fun fetchCurrentUser(token: String): CurrentUser {
                val user = real.fetchCurrentUser(token)
                if (gated) gate.await()
                return user
            }
        }, accountIds = ids)
        session.restore()
        gated = true
        val refresh = launch { session.refreshUser() }
        testScheduler.runCurrent()
        session.signOut()
        gate.complete(Unit)
        refresh.join()
        assertEquals("token=" + session.token() + " remembered=" + ids.read(), SessionState.SignedOut, session.state.value)
    }

}
