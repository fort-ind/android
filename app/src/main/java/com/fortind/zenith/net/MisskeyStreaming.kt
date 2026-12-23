package com.fortind.zenith.net

import com.fortind.zenith.auth.FortInstance
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONException
import org.json.JSONObject

sealed interface StreamFrame {
    data class Opened(val generation: Int) : StreamFrame

    data class Channel(val id: String, val type: String, val body: JSONObject?, val text: String? = null) : StreamFrame

    data class NoteUpdated(val noteId: String, val type: String, val body: JSONObject?) : StreamFrame
}

sealed interface ChannelEvent {
    data object Connected : ChannelEvent

    data class Message(val type: String, val body: JSONObject?, val text: String? = null) : ChannelEvent
}

fun parseStreamFrame(text: String): StreamFrame? {
    val json = try {
        JSONObject(text)
    } catch (_: JSONException) {
        return null
    }
    val body = json.optJSONObject("body") ?: return null
    val id = body.optStringOrNull("id") ?: return null
    val type = body.optStringOrNull("type") ?: return null
    return when (json.optString("type")) {
        "channel" -> StreamFrame.Channel(id, type, body.optJSONObject("body"), body.opt("body") as? String)
        "noteUpdated" -> StreamFrame.NoteUpdated(id, type, body.optJSONObject("body"))
        else -> null
    }
}

interface StreamSocket {
    fun send(text: String): Boolean

    fun cancel()
}

interface StreamListener {
    fun onOpen(socket: StreamSocket)

    fun onMessage(text: String)

    fun onClosed(cause: Throwable?)
}

interface StreamTransport {
    fun open(url: String, token: String?, listener: StreamListener): StreamSocket
}

class StreamRejectedException(val code: Int) : IOException("Stream handshake refused (HTTP $code)")

private class NetworkChangedException : IOException("Default network changed")

class MisskeyStreaming(
    private val transport: StreamTransport,
    private val scope: CoroutineScope,
    private val host: String = FortInstance.HOST,
    private val initialBackoffMs: Long = 10_000,
    private val maxBackoffMs: Long = 300_000,
    private val stableConnectionMs: Long = 60_000,
    private val clock: () -> Long = System::currentTimeMillis,
    private val networks: Flow<NetworkId?> = unmonitoredNetwork,
) {
    private val connections = LinkedHashMap<String?, StreamConnection>()

    fun connection(token: String?): StreamConnection = synchronized(connections) {
        connections.getOrPut(token) {
            StreamConnection(transport, "https://$host/streaming", token, scope, initialBackoffMs, maxBackoffMs, stableConnectionMs, clock, networks)
        }.also {
            while (connections.size > MAX_CACHED_CONNECTIONS) connections.remove(connections.keys.first())
        }
    }

    private companion object {
        const val MAX_CACHED_CONNECTIONS = 2
    }
}

class StreamConnection internal constructor(
    private val transport: StreamTransport,
    private val url: String,
    private val token: String?,
    scope: CoroutineScope,
    private val initialBackoffMs: Long,
    private val maxBackoffMs: Long,
    private val stableConnectionMs: Long,
    private val clock: () -> Long,
    private val networks: Flow<NetworkId?>,
) {
    private val generations = AtomicInteger(0)
    private val channelIds = AtomicInteger(0)

    @Volatile
    private var socket: StreamSocket? = null

    @Volatile
    private var openGeneration = 0

    val frames: SharedFlow<StreamFrame> = flow {
        var backoffMs = initialBackoffMs
        while (true) {
            val network = withTimeoutOrNull(maxBackoffMs) { networks.first { it != null } }
            var openedAt: Long? = null
            var rejected = false
            try {
                connectOnce().endWhenNetworkLeaves(network).collect { frame ->
                    if (frame is StreamFrame.Opened) openedAt = clock()
                    emit(frame)
                }
            } catch (_: StreamRejectedException) {
                rejected = true
            } catch (_: IOException) {
            }
            if (rejected) {
                delay(maxBackoffMs)
                continue
            }
            if (openedAt?.let { clock() - it >= stableConnectionMs } == true) backoffMs = initialBackoffMs
            backoffMs = if (networkLeavesWithin(backoffMs, network)) initialBackoffMs else (backoffMs * 2).coerceAtMost(maxBackoffMs)
        }
    }.shareIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS))

    private fun Flow<StreamFrame>.endWhenNetworkLeaves(network: NetworkId?): Flow<StreamFrame> =
        merge(this, networks.filter { it != network }.take(1).map { throw NetworkChangedException() })

    private suspend fun networkLeavesWithin(timeoutMs: Long, network: NetworkId?): Boolean =
        withTimeoutOrNull(timeoutMs) {
            networks.first { it != network }
            true
        } ?: false

    private fun send(text: String): Boolean = socket?.send(text) ?: false

    private fun framesFromNow(): Flow<StreamFrame> = frames.onSubscription {
        val generation = openGeneration
        if (generation > 0) emit(StreamFrame.Opened(generation))
    }

    fun channel(name: String, params: JSONObject = JSONObject()): Flow<ChannelEvent> = flow {
        val id = "c${channelIds.incrementAndGet()}"
        val connect = JSONObject()
            .put("type", "connect")
            .put("body", JSONObject().put("channel", name).put("id", id).put("params", params))
            .toString()
        var connectedGeneration = 0
        try {
            framesFromNow().collect { frame ->
                when (frame) {
                    is StreamFrame.Opened -> if (frame.generation > connectedGeneration && send(connect)) {
                        connectedGeneration = frame.generation
                        emit(ChannelEvent.Connected)
                    }
                    is StreamFrame.Channel -> if (frame.id == id) emit(ChannelEvent.Message(frame.type, frame.body, frame.text))
                    is StreamFrame.NoteUpdated -> Unit
                }
            }
        } finally {
            if (connectedGeneration > 0) send(message("disconnect", id))
        }
    }

    @Volatile
    private var mainConnected = false

    private val sharedMain: SharedFlow<ChannelEvent> = flow { emitAll(channel(MAIN_CHANNEL)) }
        .onEach { if (it == ChannelEvent.Connected) mainConnected = true }
        .onCompletion { mainConnected = false }
        .shareIn(scope, SharingStarted.WhileSubscribed())

    val main: Flow<ChannelEvent> = sharedMain.onSubscription { if (mainConnected) emit(ChannelEvent.Connected) }

    fun noteUpdates(captured: Flow<Set<String>>): Flow<StreamFrame.NoteUpdated> = flow {
        var wanted = emptySet<String>()
        try {
            merge<Any>(captured.map(::CaptureChange), framesFromNow()).collect { event ->
                when (event) {
                    is CaptureChange -> {
                        captures.replace(wanted, event.ids)
                        wanted = event.ids
                    }
                    is StreamFrame.Opened -> captures.sync()
                    is StreamFrame.NoteUpdated -> if (event.noteId in wanted) emit(event)
                    else -> Unit
                }
            }
        } finally {
            captures.replace(wanted, emptySet())
        }
    }

    private val captures = CaptureCounts()

    private inner class CaptureCounts {
        private val counts = HashMap<String, Int>()
        private var subscribed = emptySet<String>()
        private var subscribedGeneration = 0

        @Synchronized
        fun replace(old: Set<String>, new: Set<String>) {
            (new - old).forEach { counts[it] = (counts[it] ?: 0) + 1 }
            (old - new).forEach { id ->
                val remaining = (counts[id] ?: 0) - 1
                if (remaining > 0) counts[id] = remaining else counts.remove(id)
            }
            sync()
        }

        @Synchronized
        fun sync() {
            val generation = openGeneration
            if (generation == 0) return
            if (generation != subscribedGeneration) {
                subscribed = emptySet()
                subscribedGeneration = generation
            }
            val wanted = counts.keys.toSet()
            (wanted - subscribed).forEach { send(message("s", it)) }
            (subscribed - wanted).forEach { send(message("un", it)) }
            subscribed = wanted
        }
    }

    private class CaptureChange(val ids: Set<String>)

    private fun connectOnce(): Flow<StreamFrame> = callbackFlow {
        val listener = object : StreamListener {
            override fun onOpen(socket: StreamSocket) {
                this@StreamConnection.socket = socket
                val generation = generations.incrementAndGet()
                openGeneration = generation
                trySend(StreamFrame.Opened(generation))
            }

            override fun onMessage(text: String) {
                parseStreamFrame(text)?.let { trySend(it) }
            }

            override fun onClosed(cause: Throwable?) {
                close(cause as? StreamRejectedException ?: IOException("Stream closed", cause))
            }
        }
        val opened = transport.open(url, token, listener)
        awaitClose {
            openGeneration = 0
            socket = null
            opened.cancel()
        }
    }.buffer(Channel.UNLIMITED)

    private companion object {
        const val STOP_TIMEOUT_MS = 30_000L
        const val MAIN_CHANNEL = "main"

        fun message(type: String, id: String): String =
            JSONObject().put("type", type).put("body", JSONObject().put("id", id)).toString()
    }
}
