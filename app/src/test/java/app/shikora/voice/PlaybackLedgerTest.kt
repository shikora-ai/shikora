package app.shikora.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackLedgerTest {
    private val ledger = PlaybackLedger(sampleRate = 24_000)

    @Test
    fun `reports how much of the message was heard`() {
        ledger.add("a", 0, 24_000)
        ledger.add("a", 0, 24_000)
        assertEquals(listOf(HeardAudio("a", 0, 1_500)), ledger.interrupt(36_000))
    }

    @Test
    fun `leaves fully played messages alone`() {
        ledger.add("a", 0, 24_000)
        assertTrue(ledger.isFinished(24_000))
        assertEquals(emptyList<HeardAudio>(), ledger.interrupt(24_000))
    }

    @Test
    fun `cuts the playing message and drops the queued one`() {
        ledger.add("a", 0, 24_000)
        ledger.add("b", 0, 24_000)
        ledger.add("c", 0, 24_000)
        assertEquals(
            listOf(HeardAudio("b", 0, 500), HeardAudio("c", 0, 0)),
            ledger.interrupt(36_000),
        )
    }

    @Test
    fun `counts from zero after an interruption`() {
        ledger.add("a", 0, 24_000)
        ledger.interrupt(12_000)
        assertTrue(ledger.isFinished(0))
        ledger.add("b", 0, 24_000)
        assertFalse(ledger.isFinished(12_000))
        assertEquals(listOf(HeardAudio("b", 0, 250)), ledger.interrupt(6_000))
    }
}
