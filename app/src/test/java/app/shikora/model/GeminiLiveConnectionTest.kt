package app.shikora.model

import java.util.Base64
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.encodeUtf8
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** Runs the connection against a local server that speaks like the Gemini Live API. */
class GeminiLiveConnectionTest {
    private val server = MockWebServer()
    private val events = LinkedBlockingQueue<String>()
    private val received = LinkedBlockingQueue<JSONObject>()

    private val listener = object : LiveConnection.Listener {
        override fun onReady() { events += "ready" }
        override fun onAudio(itemId: String, contentIndex: Int, pcm: ByteArray) {
            events += "audio $itemId ${pcm.toList()}"
        }
        override fun onInterrupted() { events += "interrupted" }
        override fun onUserSpeaking(speaking: Boolean) { events += "user speaking $speaking" }
        override fun onToolCall(name: String) { events += "tool $name" }
        override fun onFailed(error: LiveError) { events += "failed $error" }
        override fun onClosed() { events += "closed" }
    }

    @Before
    fun startServer() = server.start()

    @After
    fun stopServer() = server.close()

    private fun connect(onServerMessage: (WebSocket, JSONObject) -> Unit): GeminiLiveConnection {
        server.enqueue(
            MockResponse.Builder().webSocketUpgrade(
                object : WebSocketListener() {
                    override fun onMessage(webSocket: WebSocket, text: String) {
                        val message = JSONObject(text)
                        received += message
                        onServerMessage(webSocket, message)
                    }

                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                        webSocket.close(code, null)
                    }
                },
            ).build(),
        )
        val config = LiveConfig("Be brief.", "Kore", "ar")
        return GeminiLiveConnection("key", "gemini-live-1", config, listener, server.url("/live"))
    }

    private fun nextEvent() = events.poll(5, TimeUnit.SECONDS)

    private fun audio(vararg bytes: Byte): String {
        val data = Base64.getEncoder().encodeToString(bytes)
        return """{"serverContent":{"modelTurn":{"parts":[{"inlineData":{"data":"$data"}}]}}}"""
    }

    @Test
    fun `sets up, plays audio and reports interruptions`() {
        val connection = connect { socket, message ->
            if (message.has("setup")) socket.send("""{"setupComplete":{}}""".encodeUtf8())
            if (message.has("realtimeInput")) {
                socket.send(audio(1, 2).encodeUtf8())
                socket.send("""{"serverContent":{"interrupted":true}}""".encodeUtf8())
                socket.send(audio(3, 4).encodeUtf8())
            }
        }
        assertEquals("ready", nextEvent())
        connection.sendAudio(byteArrayOf(9, 9))
        assertEquals("audio turn-0 [1, 2]", nextEvent())
        assertEquals("interrupted", nextEvent())
        assertEquals("audio turn-1 [3, 4]", nextEvent())
        connection.close()

        val request = server.takeRequest()
        assertEquals("key", request.headers["x-goog-api-key"])
        val setup = received.poll()!!.getJSONObject("setup")
        assertEquals("models/gemini-live-1", setup.getString("model"))
        val speech = setup.getJSONObject("generationConfig").getJSONObject("speechConfig")
        assertEquals("ar", speech.getString("languageCode"))
        val sent = received.poll()!!.getJSONObject("realtimeInput").getJSONObject("audio")
        assertEquals("audio/pcm;rate=24000", sent.getString("mimeType"))
    }

    @Test
    fun `reports user speech and answers tool calls`() {
        connect { socket, message ->
            if (!message.has("setup")) return@connect
            socket.send("""{"setupComplete":{}}""".encodeUtf8())
            socket.send("""{"voiceActivity":{"type":"ACTIVITY_START"}}""".encodeUtf8())
            socket.send("""{"voiceActivity":{"type":"ACTIVITY_END"}}""".encodeUtf8())
            socket.send("""{"toolCall":{"functionCalls":[{"id":"1","name":"end"}]}}""".encodeUtf8())
        }
        assertEquals("ready", nextEvent())
        assertEquals("user speaking true", nextEvent())
        assertEquals("user speaking false", nextEvent())
        assertEquals("tool end", nextEvent())
        received.poll() // The setup message.
        val answer = received.poll(5, TimeUnit.SECONDS)!!.getJSONObject("toolResponse")
            .getJSONArray("functionResponses").getJSONObject(0)
        assertEquals("1", answer.getString("id"))
    }

    @Test
    fun `explains a refused key`() {
        connect { socket, _ -> socket.close(1007, "API key not valid. Please pass a valid API key.") }
        assertEquals("failed BAD_KEY", nextEvent())
    }

    @Test
    fun `explains a used up quota`() {
        connect { socket, _ -> socket.close(1011, "You exceeded your current quota") }
        assertEquals("failed QUOTA", nextEvent())
    }
}
