package io.github.tbo47.stillthere.data.ai

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * How the app extracts POI details (name, website, phone, opening hours) from a photo of a
 * storefront sign, door, or menu.
 */
enum class AiMethod(
    val id: String,
    val title: String,
    val description: String,
) {
    ON_DEVICE_MULTIMODAL(
        id = "on_device_multimodal",
        title = "1. On-device AI (Gemini Nano)",
        description = "Analyzes the photo directly on your Pixel using Gemini Nano. Works offline.",
    ),
    OCR_THEN_AI(
        id = "ocr_then_ai",
        title = "2. OCR + AI parsing",
        description = "Reads small text with ML Kit OCR first, then structures it on-device.",
    ),
    CLAUDE(
        id = "claude",
        title = "3. Claude (Anthropic API)",
        description = "Sends the photo to ${ClaudeClient.MODEL}. Highest accuracy on complex signs and menus; requires internet and an API key of your own.",
    );

    companion object {
        fun of(id: String?): AiMethod? = entries.firstOrNull { it.id == id }
    }
}

data class AiPrefs(
    val method: AiMethod? = null,
    val claudeApiKey: String = "",
    /** Whether the POI menu shows the AI button. On until the user turns it off in the menu. */
    val showButton: Boolean = true,
) {
    val isConfigured: Boolean
        get() = method != null && (method != AiMethod.CLAUDE || claudeApiKey.isNotBlank())
}

/** [AiPrefs] stored in the `ai` SharedPreferences file, exposed as a [StateFlow]. */
class AiSettings(context: Context) {
    private val prefs = context.getSharedPreferences("ai", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(read())
    val state: StateFlow<AiPrefs> = _state

    val value: AiPrefs get() = _state.value

    @Synchronized
    fun update(change: (AiPrefs) -> AiPrefs) {
        val next = change(_state.value)
        if (next == _state.value) return
        prefs.edit {
            putString(KEY_METHOD, next.method?.id)
            putString(KEY_CLAUDE_API_KEY, next.claudeApiKey.trim())
            putBoolean(KEY_SHOW_BUTTON, next.showButton)
        }
        _state.value = next.copy(claudeApiKey = next.claudeApiKey.trim())
    }

    private fun read() = AiPrefs(
        method = AiMethod.of(prefs.getString(KEY_METHOD, null)),
        claudeApiKey = prefs.getString(KEY_CLAUDE_API_KEY, "").orEmpty(),
        showButton = prefs.getBoolean(KEY_SHOW_BUTTON, true),
    )

    private companion object {
        const val KEY_METHOD = "method"
        const val KEY_CLAUDE_API_KEY = "claude_api_key"
        const val KEY_SHOW_BUTTON = "show_button"
    }
}
