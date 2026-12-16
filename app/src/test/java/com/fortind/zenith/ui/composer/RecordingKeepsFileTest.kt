package com.fortind.zenith.ui.composer

import androidx.camera.video.VideoRecordEvent.Finalize
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingKeepsFileTest {
    @Test
    fun aClipThatEndedEarlyIsKept() {
        val playable = listOf(
            Finalize.ERROR_NONE,
            Finalize.ERROR_FILE_SIZE_LIMIT_REACHED,
            Finalize.ERROR_DURATION_LIMIT_REACHED,
            Finalize.ERROR_INSUFFICIENT_STORAGE,
            Finalize.ERROR_SOURCE_INACTIVE,
            Finalize.ERROR_RECORDING_GARBAGE_COLLECTED,
        )

        assertTrue(playable.all(::recordingKeepsFile))
    }

    @Test
    fun aBrokenClipIsNot() {
        val broken = listOf(
            Finalize.ERROR_UNKNOWN,
            Finalize.ERROR_INVALID_OUTPUT_OPTIONS,
            Finalize.ERROR_ENCODING_FAILED,
            Finalize.ERROR_RECORDER_ERROR,
            Finalize.ERROR_NO_VALID_DATA,
        )

        assertFalse(broken.any(::recordingKeepsFile))
    }
}
