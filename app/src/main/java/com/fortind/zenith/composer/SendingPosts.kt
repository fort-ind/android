package com.fortind.zenith.composer

class SendingPosts {
    private val keys = mutableListOf<String>()

    fun begin(key: String) {
        keys += key
    }

    fun end(key: String) {
        keys -= key
    }

    operator fun contains(key: String): Boolean = key in keys
}
