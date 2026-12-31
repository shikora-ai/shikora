package app.shikora.model

import app.shikora.core.DebugLog
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject

/** Where to connect. OpenAI and Azure OpenAI only differ in these values. */
class RealtimeEndpoint private constructor(
    val url: HttpUrl,
    val headerName: String,
    val headerValue: String,
) {
    companion object {
        fun openAi(apiKey: String, model: String) = RealtimeEndpoint(
            url = "https://api.openai.com/v1/realtime".toHttpUrl().newBuilder()
                .addQueryParameter("model", model)
                .build(),
            headerName = "Authorization",
            headerValue = "Bearer $apiKey",
        )

        /** Accepts any URL copied from the Azure portal; only its host is used. */
        fun azure(endpoint: String, apiKey: String, deployment: String): RealtimeEndpoint? {
            val base = endpoint.trim().toHttpUrlOrNull()?.takeIf { it.isHttps } ?: return null
            return RealtimeEndpoint(
                url = HttpUrl.Builder()
                    .scheme("https")
                    .host(base.host)
                    .addPathSegments("openai/v1/realtime")
                    .addQueryParameter("model", deployment)
                    .build(),
                headerName = "api-key",
                headerValue = apiKey,
            )
        }
    }
}

/**
 * The OpenAI Realtime API over WebSocket.
 * https://developers.openai.com/api/docs/guides/realtime-conversations
 */
class OpenAiRealtimeConnection(
    endpoint: RealtimeEndpoint,
    private val config: LiveConfig,
    private val listener: LiveConnection.Listener,
) : LiveConnection {
    private val finished = AtomicBoolean(false)

    @Volatile
    private var ready = false

    private val socket: WebSocket = liveHttpClient.newWebSocket(
        Request.Builder()
            .url(endpoint.url)
            .header(endpoint.headerName, endpoint.headerValue)
            .build(),
        SocketListener(),
    )

    override fun sendAudio(pcm: ByteArray) {
        if (!ready || socket.queueSize() > MAX_QUEUED_BYTES) return
        send("input_audio_buffer.append") {
            put("audio", Base64.getEncoder().encodeToString(pcm))
        }
    }

    override fun truncate(itemId: String, contentIndex: Int, heardMs: Int) {
        send("conversation.item.truncate") {
            put("item_id", itemId)
            put("content_index", contentIndex)
            put("audio_end_ms", heardMs)
        }
    }

    override fun close() {
        finished.set(true)
        ready = false
        socket.close(NORMAL_CLOSURE, null)
    }

    private fun send(type: String, fill: JSONObject.() -> Unit) {
        socket.send(JSONObject().put("type", type).apply(fill).toString())
    }

    private fun configureSession() = send("session.update") {
        val format = JSONObject().put("type", "audio/pcm").put("rate", SAMPLE_RATE)
        val turnDetection = JSONObject()
            .put("type", "server_vad")
            .put("create_response", true)
            .put("interrupt_response", true)
        val audio = JSONObject()
            .put(
                "input",
                JSONObject().put("format", format).put("turn_detection", turnDetection),
            )
            .put("output", JSONObject().put("format", format).put("voice", config.voice))
        put(
            "session",
            JSONObject()
                .put("type", "realtime")
                .put("output_modalities", JSONArray().put("audio"))
                .put("instructions", config.instructions)
                .put("tools", JSONArray(config.tools.map(::declare)))
                .put("audio", audio),
        )
    }

    private fun declare(tool: LiveTool): JSONObject = JSONObject()
        .put("type", "function")
        .put("name", tool.name)
        .put("description", tool.description)
        .put(
            "parameters",
            JSONObject().put("type", "object").put("properties", JSONObject()),
        )

    private fun handleEvent(event: JSONObject) {
        when (event.optString("type")) {
            "session.created" -> configureSession()
            "session.updated" -> if (!ready) {
                ready = true
                listener.onReady()
            }
            "response.output_audio.delta" -> listener.onAudio(
                event.getString("item_id"),
                event.getInt("content_index"),
                Base64.getDecoder().decode(event.getString("delta")),
            )
            "input_audio_buffer.speech_started" -> {
                listener.onUserSpeaking(true)
                listener.onInterrupted()
            }
            "input_audio_buffer.speech_stopped" -> listener.onUserSpeaking(false)
            "response.function_call_arguments.done" -> listener.onToolCall(event.getString("name"))
            "response.done" -> handleResponseDone(event.getJSONObject("response"))
            "error" -> handleError(event.optJSONObject("error"))
        }
    }

    private fun handleResponseDone(response: JSONObject) {
        val usage = response.optJSONObject("usage")
        DebugLog.log(
            "Response ${response.optString("status")}: " +
                "in=${usage?.optInt("input_tokens")} out=${usage?.optInt("output_tokens")} " +
                "cached=${usage?.optJSONObject("input_token_details")?.optInt("cached_tokens")}",
        )
        if (response.optString("status") == "failed") {
            fail(errorFor(response.optJSONObject("status_details")?.optJSONObject("error")))
        }
    }

    /** Once the session runs, most errors are about a single event and it carries on. */
    private fun handleError(error: JSONObject?) {
        DebugLog.log(
            "Provider error: type=${error?.optString("type")} " +
                "code=${error?.optString("code")} param=${error?.optString("param")}",
        )
        val kind = errorFor(error)
        if (!ready || kind != LiveError.PROVIDER) fail(kind)
    }

    private fun errorFor(error: JSONObject?): LiveError {
        val code = error?.optString("code").orEmpty()
        val type = error?.optString("type").orEmpty()
        return when {
            code == "insufficient_quota" || code.startsWith("rate_limit") ||
                type == "insufficient_quota" -> LiveError.QUOTA
            code == "invalid_api_key" -> LiveError.BAD_KEY
            code in MODEL_ERRORS -> LiveError.MODEL_NOT_FOUND
            else -> LiveError.PROVIDER
        }
    }

    private fun fail(error: LiveError) {
        if (!finished.compareAndSet(false, true)) return
        ready = false
        socket.cancel()
        listener.onFailed(error)
    }

    private inner class SocketListener : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) {
            if (!finished.get()) handleEvent(JSONObject(text))
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(NORMAL_CLOSURE, null)
            DebugLog.log("Provider closed the connection: $code")
            if (!ready) {
                fail(LiveError.PROVIDER)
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
                    404 -> LiveError.MODEL_NOT_FOUND
                    429 -> LiveError.QUOTA
                    else -> errorFor(response.readError())
                },
            )
        }
    }

    private fun Response.readError(): JSONObject? = try {
        JSONObject(peekBody(MAX_ERROR_BYTES).string()).optJSONObject("error")
    } catch (_: Exception) {
        null
    }

    companion object {
        /** marin and cedar are the ones OpenAI recommends for quality. */
        val VOICES = listOf(
            "marin", "cedar", "alloy", "ash", "ballad",
            "coral", "echo", "sage", "shimmer", "verse",
        )

        // Azure answers OperationNotSupported when the deployment name does not exist.
        private val MODEL_ERRORS =
            setOf("model_not_found", "DeploymentNotFound", "OperationNotSupported")

        private const val MAX_ERROR_BYTES = 4096L
        private const val SAMPLE_RATE = 24_000
    }
}
