package com.fortind.zenith.chat

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

data class ChatShare(val text: String, val stagedUri: String?, val leftOut: Boolean)

class PendingChatShares {
    private val pending = MutableStateFlow<Map<ConversationKey, ChatShare>>(emptyMap())

    fun offer(key: ConversationKey, share: ChatShare) = pending.update { it + (key to share) }

    fun waiting(key: ConversationKey): Flow<Boolean> = pending.map { key in it }.distinctUntilChanged()

    fun take(key: ConversationKey): ChatShare? = pending.getAndUpdate { it - key }[key]
}
