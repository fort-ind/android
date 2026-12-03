package com.fortind.zenith.ui.motion

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.math.sign

val PageSlideDistance = 30.dp
const val PAGE_MOTION_MS = 300

private const val FADE_OUT_MS = 90
private const val FADE_IN_MS = PAGE_MOTION_MS - FADE_OUT_MS
private const val PREVIEW_FADE_OUT_MS = 105
private const val PREVIEW_SCALE = 0.9f
private const val ARRIVAL_FADE_FRACTION = 0.7f

private fun <T> slideSpec() = tween<T>(PAGE_MOTION_MS, easing = FastOutSlowInEasing)

private fun <S> AnimatedContentTransitionScope<S>.sharedAxis(direction: SlideDirection, distance: Int): ContentTransform {
    val short: (Int) -> Int = { full -> full.sign * distance }
    val enter = slideIntoContainer(direction, slideSpec(), short) + fadeIn(tween(FADE_IN_MS, delayMillis = FADE_OUT_MS))
    val exit = slideOutOfContainer(direction, slideSpec(), short) + fadeOut(tween(FADE_OUT_MS))
    return enter togetherWith exit
}

fun <S> AnimatedContentTransitionScope<S>.pageForward(distance: Int): ContentTransform = sharedAxis(SlideDirection.Start, distance)

fun <S> AnimatedContentTransitionScope<S>.pageBack(distance: Int): ContentTransform = sharedAxis(SlideDirection.End, distance)

fun pageBackPreview(): ContentTransform {
    val enter = fadeIn(tween(PAGE_MOTION_MS - PREVIEW_FADE_OUT_MS, delayMillis = PREVIEW_FADE_OUT_MS))
    val exit = scaleOut(tween(PAGE_MOTION_MS), targetScale = PREVIEW_SCALE) + fadeOut(tween(PREVIEW_FADE_OUT_MS))
    return enter togetherWith exit
}

fun fadeThrough(): ContentTransform =
    fadeIn(tween(FADE_IN_MS, delayMillis = FADE_OUT_MS)) togetherWith fadeOut(tween(FADE_OUT_MS))

fun Modifier.pageArrival(progress: () -> Float, startOffset: Float): Modifier = graphicsLayer {
    val fraction = progress()
    alpha = (fraction / ARRIVAL_FADE_FRACTION).coerceIn(0f, 1f)
    translationX = (1f - fraction) * startOffset
}
