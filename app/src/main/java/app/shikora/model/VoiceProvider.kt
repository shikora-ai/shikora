package app.shikora.model

import androidx.annotation.StringRes
import app.shikora.R

/** Services that can run the live voice conversation. */
enum class VoiceProvider(
    val id: String,
    @param:StringRes val labelRes: Int,
    val defaultModel: String,
    val voices: List<String>,
) {
    GEMINI(
        id = "gemini",
        labelRes = R.string.provider_gemini,
        defaultModel = "gemini-live-1",
        voices = GeminiLiveConnection.VOICES,
    ),
    OPENAI(
        id = "openai",
        labelRes = R.string.provider_openai,
        defaultModel = "gpt-realtime-2.1-mini",
        voices = OpenAiRealtimeConnection.VOICES,
    ),
    AZURE_OPENAI(
        id = "azure",
        labelRes = R.string.provider_azure_openai,
        defaultModel = "gpt-realtime-2.1-mini",
        voices = OpenAiRealtimeConnection.VOICES,
    ),
    ;

    /** Voice names differ between providers, so a saved one may not exist here. */
    fun voiceOrDefault(voice: String): String = if (voice in voices) voice else voices.first()

    companion object {
        val DEFAULT = GEMINI

        fun fromId(id: String): VoiceProvider =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: DEFAULT
    }
}
