package com.fortind.zenith.mfm

import com.fortind.zenith.auth.FortInstance

fun mentionHost(mention: MfmMention, authorHost: String?, mentionHandles: List<String>): String? {
    if (mention.host != null) return mention.host
    val authorServer = authorHost ?: FortInstance.HOST
    val namesakes = mentionHandles.map { it.removePrefix("@") }
        .filter { it.substringBefore('@').equals(mention.username, ignoreCase = true) }
        .map { it.substringAfter('@', FortInstance.HOST).lowercase() }
        .distinct()
    val server = if (authorServer.lowercase() in namesakes) authorServer else namesakes.singleOrNull() ?: authorServer
    return server.takeUnless { it.equals(FortInstance.HOST, ignoreCase = true) }
}
