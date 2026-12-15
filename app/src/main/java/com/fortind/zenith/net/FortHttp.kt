package com.fortind.zenith.net

import android.os.Trace
import com.fortind.zenith.auth.FortInstance
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

class FortHttp(
    private val host: String = FortInstance.HOST,
    private val rateLimits: RateLimitGate = RateLimitGate(),
) {
    @Volatile
    var onPermissionDenied: (() -> Unit)? = null

    suspend fun postJson(path: String, body: JSONObject): JSONObject = send(path, path, body.toString(), ::parseObject)

    suspend fun postJsonArray(path: String, body: JSONObject): JSONArray = send(path, path, body.toString(), ::parseArray)

    suspend fun postJsonArrayText(path: String, body: JSONObject): Pair<JSONArray, String> =
        send(path, path, body.toString()) { text -> parseArray(text) to text }

    suspend fun postDiscardingResponse(path: String, body: JSONObject) {
        send(path, path, body.toString()) { }
    }

    suspend fun getJson(path: String, query: List<Pair<String, String>>): JSONObject {
        val queryString = query.joinToString("&") { (key, value) -> "$key=${URLEncoder.encode(value, "UTF-8")}" }
        return send(path, "$path?$queryString", body = null, ::parseObject)
    }

    private suspend fun <T> send(path: String, target: String, body: String?, read: (String) -> T): T =
        withContext(NonCancellable + Dispatchers.IO) {
            if (rateLimits.isHeld(path)) throw HttpStatusException(HTTP_TOO_MANY_REQUESTS, ApiErrorCodes.RATE_LIMIT_EXCEEDED)
            read(tracedRequest(path, target, body))
        }

    private fun tracedRequest(path: String, target: String, body: String?): String {
        try {
            Trace.beginSection(traceLabel(path))
            return request(path, target, body)
        } finally {
            Trace.endSection()
        }
    }

    private fun request(path: String, target: String, body: String?): String {
        val connection = URL("https://$host$target").openConnection() as HttpURLConnection
        return try {
            val timeout = timeoutFor(path)
            connection.instanceFollowRedirects = false
            connection.requestMethod = if (body == null) "GET" else "POST"
            connection.connectTimeout = timeout
            connection.readTimeout = timeout
            connection.setRequestProperty("Accept", "application/json")
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toByteArray()) }
            }

            val code = connection.responseCode
            if (code !in 200..299) {
                val apiCode = parseApiErrorCode(readErrorBody(connection))
                if (code == HTTP_TOO_MANY_REQUESTS) {
                    rateLimits.hold(path, connection.getHeaderField("Retry-After"), connection.getHeaderField("X-RateLimit-Clear"))
                }
                if (code == HttpURLConnection.HTTP_FORBIDDEN && apiCode == ApiErrorCodes.PERMISSION_DENIED) onPermissionDenied?.invoke()
                throw HttpStatusException(code, apiCode)
            }
            if (code == HttpURLConnection.HTTP_NO_CONTENT) "" else connection.inputStream.use(::readCapped)
        } finally {
            connection.disconnect()
        }
    }

    private fun traceLabel(path: String): String = (TRACE_PREFIX + path).take(MAX_TRACE_LABEL)

    private fun parseObject(text: String): JSONObject = try {
        JSONObject(text)
    } catch (e: JSONException) {
        throw IOException("Malformed response", e)
    }

    private fun parseArray(text: String): JSONArray = try {
        JSONArray(text)
    } catch (e: JSONException) {
        throw IOException("Malformed response", e)
    }

    private fun readErrorBody(connection: HttpURLConnection): String? = try {
        connection.errorStream?.bufferedReader()?.use { reader ->
            val buffer = CharArray(MAX_ERROR_BODY_CHARS)
            var filled = 0
            while (filled < buffer.size) {
                val read = reader.read(buffer, filled, buffer.size - filled)
                if (read < 0) break
                filled += read
            }
            if (filled == 0) null else String(buffer, 0, filled)
        }
    } catch (_: IOException) {
        null
    }

    private fun readCapped(input: InputStream): String {
        val output = ByteArrayOutputStream(READ_BUFFER_BYTES)
        val buffer = ByteArray(READ_BUFFER_BYTES)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (output.size() + read > MAX_RESPONSE_BYTES) throw IOException("Response too large")
            output.write(buffer, 0, read)
        }
        return output.toString(Charsets.UTF_8.name())
    }

    private fun timeoutFor(path: String): Int =
        if (path == PATH_ME || path.startsWith(PATH_MIAUTH)) SESSION_TIMEOUT_MS else TIMEOUT_MS

    private companion object {
        const val TIMEOUT_MS = 20_000
        const val SESSION_TIMEOUT_MS = 30_000
        const val PATH_ME = "/api/i"
        const val PATH_MIAUTH = "/api/miauth/"
        const val MAX_ERROR_BODY_CHARS = 4_096
        const val MAX_RESPONSE_BYTES = 16 * 1024 * 1024
        const val READ_BUFFER_BYTES = 16 * 1024
        const val TRACE_PREFIX = "fort.http "
        const val MAX_TRACE_LABEL = 127
    }
}
