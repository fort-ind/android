package com.fortind.zenith.ui.feed

import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.WebAsset
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Print
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.fortind.zenith.R
import com.fortind.zenith.ZenithApplication
import com.fortind.zenith.timeline.NoteFile
import com.fortind.zenith.ui.Cursors
import com.fortind.zenith.ui.hasHardwareKeyboard
import com.fortind.zenith.ui.media.CreateMediaDocument
import com.fortind.zenith.ui.media.NetworkImage
import com.fortind.zenith.ui.media.canPrint
import com.fortind.zenith.ui.media.downloadToDocument
import com.fortind.zenith.ui.media.dragShadowSource
import com.fortind.zenith.ui.media.loadBitmap
import com.fortind.zenith.ui.media.mediaDragSource
import com.fortind.zenith.ui.media.mediaPayload
import com.fortind.zenith.ui.media.printBitmap
import com.fortind.zenith.ui.media.rememberTouchDragStarter
import com.fortind.zenith.ui.media.rememberWindowFullscreenState
import com.fortind.zenith.ui.media.saveTargetFor
import com.fortind.zenith.ui.motion.MediaKey
import com.fortind.zenith.ui.motion.SharedSpec
import com.fortind.zenith.ui.motion.mediaTarget
import com.fortind.zenith.ui.motion.rememberSharedSpec
import androidx.core.view.WindowCompat
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.launch
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.unit.IntOffset
import com.fortind.zenith.ui.rememberReduceMotion
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import androidx.compose.ui.util.fastAll

private const val MAX_ZOOM = 5f
private const val DOUBLE_TAP_ZOOM = 2.5f
private const val KEY_ZOOM_STEP = 1.25f
private const val WHEEL_ZOOM_STEP = 1.1f
private const val SWIPE_DISMISS_FRACTION = 0.18f
private const val SWIPE_FADE_FRACTION = 0.5f
private const val SWIPE_BACKGROUND_FADE = 0.8f
private val SwipeDismissVelocity = 800.dp

@Composable
fun ImageViewer(
    files: List<NoteFile>,
    initialIndex: Int,
    animate: Boolean,
    heroSource: Any?,
    returnFocus: FocusRequester?,
    visibility: AnimatedVisibilityScope,
    onDismiss: () -> Unit,
    onOpenOriginal: (String) -> Unit,
    onPopOut: ((Int) -> Unit)? = null,
) {
    if (files.isEmpty()) return
    val pagerState = rememberPagerState(initialPage = initialIndex.coerceIn(0, files.lastIndex)) { files.size }
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    val showing = visibility.transition.targetState == EnterExitState.Visible
    val focusManager = LocalFocusManager.current
    val inputMode = LocalInputModeManager.current
    var leaving by remember { mutableStateOf(false) }
    val dismiss = {
        leaving = true
        onDismiss()
        val keyboard = inputMode.inputMode == InputMode.Keyboard
        if (!keyboard || returnFocus?.requestFocus() != true) focusManager.clearFocus(force = true)
    }
    val keyboardMode = inputMode.inputMode == InputMode.Keyboard
    val hardwareKeyboard = hasHardwareKeyboard(LocalConfiguration.current)
    LaunchedEffect(keyboardMode, hardwareKeyboard, showing) { if ((keyboardMode || hardwareKeyboard) && showing) focusRequester.requestFocus() }
    DarkSystemBars()
    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = showing,
        onBackCompleted = dismiss,
    )
    val current = files[pagerState.currentPage.coerceIn(0, files.lastIndex)]
    val zooms = remember(files) { files.associate { it.id to ZoomState() } }
    val context = LocalContext.current
    val reduceMotion = rememberReduceMotion()
    val zoomSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>().takeUnless { reduceMotion }
    val accessibility = remember(context) { context.getSystemService(AccessibilityManager::class.java) }
    var chromeHidden by rememberSaveable { mutableStateOf(false) }
    val pulled by remember(current.id, zooms) { computedStateOf { zooms.getValue(current.id).pull > 0f } }
    val chromeShown = (!chromeHidden || keyboardMode) && !pulled
    val chromeEnter = if (reduceMotion) EnterTransition.None else fadeIn()
    val chromeExit = if (reduceMotion) ExitTransition.None else fadeOut()
    val activity = LocalActivity.current
    val snackbar = remember { SnackbarHostState() }
    val fullscreen = rememberWindowFullscreenState()
    var pendingSaveId by rememberSaveable { mutableStateOf<String?>(null) }
    val savedMessage = stringResource(R.string.viewer_saved)
    val saveFailedMessage = stringResource(R.string.viewer_save_failed)
    val printFailedMessage = stringResource(R.string.viewer_print_failed)
    val saveLauncher = rememberLauncherForActivityResult(CreateMediaDocument()) { target ->
        val file = files.firstOrNull { it.id == pendingSaveId }
        pendingSaveId = null
        if (target != null && file != null) {
            scope.launch {
                val client = (context.applicationContext as ZenithApplication).container.okHttpClient
                val saved = downloadToDocument(context, client, file.url, target)
                snackbar.showSnackbar(if (saved) savedMessage else saveFailedMessage)
            }
        }
    }
    val save = { file: NoteFile ->
        pendingSaveId = file.id
        saveLauncher.launch(saveTargetFor(file))
    }
    val printable = remember { canPrint() }
    val print = { file: NoteFile ->
        scope.launch {
            val bitmap = loadBitmap(context, file.url)
            if (bitmap == null || activity == null) {
                snackbar.showSnackbar(printFailedMessage)
            } else {
                printBitmap(activity, saveTargetFor(file).fileName, bitmap)
            }
        }
        Unit
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                val zoom = zooms.getValue(files[pagerState.currentPage.coerceIn(0, files.lastIndex)].id)
                drawRect(Color.Black, alpha = 1f - SWIPE_BACKGROUND_FADE * zoom.pullFraction())
            }
            .pointerInput(Unit) {}
            .focusProperties { onExit = { if (!leaving) cancelFocusChange() } }
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.key == Key.Back) {
                    if (event.type == KeyEventType.KeyUp && showing) dismiss()
                    return@onPreviewKeyEvent true
                }
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val zoom = zooms[current.id]
                if (event.isCtrlPressed) {
                    return@onPreviewKeyEvent when (event.key) {
                        Key.S -> {
                            save(current)
                            true
                        }
                        Key.P -> {
                            if (printable) print(current)
                            printable
                        }
                        Key.Equals, Key.Plus, Key.NumPadAdd -> {
                            zoom?.zoomBy(scope, KEY_ZOOM_STEP, zoomSpec)
                            true
                        }
                        Key.Minus, Key.NumPadSubtract -> {
                            zoom?.zoomBy(scope, 1f / KEY_ZOOM_STEP, zoomSpec)
                            true
                        }
                        Key.Zero, Key.NumPad0 -> {
                            zoom?.glideTo(scope, 1f, Offset.Zero, zoomSpec)
                            true
                        }
                        else -> false
                    }
                }
                when (event.key) {
                    Key.F -> {
                        if (fullscreen.canToggle) fullscreen.toggle()
                        fullscreen.canToggle
                    }
                    Key.Escape -> {
                        if (fullscreen.active) {
                            fullscreen.exit()
                            return@onPreviewKeyEvent true
                        }
                        dismiss()
                        true
                    }
                    Key.DirectionLeft -> {
                        scope.launch { pagerState.animateScrollToPage((pagerState.currentPage - 1).coerceAtLeast(0)) }
                        true
                    }
                    Key.DirectionRight -> {
                        scope.launch { pagerState.animateScrollToPage((pagerState.currentPage + 1).coerceAtMost(files.lastIndex)) }
                        true
                    }
                    else -> false
                }
            },
    ) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize(), key = { files[it].id }) { page ->
            val file = files[page]
            val heroKey = heroSource?.takeIf { page == pagerState.currentPage }?.let { MediaKey(it, file.id) }
            ZoomableImage(
                file = file,
                zoom = zooms.getValue(file.id),
                animate = animate,
                hero = rememberSharedSpec(heroKey, visibility),
                zoomSpec = zoomSpec,
                onTap = { if (accessibility?.isTouchExplorationEnabled != true) chromeHidden = !chromeHidden },
                onSwipeAway = dismiss,
            )
        }
        if (files.size > 1) {
            AnimatedVisibility(chromeShown, Modifier.align(Alignment.TopCenter), chromeEnter, chromeExit) {
                Text(
                    stringResource(R.string.viewer_counter, pagerState.currentPage + 1, files.size),
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.safeDrawingPadding().padding(top = 20.dp),
                )
            }
        }
        AnimatedVisibility(chromeShown, Modifier.fillMaxWidth(), chromeEnter, chromeExit) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .safeDrawingPadding()
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                ViewerButton(stringResource(R.string.viewer_close), Icons.Default.Close, dismiss)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onPopOut != null) {
                        ViewerButton(stringResource(R.string.viewer_open_in_window), Icons.Default.WebAsset) { onPopOut(pagerState.currentPage) }
                    }
                    ViewerButton(stringResource(R.string.viewer_save), Icons.Default.Download) { save(current) }
                    if (printable) ViewerButton(stringResource(R.string.viewer_print), Icons.Default.Print) { print(current) }
                    if (fullscreen.canToggle) {
                        ViewerButton(
                            stringResource(if (fullscreen.active) R.string.viewer_exit_fullscreen else R.string.viewer_fullscreen),
                            if (fullscreen.active) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                            fullscreen::toggle,
                        )
                    }
                    ViewerButton(stringResource(R.string.viewer_open_original), Icons.AutoMirrored.Filled.OpenInNew) {
                        onOpenOriginal(current.url)
                    }
                }
            }
        }
        current.altText?.let { alt ->
            AnimatedVisibility(chromeShown, Modifier.align(Alignment.BottomCenter), chromeEnter, chromeExit) {
                Surface(
                    color = Color.Black.copy(alpha = 0.7f),
                    contentColor = Color.White,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier
                        .safeDrawingPadding()
                        .padding(16.dp)
                        .widthIn(max = 640.dp),
                ) {
                    Text(alt, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
                }
            }
        }
        SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 72.dp))
    }
}

@Composable
private fun DarkSystemBars() {
    val window = LocalActivity.current?.window ?: return
    val view = LocalView.current
    DisposableEffect(window, view) {
        val controller = WindowCompat.getInsetsController(window, view)
        val lightStatus = controller.isAppearanceLightStatusBars
        val lightNavigation = controller.isAppearanceLightNavigationBars
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
        onDispose {
            controller.isAppearanceLightStatusBars = lightStatus
            controller.isAppearanceLightNavigationBars = lightNavigation
        }
    }
}

@Composable
private fun ViewerButton(label: String, icon: ImageVector, onClick: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.extraLarge, color = Color.Black.copy(alpha = 0.5f), contentColor = Color.White) {
        TooltipIconButton(label = label, icon = icon, onClick = onClick, tint = Color.White)
    }
}

@Stable
private class ZoomState {
    var scale by mutableFloatStateOf(1f)
    var offset by mutableStateOf(Offset.Zero)
    var size by mutableStateOf(IntSize.Zero)
    var pull by mutableFloatStateOf(0f)
    var goalScale = 1f
        private set
    private var goalOffset = Offset.Zero
    private var motion: Job? = null

    fun clamp(value: Offset, zoom: Float): Offset {
        val maxX = (size.width * (zoom - 1f) / 2f).coerceAtLeast(0f)
        val maxY = (size.height * (zoom - 1f) / 2f).coerceAtLeast(0f)
        return Offset(value.x.coerceIn(-maxX, maxX), value.y.coerceIn(-maxY, maxY))
    }

    fun pullFraction(): Float = if (size.height == 0) 0f else (pull / (size.height * SWIPE_FADE_FRACTION)).coerceIn(0f, 1f)

    fun jumpTo(next: Float, at: Offset) {
        motion?.cancel()
        goalScale = next
        goalOffset = at
        scale = next
        offset = at
    }

    fun glideTo(scope: CoroutineScope, next: Float, at: Offset, spec: AnimationSpec<Float>?) {
        if (spec == null) {
            jumpTo(next, at)
            return
        }
        motion?.cancel()
        goalScale = next
        goalOffset = at
        val fromScale = scale
        val fromOffset = offset
        motion = scope.launch {
            animate(0f, 1f, animationSpec = spec) { fraction, _ ->
                scale = fromScale + (next - fromScale) * fraction
                offset = fromOffset + (at - fromOffset) * fraction
            }
        }
    }

    fun zoomBy(scope: CoroutineScope, factor: Float, spec: AnimationSpec<Float>?) {
        val next = (goalScale * factor).coerceIn(1f, MAX_ZOOM)
        glideTo(scope, next, clamp(goalOffset * (next / goalScale), next), spec)
    }
}

@Composable
private fun ZoomableImage(
    file: NoteFile,
    zoom: ZoomState,
    animate: Boolean,
    hero: SharedSpec?,
    zoomSpec: AnimationSpec<Float>?,
    onTap: () -> Unit,
    onSwipeAway: () -> Unit,
) {
    val context = LocalContext.current
    val touchDrag = rememberTouchDragStarter()
    val scope = rememberCoroutineScope()
    val currentSpec by rememberUpdatedState(zoomSpec)
    val currentTap by rememberUpdatedState(onTap)
    val currentSwipeAway by rememberUpdatedState(onSwipeAway)
    var pressed by remember { mutableStateOf(false) }
    val transformState = rememberTransformableState { centroid, zoomChange, panChange, _ ->
        val next = (zoom.scale * zoomChange).coerceIn(1f, MAX_ZOOM)
        val applied = next / zoom.scale
        val fromCenter = centroid - Offset(zoom.size.width / 2f, zoom.size.height / 2f)
        zoom.jumpTo(next, zoom.clamp((zoom.offset - fromCenter) * applied + fromCenter + panChange, next))
    }
    val zoomed by remember(zoom) { computedStateOf { zoom.scale > 1f } }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { zoom.size = it }
            .pointerHoverIcon(
                when {
                    zoomed && pressed -> Cursors.Grabbing
                    zoomed -> Cursors.Grab
                    else -> Cursors.ZoomIn
                },
            )
            .mediaDragSource(context, file, enabled = !zoomed)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { currentTap() },
                    onDoubleTap = { tap ->
                        if (zoom.goalScale > 1f) {
                            zoom.glideTo(scope, 1f, Offset.Zero, currentSpec)
                        } else {
                            val towardsTap = (Offset(zoom.size.width / 2f, zoom.size.height / 2f) - tap) * (DOUBLE_TAP_ZOOM - 1f)
                            zoom.glideTo(scope, DOUBLE_TAP_ZOOM, zoom.clamp(towardsTap, DOUBLE_TAP_ZOOM), currentSpec)
                        }
                    },
                    onLongPress = { if (zoom.scale <= 1f) touchDrag.start(mediaPayload(context, file)) },
                )
            }
            .pointerInput(zoom) {
                val flingVelocity = SwipeDismissVelocity.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (down.type != PointerType.Touch || zoom.scale > 1f) return@awaitEachGesture
                    var overSlop = 0f
                    val start = awaitVerticalTouchSlopOrCancellation(down.id) { change, over ->
                        val oneFinger = currentEvent.changes.fastAll { it.id == change.id || !it.pressed }
                        if (over > 0f && oneFinger) {
                            change.consume()
                            overSlop = over
                        }
                    } ?: return@awaitEachGesture
                    val velocity = VelocityTracker()
                    zoom.pull = overSlop
                    val lifted = verticalDrag(start.id) { change ->
                        velocity.addPointerInputChange(change)
                        zoom.pull = (zoom.pull + change.positionChange().y).coerceAtLeast(0f)
                        change.consume()
                    }
                    val farEnough = zoom.pull > size.height * SWIPE_DISMISS_FRACTION
                    if (lifted && (farEnough || velocity.calculateVelocity().y > flingVelocity)) {
                        currentSwipeAway()
                    } else {
                        val spec = currentSpec
                        if (spec == null) {
                            zoom.pull = 0f
                        } else {
                            scope.launch { animate(zoom.pull, 0f, animationSpec = spec) { value, _ -> zoom.pull = value } }
                        }
                    }
                }
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        when (event.type) {
                            PointerEventType.Press -> pressed = true
                            PointerEventType.Release -> pressed = false
                        }
                        if (event.type == PointerEventType.Scroll && event.keyboardModifiers.isCtrlPressed) {
                            val delta = event.changes.first().scrollDelta.y
                            zoom.zoomBy(scope, if (delta < 0) WHEEL_ZOOM_STEP else 1f / WHEEL_ZOOM_STEP, spec = null)
                            event.changes.forEach { it.consume() }
                        }
                    }
                }
            }
            .transformable(state = transformState, canPan = { zoom.scale > 1f }),
        contentAlignment = Alignment.Center,
    ) {
        val ratio = file.aspectRatio
        NetworkImage(
            url = file.url,
            contentDescription = file.altText,
            animate = animate,
            contentScale = if (ratio != null) ContentScale.Crop else ContentScale.Fit,
            placeholderUrl = file.thumbnailUrl ?: file.url,
            modifier = Modifier
                .then(if (ratio != null) Modifier.aspectRatio(ratio) else Modifier.fillMaxSize())
                .offset { IntOffset(0, zoom.pull.roundToInt()) }
                .mediaTarget(hero)
                .dragShadowSource(touchDrag)
                .graphicsLayer {
                    scaleX = zoom.scale
                    scaleY = zoom.scale
                    translationX = zoom.offset.x
                    translationY = zoom.offset.y
                },
        )
    }
}
