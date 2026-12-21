package com.fortind.zenith.timeline

import java.io.IOException
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class TimelinePrefetch(
    private val api: NotesApi,
    private val scope: CoroutineScope,
    private val maxAgeMs: Long = MAX_AGE_MS,
) {
    private class Fetch(val token: String, val kind: TimelineKind, val limit: Int, val filter: TimelineFilter, val page: Deferred<TimelineSnapshot>)

    private class Saved(val token: String, val page: SavedTimeline)

    private val pending = AtomicReference<Fetch?>(null)
    private val saved = AtomicReference<Saved?>(null)

    fun start(token: String, kind: TimelineKind, limit: Int, filter: TimelineFilter = TimelineFilter.Default) {
        val fetch = Fetch(token, kind, limit, filter, scope.async { api.timelineSnapshot(token, kind, limit, filter) })
        pending.getAndSet(fetch)?.page?.cancel()
        scope.launch {
            delay(maxAgeMs)
            if (pending.compareAndSet(fetch, null)) fetch.page.cancel()
        }
    }

    suspend fun take(token: String, kind: TimelineKind, limit: Int, filter: TimelineFilter = TimelineFilter.Default): TimelineSnapshot? {
        val fetch = pending.getAndSet(null) ?: return null
        if (fetch.token != token || fetch.kind != kind || fetch.limit != limit || fetch.filter != filter) {
            fetch.page.cancel()
            return null
        }
        return try {
            fetch.page.await()
        } catch (_: IOException) {
            null
        }
    }

    fun offerSaved(token: String, page: SavedTimeline) {
        val entry = Saved(token, page)
        saved.set(entry)
        scope.launch {
            delay(maxAgeMs)
            saved.compareAndSet(entry, null)
        }
    }

    fun takeSaved(token: String): SavedTimeline? = saved.getAndSet(null)?.takeIf { it.token == token }?.page

    fun dropSaved() {
        saved.set(null)
    }

    companion object {
        const val MAX_AGE_MS = 60_000L
    }
}
