package com.fortind.zenith.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf

@Stable
class PointerClaims {
    private var claimedUptime = NONE

    fun claim(uptimeMillis: Long) {
        claimedUptime = uptimeMillis
    }

    fun isClaimed(uptimeMillis: Long): Boolean = claimedUptime == uptimeMillis

    private companion object {
        const val NONE = Long.MIN_VALUE
    }
}

val LocalPointerClaims = staticCompositionLocalOf<PointerClaims?> { null }
