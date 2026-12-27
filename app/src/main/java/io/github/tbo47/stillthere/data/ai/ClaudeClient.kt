package io.github.tbo47.stillthere.data.ai

import android.graphics.Bitmap
import android.util.Base64
import androidx.core.graphics.scale
import io.github.tbo47.stillthere.core.ai.ExtractedPoi
import io.github.tbo47.stillthere.core.ai.PoiExtractionPrompt
import io.github.tbo47.stillthere.core.ai.PoiScanJsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.IOException

/** What Anthropic says about an API key; see [ClaudeClient.checkKey]. */
enum class KeyCheck {
    /** The key is accepted. */
    ACCEPTED,

    /** The key is refused, or cannot be a key at all. */
    REFUSED,

    /** No answer, or one that says nothing about the key: no connection, a server error. */
    UNKNOWN,
}

/**
 * Calls Anthropic's Messages API with [MODEL] to extract OpenStreetMap POI fields from a photo.
 */
class ClaudeClient(
    private val http: OkHttpClient,
    private val baseUrl: String = DEFAULT_BASE_URL,
) {
    suspend fun extractFromImage(apiKey: String, bitmap: Bitmap): ExtractedPoi {
        val key = apiKey.trim()
        require(key.isNotEmpty()) { "Claude API key is missing." }
        val jpegBase64 = withContext(Dispatchers.Default) { encodeJpegBase64(bitmap) }
        val bodyJson = buildRequestBody(jpegBase64)
        return executeRequest(key, bodyJson)
    }

    /**
     * Asks Anthropic whether it accepts [apiKey], with a request that costs nothing: the first
     * entry of the list of models. It does not tell whether the account has credit left; only a
     * photo that is sent shows that.
     */
    suspend fun checkKey(apiKey: String): KeyCheck {
        val key = apiKey.trim()
        // Keys are printable ASCII. Anything else was not copied from the console, and could not
        // be sent in a header either.
        if (key.isEmpty() || key.any { it <= ' ' || it > '~' }) return KeyCheck.REFUSED
        return withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("$baseUrl/v1/models?limit=1")
                .header("x-api-key", key)
                .header("anthropic-version", ANTHROPIC_VERSION)
                .get()
                .build()
            try {
                http.newCall(request).execute().use { response ->
                    when {
                        response.isSuccessful -> KeyCheck.ACCEPTED
                        response.code == 401 || response.code == 403 -> KeyCheck.REFUSED
                        else -> KeyCheck.UNKNOWN
                    }
                }
            } catch (_: IOException) {
                KeyCheck.UNKNOWN
            }
        }
    }

    internal suspend fun executeRequest(apiKey: String, bodyJson: String): ExtractedPoi =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("$baseUrl/v1/messages")
                .header("x-api-key", apiKey)
                .header("anthropic-version", ANTHROPIC_VERSION)
                .header("content-type", "application/json")
                .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            http.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw ClaudeApiException(response.code, parseErrorMessage(response.code, raw))
                }
                val text = extractResponseText(raw)
                    ?: throw IOException("Claude returned an empty response.")
                PoiScanJsonParser.parse(text)
                    ?: throw IOException("Could not read structured POI fields from Claude response.")
            }
        }

    internal fun buildRequestBody(jpegBase64: String): String {
        val payload = buildJsonObject {
            put("model", JsonPrimitive(MODEL))
            put("max_tokens", JsonPrimitive(1024))
            put(
                "system",
                JsonPrimitive(
                    "You extract OpenStreetMap POI metadata from storefront signs, doors, and menus. " +
                        PoiExtractionPrompt.JSON_OUTPUT_INSTRUCTION.trim(),
                ),
            )
            put(
                "messages",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("role", JsonPrimitive("user"))
                            put(
                                "content",
                                buildJsonArray {
                                    add(
                                        buildJsonObject {
                                            put("type", JsonPrimitive("image"))
                                            put(
                                                "source",
                                                buildJsonObject {
                                                    put("type", JsonPrimitive("base64"))
                                                    put("media_type", JsonPrimitive("image/jpeg"))
                                                    put("data", JsonPrimitive(jpegBase64))
                                                },
                                            )
                                        },
                                    )
                                    add(
                                        buildJsonObject {
                                            put("type", JsonPrimitive("text"))
                                            put(
                                                "text",
                                                JsonPrimitive(
                                                    PoiExtractionPrompt.IMAGE_PROMPT.trim() + "\n\n" +
                                                        PoiExtractionPrompt.JSON_OUTPUT_INSTRUCTION.trim(),
                                                ),
                                            )
                                        },
                                    )
                                },
                            )
                        },
                    )
                },
            )
        }
        return payload.toString()
    }

    private fun extractResponseText(raw: String): String? {
        val root: JsonObject = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        val content: JsonArray = root["content"]?.jsonArray ?: return null
        return content
            .mapNotNull { block ->
                val obj = runCatching { block.jsonObject }.getOrNull() ?: return@mapNotNull null
                if (obj["type"]?.jsonPrimitive?.content == "text") obj["text"]?.jsonPrimitive?.content else null
            }
            .joinToString("\n")
            .takeIf { it.isNotBlank() }
    }

    private fun parseErrorMessage(code: Int, raw: String): String {
        val apiMessage = runCatching {
            json.parseToJsonElement(raw).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content
        }.getOrNull()
        return when (code) {
            401, 403 -> apiMessage ?: "Claude rejected the API key (HTTP $code)."
            429 -> apiMessage ?: "Claude rate limit reached (HTTP 429)."
            else -> apiMessage ?: "Claude API error (HTTP $code)."
        }
    }

    private fun encodeJpegBase64(bitmap: Bitmap): String {
        val scaled = scaleBitmap(bitmap, MAX_IMAGE_EDGE)
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
        if (scaled !== bitmap) scaled.recycle()
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    companion object {
        const val MODEL = "claude-opus-5-5"
        const val DEFAULT_BASE_URL = "https://api.anthropic.com"

        /** Where a key is made: the "API keys" page of the Claude Console, behind its login. */
        const val KEYS_PAGE = "https://platform.claude.com/keys/api-keys"
        const val ANTHROPIC_VERSION = "2023-06-01"
        private const val MAX_IMAGE_EDGE = 1568
        private const val JPEG_QUALITY = 85
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val json = Json { ignoreUnknownKeys = true }
    }
}

class ClaudeApiException(val code: Int, message: String) : IOException(message)

internal fun scaleBitmap(bitmap: Bitmap, maxEdge: Int): Bitmap {
    val width = bitmap.width
    val height = bitmap.height
    val longest = maxOf(width, height)
    if (longest <= maxEdge || longest <= 0) return bitmap
    val scale = maxEdge.toFloat() / longest.toFloat()
    val targetW = (width * scale).toInt().coerceAtLeast(1)
    val targetH = (height * scale).toInt().coerceAtLeast(1)
    return bitmap.scale(targetW, targetH)
}
