package com.fortind.zenith.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.fortind.zenith.R

private const val PULSE_MS = 800
private const val PULSE_STAGGER_MS = 120
private const val PULSE_LOW = 0.4f

private val SkeletonMaxWidth = 640.dp

@Composable
fun SkeletonPosts(rows: Int, modifier: Modifier = Modifier) {
    SkeletonColumn(modifier) { reduceMotion ->
        repeat(rows) { index -> SkeletonRow(index, lines = 3, reduceMotion) }
    }
}

@Composable
fun SkeletonNotifications(rows: Int, modifier: Modifier = Modifier) {
    SkeletonColumn(modifier) { reduceMotion ->
        repeat(rows) { index -> SkeletonRow(index, lines = 2, reduceMotion) }
    }
}

@Composable
fun SkeletonProfile(modifier: Modifier = Modifier) {
    SkeletonColumn(modifier) { reduceMotion ->
        val pulse = rememberPulse(0, reduceMotion)
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(16.dp).graphicsLayer { alpha = pulse() },
        ) {
            SkeletonBlock(Modifier.fillMaxWidth().height(140.dp), MaterialTheme.shapes.extraLarge)
            SkeletonBlock(Modifier.size(80.dp), CircleShape)
            SkeletonLine(fraction = 0.5f, height = 24.dp)
            SkeletonLine(fraction = 0.35f)
        }
        repeat(2) { index -> SkeletonRow(index + 1, lines = 3, reduceMotion) }
    }
}

@Composable
private fun SkeletonColumn(modifier: Modifier, content: @Composable ColumnScope.(reduceMotion: Boolean) -> Unit) {
    val reduceMotion = rememberReduceMotion()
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
    ) { content(reduceMotion) }
}

@Composable
private fun SkeletonRow(index: Int, lines: Int, reduceMotion: Boolean) {
    val pulse = rememberPulse(index, reduceMotion)
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .graphicsLayer { alpha = pulse() },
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
    Box(modifier = modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest))
}

@Composable
private fun rememberPulse(index: Int, reduceMotion: Boolean): () -> Float {
    if (reduceMotion) return { 1f }
    val alpha = rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = 1f,
        targetValue = PULSE_LOW,
        animationSpec = infiniteRepeatable(tween(PULSE_MS), RepeatMode.Reverse, StartOffset(index * PULSE_STAGGER_MS)),
        label = "skeletonAlpha",
    )
    return { alpha.value }
}
