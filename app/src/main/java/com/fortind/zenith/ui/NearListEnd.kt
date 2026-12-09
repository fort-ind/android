package com.fortind.zenith.ui

import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.filter

suspend fun collectNearListEnd(threshold: Int, lastVisible: () -> Int, total: () -> Int, onNearEnd: () -> Unit) {
    snapshotFlow { nearEndTotal(lastVisible(), total(), threshold) }
        .filter { it != NOT_NEAR_END }
        .collect { onNearEnd() }
}

fun nearEndTotal(lastVisible: Int, total: Int, threshold: Int): Int =
    if (total > 0 && lastVisible >= total - threshold) total else NOT_NEAR_END

const val NOT_NEAR_END = -1
