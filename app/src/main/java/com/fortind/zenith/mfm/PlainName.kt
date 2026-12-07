package com.fortind.zenith.mfm

private val Spaces = Regex("\\s+")

fun plainDisplayName(name: String?, username: String): String =
    name.orEmpty()
        .let(MfmParser::parseSimple)
        .filterNot { it is MfmEmojiCode }
        .toPlainText()
        .replace(Spaces, " ")
        .trim()
        .ifEmpty { username }
