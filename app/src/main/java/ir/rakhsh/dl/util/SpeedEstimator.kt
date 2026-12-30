package ir.rakhsh.dl.util

/**
 * Turns a monotonically growing byte counter into a readable speed.
 *
 * The old code compared two snapshots of the parts table; a dynamic split or a stream reset
 * could make that sum dip for a tick and leave the UI stuck on a dash. This estimator only
 * looks at the counter the workers actually bump, ignores a stale (non-growing) tick, and
 * smooths the result with a short moving average so the number does not flicker.
 *
 * Not thread-safe on purpose: the engine ticker and each stream download own their instance.
 */
class SpeedEstimator(private val windowWeight: Int = 2) {
    private var lastBytes: Long = -1L
    private var lastAt: Long = -1L
    private var smoothed: Long = 0L

    /** Feeds the current byte counter. Returns bytes per second, or the last value on a stall. */
    fun update(bytes: Long, nowMs: Long): Long {
        val previousBytes = lastBytes
        val previousAt = lastAt
        if (previousBytes < 0 || previousAt < 0) {
            lastBytes = bytes
            lastAt = nowMs
            return 0L
        }
        val elapsed = nowMs - previousAt
        if (elapsed <= 0) return smoothed
        val delta = bytes - previousBytes
        lastBytes = bytes
        lastAt = nowMs
        if (delta <= 0) {
            // Keep the smoothed value for one quiet tick instead of flashing a dash.
            smoothed = smoothed * windowWeight / (windowWeight + 1)
            return smoothed
        }
        val instant = delta * 1000L / elapsed
        smoothed = if (smoothed <= 0L) {
            instant
        } else {
            (smoothed * windowWeight + instant) / (windowWeight + 1)
        }
        return smoothed
    }

    fun reset() {
        lastBytes = -1L
        lastAt = -1L
        smoothed = 0L
    }
}
