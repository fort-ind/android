package com.fortind.zenith.timeline

import java.util.concurrent.ConcurrentHashMap

class MyReactions(private val settleMs: Long, private val clock: () -> Long) {

    class Choice(val confirmed: String?, val desired: String?, internal val settledAtMillis: Long?)

    private val choices = ConcurrentHashMap<String, Choice>()

    fun choose(noteId: String, shown: String?, desired: String?) {
        val unsent = unsent(noteId)
        choices[noteId] = Choice(if (unsent != null) unsent.confirmed else shown, desired, settledAtMillis = null)
    }

    fun unsent(noteId: String): Choice? = choices[noteId]?.takeIf { it.settledAtMillis == null }

    fun settle(noteId: String, reaction: String?) {
        val newer = unsent(noteId)?.takeUnless { Reactions.sameReaction(it.desired, reaction) }
        choices[noteId] = if (newer != null) Choice(reaction, newer.desired, settledAtMillis = null) else Choice(reaction, reaction, clock())
    }

    fun withdraw(noteId: String, choice: Choice): Boolean = choices.remove(noteId, choice)

    fun clear() = choices.clear()

    fun applyTo(notes: List<Note>): List<Note> {
        if (choices.isEmpty()) return notes
        val now = clock()
        choices.entries.removeAll { (_, choice) -> choice.settledAtMillis?.let { now - it !in 0..settleMs } == true }
        return choices.entries.fold(notes) { shown, (noteId, choice) -> shown.mapNote(noteId) { it.withMyReaction(choice.desired) } }
    }
}
