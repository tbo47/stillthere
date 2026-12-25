package io.github.tbo47.stillthere.data.ai

import android.graphics.Bitmap
import io.github.tbo47.stillthere.core.ai.ExtractedPoi
import io.github.tbo47.stillthere.core.ai.PoiExtractionNormalizer
import io.github.tbo47.stillthere.core.ai.PoiExtractionPrompt
import io.github.tbo47.stillthere.core.ai.PoiScanJsonParser
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.ExperimentalGenAiApi
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Feature
import com.google.mlkit.genai.prompt.GenerateContentRequest
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.ImagePart
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import com.google.mlkit.genai.prompt.generateTypedContentRequest
import com.google.mlkit.genai.schema.annotations.Generable
import com.google.mlkit.genai.schema.annotations.Guide
import java.io.IOException

@Generable
data class ExtractedPoiSchema(
    @param:Guide(description = "Business or venue name visible on the sign or menu, or empty string if absent")
    var name: String = "",
    @param:Guide(description = "Official website or social URL with https://, or empty string if absent")
    var website: String = "",
    @param:Guide(description = "Contact telephone number as printed, or empty string if absent")
    var phone: String = "",
    @param:Guide(description = "Opening hours in OpenStreetMap opening_hours syntax: English two-letter day codes Mo Tu We Th Fr Sa Su whatever the language of the sign, 24-hour times as hh:mm with a colon (11:00, never 11h), a comma between two time ranges of the same days, a semicolon between rules for different days, e.g. Mo-Fr 09:00-12:00,14:00-18:00; Sa 10:00-14:00, or empty string if absent")
    var openingHours: String = "",
)

/**
 * On-device extraction powered by Gemini Nano through the ML Kit GenAI Prompt API.
 */
@OptIn(ExperimentalGenAiApi::class)
class GeminiNanoExtractor : AutoCloseable {
    private val model: GenerativeModel by lazy { Generation.getClient() }

    suspend fun extractFromImage(
        bitmap: Bitmap,
        onStatus: (String) -> Unit = {},
    ): ExtractedPoi {
        ensureReady(onStatus)
        val scaled = scaleBitmap(bitmap, MAX_IMAGE_EDGE)
        try {
            onStatus("Analyzing photo on-device…")
            val structured = runCatching {
                model.getAvailableFeatures().contains(Feature.STRUCTURED_OUTPUT)
            }.getOrDefault(false)

            if (structured) {
                val baseRequest = generateContentRequest(
                    ImagePart(scaled),
                    TextPart(PoiExtractionPrompt.IMAGE_PROMPT.trim()),
                ) {
                    temperature = 0.1f
                    maxOutputTokens = 256
                }
                val typedRequest = generateTypedContentRequest(
                    generateContentRequest = baseRequest,
                    outputClass = ExtractedPoiSchema::class,
                )
                val response = model.generateContent(typedRequest)
                val parsed = response.candidates.firstOrNull()?.response
                if (parsed != null) {
                    return PoiExtractionNormalizer.normalize(
                        name = parsed.name,
                        website = parsed.website,
                        phone = parsed.phone,
                        openingHours = parsed.openingHours,
                    )
                }
            }

            val fallbackRequest = generateContentRequest(
                ImagePart(scaled),
                TextPart(
                    PoiExtractionPrompt.IMAGE_PROMPT.trim() + "\n\n" +
                        PoiExtractionPrompt.JSON_OUTPUT_INSTRUCTION.trim(),
                ),
            ) {
                temperature = 0.1f
                maxOutputTokens = 256
            }
            val response = model.generateContent(fallbackRequest)
            val text = response.candidates.firstOrNull()?.text.orEmpty()
            return PoiScanJsonParser.parse(text)
                ?: throw IOException("Gemini Nano could not read POI details from this photo.")
        } catch (e: GenAiException) {
            throw IOException("Gemini Nano failed: ${e.message ?: "error ${e.errorCode}"}", e)
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }

    suspend fun extractFromOcrText(
        ocrText: String,
        onStatus: (String) -> Unit = {},
    ): ExtractedPoi {
        ensureReady(onStatus)
        try {
            onStatus("Parsing OCR text with Gemini Nano…")
            val structured = runCatching {
                model.getAvailableFeatures().contains(Feature.STRUCTURED_OUTPUT)
            }.getOrDefault(false)

            if (structured) {
                val baseRequest: GenerateContentRequest = generateContentRequest(
                    TextPart(PoiExtractionPrompt.ocrPrompt(ocrText, forJson = false)),
                ) {
                    temperature = 0.1f
                    maxOutputTokens = 256
                }
                val typedRequest = generateTypedContentRequest(
                    generateContentRequest = baseRequest,
                    outputClass = ExtractedPoiSchema::class,
                )
                val response = model.generateContent(typedRequest)
                val parsed = response.candidates.firstOrNull()?.response
                if (parsed != null) {
                    return PoiExtractionNormalizer.normalize(
                        name = parsed.name,
                        website = parsed.website,
                        phone = parsed.phone,
                        openingHours = parsed.openingHours,
                        rawText = ocrText,
                    )
                }
            }

            val fallbackRequest = generateContentRequest(
                TextPart(PoiExtractionPrompt.ocrPrompt(ocrText, forJson = true)),
            ) {
                temperature = 0.1f
                maxOutputTokens = 256
            }
            val response = model.generateContent(fallbackRequest)
            val text = response.candidates.firstOrNull()?.text.orEmpty()
            return PoiScanJsonParser.parse(text, rawText = ocrText)
                ?: throw IOException("Gemini Nano could not parse the OCR text.")
        } catch (e: GenAiException) {
            throw IOException("Gemini Nano failed: ${e.message ?: "error ${e.errorCode}"}", e)
        }
    }

    private suspend fun ensureReady(onStatus: (String) -> Unit) {
        val status = try {
            model.checkStatus()
        } catch (e: Exception) {
            throw GeminiNanoUnavailableException("Gemini Nano is not available on this device.", e)
        }
        when (status) {
            FeatureStatus.AVAILABLE -> return
            FeatureStatus.DOWNLOADING -> {
                onStatus("Gemini Nano is still downloading…")
                throw GeminiNanoUnavailableException("Gemini Nano is currently downloading. Please try again in a moment.")
            }
            FeatureStatus.DOWNLOADABLE -> {
                onStatus("Downloading Gemini Nano…")
                var failedMessage: String? = null
                model.download().collect { dl ->
                    when (dl) {
                        is DownloadStatus.DownloadStarted -> onStatus("Downloading Gemini Nano…")
                        is DownloadStatus.DownloadProgress -> {
                            val mb = dl.totalBytesDownloaded / (1024 * 1024)
                            onStatus("Downloading Gemini Nano (${mb} MB)…")
                        }
                        DownloadStatus.DownloadCompleted -> onStatus("Gemini Nano ready.")
                        is DownloadStatus.DownloadFailed -> failedMessage = dl.e.message ?: "download failed"
                    }
                }
                if (failedMessage != null) {
                    throw GeminiNanoUnavailableException("Could not download Gemini Nano: $failedMessage")
                }
            }
            else -> throw GeminiNanoUnavailableException(
                "Gemini Nano is unavailable on this device. Try OCR + AI or Claude in AI settings.",
            )
        }
    }

    override fun close() {
        runCatching { model.close() }
    }

    companion object {
        private const val MAX_IMAGE_EDGE = 1280
    }
}

class GeminiNanoUnavailableException(message: String, cause: Throwable? = null) : IOException(message, cause)
