package com.fortind.zenith.emoji

import com.fortind.zenith.auth.FortInstance
import com.fortind.zenith.net.FortHttp
import com.fortind.zenith.net.objects
import com.fortind.zenith.net.optIntOrNull
import com.fortind.zenith.net.optStringOrNull
import com.fortind.zenith.net.optWebUrlOrNull
import com.fortind.zenith.net.strings
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

data class CustomEmoji(
    val name: String,
    val aliases: List<String>,
    val category: String?,
    val url: String,
    val isSensitive: Boolean,
    val restricted: Boolean,
)

data class InstanceMeta(
    val defaultLike: String,
    val ltlAvailable: Boolean,
    val gtlAvailable: Boolean,
    val maxNoteTextLength: Int = DEFAULT_MAX_NOTE_TEXT_LENGTH,
    val maxCwLength: Int = DEFAULT_MAX_CW_LENGTH,
    val maxFileSizeBytes: Long = DEFAULT_MAX_FILE_SIZE_BYTES,
    val maxAltTextLength: Int = DEFAULT_MAX_ALT_TEXT_LENGTH,
)

const val DEFAULT_MAX_NOTE_TEXT_LENGTH = 3000
const val DEFAULT_MAX_CW_LENGTH = 500
const val DEFAULT_MAX_FILE_SIZE_BYTES = 25L * 1024 * 1024
const val DEFAULT_MAX_ALT_TEXT_LENGTH = 1500

class EmojiIndex(val emojis: List<CustomEmoji>) {
    private val byName: Map<String, CustomEmoji> by lazy { emojis.associateBy { it.name } }

    private val searchNames: List<List<String>> by lazy {
        emojis.map { emoji -> listOf(emoji.name.lowercase()) + emoji.aliases.map { it.lowercase() } }
    }

    val names: Set<String> get() = byName.keys

    val categories: List<Pair<String?, List<CustomEmoji>>> by lazy {
        emojis.groupBy { it.category }.toList().sortedWith(compareBy({ it.first == null }, { it.first?.lowercase() }))
    }

    operator fun get(name: String): CustomEmoji? = byName[name]

    fun search(query: String, limit: Int = 60): List<CustomEmoji> {
        val needle = query.trim().trim(':').lowercase()
        if (needle.isEmpty() || limit <= 0) return emptyList()
        val names = searchNames
        val prefix = ArrayList<CustomEmoji>()
        val partial = ArrayList<CustomEmoji>()
        for (index in emojis.indices) {
            val candidates = names[index]
            if (candidates.any { it.startsWith(needle) }) {
                prefix += emojis[index]
                if (prefix.size == limit) break
            } else if (partial.size < limit && candidates.any { needle in it }) {
                partial += emojis[index]
            }
        }
        return (prefix + partial).take(limit)
    }
}

interface InstanceApi {
    suspend fun emojis(): JSONObject

    suspend fun meta(): JSONObject
}

class HttpInstanceApi(private val http: FortHttp) : InstanceApi {
    override suspend fun emojis(): JSONObject = http.postJson("/api/emojis", JSONObject())

    override suspend fun meta(): JSONObject = http.postJson("/api/meta", JSONObject().put("detail", true))
}

fun parseEmojiIndex(json: JSONObject): EmojiIndex = EmojiIndex(
    json.optJSONArray("emojis")?.objects()?.mapNotNull { emoji ->
        val name = emoji.optStringOrNull("name") ?: return@mapNotNull null
        val url = emoji.optWebUrlOrNull("url") ?: return@mapNotNull null
        CustomEmoji(
            name = name,
            aliases = emoji.optJSONArray("aliases")?.strings().orEmpty().filter { it.isNotBlank() },
            category = emoji.optStringOrNull("category"),
            url = url,
            isSensitive = emoji.optBoolean("isSensitive"),
            restricted = (emoji.optJSONArray("roleIdsThatCanBeUsedThisEmojiAsReaction")?.length() ?: 0) > 0,
        )
    }.orEmpty(),
)

fun parseInstanceMeta(json: JSONObject): InstanceMeta {
    val policies = json.optJSONObject("policies")
    return InstanceMeta(
        defaultLike = json.optStringOrNull("defaultLike") ?: DEFAULT_LIKE,
        ltlAvailable = policies?.optBoolean("ltlAvailable", true) ?: true,
        gtlAvailable = policies?.optBoolean("gtlAvailable", true) ?: true,
        maxNoteTextLength = json.optIntOrNull("maxNoteTextLength")?.takeIf { it > 0 } ?: DEFAULT_MAX_NOTE_TEXT_LENGTH,
        maxCwLength = json.optIntOrNull("maxCwLength")?.takeIf { it > 0 } ?: DEFAULT_MAX_CW_LENGTH,
        maxFileSizeBytes = policies?.optIntOrNull("maxFileSizeMb")?.takeIf { it > 0 }?.let { it * 1024L * 1024L }
            ?: DEFAULT_MAX_FILE_SIZE_BYTES,
        maxAltTextLength = json.optIntOrNull("maxAltTextLength")?.takeIf { it > 0 } ?: DEFAULT_MAX_ALT_TEXT_LENGTH,
    )
}

const val DEFAULT_LIKE = "❤️"

interface InstanceInfo {
    val emojis: StateFlow<EmojiIndex?>
    val meta: StateFlow<InstanceMeta?>

    fun ensureFresh()

    fun emojiUrl(name: String): String
}

class EmojiRepository(
    private val api: InstanceApi,
    private val cacheDir: () -> File,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    private val host: String = FortInstance.HOST,
) : InstanceInfo {
    private val _emojis = MutableStateFlow<EmojiIndex?>(null)
    override val emojis: StateFlow<EmojiIndex?> = _emojis.asStateFlow()

    private val _meta = MutableStateFlow<InstanceMeta?>(null)
    override val meta: StateFlow<InstanceMeta?> = _meta.asStateFlow()

    private val refreshing = AtomicBoolean(false)
    @Volatile private var refreshJob: Job? = null
    private val emojisFetchedAt = AtomicLong(NEVER)
    private val metaFetchedAt = AtomicLong(NEVER)

    override fun ensureFresh() {
        if (!refreshing.compareAndSet(false, true)) return
        refreshJob = scope.launch {
            try {
                coroutineScope {
                    launch { refresh(EMOJI_FILE, emojisFetchedAt, { _emojis.value != null }, api::emojis) { _emojis.value = parseEmojiIndex(it) } }
                    launch { refresh(META_FILE, metaFetchedAt, { _meta.value != null }, api::meta) { _meta.value = parseInstanceMeta(it) } }
                }
            } finally {
                refreshing.set(false)
            }
        }
    }

    internal suspend fun awaitRefresh() {
        refreshJob?.join()
    }

    override fun emojiUrl(name: String): String = _emojis.value?.get(name)?.url ?: "https://$host/emoji/$name.webp"

    private suspend fun refresh(
        fileName: String,
        fetchedAt: AtomicLong,
        loaded: () -> Boolean,
        fetch: suspend () -> JSONObject,
        apply: (JSONObject) -> Unit,
    ) {
        if (loaded() && !isStale(fetchedAt.get())) return
        val file = withContext(Dispatchers.IO) { File(cacheDir(), fileName) }
        if (!loaded()) {
            val (cached, modified) = withContext(Dispatchers.IO) { read(file) to file.lastModified() }
            if (cached != null) {
                apply(cached)
                fetchedAt.set(modified)
                if (!isStale(modified)) return
            }
        }
        val fresh = try {
            fetch()
        } catch (_: IOException) {
            return
        }
        withContext(Dispatchers.IO) { write(file, fresh) }
        apply(fresh)
        fetchedAt.set(clock())
    }

    private fun isStale(fetchedAt: Long): Boolean = fetchedAt == NEVER || clock() - fetchedAt > TTL_MS

    private fun read(file: File): JSONObject? = try {
        if (file.exists()) JSONObject(file.readText()) else null
    } catch (_: IOException) {
        null
    } catch (_: JSONException) {
        null
    }

    private fun write(file: File, json: JSONObject) {
        try {
            file.parentFile?.mkdirs()
            val temp = File(file.parentFile, "${file.name}.tmp")
            temp.writeText(json.toString())
            if (!temp.renameTo(file)) {
                file.delete()
                temp.renameTo(file)
            }
            file.setLastModified(clock())
        } catch (_: IOException) {
        }
    }

    private companion object {
        const val EMOJI_FILE = "custom-emoji.json"
        const val META_FILE = "instance-meta.json"
        const val TTL_MS = 6 * 60 * 60 * 1000L
        const val NEVER = Long.MIN_VALUE
    }
}
