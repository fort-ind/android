package com.fortind.zenith

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fortind.zenith.auth.SessionState
import com.fortind.zenith.auth.TokenRejectedException
import com.fortind.zenith.net.MissingPermissionException
import com.fortind.zenith.timeline.MediaKind
import com.fortind.zenith.timeline.NoteFile
import com.fortind.zenith.ui.feed.ImageViewer
import com.fortind.zenith.ui.rememberAnimateMedia
import com.fortind.zenith.ui.rememberReduceMotion
import com.fortind.zenith.ui.theme.SettingsTheme
import com.fortind.zenith.ui.theme.applySystemBarStyle
import com.fortind.zenith.window.AppWindows
import java.io.IOException
import kotlinx.coroutines.launch

class MediaWindowActivity : ComponentActivity() {
    private val container get() = (application as ZenithApplication).container

    private var shownIndex by mutableIntStateOf(0)
    private var openCount by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val noteId = AppWindows.mediaNoteId(intent.data) ?: run {
            finish()
            return
        }
        shownIndex = savedInstanceState?.getInt(AppWindows.EXTRA_MEDIA_INDEX)
            ?: intent.getIntExtra(AppWindows.EXTRA_MEDIA_INDEX, 0)
        AppWindows.setWindowLabel(this, getString(R.string.media_window_title))
        setContent {
            SettingsTheme(onDarkTheme = { applySystemBarStyle(it) }) {
                MediaWindowRoot(noteId)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (AppWindows.mediaNoteId(intent.data) != null) {
            shownIndex = intent.getIntExtra(AppWindows.EXTRA_MEDIA_INDEX, shownIndex)
            openCount++
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(AppWindows.EXTRA_MEDIA_INDEX, shownIndex)
    }

    override fun onStart() {
        super.onStart()
        container.foregroundTracker.windowStarted()
    }

    override fun onStop() {
        super.onStop()
        if (container.foregroundTracker.windowStopped()) {
            container.scope.launch { container.notificationSyncer.acknowledgeSeen() }
        }
    }

    @Composable
    private fun MediaWindowRoot(noteId: String) {
        val session by container.sessionService.state.collectAsStateWithLifecycle()
        var attempt by remember { mutableIntStateOf(0) }
        var images by remember { mutableStateOf<List<NoteFile>?>(null) }
        var failed by remember { mutableStateOf(false) }
        val restoring = session == SessionState.Restoring
        LaunchedEffect(restoring, attempt) {
            if (restoring) return@LaunchedEffect
            failed = false
            val loaded = loadImages(noteId)
            images = loaded
            failed = loaded.isNullOrEmpty()
        }
        val reduceMotion = rememberReduceMotion()
        val animate = rememberAnimateMedia(reduceMotion)
        val uriHandler = LocalUriHandler.current
        Box(modifier = Modifier.fillMaxSize().background(Color.Black).windowInsetsPadding(WindowInsets.captionBar)) {
            val files = images
            when {
                failed -> LoadFailed(onRetry = { attempt++ }, onClose = ::finish)
                files == null -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                else -> key(openCount) {
                    AnimatedVisibility(visible = true) {
                        ImageViewer(
                            files = files,
                            initialIndex = shownIndex,
                            animate = animate,
                            heroSource = null,
                            returnFocus = null,
                            visibility = this,
                            onDismiss = ::finish,
                            onOpenOriginal = uriHandler::openUri,
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun LoadFailed(onRetry: () -> Unit, onClose: () -> Unit) {
        Column(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.media_window_load_failed), style = MaterialTheme.typography.bodyLarge, color = Color.White)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onClose) { Text(stringResource(R.string.media_window_close)) }
                TextButton(onClick = onRetry) { Text(stringResource(R.string.feed_retry)) }
            }
        }
    }

    private suspend fun loadImages(noteId: String): List<NoteFile>? = try {
        container.notesApi.show(container.sessionService.token(), noteId).files.filter { it.kind == MediaKind.Image }
    } catch (_: TokenRejectedException) {
        null
    } catch (_: MissingPermissionException) {
        null
    } catch (_: IOException) {
        null
    }
}
