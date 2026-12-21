package com.fortind.zenith.timeline

import com.fortind.zenith.net.parseTimestamp
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NoteVersionTest {

    @Test
    fun versionsKeepTheirTextAndTimes() {
        val array = JSONArray()
            .put(JSONObject().put("text", "second").put("oldDate", "2026-12-02T00:00:00.000Z").put("updatedAt", "2026-12-03T00:00:00.000Z"))
            .put(JSONObject().put("text", JSONObject.NULL).put("oldDate", "2026-12-01T00:00:00.000Z").put("updatedAt", "2026-12-02T00:00:00.000Z"))

        val versions = parseNoteVersions(array)

        assertEquals("second", versions[0].text)
        assertEquals(parseTimestamp("2026-12-02T00:00:00.000Z"), versions[0].writtenAtMillis)
        assertEquals(parseTimestamp("2026-12-03T00:00:00.000Z"), versions[0].replacedAtMillis)
        assertNull(versions[1].text)
    }
}
