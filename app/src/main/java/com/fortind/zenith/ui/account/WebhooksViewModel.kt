package com.fortind.zenith.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fortind.zenith.ZenithApplication
import com.fortind.zenith.account.Webhook
import com.fortind.zenith.account.WebhookDraft
import com.fortind.zenith.account.WebhookRefusedException
import com.fortind.zenith.account.WebhooksApi
import com.fortind.zenith.auth.UserSessionService
import com.fortind.zenith.net.ApiErrorCodes
import com.fortind.zenith.net.MissingPermissionException
import com.fortind.zenith.auth.TokenRejectedException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class WebhooksStatus { Idle, Loading, Ready, Failed, SignedOut, NeedsPermission }

data class WebhooksUiState(
    val status: WebhooksStatus = WebhooksStatus.Idle,
    val items: List<Webhook> = emptyList(),
    val busy: Set<String> = emptySet(),
)

sealed interface WebhookSaveResult {
    data object Saved : WebhookSaveResult

    data object TooMany : WebhookSaveResult

    data object Invalid : WebhookSaveResult

    data object Gone : WebhookSaveResult

    data object Failed : WebhookSaveResult
}

enum class WebhooksEvent { ChangeFailed, Deleted, Gone }

class WebhooksViewModel(
    private val session: UserSessionService,
    private val api: WebhooksApi,
) : ViewModel() {

    private val _uiState = MutableStateFlow(WebhooksUiState())
    val uiState: StateFlow<WebhooksUiState> = _uiState.asStateFlow()

    private val _events = Channel<WebhooksEvent>(Channel.BUFFERED)
    val events: Flow<WebhooksEvent> = _events.receiveAsFlow()

    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            session.credentialsVersion.drop(1).collect {
                loadJob?.cancel()
                _uiState.value = WebhooksUiState()
            }
        }
    }

    fun load() {
        if (_uiState.value.status == WebhooksStatus.Idle) refresh()
    }

    fun refresh() {
        loadJob?.cancel()
        _uiState.update { if (it.items.isEmpty()) it.copy(status = WebhooksStatus.Loading) else it }
        loadJob = viewModelScope.launch {
            val token = session.token() ?: return@launch _uiState.update { it.copy(status = WebhooksStatus.SignedOut) }
            try {
                val items = api.list(token)
                _uiState.update { it.copy(status = WebhooksStatus.Ready, items = items) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                if (!handleAuth(e)) {
                    _uiState.update { it.copy(status = if (it.items.isEmpty()) WebhooksStatus.Failed else WebhooksStatus.Ready) }
                }
            }
        }
    }

    suspend fun save(id: String?, draft: WebhookDraft): WebhookSaveResult {
        val token = session.token() ?: return WebhookSaveResult.Failed.also { _uiState.update { it.copy(status = WebhooksStatus.SignedOut) } }
        return try {
            if (id == null) api.create(token, draft) else api.update(token, id, draft)
            refresh()
            WebhookSaveResult.Saved
        } catch (e: WebhookRefusedException) {
            when (e.code) {
                ApiErrorCodes.TOO_MANY_WEBHOOKS -> WebhookSaveResult.TooMany
                ApiErrorCodes.NO_SUCH_WEBHOOK -> WebhookSaveResult.Gone.also { refresh() }
                else -> WebhookSaveResult.Invalid
            }
        } catch (e: IOException) {
            handleAuth(e)
            WebhookSaveResult.Failed
        }
    }

    fun setActive(id: String, active: Boolean) {
        val before = _uiState.value.items.firstOrNull { it.id == id } ?: return
        if (id in _uiState.value.busy || before.active == active) return
        replace(before.copy(active = active), busy = true)
        viewModelScope.launch {
            try {
                val token = session.token() ?: throw IOException("Signed out")
                api.setActive(token, id, active)
                replace(before.copy(active = active), busy = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                replace(before, busy = false)
                if (!handleAuth(e)) _events.trySend(if (e.isGone) WebhooksEvent.Gone else WebhooksEvent.ChangeFailed)
                if (e.isGone) refresh()
            }
        }
    }

    fun delete(id: String) {
        if (id in _uiState.value.busy) return
        _uiState.update { it.copy(busy = it.busy + id) }
        viewModelScope.launch {
            try {
                val token = session.token() ?: throw IOException("Signed out")
                api.delete(token, id)
                _uiState.update { state -> state.copy(items = state.items.filterNot { it.id == id }, busy = state.busy - id) }
                _events.trySend(WebhooksEvent.Deleted)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                _uiState.update { it.copy(busy = it.busy - id) }
                if (e.isGone) {
                    _uiState.update { state -> state.copy(items = state.items.filterNot { it.id == id }) }
                    _events.trySend(WebhooksEvent.Deleted)
                } else if (!handleAuth(e)) {
                    _events.trySend(WebhooksEvent.ChangeFailed)
                }
            }
        }
    }

    private val IOException.isGone: Boolean
        get() = this is WebhookRefusedException && code == ApiErrorCodes.NO_SUCH_WEBHOOK

    private fun replace(webhook: Webhook, busy: Boolean) {
        _uiState.update { state ->
            state.copy(
                items = state.items.map { if (it.id == webhook.id) webhook else it },
                busy = if (busy) state.busy + webhook.id else state.busy - webhook.id,
            )
        }
    }

    private fun handleAuth(error: IOException): Boolean = when (error) {
        is MissingPermissionException -> {
            _uiState.update { it.copy(status = WebhooksStatus.NeedsPermission) }
            true
        }
        is TokenRejectedException -> {
            viewModelScope.launch { session.signOut() }
            true
        }
        else -> false
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as ZenithApplication
                WebhooksViewModel(session = app.container.sessionService, api = app.container.webhooksApi)
            }
        }
    }
}
