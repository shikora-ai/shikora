package app.shikora.model

import app.shikora.core.DebugLog
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject

/**
 * The Gemini Live API (BidiGenerateContent) over WebSocket.
 * https://aistudio.google.com/docs/live-api/get-started-websocket
 */
class GeminiLiveConnection(
    apiKey: String,
    private val model: String,
    private val config: LiveConfig,
    private val listener: LiveConnection.Listener,
    url: HttpUrl = DEFAULT_URL,
) : LiveConnection {
    private val finished = AtomicBoolean(false)

    @Volatile
    private var ready = false

    /** Gemini does not name its messages, so we number its turns. Network thread only. */
    private var turn = 0

    private val socket: WebSocket = liveHttpClient.newWebSocket(
        // A header keeps the key out of the URL, which is easier to leak.
        Request.Builder().url(url).header("x-goog-api-key", apiKey).build(),
        SocketListener(),
    )

    override fun sendAudio(pcm: ByteArray) {
        if (!ready || socket.queueSize() > MAX_QUEUED_BYTES) return
        val audio = JSONObject()
            .put("data", Base64.getEncoder().encodeToString(pcm))
            .put("mimeType", "audio/pcm;rate=24000")
        socket.send(
            JSONObject().put("realtimeInput", JSONObject().put("audio", audio)).toString(),
        )
    }

    /** Not needed: on an interruption Gemini trims its own history. */
    override fun truncate(itemId: String, contentIndex: Int, heardMs: Int) = Unit

    override fun close() {
        finished.set(true)
        ready = false
        socket.close(NORMAL_CLOSURE, null)
    }

    private fun setupMessage(): String {
        val speech = JSONObject().put(
            "voiceConfig",
            JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", config.voice)),
        )
        // Without a code, Gemini voices lean towards a US English accent.
        config.languageCode?.let { speech.put("languageCode", geminiLanguageCode(it)) }
        val setup = JSONObject()
            .put("model", "models/$model")
            .put(
                "generationConfig",
                JSONObject()
                    .put("responseModalities", JSONArray().put("AUDIO"))
                    .put("speechConfig", speech),
            )
            .put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", config.instructions)),
                ),
            )
            // Lifts the 15 minute limit by forgetting the oldest part of long conversations.
            .put("contextWindowCompression", JSONObject().put("slidingWindow", JSONObject()))
        if (config.tools.isNotEmpty()) {
            val declarations = config.tools.map {
                JSONObject().put("name", it.name).put("description", it.description)
            }
            setup.put(
                "tools",
                JSONArray().put(JSONObject().put("functionDeclarations", JSONArray(declarations))),
            )
        }
        return JSONObject().put("setup", setup).toString()
    }

    private fun handleMessage(message: JSONObject) {
        if (message.has("setupComplete") && !ready) {
            ready = true
            listener.onReady()
        }
        message.optJSONObject("serverContent")?.let(::handleContent)
        when (message.optJSONObject("voiceActivity")?.optString("type")) {
            "ACTIVITY_START" -> listener.onUserSpeaking(true)
            "ACTIVITY_END" -> listener.onUserSpeaking(false)
        }
        val calls = message.optJSONObject("toolCall")?.optJSONArray("functionCalls")
        for (i in 0 until (calls?.length() ?: 0)) {
            calls?.optJSONObject(i)?.let {
                acknowledge(it)
                listener.onToolCall(it.getString("name"))
            }
        }
        message.optJSONObject("usageMetadata")?.let {
            DebugLog.log("Gemini tokens: total=${it.optInt("totalTokenCount")}")
        }
        if (message.has("goAway")) DebugLog.log("Gemini will close this connection soon")
    }

    /** Gemini stays silent until its call is answered, so it could not finish its sentence. */
    private fun acknowledge(call: JSONObject) {
        val response = JSONObject()
            .put("id", call.optString("id"))
            .put("name", call.getString("name"))
            .put("response", JSONObject().put("result", "ok"))
        socket.send(
            JSONObject().put(
                "toolResponse",
                JSONObject().put("functionResponses", JSONArray().put(response)),
            ).toString(),
        )
    }

    private fun handleContent(content: JSONObject) {
        if (content.optBoolean("interrupted")) {
            listener.onInterrupted()
            turn++
        }
        val parts = content.optJSONObject("modelTurn")?.optJSONArray("parts")
        for (i in 0 until (parts?.length() ?: 0)) {
            val data = parts?.optJSONObject(i)?.optJSONObject("inlineData")?.optString("data")
            if (!data.isNullOrEmpty()) {
                listener.onAudio("turn-$turn", 0, Base64.getDecoder().decode(data))
            }
        }
        if (content.optBoolean("turnComplete")) turn++
    }

    private fun fail(error: LiveError) {
        if (!finished.compareAndSet(false, true)) return
        ready = false
        socket.cancel()
        listener.onFailed(error)
    }

    private inner class SocketListener : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            webSocket.send(setupMessage())
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (!finished.get()) handleMessage(JSONObject(text))
        }

        // Gemini sends its JSON in binary frames.
        override fun onMessage(webSocket: WebSocket, bytes: ByteString) =
            onMessage(webSocket, bytes.utf8())

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(NORMAL_CLOSURE, null)
            DebugLog.log("Gemini closed the connection: $code $reason")
            val error = errorFor(reason)
            if (!ready || error != LiveError.PROVIDER) {
                fail(error)
            } else if (finished.compareAndSet(false, true)) {
                listener.onClosed()
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            if (finished.get()) return
            DebugLog.log("Connection failed: http=${response?.code} ${t.javaClass.simpleName}")
            fail(
                when (response?.code) {
                    null -> LiveError.NETWORK
                    401, 403 -> LiveError.BAD_KEY
                    429 -> LiveError.QUOTA
                    else -> LiveError.PROVIDER
                },
            )
        }
    }

    companion object {
        /** A selection from https://aistudio.google.com/docs/speech-generation#voices */
        val VOICES = listOf(
            "Zephyr", "Puck", "Charon", "Kore", "Fenrir",
            "Leda", "Orus", "Aoede", "Sulafat", "Achird",
        )

        private val DEFAULT_URL = (
            "https://generativelanguage.googleapis.com/ws/" +
                "google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
            ).toHttpUrl()

        /** Gemini reports refusals only as text in the closing frame. */
        private fun errorFor(reason: String): LiveError = when {
            reason.contains("API key", ignoreCase = true) ||
                reason.contains("permission denied", ignoreCase = true) -> LiveError.BAD_KEY
            reason.contains("quota", ignoreCase = true) ||
                reason.contains("rate limit", ignoreCase = true) -> LiveError.QUOTA
            reason.contains("is not found", ignoreCase = true) -> LiveError.MODEL_NOT_FOUND
            else -> LiveError.PROVIDER
        }

        /** Two languages exist only as variants on Gemini. */
        private fun geminiLanguageCode(code: String): String = when (code) {
            "zh" -> "zh-Hans"
            "pt" -> "pt-BR"
            else -> code
        }
    }
}
