package com.fortind.zenith.ui.nav

import androidx.compose.animation.core.animate
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.Flow

val LocalTabReselects = staticCompositionLocalOf<Flow<AppDestination>?> { null }

@Composable
fun OnTabReselected(destination: AppDestination, enabled: Boolean = true, action: suspend () -> Unit) {
    val reselects = LocalTabReselects.current ?: return
    val current by rememberUpdatedState(action)
    if (!enabled) return
    LaunchedEffect(reselects, destination) {
        reselects.collect { if (it == destination) current() }
    }
}

suspend fun LazyListState.scrollToTop(animate: Boolean) {
    if (animate) animateScrollToItem(0) else scrollToItem(0)
}

suspend fun LazyGridState.scrollToTop(animate: Boolean) {
    if (animate) animateScrollToItem(0) else scrollToItem(0)
}

suspend fun ScrollState.scrollToTop(animate: Boolean) {
    if (animate) animateScrollTo(0) else scrollTo(0)
}

@OptIn(ExperimentalMaterial3Api::class)
suspend fun TopAppBarState.expand(animate: Boolean) {
    contentOffset = 0f
    if (animate) animate(heightOffset, 0f) { value, _ -> heightOffset = value } else heightOffset = 0f
}
