package com.fortind.zenith.ui.feed

import com.fortind.zenith.timeline.NoteFile
import com.fortind.zenith.timeline.testNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FirstViewableMediaTest {
    private fun file(id: String, type: String, sensitive: Boolean = false) =
        NoteFile(id, id, type, "https://files.example/$id", null, null, sensitive, null, null, null)

    private fun opened(vararg files: NoteFile) = firstViewableMedia(testNote("n1").copy(files = files.toList()))

    @Test
    fun aPictureIsCountedAmongPicturesOnly() {
        assertEquals(
            MediaToOpen.Picture(1),
            opened(file("a", "audio/mpeg"), file("p1", "image/png", sensitive = true), file("p2", "image/png"), file("v", "video/mp4")),
        )
    }

    @Test
    fun aVideoPlaysInPlaceAloneAndFullScreenInAGrid() {
        val video = file("v", "video/mp4")

        assertEquals(MediaToOpen.Video(video, fullscreen = false), opened(video, file("a", "audio/mpeg")))
        assertEquals(MediaToOpen.Video(video, fullscreen = true), opened(video, file("p", "image/png")))
    }

    @Test
    fun hiddenAndOtherFilesAreSkipped() {
        assertNull(opened(file("p", "image/png", sensitive = true), file("a", "audio/mpeg"), file("z", "application/zip")))
    }
}
