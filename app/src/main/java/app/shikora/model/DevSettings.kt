package app.shikora.model

import app.shikora.BuildConfig

/** Settings from local.properties. Every value is empty in release builds. */
object DevSettings {
    val selectedProvider: VoiceProvider
        get() = VoiceProvider.fromId(BuildConfig.DEV_VOICE_PROVIDER)

    /** On Azure the "model" is the name of the user's own deployment. */
    fun modelFor(provider: VoiceProvider): String = when (provider) {
        VoiceProvider.AZURE_OPENAI ->
            BuildConfig.DEV_AZURE_OPENAI_DEPLOYMENT.ifEmpty { provider.defaultModel }
        VoiceProvider.OPENAI, VoiceProvider.GEMINI -> provider.defaultModel
    }

    fun isConfigured(provider: VoiceProvider): Boolean = when (provider) {
        VoiceProvider.AZURE_OPENAI ->
            BuildConfig.DEV_AZURE_OPENAI_ENDPOINT.isNotEmpty() &&
                BuildConfig.DEV_AZURE_OPENAI_API_KEY.isNotEmpty()
        VoiceProvider.OPENAI -> BuildConfig.DEV_OPENAI_API_KEY.isNotEmpty()
        VoiceProvider.GEMINI -> BuildConfig.DEV_GEMINI_API_KEY.isNotEmpty()
    }

    /** Starts connecting. Null when the provider's settings are missing or invalid. */
    fun connect(
        provider: VoiceProvider,
        config: LiveConfig,
        listener: LiveConnection.Listener,
    ): LiveConnection? {
        if (!isConfigured(provider)) return null
        val model = modelFor(provider)
        val endpoint = when (provider) {
            VoiceProvider.AZURE_OPENAI -> RealtimeEndpoint.azure(
                endpoint = BuildConfig.DEV_AZURE_OPENAI_ENDPOINT,
                apiKey = BuildConfig.DEV_AZURE_OPENAI_API_KEY,
                deployment = model,
            )
            VoiceProvider.OPENAI -> RealtimeEndpoint.openAi(BuildConfig.DEV_OPENAI_API_KEY, model)
            VoiceProvider.GEMINI ->
                return GeminiLiveConnection(BuildConfig.DEV_GEMINI_API_KEY, model, config, listener)
        }
        return endpoint?.let { OpenAiRealtimeConnection(it, config, listener) }
    }
}
