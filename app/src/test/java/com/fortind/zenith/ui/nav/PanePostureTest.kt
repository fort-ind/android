package com.fortind.zenith.ui.nav

import androidx.compose.material3.adaptive.HingeInfo
import androidx.compose.material3.adaptive.Posture
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.ui.geometry.Rect
import androidx.window.core.layout.WindowSizeClass
import androidx.window.core.layout.computeWindowSizeClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PanePostureTest {
    private fun info(widthDp: Float, vararg hinges: HingeInfo) = WindowAdaptiveInfo(
        WindowSizeClass.BREAKPOINTS_V2.computeWindowSizeClass(widthDp, 880f),
        Posture(hingeList = hinges.toList()),
    )

    private fun verticalHinge(separating: Boolean) = HingeInfo(
        bounds = Rect(1000f, 0f, 1000f, 2000f),
        isFlat = !separating,
        isVertical = true,
        isSeparating = separating,
        isOccluding = false,
    )

    @Test
    fun halfOpenedMediumFoldGetsTwoPanesSplitAtTheHinge() {
        val book = info(775f, verticalHinge(separating = true))
        assertTrue(book.isBookPosture())
        val directive = shellPaneDirective(book)
        assertEquals(2, directive.maxHorizontalPartitions)
        assertEquals(listOf(Rect(1000f, 0f, 1000f, 2000f)), directive.excludedBounds)
    }

    @Test
    fun flatMediumFoldStaysSinglePane() {
        val flat = info(775f, verticalHinge(separating = false))
        assertFalse(flat.isBookPosture())
        assertEquals(1, shellPaneDirective(flat).maxHorizontalPartitions)
    }

    @Test
    fun mediumWindowWithoutHingeStaysSinglePane() {
        assertEquals(1, shellPaneDirective(info(775f)).maxHorizontalPartitions)
    }

    @Test
    fun expandedHalfOpenedFoldKeepsTwoPanesAndAvoidsTheHinge() {
        val directive = shellPaneDirective(info(851f, verticalHinge(separating = true)))
        assertEquals(2, directive.maxHorizontalPartitions)
        assertEquals(1, directive.excludedBounds.size)
    }
}
