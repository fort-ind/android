package com.fortind.zenith.ui

import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

@Composable
fun PullThresholdHaptic(state: PullToRefreshState, refreshing: Boolean) {
    val haptics = LocalHapticFeedback.current
    val currentRefreshing by rememberUpdatedState(refreshing)
    LaunchedEffect(state, haptics) {
        var armed = false
        snapshotFlow { state.distanceFraction to (state.isAnimating || currentRefreshing) }
            .collect { (fraction, busy) ->
                when {
                    busy -> armed = false
                    fraction < 1f -> armed = true
                    armed -> {
                        armed = false
                        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                    }
                }
            }
    }
}
