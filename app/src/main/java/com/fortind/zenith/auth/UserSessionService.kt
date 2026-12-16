package com.fortind.zenith.auth

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface SessionState {
    data object Restoring : SessionState
    data object SignedOut : SessionState

    data object Guest : SessionState

    data class SignedIn(val user: CurrentUser?) : SessionState
}

class UserSessionService(
    private val tokenStore: TokenStore,
    private val userApi: UserApi,
    private val scopeStamps: ScopeStampStore = InMemoryScopeStampStore(),
    private val restoreRetryDelaysMs: List<Long> = DEFAULT_RESTORE_RETRY_DELAYS_MS,
    private val accountIds: AccountIdStore = InMemoryAccountIdStore(),
) {
    private val _state = MutableStateFlow<SessionState>(SessionState.Restoring)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    private val tokenLock = Mutex()

    @Volatile
    private var cachedToken: String? = null

    private val _credentialsVersion = MutableStateFlow(0)
    val credentialsVersion: StateFlow<Int> = _credentialsVersion.asStateFlow()

    val scopesOutdated: Flow<Boolean> = combine(_state, scopeStamps.stamp) { state, stamp ->
        val userId = (state as? SessionState.SignedIn)?.user?.id
        userId != null && stamp.bannerWanted(userId, FortInstance.SCOPES)
    }

    suspend fun hasScope(scope: String): Boolean = scopeStamps.stamp.first().covers(listOf(scope))

    suspend fun markScopesStale() = scopeStamps.markStale()

    suspend fun dismissScopeBanner() {
        val userId = (_state.value as? SessionState.SignedIn)?.user?.id ?: return
        scopeStamps.dismissBanner(userId)
    }

    suspend fun restore() {
        val token = token()
        if (token == null) {
            _state.value = SessionState.SignedOut
            accountIds.clear()
            return
        }
        val next = try {
            SessionState.SignedIn(userApi.fetchCurrentUser(token))
        } catch (_: TokenRejectedException) {
            forgetToken()
            SessionState.SignedOut
        } catch (_: IOException) {
            SessionState.SignedIn(user = null)
        }
        val previous = _state.value
        if (previous != SessionState.Restoring && previous != OpenedEarly) return
        if (!_state.compareAndSet(previous, next)) return
        if (previous == OpenedEarly && next == SessionState.SignedOut) _credentialsVersion.update { it + 1 }
        rememberAccount()
        if ((_state.value as? SessionState.SignedIn)?.user == null) retryUntilUserKnown()
    }

    fun openEarly(): Boolean = _state.compareAndSet(SessionState.Restoring, OpenedEarly)

    private suspend fun retryUntilUserKnown() {
        for (waitMs in restoreRetryDelaysMs) {
            delay(waitMs)
            val state = _state.value as? SessionState.SignedIn ?: return
            if (state.user != null) return
            if (refreshUser()) return
        }
    }

    suspend fun signIn(token: String) {
        val user = userApi.fetchCurrentUser(token)
        tokenLock.withLock {
            withContext(Dispatchers.IO) { tokenStore.write(token) }
            cachedToken = token
        }
        scopeStamps.grant(FortInstance.SCOPES.toSet())
        _credentialsVersion.update { it + 1 }
        _state.value = SessionState.SignedIn(user)
        rememberAccount()
    }

    suspend fun refreshUser(): Boolean {
        val token = token() ?: return false.also { _state.update { if (it == SessionState.Guest) it else SessionState.SignedOut } }
        val user = try {
            userApi.fetchCurrentUser(token)
        } catch (_: TokenRejectedException) {
            if (cachedToken == token) signOut()
            return false
        } catch (_: IOException) {
            return false
        }
        if (!adopt(user, token)) return false
        rememberAccount()
        return true
    }

    private fun adopt(user: CurrentUser, token: String): Boolean {
        while (true) {
            val current = _state.value
            if (cachedToken != token || (current !is SessionState.SignedIn && current != SessionState.Restoring)) return false
            if (_state.compareAndSet(current, SessionState.SignedIn(user))) return true
        }
    }

    fun applyUpdatedUser(user: CurrentUser) {
        if (_state.value is SessionState.SignedIn) _state.value = SessionState.SignedIn(user)
    }

    fun browseAsGuest() {
        _state.value = SessionState.Guest
    }

    fun leaveGuest() {
        if (_state.value == SessionState.Guest) _state.value = SessionState.SignedOut
    }

    suspend fun signOut() {
        forgetToken()
        _state.value = SessionState.SignedOut
        _credentialsVersion.update { it + 1 }
        accountIds.clear()
    }

    suspend fun token(): String? = cachedToken ?: tokenLock.withLock {
        cachedToken ?: withContext(Dispatchers.IO) { tokenStore.read() }.also { cachedToken = it }
    }

    private suspend fun forgetToken() {
        tokenLock.withLock {
            withContext(Dispatchers.IO) { tokenStore.clear() }
            cachedToken = null
        }
    }

    suspend fun accountId(): String? = when (val current = _state.value) {
        is SessionState.SignedIn -> current.user?.id ?: accountIds.read()
        SessionState.Restoring -> if (token() != null) accountIds.read() else null
        SessionState.Guest, SessionState.SignedOut -> null
    }

    private suspend fun rememberAccount() {
        when (val current = _state.value) {
            is SessionState.SignedIn -> current.user?.id?.let { accountIds.write(it) }
            SessionState.SignedOut -> accountIds.clear()
            SessionState.Restoring, SessionState.Guest -> Unit
        }
    }
}

private val DEFAULT_RESTORE_RETRY_DELAYS_MS = listOf(5_000L, 15_000L, 45_000L, 120_000L)

private val OpenedEarly = SessionState.SignedIn(user = null)
