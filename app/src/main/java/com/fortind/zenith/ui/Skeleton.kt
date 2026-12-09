package com.fortind.zenith.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.fortind.zenith.R

private const val PULSE_MS = 800
private const val PULSE_STAGGER_MS = 120
private const val PULSE_LOW = 0.4f

private val SkeletonMaxWidth = 640.dp

@Composable
fun SkeletonPosts(rows: Int, modifier: Modifier = Modifier) {
    SkeletonColumn(modifier) { pulse ->
        repeat(rows) { index -> SkeletonRow(index, lines = 3, pulse) }
    }
}

@Composable
fun SkeletonNotifications(rows: Int, modifier: Modifier = Modifier) {
    SkeletonColumn(modifier) { pulse ->
        repeat(rows) { index -> SkeletonRow(index, lines = 2, pulse) }
    }
}

@Composable
fun SkeletonProfile(modifier: Modifier = Modifier) {
    SkeletonColumn(modifier) { pulse ->
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(16.dp).graphicsLayer { alpha = pulse.alpha(0) },
        ) {
            SkeletonBlock(Modifier.fillMaxWidth().height(140.dp), MaterialTheme.shapes.extraLarge)
            SkeletonBlock(Modifier.size(80.dp), CircleShape)
            SkeletonLine(fraction = 0.5f, height = 24.dp)
            SkeletonLine(fraction = 0.35f)
        }
        repeat(2) { index -> SkeletonRow(index + 1, lines = 3, pulse) }
    }
}

@Stable
private class SkeletonPulse(private val elapsedMillis: State<Long>?) {
    fun alpha(index: Int): Float {
        val elapsed = (elapsedMillis?.value ?: return 1f) - index * PULSE_STAGGER_MS
        if (elapsed <= 0) return 1f
        val phase = elapsed % (PULSE_MS * 2)
        val fraction = if (phase < PULSE_MS) phase / PULSE_MS.toFloat() else (PULSE_MS * 2 - phase) / PULSE_MS.toFloat()
        return lerp(1f, PULSE_LOW, FastOutSlowInEasing.transform(fraction))
    }
}

@Composable
private fun rememberSkeletonPulse(reduceMotion: Boolean): SkeletonPulse {
    if (reduceMotion) return remember { SkeletonPulse(null) }
    val elapsed = produceState(0L) {
        val scale = coroutineContext[MotionDurationScale]?.scaleFactor?.takeIf { it > 0f } ?: 1f
        val start = withInfiniteAnimationFrameMillis { it }
        while (true) withInfiniteAnimationFrameMillis { value = ((it - start) / scale).toLong() }
    }
    return remember(elapsed) { SkeletonPulse(elapsed) }
}

@Composable
private fun SkeletonColumn(modifier: Modifier, content: @Composable ColumnScope.(pulse: SkeletonPulse) -> Unit) {
    val pulse = rememberSkeletonPulse(rememberReduceMotion())
    val label = stringResource(R.string.loading_content)
    Column(
        modifier = modifier
            .widthIn(max = SkeletonMaxWidth)
            .fillMaxWidth()
            .pointerHoverIcon(Cursors.Wait)
            .clearAndSetSemantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
            },
    ) { content(pulse) }
}

@Composable
private fun SkeletonRow(index: Int, lines: Int, pulse: SkeletonPulse) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .graphicsLayer { alpha = pulse.alpha(index) },
    ) {
        SkeletonBlock(Modifier.size(40.dp), CircleShape)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
            SkeletonLine(fraction = 0.4f)
            if (lines > 2) SkeletonLine(fraction = 1f)
            SkeletonLine(fraction = 0.7f)
        }
    }
}

@Composable
private fun SkeletonLine(fraction: Float, height: Dp = 14.dp) {
    SkeletonBlock(Modifier.fillMaxWidth(fraction).height(height), CircleShape)
}

@Composable
private fun SkeletonBlock(modifier: Modifier, shape: Shape) {
    Box(modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest, shape))
}
