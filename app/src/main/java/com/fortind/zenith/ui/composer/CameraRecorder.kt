package com.fortind.zenith.ui.composer

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.camera.core.SurfaceRequest
import androidx.camera.video.ExperimentalPersistentRecording
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fortind.zenith.media.LocalMedia
import com.fortind.zenith.media.VideoOptions
import com.fortind.zenith.media.VideoSupport
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

internal class VideoSetup(val options: VideoOptions, val support: VideoSupport)

internal class CameraView(val zoomRatio: Float, val torchOn: Boolean)

internal sealed interface RecordingResult {
    class Saved(val file: File) : RecordingResult {
        fun toMedia() = LocalMedia(Uri.fromFile(file).toString(), file.name, "video/mp4", file.length())
    }

    data object Failed : RecordingResult
}

internal fun recordingKeepsFile(error: Int): Boolean = when (error) {
    VideoRecordEvent.Finalize.ERROR_NONE,
    VideoRecordEvent.Finalize.ERROR_FILE_SIZE_LIMIT_REACHED,
    VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED,
    VideoRecordEvent.Finalize.ERROR_INSUFFICIENT_STORAGE,
    VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE,
    VideoRecordEvent.Finalize.ERROR_RECORDING_GARBAGE_COLLECTED,
    -> true
    else -> false
}

internal class CameraRecorder : ViewModel() {

    private class Take(val file: File, val setup: VideoSetup) {
        var ending = false
        var discarded = false
    }

    var recording: Recording? by mutableStateOf(null)
        private set

    var recordedMillis: Long by mutableLongStateOf(0L)
        private set

    var paused: Boolean by mutableStateOf(false)
        private set

    private val _results = Channel<RecordingResult>(Channel.BUFFERED)
    val results: Flow<RecordingResult> = _results.receiveAsFlow()

    private var useCases: CameraUseCases? = null
    private var take: Take? = null
    private var view: CameraView? = null
    private var abandoned: Job? = null

    private val continuing: Take? get() = take?.takeUnless { it.ending }

    val continuingSetup: VideoSetup? get() = continuing?.setup

    val continuingView: CameraView? get() = view?.takeIf { continuing != null }

    fun attach(onSurfaceRequest: (SurfaceRequest) -> Unit): CameraUseCases {
        abandoned?.cancel()
        val attached = useCases?.takeIf { continuing != null } ?: CameraUseCases().also { useCases = it }
        attached.preview.setSurfaceProvider(onSurfaceRequest)
        return attached
    }

    @OptIn(ExperimentalPersistentRecording::class)
    fun start(context: Context, capture: VideoCapture<Recorder>, setup: VideoSetup, sizeLimitBytes: Long, withAudio: Boolean, muted: Boolean) {
        if (take != null) return
        val app = context.applicationContext
        val next = Take(captureFile(app, "VID", "mp4"), setup)
        val options = FileOutputOptions.Builder(next.file).setFileSizeLimit(sizeLimitBytes).build()
        var pending = capture.output.prepareRecording(app, options).asPersistentRecording()
        if (withAudio) {
            pending = try {
                pending.withAudioEnabled(muted)
            } catch (_: SecurityException) {
                pending
            }
        }
        recordedMillis = 0L
        paused = false
        view = null
        take = next
        recording = pending.start(ContextCompat.getMainExecutor(app)) { event -> onEvent(event, next) }
    }

    fun stop() {
        take?.ending = true
        recording?.stop()
    }

    fun togglePause() {
        if (paused) recording?.resume() else recording?.pause()
    }

    fun mute(muted: Boolean) {
        try {
            recording?.mute(muted)
        } catch (_: IllegalStateException) {
        }
    }

    fun keepView(zoomRatio: Float, torchOn: Boolean) {
        view = CameraView(zoomRatio, torchOn)
    }

    fun detach(recreating: Boolean) {
        useCases?.preview?.setSurfaceProvider(null)
        if (!recreating) {
            discard()
            return
        }
        if (continuing == null) return
        abandoned = viewModelScope.launch {
            delay(REATTACH_MILLIS)
            stop()
        }
    }

    private fun discard() {
        abandoned?.cancel()
        take?.discarded = true
        stop()
        release()
        while (true) {
            val unclaimed = _results.tryReceive().getOrNull() ?: break
            if (unclaimed is RecordingResult.Saved) unclaimed.file.delete()
        }
    }

    private fun release() {
        take = null
        recording = null
        paused = false
    }

    override fun onCleared() = discard()

    private fun onEvent(event: VideoRecordEvent, from: Take) {
        if (from.discarded) {
            if (event is VideoRecordEvent.Finalize) from.file.delete()
            return
        }
        when (event) {
            is VideoRecordEvent.Status -> recordedMillis = event.recordingStats.recordedDurationNanos / NANOS_PER_MILLI
            is VideoRecordEvent.Pause -> paused = true
            is VideoRecordEvent.Resume -> paused = false
            is VideoRecordEvent.Finalize -> {
                release()
                val kept = recordingKeepsFile(event.error) && from.file.length() > 0L
                if (!kept) from.file.delete()
                _results.trySend(if (kept) RecordingResult.Saved(from.file) else RecordingResult.Failed)
            }
            else -> Unit
        }
    }

    companion object {
        private const val NANOS_PER_MILLI = 1_000_000L
        private const val REATTACH_MILLIS = 5_000L

        val Factory = viewModelFactory { initializer { CameraRecorder() } }
    }
}
