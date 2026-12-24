package com.example.ai

import android.graphics.Bitmap
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

internal class RestHttpException(val statusCode: Int, val detail: String) : Exception(detail)

/**
 * Shared HTTP/2 + Keep-Alive + Gzip REST helper for Gemini custom-key requests.
 *
 * IMPORTANT: Intentionally does NOT call `conn.disconnect()` after reading a normal response so
 * Android's underlying connection pool (com.android.okhttp) keeps the TLS socket warm between requests,
 * saving ~150-350ms of TCP+TLS handshake overhead on follow-up parses.
 */
internal object AiRestTransport {

    private fun readResponseText(stream: InputStream?, contentEncoding: String?): String {
        if (stream == null) return ""
        val wrapped = if (contentEncoding?.contains("gzip", ignoreCase = true) == true) {
            GZIPInputStream(stream)
        } else {
            stream
        }
        return wrapped.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    suspend fun postGenerateContent(
        apiKey: String,
        modelName: String,
        thinkingLevel: String?,
        temperature: Double,
        systemText: String,
        promptText: String,
        bitmap: Bitmap?,
        restSchema: JSONObject,
        timeoutMs: Int
    ): String = withContext(Dispatchers.IO) {
        val endpoint = URL("https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent")
        val conn = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = timeoutMs.coerceAtLeast(5_000)
            readTimeout = timeoutMs.coerceAtLeast(5_000)
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept-Encoding", "gzip")
            setRequestProperty("x-goog-api-key", apiKey)
        }

        val parts = JSONArray()
        if (bitmap != null) {
            val (uploadBitmap, shouldRecycle) = ImageUtils.scaleBitmapIfNeeded(bitmap)
            val jpegBytes = try {
                ByteArrayOutputStream().use { baos ->
                    uploadBitmap.compress(Bitmap.CompressFormat.JPEG, 82, baos)
                    baos.toByteArray()
                }
            } finally {
                if (shouldRecycle && !uploadBitmap.isRecycled) uploadBitmap.recycle()
            }
            val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
            parts.put(
                JSONObject().put(
                    "inlineData",
                    JSONObject()
                        .put("mimeType", "image/jpeg")
                        .put("data", b64)
                )
            )
        }
        parts.put(JSONObject().put("text", promptText))

        val genCfg = JSONObject().apply {
            put("temperature", temperature)
            put("maxOutputTokens", 4096)
            put("responseMimeType", "application/json")
            put("responseSchema", restSchema)
            if (!thinkingLevel.isNullOrBlank()) {
                put("thinkingConfig", JSONObject().put("thinkingLevel", thinkingLevel))
            }
        }

        val body = JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemText)))
            )
            put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", parts)
                )
            )
            put("generationConfig", genCfg)
        }.toString()

        conn.outputStream.use { os ->
            os.write(body.toByteArray(Charsets.UTF_8))
        }

        val code = conn.responseCode
        val rawResponse = if (code in 200..299) {
            readResponseText(conn.inputStream, conn.contentEncoding)
        } else {
            readResponseText(conn.errorStream, conn.contentEncoding)
        }

        if (code !in 200..299) {
            val errMsg = runCatching {
                JSONObject(rawResponse).optJSONObject("error")?.optString("message").orEmpty()
            }.getOrDefault("")
            throw RestHttpException(code, errMsg.ifBlank { "HTTP $code" })
        }

        val root = JSONObject(rawResponse)
        val candidates = root.optJSONArray("candidates") ?: return@withContext ""
        if (candidates.length() == 0) return@withContext ""
        val respParts = candidates.getJSONObject(0)
            .optJSONObject("content")
            ?.optJSONArray("parts")
            ?: return@withContext ""
        val sb = StringBuilder()
        for (i in 0 until respParts.length()) {
            val p = respParts.getJSONObject(i)
            if (!p.optBoolean("thought", false)) {
                val t = p.optString("text", "")
                if (t.isNotEmpty()) sb.append(t)
            }
        }
        sb.toString()
    }

    suspend fun pingModel(
        apiKey: String,
        modelName: String,
        thinkingLevel: String?,
        timeoutMs: Int = 15_000
    ): String = withContext(Dispatchers.IO) {
        val endpoint = URL("https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent")
        val conn = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept-Encoding", "gzip")
            setRequestProperty("x-goog-api-key", apiKey)
        }

        val genCfg = JSONObject().apply {
            put("maxOutputTokens", 16)
            if (!thinkingLevel.isNullOrBlank()) {
                put("thinkingConfig", JSONObject().put("thinkingLevel", thinkingLevel))
            }
        }

        val body = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", "Reply OK")))
                )
            )
            put("generationConfig", genCfg)
        }.toString()

        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val rawResponse = if (code in 200..299) {
            readResponseText(conn.inputStream, conn.contentEncoding)
        } else {
            readResponseText(conn.errorStream, conn.contentEncoding)
        }

        if (code !in 200..299) {
            val errMsg = runCatching {
                JSONObject(rawResponse).optJSONObject("error")?.optString("message").orEmpty()
            }.getOrDefault("")
            throw RestHttpException(code, errMsg.ifBlank { "HTTP $code" })
        }
        rawResponse
    }
}
