package com.fortind.zenith.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

fun Modifier.focusRing(color: Color, shape: Shape, width: Dp = FocusRingWidth): Modifier = this then FocusRingElement(color, shape, width)

val FocusRingWidth = 3.dp

private data class FocusRingElement(val color: Color, val shape: Shape, val width: Dp) : ModifierNodeElement<FocusRingNode>() {
    override fun create() = FocusRingNode(color, shape, width)

    override fun update(node: FocusRingNode) {
        node.update(color, shape, width)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "focusRing"
    }
}

private class FocusRingNode(private var color: Color, private var shape: Shape, private var width: Dp) : Modifier.Node(), FocusEventModifierNode, DrawModifierNode {
    private var focused = false
    private var outline: Outline? = null
    private var outlineSize = Size.Unspecified
    private var outlineDirection: LayoutDirection? = null
    private var outlineDensity = 0f
    private var stroke: Stroke? = null

    fun update(color: Color, shape: Shape, width: Dp) {
        if (shape != this.shape || width != this.width) {
            outline = null
            stroke = null
        }
        this.color = color
        this.shape = shape
        this.width = width
        invalidateDraw()
    }

    override fun onFocusEvent(focusState: FocusState) {
        if (focused == focusState.isFocused) return
        focused = focusState.isFocused
        invalidateDraw()
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (!focused) return
        val strokePx = width.toPx()
        val ringSize = Size(size.width - strokePx, size.height - strokePx)
        val cached = outline
        val ring = if (cached != null && ringSize == outlineSize && layoutDirection == outlineDirection && density == outlineDensity) {
            cached
        } else {
            shape.createOutline(ringSize, layoutDirection, this).also {
                outline = it
                outlineSize = ringSize
                outlineDirection = layoutDirection
                outlineDensity = density
            }
        }
        val style = stroke?.takeIf { it.width == strokePx } ?: Stroke(width = strokePx).also { stroke = it }
        translate(strokePx / 2, strokePx / 2) { drawOutline(ring, color, style = style) }
    }
}
