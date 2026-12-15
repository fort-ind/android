package com.fortind.zenith.timeline

import com.fortind.zenith.auth.BlobCipher
import com.fortind.zenith.auth.UnreadableBlobException
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException

interface SavedTimelineStore {
    suspend fun read(accountId: String): SavedTimeline?

    suspend fun write(accountId: String, raw: String, kept: List<String>, softMuted: Map<String, List<String>>)

    suspend fun clear()
}

class EncryptedSavedTimelineStore(
    private val file: () -> File,
    private val cipher: BlobCipher,
    private val clock: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val maxAgeMs: Long = MAX_AGE_MS,
) : SavedTimelineStore {
    private val lock = Mutex()

    override suspend fun read(accountId: String): SavedTimeline? = withContext(io) {
        val text = lock.withLock { readText() } ?: return@withContext null
        val saved = try {
            decodeSavedTimeline(text, accountId, clock(), maxAgeMs)
        } catch (_: JSONException) {
            null
        }
        if (saved == null) lock.withLock { delete() }
        saved
    }

    override suspend fun write(accountId: String, raw: String, kept: List<String>, softMuted: Map<String, List<String>>) =
        withContext(NonCancellable + io) {
            val sealed = try {
                cipher.seal(gzip(encodeSavedTimeline(accountId, clock(), raw, kept, softMuted).toByteArray(Charsets.UTF_8)))
            } catch (_: IOException) {
                return@withContext
            }
            lock.withLock {
                try {
                    val target = file()
                    target.parentFile?.mkdirs()
                    val temp = File(target.path + TEMP_SUFFIX)
                    temp.writeBytes(sealed)
                    if (!temp.renameTo(target)) temp.delete()
                } catch (_: IOException) {
                    Unit
                }
            }
        }

    override suspend fun clear() = withContext(NonCancellable + io) {
        lock.withLock { delete() }
    }

    private fun readText(): String? {
        val target = file()
        if (!target.exists()) return null
        return try {
            gunzip(cipher.open(target.readBytes())).toString(Charsets.UTF_8)
        } catch (_: UnreadableBlobException) {
            delete()
            null
        } catch (_: ZipException) {
            delete()
            null
        } catch (_: IOException) {
            null
        }
    }

    private fun delete() {
        val target = file()
        target.delete()
        File(target.path + TEMP_SUFFIX).delete()
    }

    private fun gzip(bytes: ByteArray): ByteArray {
        val output = ByteArrayOutputStream(bytes.size / COMPRESSION_GUESS)
        GZIPOutputStream(output).use { it.write(bytes) }
        return output.toByteArray()
    }

    private fun gunzip(bytes: ByteArray): ByteArray = GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }

    companion object {
        const val MAX_AGE_MS = 7L * 24 * 60 * 60 * 1_000
        const val KEY_ALIAS = "fort_saved_timeline_key"
        const val FILE_NAME = "saved-home-timeline"
        private const val TEMP_SUFFIX = ".tmp"
        private const val COMPRESSION_GUESS = 4
    }
}
