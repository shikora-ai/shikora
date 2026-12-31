package app.shikora.voice

import android.content.Context
import androidx.core.content.edit
import java.util.Locale

/** How the assistant speaks. Free text, so any language or dialect can be entered. */
data class VoiceSettings(
    val language: String,
    val dialect: String,
    val voice: String,
)

/** Finds the BCP-47 code for a language typed in English or in the language itself. */
fun languageCodeOf(name: String): String? {
    val wanted = name.trim()
    return Locale.getISOLanguages().map(Locale::forLanguageTag).firstOrNull { locale ->
        locale.getDisplayLanguage(Locale.ENGLISH).equals(wanted, ignoreCase = true) ||
            locale.getDisplayLanguage(locale).equals(wanted, ignoreCase = true)
    }?.toLanguageTag()
}

/** Temporary home for these settings; onboarding (task 1.7) moves them to preferences.md. */
class VoiceSettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("voice_settings", Context.MODE_PRIVATE)

    fun load() = VoiceSettings(
        language = prefs.getString(LANGUAGE, null)
            ?: Locale.getDefault().getDisplayLanguage(Locale.ENGLISH),
        dialect = prefs.getString(DIALECT, null).orEmpty(),
        voice = prefs.getString(VOICE, null).orEmpty(),
    )

    fun save(settings: VoiceSettings) = prefs.edit {
        putString(LANGUAGE, settings.language)
        putString(DIALECT, settings.dialect)
        putString(VOICE, settings.voice)
    }

    private companion object {
        const val LANGUAGE = "language"
        const val DIALECT = "dialect"
        const val VOICE = "voice"
    }
}
