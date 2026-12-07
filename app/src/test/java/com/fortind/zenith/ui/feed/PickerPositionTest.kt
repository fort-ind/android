package com.fortind.zenith.ui.feed

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Test

class PickerPositionTest {
    private val window = IntSize(2000, 1600)
    private val popup = IntSize(900, 1100)
    private val margin = 20

    @Test
    fun opensBelowTheButtonCentredOnIt() {
        val button = Rect(900f, 100f, 1000f, 200f)
        assertEquals(IntOffset(500, 220), pickerPosition(button, margin, window, popup))
    }

    @Test
    fun opensAboveWhenThereIsNoRoomBelow() {
        val button = Rect(900f, 1400f, 1000f, 1500f)
        assertEquals(IntOffset(500, 1400 - 20 - 1100), pickerPosition(button, margin, window, popup))
    }

    @Test
    fun staysInsideTheWindowNearTheEdges() {
        val button = Rect(0f, 100f, 60f, 160f)
        assertEquals(20, pickerPosition(button, margin, window, popup).x)
        val right = Rect(1950f, 100f, 2000f, 160f)
        assertEquals(2000 - 900 - 20, pickerPosition(right, margin, window, popup).x)
    }

    @Test
    fun pinsToTheBottomWhenNeitherSideFits() {
        val button = Rect(900f, 700f, 1000f, 800f)
        assertEquals(1600 - 1100 - 20, pickerPosition(button, margin, window, popup).y)
    }

    @Test
    fun centresWithoutAnAnchor() {
        assertEquals(IntOffset(550, 250), pickerPosition(null, margin, window, popup))
    }
}
