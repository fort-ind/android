package com.fortind.zenith.ui.settings

import android.util.Base64
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fortind.zenith.R
import com.fortind.zenith.account.Webhook
import com.fortind.zenith.account.WebhookDraft
import com.fortind.zenith.account.WebhookEvent
import com.fortind.zenith.account.WebhookProblem
import com.fortind.zenith.account.problem
import com.fortind.zenith.ui.account.WebhookSaveResult
import com.fortind.zenith.ui.account.WebhooksEvent
import com.fortind.zenith.ui.account.WebhooksStatus
import com.fortind.zenith.ui.account.WebhooksViewModel
import com.fortind.zenith.ui.feed.FeedLoading
import com.fortind.zenith.ui.feed.TooltipIconButton
import com.fortind.zenith.ui.login.sensitiveClip
import com.fortind.zenith.ui.relativeTime
import com.fortind.zenith.ui.rememberInitialFocus
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material3.SnackbarHostState
import androidx.compose.foundation.verticalScroll
import java.security.SecureRandom
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SECRET_COPIED_MS = 2_000L
private const val HIDDEN_SECRET = "••••••••••••"

private sealed interface WebhookEditorTarget {
    data object New : WebhookEditorTarget

    data class Existing(val webhook: Webhook) : WebhookEditorTarget
}

@Composable
internal fun WebhooksSettings(snackbarHostState: SnackbarHostState, viewModel: WebhooksViewModel = viewModel(factory = WebhooksViewModel.Factory)) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }
    val resources = LocalResources.current
    LaunchedEffect(viewModel) { viewModel.load() }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            val message = when (event) {
                WebhooksEvent.ChangeFailed -> R.string.webhooks_change_failed
                WebhooksEvent.Deleted -> R.string.webhooks_deleted
                WebhooksEvent.Gone -> R.string.webhooks_gone
            }
            snackbarHostState.showSnackbar(resources.getString(message))
        }
    }

    Text(
        stringResource(R.string.webhooks_intro),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    when (state.status) {
        WebhooksStatus.Idle, WebhooksStatus.Loading -> FeedLoading(Modifier.fillMaxWidth().padding(24.dp))
        WebhooksStatus.SignedOut -> Text(stringResource(R.string.webhooks_signed_out), style = MaterialTheme.typography.bodyLarge)
        WebhooksStatus.NeedsPermission -> ReauthorizePrompt(R.string.webhooks_permission_title, R.string.webhooks_permission_body)
        WebhooksStatus.Failed -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TextButton(onClick = viewModel::refresh) { Text(stringResource(R.string.webhooks_failed)) }
        }
        WebhooksStatus.Ready -> {
            if (state.items.isEmpty()) {
                Text(stringResource(R.string.webhooks_empty), style = MaterialTheme.typography.bodyLarge)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    state.items.forEachIndexed { index, webhook ->
                        WebhookRow(
                            webhook = webhook,
                            index = index,
                            count = state.items.size,
                            busy = webhook.id in state.busy,
                            onActive = { viewModel.setActive(webhook.id, it) },
                            onEdit = { editingId = webhook.id },
                            onDelete = { deletingId = webhook.id },
                        )
                    }
                }
            }
            Button(
                onClick = { creating = true },
                contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                modifier = Modifier.testTag("webhooks:add"),
            ) {
                androidx.compose.material3.Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Text(stringResource(R.string.webhooks_add), modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
            }
        }
    }

    val target = when {
        creating -> WebhookEditorTarget.New
        else -> editingId?.let { id -> state.items.firstOrNull { it.id == id } }?.let(WebhookEditorTarget::Existing)
    }
    if (target != null) {
        WebhookEditor(
            target = target,
            save = { id, draft -> viewModel.save(id, draft) },
            onDone = {
                creating = false
                editingId = null
            },
        )
    }
    deletingId?.let { id ->
        val webhook = state.items.firstOrNull { it.id == id }
        if (webhook == null) {
            deletingId = null
        } else {
            AlertDialog(
                onDismissRequest = { deletingId = null },
                title = { Text(stringResource(R.string.webhooks_delete_title, webhook.name)) },
                text = { Text(stringResource(R.string.webhooks_delete_body)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            deletingId = null
                            viewModel.delete(id)
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text(stringResource(R.string.webhooks_delete)) }
                },
                dismissButton = { TextButton(onClick = { deletingId = null }) { Text(stringResource(R.string.note_dialog_cancel)) } },
            )
        }
    }
}

@Composable
private fun WebhookRow(
    webhook: Webhook,
    index: Int,
    count: Int,
    busy: Boolean,
    onActive: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    SettingsRow(
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        action = RowAction.Toggle(webhook.active, onActive, enabled = !busy),
        headline = { Text(webhook.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supporting = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(webhook.url, maxLines = 1, overflow = TextOverflow.Ellipsis)
                WebhookStatusLine(webhook)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TooltipIconButton(label = stringResource(R.string.webhooks_edit, webhook.name), icon = Icons.Default.Edit, onClick = onEdit, enabled = !busy)
                    TooltipIconButton(label = stringResource(R.string.webhooks_delete_named, webhook.name), icon = Icons.Default.Delete, onClick = onDelete, enabled = !busy)
                }
            }
        },
    )
}

@Composable
private fun WebhookStatusLine(webhook: Webhook) {
    val sentAt = webhook.latestSentAtMillis
    val now = remember(sentAt) { System.currentTimeMillis() }
    when {
        sentAt == null -> Text(stringResource(R.string.webhooks_never_sent), style = MaterialTheme.typography.labelMedium)
        webhook.lastFailed -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            androidx.compose.material3.Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
            Text(
                webhook.latestStatus?.let { stringResource(R.string.webhooks_last_failed_status, relativeTime(sentAt, now), it) }
                    ?: stringResource(R.string.webhooks_last_failed, relativeTime(sentAt, now)),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        else -> Text(
            stringResource(R.string.webhooks_last_sent, relativeTime(sentAt, now), webhook.latestStatus ?: 0),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
internal fun WebhookSecretSection(secret: String, savedSecret: String?, onSecretChange: (String) -> Unit) {
    var shown by rememberSaveable { mutableStateOf(false) }
    var confirming by rememberSaveable { mutableStateOf(false) }
    Column {
        Text(stringResource(R.string.webhooks_field_secret), style = MaterialTheme.typography.titleSmall)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            if (secret.isEmpty()) {
                Text(stringResource(R.string.webhooks_secret_none), modifier = Modifier.weight(1f))
            } else {
                val hidden = stringResource(R.string.webhooks_secret_hidden)
                Text(
                    text = if (shown) secret else HIDDEN_SECRET,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyLarge,
                    fontFamily = FontFamily.Monospace,
                    maxLines = if (shown) Int.MAX_VALUE else 1,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("webhooks:secret")
                        .semantics { if (!shown) contentDescription = hidden },
                )
                TooltipIconButton(
                    label = stringResource(if (shown) R.string.webhooks_hide_secret else R.string.webhooks_show_secret),
                    icon = if (shown) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    onClick = { shown = !shown },
                )
                CopySecretButton(secret)
            }
        }
        Text(stringResource(R.string.webhooks_field_secret_hint), style = MaterialTheme.typography.bodySmall)
        TextButton(
            onClick = {
                if (secret.isNotEmpty() && secret == savedSecret) confirming = true else onSecretChange(generateWebhookSecret())
            },
        ) {
            Text(stringResource(if (secret.isEmpty()) R.string.webhooks_generate_secret else R.string.webhooks_regenerate_secret))
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.webhooks_regenerate_title)) },
            text = { Text(stringResource(R.string.webhooks_regenerate_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirming = false
                        onSecretChange(generateWebhookSecret())
                    },
                    modifier = Modifier.testTag("webhooks:regenerate_confirm"),
                ) { Text(stringResource(R.string.webhooks_regenerate_secret)) }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.note_dialog_cancel)) } },
        )
    }
}

@Composable
private fun CopySecretButton(secret: String) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember(secret) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(SECRET_COPIED_MS)
            copied = false
        }
    }
    val clipLabel = stringResource(R.string.webhooks_field_secret)
    TooltipIconButton(
        label = stringResource(if (copied) R.string.webhooks_secret_copied else R.string.webhooks_copy_secret),
        icon = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
        onClick = {
            scope.launch {
                clipboard.setClipEntry(ClipEntry(sensitiveClip(clipLabel, secret)))
                copied = true
            }
        },
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun WebhookEditor(
    target: WebhookEditorTarget,
    save: suspend (String?, WebhookDraft) -> WebhookSaveResult,
    onDone: () -> Unit,
) {
    val existing = (target as? WebhookEditorTarget.Existing)?.webhook
    var name by rememberSaveable { mutableStateOf(existing?.name.orEmpty()) }
    var url by rememberSaveable { mutableStateOf(existing?.url.orEmpty()) }
    var secret by rememberSaveable { mutableStateOf(existing?.secret ?: generateWebhookSecret()) }
    var events by rememberSaveable { mutableStateOf(existing?.events?.toList() ?: listOf(WebhookEvent.Mention.apiName)) }
    var active by rememberSaveable { mutableStateOf(existing?.active ?: true) }
    var saving by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    val draft = WebhookDraft(name, url, secret, events.toSet(), active)
    val problem = draft.problem()
    AlertDialog(
        onDismissRequest = { if (!saving) onDone() },
        title = { Text(stringResource(if (existing == null) R.string.webhooks_new_title else R.string.webhooks_edit_title)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.webhooks_field_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().focusRequester(rememberInitialFocus()).testTag("webhooks:name"),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.webhooks_field_url)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth().testTag("webhooks:url"),
                )
                WebhookSecretSection(secret = secret, savedSecret = existing?.secret, onSecretChange = { secret = it })
                Text(stringResource(R.string.webhooks_events), style = MaterialTheme.typography.titleSmall)
                WebhookEvent.entries.forEach { event ->
                    val checked = event.apiName in events
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(value = checked, role = Role.Checkbox) { on ->
                                events = if (on) events + event.apiName else events - event.apiName
                            },
                    ) {
                        Checkbox(checked = checked, onCheckedChange = null)
                        Text(stringResource(event.labelRes()), modifier = Modifier.padding(start = 12.dp))
                    }
                }
                if (existing != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(value = active, role = Role.Switch) { active = it },
                    ) {
                        Text(stringResource(R.string.webhooks_active), modifier = Modifier.weight(1f))
                        Switch(checked = active, onCheckedChange = null)
                    }
                }
                val message = failure ?: problem?.takeIf { name.isNotEmpty() || url.isNotEmpty() }?.messageRes()
                message?.let {
                    Text(stringResource(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = problem == null && !saving,
                onClick = {
                    saving = true
                    failure = null
                    scope.launch {
                        when (save(existing?.id, draft)) {
                            WebhookSaveResult.Saved, WebhookSaveResult.Gone -> onDone()
                            WebhookSaveResult.TooMany -> failure = R.string.webhooks_too_many
                            WebhookSaveResult.Invalid -> failure = R.string.webhooks_invalid
                            WebhookSaveResult.Failed -> failure = R.string.webhooks_save_failed
                        }
                        saving = false
                    }
                },
            ) { Text(stringResource(R.string.webhooks_save)) }
        },
        dismissButton = { TextButton(onClick = onDone, enabled = !saving) { Text(stringResource(R.string.note_dialog_cancel)) } },
    )
}

private fun WebhookEvent.labelRes(): Int = when (this) {
    WebhookEvent.Note -> R.string.webhooks_event_note
    WebhookEvent.Reply -> R.string.webhooks_event_reply
    WebhookEvent.Renote -> R.string.webhooks_event_renote
    WebhookEvent.Mention -> R.string.webhooks_event_mention
    WebhookEvent.Follow -> R.string.webhooks_event_follow
    WebhookEvent.Followed -> R.string.webhooks_event_followed
    WebhookEvent.Unfollow -> R.string.webhooks_event_unfollow
}

private fun WebhookProblem.messageRes(): Int = when (this) {
    WebhookProblem.NoName -> R.string.webhooks_problem_name
    WebhookProblem.NameTooLong -> R.string.webhooks_problem_name_long
    WebhookProblem.BadUrl -> R.string.webhooks_problem_url
    WebhookProblem.SecretTooLong -> R.string.webhooks_problem_secret
    WebhookProblem.NoEvents -> R.string.webhooks_problem_events
}

private fun generateWebhookSecret(): String {
    val bytes = ByteArray(24).also(SecureRandom()::nextBytes)
    return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
}
