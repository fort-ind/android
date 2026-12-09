package com.fortind.zenith.ui

import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

private const val PULL_BUSY = 0
private const val PULL_BELOW = 1
private const val PULL_PAST = 2

@Composable
fun PullThresholdHaptic(state: PullToRefreshState, refreshing: Boolean) {
    val haptics = LocalHapticFeedback.current
    val currentRefreshing by rememberUpdatedState(refreshing)
    LaunchedEffect(state, haptics) {
        var armed = false
        snapshotFlow {
            when {
                state.isAnimating || currentRefreshing -> PULL_BUSY
                state.distanceFraction < 1f -> PULL_BELOW
                else -> PULL_PAST
            }
        }
            .collect { phase ->
                when {
                    phase == PULL_BUSY -> armed = false
                    phase == PULL_BELOW -> armed = true
                    armed -> {
                        armed = false
                        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                    }
                }
            }
    }
}
