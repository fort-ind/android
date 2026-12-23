package com.fortind.zenith.chat

import com.fortind.zenith.net.ApiErrorCodes
import com.fortind.zenith.net.HttpStatusException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

data class ChatSearchResults(val messages: List<ChatMessage>, val incomplete: Boolean)

private const val PARALLEL_SEARCHES = 4
private const val MAX_CONVERSATIONS_SEARCHED = 40

suspend fun ChatApi.searchAround(token: String, query: String, conversations: List<ConversationKey>): ChatSearchResults {
    try {
        return ChatSearchResults(search(token, query, null, CHAT_LIST_LIMIT), incomplete = false)
    } catch (e: HttpStatusException) {
        if (!e.isUnreadableMessage || conversations.isEmpty()) throw e
    }
    val searched = conversations.take(MAX_CONVERSATIONS_SEARCHED)
    val permits = Semaphore(PARALLEL_SEARCHES)
    val parts = coroutineScope {
        searched.map { key -> async { permits.withPermit { searchWithin(token, query, key) } } }.awaitAll()
    }
    return ChatSearchResults(
        messages = parts.flatMap { it.messages }.distinctBy { it.id }.sortedByDescending { it.createdAtMillis },
        incomplete = searched.size < conversations.size || parts.any { it.incomplete },
    )
}

private suspend fun ChatApi.searchWithin(token: String, query: String, key: ConversationKey): ChatSearchResults {
    var limit = CHAT_LIST_LIMIT
    while (limit > 0) {
        try {
            return ChatSearchResults(search(token, query, key, limit), incomplete = limit < CHAT_LIST_LIMIT)
        } catch (e: HttpStatusException) {
            if (!e.isUnreadableMessage) throw e
            limit /= 2
        }
    }
    return ChatSearchResults(emptyList(), incomplete = true)
}

private val HttpStatusException.isUnreadableMessage: Boolean get() = code == 500 && apiErrorCode == ApiErrorCodes.INTERNAL_ERROR
