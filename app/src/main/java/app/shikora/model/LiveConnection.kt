package app.shikora.model

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

/**
 * What a provider needs to know to start a voice conversation.
 *
 * [languageCode] is a BCP-47 code, or null when the language is not a known one.
 */
data class LiveConfig(
    val instructions: String,
    val voice: String,
    val languageCode: String?,
    val tools: List<LiveTool> = emptyList(),
)

/** Something the model can ask the app to do. */
data class LiveTool(val name: String, val description: String)

/** An open voice conversation with a provider. Audio is 16-bit mono PCM at 24 kHz. */
interface LiveConnection {
    fun sendAudio(pcm: ByteArray)

    /** Tells the model that the user stopped listening to [itemId] after [heardMs]. */
    fun truncate(itemId: String, contentIndex: Int, heardMs: Int)

    fun close()

    /** Called on a network thread, in order. Nothing follows [onFailed] or [onClosed]. */
    interface Listener {
        fun onReady()
        fun onAudio(itemId: String, contentIndex: Int, pcm: ByteArray)

        /** The user started talking: whatever is still playing must stop. */
        fun onInterrupted()

        /** The provider heard the user start or stop talking. */
        fun onUserSpeaking(speaking: Boolean)
        fun onToolCall(name: String)
        fun onFailed(error: LiveError)
        fun onClosed()
    }
}

/** Why a conversation could not start or had to stop. */
enum class LiveError {
    NOT_CONFIGURED,
    BAD_KEY,
    MODEL_NOT_FOUND,
    QUOTA,
    NETWORK,
    PROVIDER,
    AUDIO,
}

internal val liveHttpClient by lazy {
    OkHttpClient.Builder()
        .pingInterval(20, TimeUnit.SECONDS)
        .build()
}

internal const val NORMAL_CLOSURE = 1000

/** On a stalled network, drop audio instead of delivering it many seconds late (about 4 s). */
internal const val MAX_QUEUED_BYTES = 256 * 1024L
