package app.shikora.voice

import app.shikora.voice.EndDetector.Companion.GOODBYE_QUIET_MS
import app.shikora.voice.EndDetector.Companion.MAX_GOODBYE_MS
import app.shikora.voice.EndDetector.Companion.MAX_USER_TURN_MS
import app.shikora.voice.EndDetector.Companion.SILENCE_MS
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EndDetectorTest {
    private val detector = EndDetector(startMs = 0)

    @Test
    fun `ends after a long silence`() {
        assertFalse(detector.isOver(SILENCE_MS - 1))
        assertTrue(detector.isOver(SILENCE_MS))
    }

    @Test
    fun `counts silence from the last time anyone spoke`() {
        detector.onUserSpeaking(true, 20_000)
        detector.onUserSpeaking(false, 25_000)
        detector.onAssistantSpeaking(true, 26_000)
        assertFalse(detector.isOver(200_000))
        detector.onAssistantSpeaking(false, 200_000)
        assertFalse(detector.isOver(200_000 + SILENCE_MS - 1))
        assertTrue(detector.isOver(200_000 + SILENCE_MS))
    }

    @Test
    fun `lets the user talk for a long time but not forever`() {
        detector.onUserSpeaking(true, 0)
        assertFalse(detector.isOver(SILENCE_MS * 2))
        assertTrue(detector.isOver(MAX_USER_TURN_MS))
    }

    @Test
    fun `finishes the goodbye before ending`() {
        detector.onAssistantSpeaking(true, 1_000)
        detector.onGoodbye(1_100)
        assertFalse(detector.isOver(4_000))
        detector.onAssistantSpeaking(false, 4_000)
        assertFalse(detector.isOver(4_000 + GOODBYE_QUIET_MS - 1))
        assertTrue(detector.isOver(4_000 + GOODBYE_QUIET_MS))
    }

    @Test
    fun `does not let a goodbye run on`() {
        detector.onAssistantSpeaking(true, 1_000)
        detector.onGoodbye(1_000)
        assertTrue(detector.isOver(1_000 + MAX_GOODBYE_MS))
    }
}
