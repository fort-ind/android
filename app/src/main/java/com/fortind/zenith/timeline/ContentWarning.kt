package com.fortind.zenith.timeline

fun mergeContentWarning(own: String?, forced: String?): String? = when {
    own.isNullOrEmpty() -> if (forced.isNullOrEmpty()) own else forced
    forced.isNullOrEmpty() -> own
    containsWholePhrase(own, forced) -> own
    else -> "$own, $forced"
}

private fun containsWholePhrase(input: String, phrase: String): Boolean {
    var start = 0
    while (start <= input.length - phrase.length) {
        val index = input.indexOf(phrase, start)
        if (index < 0) return false
        val end = index + phrase.length
        val startsClean = index == 0 || !input[index - 1].isAsciiWordChar()
        val endsClean = end == input.length || !input[end].isAsciiWordChar()
        if (startsClean && endsClean) return true
        start = index + 1
    }
    return false
}

private fun Char.isAsciiWordChar(): Boolean = this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9' || this == '_'
