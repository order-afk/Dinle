package app.dinle.playback

import app.dinle.core.model.ReadingPosition

/** The slice of PositionRepository that playback writes through (§3.1 single write path). */
interface PositionWriter {
    /** Debounced: keeps only the latest. */
    fun save(position: ReadingPosition)

    /** Writes the pending position now (pause, stop, end, service death). */
    suspend fun flush()
}
