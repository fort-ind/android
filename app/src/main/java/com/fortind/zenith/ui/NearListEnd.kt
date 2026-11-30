package com.fortind.zenith.ui

import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

suspend fun collectNearListEnd(threshold: Int, position: () -> Pair<Int, Int>, onNearEnd: () -> Unit) {
    snapshotFlow(position)
        .map { (lastVisible, total) -> (total > 0 && lastVisible >= total - threshold) to total }
        .distinctUntilChanged()
        .filter { (nearEnd, _) -> nearEnd }
        .collect { onNearEnd() }
}
