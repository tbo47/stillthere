package io.github.tbo47.stillthere.data.ai

import android.graphics.Bitmap
import io.github.tbo47.stillthere.core.ai.ExtractedPoi
import io.github.tbo47.stillthere.core.ai.OcrFallbackParser
import okhttp3.OkHttpClient
import java.io.IOException

/**
 * Dispatches POI extraction across the three user-selectable approaches:
 * 1. On-device multimodal Gemini Nano
 * 2. On-device ML Kit OCR + Gemini Nano text parsing (with deterministic regex fallback)
 * 3. Anthropic Claude (`claude-opus-5-5`)
 */
class PoiAiExtractor(http: OkHttpClient) : AutoCloseable {
    private val gemini = GeminiNanoExtractor()
    private val ocr = OcrExtractor()
    private val claude = ClaudeClient(http)

    suspend fun extract(
        prefs: AiPrefs,
        bitmap: Bitmap,
        onStatus: (String) -> Unit = {},
    ): ExtractedPoi {
        val method = prefs.method ?: throw IOException("Choose an AI method first.")
        return when (method) {
            AiMethod.ON_DEVICE_MULTIMODAL -> gemini.extractFromImage(bitmap, onStatus)
            AiMethod.OCR_THEN_AI -> extractWithOcr(bitmap, onStatus)
            AiMethod.CLAUDE -> {
                onStatus("Analyzing photo with Claude…")
                claude.extractFromImage(prefs.claudeApiKey, bitmap)
            }
        }
    }

    /** Whether Anthropic accepts this key; asked before it is stored. */
    suspend fun checkClaudeKey(apiKey: String): KeyCheck = claude.checkKey(apiKey)

    private suspend fun extractWithOcr(bitmap: Bitmap, onStatus: (String) -> Unit): ExtractedPoi {
        onStatus("Reading text from photo…")
        val ocrText = ocr.recognizeText(bitmap)
        if (ocrText.isBlank()) {
            throw IOException("No readable text found in the photo.")
        }
        return try {
            gemini.extractFromOcrText(ocrText, onStatus)
        } catch (_: GeminiNanoUnavailableException) {
            // If AICore/Gemini Nano isn't ready on this device, still extract obvious fields via regex.
            OcrFallbackParser.parse(ocrText)
        }
    }

    override fun close() {
        gemini.close()
        ocr.close()
    }
}
