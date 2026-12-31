package app.shikora.voice

/** The part of an assistant message the user actually heard before interrupting. */
data class HeardAudio(val itemId: String, val contentIndex: Int, val heardMs: Int)

/**
 * Maps the speaker position to assistant messages. The server sends audio faster than real time,
 * so on an interruption we have to work out which part was really played.
 *
 * Positions are in frames, counted from the last [interrupt]. Not thread-safe.
 */
class PlaybackLedger(private val sampleRate: Int) {
    private class Segment(
        val itemId: String,
        val contentIndex: Int,
        val start: Long,
        var end: Long,
    )

    private val segments = mutableListOf<Segment>()
    private var queuedFrames = 0L

    fun add(itemId: String, contentIndex: Int, frames: Int) {
        val end = queuedFrames + frames
        val last = segments.lastOrNull()
        if (last != null && last.itemId == itemId && last.contentIndex == contentIndex) {
            last.end = end
        } else {
            segments += Segment(itemId, contentIndex, queuedFrames, end)
        }
        queuedFrames = end
    }

    fun isFinished(playedFrames: Long): Boolean = playedFrames >= queuedFrames

    /** Returns every message with unplayed audio, then starts counting from zero again. */
    fun interrupt(playedFrames: Long): List<HeardAudio> {
        val cut = segments.filter { it.end > playedFrames }.map {
            val heardFrames = (playedFrames - it.start).coerceAtLeast(0)
            HeardAudio(it.itemId, it.contentIndex, (heardFrames * 1000 / sampleRate).toInt())
        }
        segments.clear()
        queuedFrames = 0
        return cut
    }
}
