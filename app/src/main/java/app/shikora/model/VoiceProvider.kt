package app.shikora.model

import androidx.annotation.StringRes
import app.shikora.R

/** Services that can run the live voice conversation. */
enum class VoiceProvider(
    val id: String,
    @param:StringRes val labelRes: Int,
    val defaultModel: String,
) {
    AZURE_OPENAI("azure", R.string.provider_azure_openai, "gpt-realtime-2.1-mini"),
    OPENAI("openai", R.string.provider_openai, "gpt-realtime-2.1-mini"),
    GEMINI("gemini", R.string.provider_gemini, "gemini-live-1"),
    ;

    companion object {
        val DEFAULT = AZURE_OPENAI

        fun fromId(id: String): VoiceProvider =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: DEFAULT
    }
}
