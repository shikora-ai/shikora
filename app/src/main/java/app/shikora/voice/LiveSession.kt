package app.shikora.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import app.shikora.core.DebugLog
import app.shikora.model.DevSettings
import app.shikora.model.LiveConfig
import app.shikora.model.LiveConnection
import app.shikora.model.LiveError
import app.shikora.model.VoiceProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface SessionState {
    data object Idle : SessionState
    data object Connecting : SessionState
    data object Listening : SessionState
    data object Speaking : SessionState
    data class Failed(val error: LiveError) : SessionState
}

/** One voice conversation at a time: microphone -> provider -> speaker. Use from the main thread. */
class LiveSession(private val context: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val mutableState = MutableStateFlow<SessionState>(SessionState.Idle)
    val state: StateFlow<SessionState> = mutableState.asStateFlow()

    private var current: Conversation? = null

    fun start(provider: VoiceProvider, settings: VoiceSettings) {
        if (current != null) return
        val config = LiveConfig(
            instructions = buildInstructions(settings),
            voice = provider.voiceOrDefault(settings.voice),
            languageCode = languageCodeOf(settings.language),
        )
        val conversation = Conversation()
        val connection = DevSettings.connect(provider, config, conversation)
        if (connection == null) {
            mutableState.value = SessionState.Failed(LiveError.NOT_CONFIGURED)
            return
        }
        conversation.connection = connection
        current = conversation
        mutableState.value = SessionState.Connecting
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

        override fun onFailed(error: LiveError) = onMain { finish(SessionState.Failed(error)) }

        override fun onClosed() = onMain { finish(SessionState.Idle) }

        // Audio events, on the audio threads.

        override fun onMicAudio(pcm: ByteArray) {
            connection?.sendAudio(pcm)
        }

        override fun onPlayingChanged(playing: Boolean) = onMain {
            mutableState.value = if (playing) SessionState.Speaking else SessionState.Listening
        }

        override fun onAudioLost() = onMain { finish(SessionState.Failed(LiveError.AUDIO)) }

        /** Runs [action] on the main thread unless this conversation has already ended. */
        private fun onMain(action: () -> Unit) {
            mainHandler.post { if (current === this) action() }
        }
    }
}
