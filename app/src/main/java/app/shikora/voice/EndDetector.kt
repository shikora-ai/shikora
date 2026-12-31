package app.shikora.voice

/**
 * Decides when a conversation is over: after a goodbye or a long silence.
 * Times are in milliseconds from any steady clock. Use from one thread.
 */
class EndDetector(startMs: Long) {
    private var lastActivityMs = startMs
    private var assistantSpeaking = false
    private var userSpeaking = false
    private var goodbyeMs: Long? = null

    fun onAssistantSpeaking(speaking: Boolean, nowMs: Long) {
        assistantSpeaking = speaking
        lastActivityMs = nowMs
    }

    fun onUserSpeaking(speaking: Boolean, nowMs: Long) {
        userSpeaking = speaking
        lastActivityMs = nowMs
    }

    /** The model ended the conversation; its last words may still be playing or on their way. */
    fun onGoodbye(nowMs: Long) {
        if (goodbyeMs == null) goodbyeMs = nowMs
        lastActivityMs = nowMs
    }

    fun isOver(nowMs: Long): Boolean {
        val quietMs = nowMs - lastActivityMs
        goodbyeMs?.let { goodbye ->
            return nowMs - goodbye >= MAX_GOODBYE_MS ||
                (!assistantSpeaking && quietMs >= GOODBYE_QUIET_MS)
        }
        return when {
            assistantSpeaking -> false
            // Also ends when background noise is mistaken for a voice that never stops.
            userSpeaking -> quietMs >= MAX_USER_TURN_MS
            else -> quietMs >= SILENCE_MS
        }
    }

    companion object {
        const val SILENCE_MS = 30_000L
        const val MAX_USER_TURN_MS = 180_000L
        const val GOODBYE_QUIET_MS = 2_500L
        const val MAX_GOODBYE_MS = 15_000L
    }
}
