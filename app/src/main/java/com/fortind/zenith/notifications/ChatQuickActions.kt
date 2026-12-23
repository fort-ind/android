package com.fortind.zenith.notifications

import com.fortind.zenith.auth.FortInstance
import com.fortind.zenith.auth.TokenRejectedException
import com.fortind.zenith.auth.UserSessionService
import com.fortind.zenith.chat.ChatApi
import com.fortind.zenith.chat.ConversationKey
import com.fortind.zenith.chat.MAX_CHAT_TEXT
import com.fortind.zenith.chat.chatDraftSlot
import com.fortind.zenith.composer.ComposerDraft
import com.fortind.zenith.composer.DraftStore
import com.fortind.zenith.composer.draftStorageKey
import java.io.IOException

class ChatQuickActions(
    private val session: UserSessionService,
    private val api: ChatApi,
    private val drafts: DraftStore,
    private val notifier: ChatNotifier,
) {
    suspend fun reply(key: ConversationKey, typed: String) {
        val token = session.token()
        if (token == null || !session.hasScope(FortInstance.SCOPE_WRITE_CHAT) || typed.length > MAX_CHAT_TEXT) {
            keepAsDraft(key, typed)
            return
        }
        try {
            api.send(token, key, typed, fileId = null)
        } catch (e: IOException) {
            keepAsDraft(key, typed)
            if (e is TokenRejectedException) session.signOut()
            return
        }
        markRead(key)
    }

    suspend fun keepAsDraft(key: ConversationKey, typed: String) {
        val slot = draftStorageKey(session.accountId(), chatDraftSlot(key))
        val saved = drafts.load(slot)
        val text = listOfNotNull(saved?.text?.takeIf(String::isNotBlank), typed).joinToString("\n")
        drafts.save(slot, saved?.copy(text = text) ?: ComposerDraft(text = text))
        notifier.showReplyFailed(key)
    }

    suspend fun markRead(key: ConversationKey): QuickOutcome {
        val token = session.token() ?: return QuickOutcome.Done
        return try {
            api.older(token, key, untilId = null, limit = 1)
            QuickOutcome.Done
        } catch (e: TokenRejectedException) {
            session.signOut()
            QuickOutcome.Done
        } catch (_: IOException) {
            QuickOutcome.Retry
        }
    }
}
