package app.shikora.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import app.shikora.core.DebugLog
import app.shikora.model.DevSettings
import app.shikora.model.LiveConfig
import app.shikora.model.LiveConnection
import app.shikora.model.LiveError
import app.shikora.model.LiveTool
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface SessionState {
    data object Idle : SessionState
    data object Connecting : SessionState
    data object Listening : SessionState
    data object Speaking : SessionState
    data class Failed(val error: LiveError) : SessionState

    /** A conversation is running or about to. */
    val isActive: Boolean
        get() = this !is Idle && this !is Failed
}

/** One voice conversation at a time: microphone -> provider -> speaker. Use from the main thread. */
class LiveSession(private val context: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val mutableState = MutableStateFlow<SessionState>(SessionState.Idle)
    val state: StateFlow<SessionState> = mutableState.asStateFlow()

    private var current: Conversation? = null

    /** Forgets why the last conversation failed. */
    fun clearFailure() {
        if (mutableState.value is SessionState.Failed) mutableState.value = SessionState.Idle
    }

    fun start(settings: VoiceSettings) {
        if (current != null) return
        val config = LiveConfig(
            instructions = buildInstructions(settings),
            voice = settings.provider.voiceOrDefault(settings.voice),
            languageCode = languageCodeOf(settings.language),
            tools = listOf(END_CONVERSATION),
        )
        val conversation = Conversation()
        val connection = DevSettings.connect(settings.provider, config, conversation)
        if (connection == null) {
            mutableState.value = SessionState.Failed(LiveError.NOT_CONFIGURED)
            return
        }
        conversation.connection = connection
        current = conversation
        mutableState.value = SessionState.Connecting
        conversation.watchForEnd()
    }

    fun stop() = finish(SessionState.Idle)

    private fun finish(result: SessionState) {
        val conversation = current ?: return
        current = null
        conversation.release()
        mutableState.value = result
    }

    private inner class Conversation : LiveConnection.Listener, AudioIO.Listener {
        @Volatile
        var connection: LiveConnection? = null
        private val audio = AudioIO(context, this)
        private val endDetector = EndDetector(now()) // Main thread only.

        /** After the goodbye the user may still make a sound; it must not restart the talk. */
        @Volatile
        private var saidGoodbye = false

        fun watchForEnd() {
            if (!endDetector.isOver(now())) {
                mainHandler.postDelayed({ if (current === this) watchForEnd() }, END_CHECK_MS)
            } else if (mutableState.value == SessionState.Connecting) {
                finish(SessionState.Failed(LiveError.NETWORK))
            } else {
                DebugLog.log(if (saidGoodbye) "Ended by goodbye" else "Ended by silence")
                finish(SessionState.Idle)
            }
        }

        fun release() {
            connection?.close()
            audio.stop()
        }

        // Provider events, on a network thread.

        override fun onReady() = onMain {
            if (audio.start()) {
                mutableState.value = SessionState.Listening
            } else {
                finish(SessionState.Failed(LiveError.AUDIO))
            }
        }

        override fun onAudio(itemId: String, contentIndex: Int, pcm: ByteArray) =
            audio.play(itemId, contentIndex, pcm)

        override fun onInterrupted() {
            val cut = audio.interrupt()
            if (cut.isNotEmpty()) DebugLog.log("Interrupted after ${cut.first().heardMs} ms")
            cut.forEach { connection?.truncate(it.itemId, it.contentIndex, it.heardMs) }
        }

        override fun onUserSpeaking(speaking: Boolean) = onMain {
            endDetector.onUserSpeaking(speaking, now())
        }

        override fun onToolCall(name: String) {
            if (name != END_CONVERSATION.name) return
            saidGoodbye = true
            onMain { endDetector.onGoodbye(now()) }
        }

        override fun onFailed(error: LiveError) = onMain { finish(SessionState.Failed(error)) }

        override fun onClosed() = onMain { finish(SessionState.Idle) }

        // Audio events, on the audio threads.

        override fun onMicAudio(pcm: ByteArray) {
            if (!saidGoodbye) connection?.sendAudio(pcm)
        }

        override fun onPlayingChanged(playing: Boolean) = onMain {
            endDetector.onAssistantSpeaking(playing, now())
            mutableState.value = if (playing) SessionState.Speaking else SessionState.Listening
        }

        override fun onAudioLost() = onMain { finish(SessionState.Failed(LiveError.AUDIO)) }

        /** Runs [action] on the main thread unless this conversation has already ended. */
        private fun onMain(action: () -> Unit) {
            mainHandler.post { if (current === this) action() }
        }
    }

    private companion object {
        const val END_CHECK_MS = 250L

        val END_CONVERSATION = LiveTool(
            name = "end_conversation",
            description = "Ends this voice conversation. Call it when the user says goodbye, in " +
                "any language, or clearly wants to stop talking. Do not call it when the user " +
                "only says thanks or agrees. First say a very short goodbye, then call it.",
        )

        fun now(): Long = SystemClock.elapsedRealtime()
    }
}
