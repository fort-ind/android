package com.fortind.zenith.emoji

import android.content.res.AssetManager
import android.graphics.Paint
import android.os.Build
import androidx.core.graphics.PaintCompat
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray

data class UnicodeEmoji(val emoji: String, val name: String)

data class UnicodeEmojiGroup(val name: String, val emoji: List<UnicodeEmoji>)

fun parseUnicodeEmoji(input: InputStream): List<UnicodeEmojiGroup> {
    val groups = JSONArray(input.bufferedReader().use { it.readText() })
    return (0 until groups.length()).mapNotNull { index ->
        val group = groups.optJSONObject(index) ?: return@mapNotNull null
        val entries = group.optJSONArray("emoji") ?: return@mapNotNull null
        UnicodeEmojiGroup(
            name = group.optString("group"),
            emoji = (0 until entries.length()).mapNotNull { entryIndex ->
                val entry = entries.optJSONArray(entryIndex) ?: return@mapNotNull null
                UnicodeEmoji(entry.optString(0), entry.optString(1))
            },
        )
    }
}

fun List<UnicodeEmojiGroup>.drawableOnly(canDraw: (String) -> Boolean): List<UnicodeEmojiGroup> = mapNotNull { group ->
    group.emoji.filter { canDraw(it.emoji) }.takeIf { it.isNotEmpty() }?.let { group.copy(emoji = it) }
}

fun List<UnicodeEmojiGroup>.search(query: String, limit: Int = 60): List<UnicodeEmoji> {
    val needle = query.trim().lowercase()
    if (needle.isEmpty() || limit <= 0) return emptyList()
    val wordStartPossible = ' ' !in needle
    val prefix = ArrayList<UnicodeEmoji>()
    val partial = ArrayList<UnicodeEmoji>()
    for (group in this) {
        for (emoji in group.emoji) {
            val first = emoji.name.indexOf(needle)
            if (first < 0) continue
            if (wordStartPossible && emoji.name.hasWordStartingAt(needle, first)) {
                prefix += emoji
                if (prefix.size == limit) return prefix
            } else if (partial.size < limit) {
                partial += emoji
            }
        }
    }
    return (prefix + partial).take(limit)
}

private fun String.hasWordStartingAt(needle: String, first: Int): Boolean {
    var at = first
    while (at >= 0) {
        if (at == 0 || this[at - 1] == ' ') return true
        at = indexOf(needle, at + 1)
    }
    return false
}

interface UnicodeEmojiSource {
    suspend fun groups(): List<UnicodeEmojiGroup>
}

class AssetUnicodeEmojiSource(
    private val assets: AssetManager,
    private val verdictsFile: () -> File? = { null },
    private val deviceStamp: () -> String = { Build.FINGERPRINT },
    private val canDraw: () -> (String) -> Boolean = ::systemFontCanDraw,
) : UnicodeEmojiSource {
    private val mutex = Mutex()
    private var cached: List<UnicodeEmojiGroup>? = null

    override suspend fun groups(): List<UnicodeEmojiGroup> = mutex.withLock {
        cached ?: withContext(Dispatchers.IO) {
            val parsed = assets.open(ASSET).use(::parseUnicodeEmoji)
            val hidden = undrawableEmoji(parsed, verdictsFile(), deviceStamp(), canDraw)
            parsed.drawableOnly { it !in hidden }
        }.also { cached = it }
    }

    private companion object {
        const val ASSET = "emoji/unicode-emoji.json"
    }
}

internal fun undrawableEmoji(
    groups: List<UnicodeEmojiGroup>,
    file: File?,
    deviceStamp: String,
    canDraw: () -> (String) -> Boolean,
): Set<String> {
    val stamp = glyphVerdictStamp(groups, deviceStamp)
    if (file != null) readGlyphVerdicts(file, stamp)?.let { return it }
    val probe = canDraw()
    val hidden = HashSet<String>()
    for (group in groups) for (entry in group.emoji) if (!probe(entry.emoji)) hidden += entry.emoji
    if (file != null) writeGlyphVerdicts(file, stamp, hidden)
    return hidden
}

internal fun glyphVerdictStamp(groups: List<UnicodeEmojiGroup>, deviceStamp: String): String {
    var hash = 17
    for (group in groups) for (entry in group.emoji) hash = hash * 31 + entry.emoji.hashCode()
    return "$GLYPH_VERDICT_VERSION|$deviceStamp|$hash"
}

internal fun readGlyphVerdicts(file: File, stamp: String): Set<String>? = try {
    file.bufferedReader().useLines { lines ->
        val iterator = lines.iterator()
        if (!iterator.hasNext() || iterator.next() != stamp) null else iterator.asSequence().filter { it.isNotEmpty() }.toHashSet()
    }
} catch (_: IOException) {
    null
}

internal fun writeGlyphVerdicts(file: File, stamp: String, hidden: Set<String>) {
    val partial = File(file.parentFile, "${file.name}.part")
    try {
        file.parentFile?.mkdirs()
        partial.bufferedWriter().use { writer ->
            writer.write(stamp)
            for (emoji in hidden) {
                writer.write("\n")
                writer.write(emoji)
            }
        }
        if (!partial.renameTo(file)) partial.delete()
    } catch (_: IOException) {
        partial.delete()
    }
}

private const val GLYPH_VERDICT_VERSION = 1

private fun systemFontCanDraw(): (String) -> Boolean {
    val paint = Paint()
    return { PaintCompat.hasGlyph(paint, it) }
}
