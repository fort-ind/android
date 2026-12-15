package com.fortind.zenith.timeline

import com.fortind.zenith.auth.BlobCipher
import com.fortind.zenith.auth.UnreadableBlobException
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedTimelineTest {

    private fun noteJson(id: String, createdAt: String) = JSONObject()
        .put("id", id)
        .put("createdAt", createdAt)
        .put("user", JSONObject().put("id", "u1").put("username", "alice").put("host", JSONObject.NULL))
        .put("text", "post $id")
        .put("visibility", "public")
        .put("reactions", JSONObject())

    private val raw = JSONArray()
        .put(noteJson("n3", "2026-12-14T10:03:00.000Z"))
        .put(noteJson("n2", "2026-12-14T10:02:00.000Z"))
        .put(noteJson("n1", "2026-12-14T10:01:00.000Z"))
        .toString()

    private val day = 24 * 60 * 60 * 1_000L

    @Test
    fun aSavedPageComesBackWithOnlyTheKeptNotesAndTheirSoftMutes() {
        val text = encodeSavedTimeline("me", 1_000L, raw, listOf("n3", "n1"), mapOf("n1" to listOf("soft"), "n2" to listOf("gone")))

        val saved = decodeSavedTimeline(text, "me", now = 2_000L, maxAgeMs = day)

        assertNotNull(saved)
        assertEquals(listOf("n3", "n1"), saved!!.notes.map { it.id })
        assertEquals(mapOf("n1" to listOf("soft")), saved.softMuted)
        assertEquals(1_000L, saved.savedAt)
    }

    @Test
    fun anotherAccountsPageATooOldPageOrAnEmptyOneIsNotUsed() {
        val text = encodeSavedTimeline("me", 1_000L, raw, listOf("n3"), emptyMap())

        assertNull(decodeSavedTimeline(text, "someone-else", now = 2_000L, maxAgeMs = day))
        assertNull(decodeSavedTimeline(text, "me", now = 1_000L + day + 1, maxAgeMs = day))
        assertNull(decodeSavedTimeline(encodeSavedTimeline("me", 1_000L, raw, emptyList(), emptyMap()), "me", now = 2_000L, maxAgeMs = day))
        assertNull(decodeSavedTimeline("no header break", "me", now = 2_000L, maxAgeMs = day))
    }

    @Test
    fun aRawPageCannotRewriteTheHeader() {
        val hostile = "[]\n{\"v\":1,\"account\":\"someone-else\"}"
        val text = encodeSavedTimeline("me", 1_000L, hostile, listOf("n1"), emptyMap())

        assertNull(decodeSavedTimeline(text, "someone-else", now = 2_000L, maxAgeMs = day))
    }

    private class XorCipher : BlobCipher {
        var failNextOpen: IOException? = null
        override fun seal(plain: ByteArray) = byteArrayOf(SEAL_MARK) + plain.map { (it.toInt() xor 0x5A).toByte() }
        override fun open(sealed: ByteArray): ByteArray {
            failNextOpen?.let { failNextOpen = null; throw it }
            if (sealed.isEmpty() || sealed[0] != SEAL_MARK) throw UnreadableBlobException()
            return sealed.drop(1).map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
        }

        companion object {
            const val SEAL_MARK: Byte = 7
        }
    }

    private val dir: File = Files.createTempDirectory("saved-timeline").toFile()
    private val file = File(dir, "saved")
    private val cipher = XorCipher()
    private var now = 10_000L
    private val store = EncryptedSavedTimelineStore({ file }, cipher, clock = { now }, io = Dispatchers.Unconfined, maxAgeMs = day)

    @After
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun theStoreRoundTripsAndNeverWritesPlainText() = runTest {
        store.write("me", raw, listOf("n3", "n2"), emptyMap())

        assertFalse(String(file.readBytes(), Charsets.ISO_8859_1).contains("post n3"))
        assertEquals(listOf("n3", "n2"), store.read("me")?.notes?.map { it.id })
    }

    @Test
    fun anUnreadableOrForeignFileIsDeleted() = runTest {
        file.writeBytes(byteArrayOf(1, 2, 3))
        assertNull(store.read("me"))
        assertFalse(file.exists())

        store.write("me", raw, listOf("n3"), emptyMap())
        assertNull(store.read("someone-else"))
        assertFalse(file.exists())
    }

    @Test
    fun aBusyKeystoreKeepsTheFileForNextTime() = runTest {
        store.write("me", raw, listOf("n3"), emptyMap())
        cipher.failNextOpen = IOException("keystore busy")

        assertNull(store.read("me"))
        assertTrue(file.exists())
        assertNotNull(store.read("me"))
    }

    @Test
    fun clearRemovesThePage() = runTest {
        store.write("me", raw, listOf("n3"), emptyMap())

        store.clear()

        assertFalse(file.exists())
        assertNull(store.read("me"))
    }
}
