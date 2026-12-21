package com.fortind.zenith.timeline

import org.json.JSONObject

enum class TimelineOption { Renotes, Replies, Quotes, NonPublic, MediaOnly, Bots }

enum class FilterScope(val options: List<TimelineOption>) {
    Home(listOf(TimelineOption.Renotes, TimelineOption.MediaOnly, TimelineOption.Bots)),
    Following(
        listOf(TimelineOption.Replies, TimelineOption.Quotes, TimelineOption.NonPublic, TimelineOption.MediaOnly, TimelineOption.Bots),
    ),
    Local(listOf(TimelineOption.Renotes, TimelineOption.Replies, TimelineOption.MediaOnly, TimelineOption.Bots)),
    Social(listOf(TimelineOption.Renotes, TimelineOption.Replies, TimelineOption.MediaOnly, TimelineOption.Bots)),
    Global(listOf(TimelineOption.Renotes, TimelineOption.MediaOnly, TimelineOption.Bots)),
    List(listOf(TimelineOption.Renotes, TimelineOption.MediaOnly));

    companion object {
        fun of(kind: TimelineKind, collection: NoteCollection? = null): FilterScope? = when (kind) {
            TimelineKind.Home -> Home
            TimelineKind.Following -> Following
            TimelineKind.Local -> Local
            TimelineKind.Social -> Social
            TimelineKind.Global -> Global
            TimelineKind.Lists -> List.takeIf { collection?.kind == CollectionKind.UserList }
        }
    }
}

data class TimelineFilter(val on: Set<TimelineOption>) {

    fun has(option: TimelineOption): Boolean = option in on

    fun with(option: TimelineOption, enabled: Boolean): TimelineFilter {
        if (!enabled) return TimelineFilter(on - option)
        val exclusive = when (option) {
            TimelineOption.MediaOnly -> TimelineOption.Replies
            TimelineOption.Replies -> TimelineOption.MediaOnly
            else -> null
        }
        return TimelineFilter(on + option - setOfNotNull(exclusive))
    }

    fun isDefaultFor(scope: FilterScope): Boolean = scope.options.all { has(it) == Default.has(it) }

    fun putRequest(body: JSONObject, scope: FilterScope) {
        if (scope == FilterScope.Following) {
            body.put("includeReplies", has(TimelineOption.Replies))
                .put("includeQuotes", has(TimelineOption.Quotes))
                .put("includeNonPublic", has(TimelineOption.NonPublic))
                .put("filesOnly", has(TimelineOption.MediaOnly))
                .put("includeBots", has(TimelineOption.Bots))
        } else {
            putChannelParams(body, scope)
        }
    }

    fun putChannelParams(params: JSONObject, scope: FilterScope) {
        scope.options.forEach { option ->
            when (option) {
                TimelineOption.Renotes -> params.put("withRenotes", has(option))
                TimelineOption.Replies -> params.put("withReplies", has(option))
                TimelineOption.MediaOnly -> params.put("withFiles", has(option))
                TimelineOption.Bots -> params.put("withBots", has(option))
                TimelineOption.Quotes, TimelineOption.NonPublic -> Unit
            }
        }
    }

    fun accepts(scope: FilterScope, note: Note): Boolean {
        val options = scope.options
        if (TimelineOption.MediaOnly in options && has(TimelineOption.MediaOnly) && note.files.isEmpty()) return false
        if (TimelineOption.Bots in options && !has(TimelineOption.Bots) && note.user.isBot) return false
        return TimelineOption.Renotes !in options || has(TimelineOption.Renotes) || !note.isPureRenote
    }

    fun encode(): String = TimelineOption.entries.filter(::has).joinToString(",") { it.name }

    companion object {
        val Default = TimelineFilter(setOf(TimelineOption.Renotes, TimelineOption.Bots))

        fun decode(encoded: String): TimelineFilter {
            val on = encoded.split(',').mapNotNullTo(mutableSetOf()) { part ->
                TimelineOption.entries.firstOrNull { it.name == part.trim() }
            }
            if (TimelineOption.MediaOnly in on) on -= TimelineOption.Replies
            return TimelineFilter(on)
        }
    }
}

fun Map<FilterScope, TimelineFilter>.filterFor(scope: FilterScope?): TimelineFilter =
    scope?.let(::get) ?: TimelineFilter.Default
