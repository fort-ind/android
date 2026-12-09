package com.fortind.zenith.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NearListEndTest {

    @Test
    fun aListThatStaysNearItsEndAsksAgainAfterEveryShortPage() = runTest {
        val position = mutableStateOf(0 to 1)
        var asked = 0
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            collectNearListEnd(threshold = 5, lastVisible = { position.value.first }, total = { position.value.second }) { asked++ }
        }
        fun show(lastVisible: Int, total: Int) {
            position.value = lastVisible to total
            Snapshot.sendApplyNotifications()
            advanceUntilIdle()
        }
        advanceUntilIdle()
        assertEquals(1, asked)

        show(3, 4)
        assertEquals(2, asked)
        show(6, 7)
        assertEquals(3, asked)
        show(5, 7)
        assertEquals(3, asked)
        show(10, 40)
        assertEquals(3, asked)
        show(36, 40)
        assertEquals(4, asked)
    }

    @Test
    fun anEmptyListAsksForNothing() = runTest {
        var asked = 0
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            collectNearListEnd(threshold = 5, lastVisible = { 0 }, total = { 0 }) { asked++ }
        }
        advanceUntilIdle()

        assertEquals(0, asked)
    }
}
