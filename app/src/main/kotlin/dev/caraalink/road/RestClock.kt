package dev.caraalink.road

/**
 * Time behind the wheel without a real break: a stop of [BREAK_MS] or more starts it
 * again. [tick] says when to suggest a rest: at [FIRST_MS] of driving, then every
 * [AGAIN_MS]. Pure, so it is unit-tested.
 */
class RestClock {
    private var drivingSince = 0L
    private var stoppedSince = 0L
    private var nextAt = FIRST_MS

    /** Minutes driven so far without a break. */
    var drivenMs = 0L
        private set

    /** One GPS fix; true when it is time to say "take a break". */
    fun tick(now: Long, moving: Boolean): Boolean {
        if (moving) {
            if (stoppedSince != 0L && now - stoppedSince >= BREAK_MS) reset()
            stoppedSince = 0L
            if (drivingSince == 0L) drivingSince = now
        } else if (drivingSince != 0L && stoppedSince == 0L) {
            stoppedSince = now
        }
        if (drivingSince == 0L) return false
        // Short stops (lights, traffic) count as driving: only a real break resets it.
        drivenMs = (if (stoppedSince != 0L) stoppedSince else now) - drivingSince
        if (moving && drivenMs >= nextAt) {
            nextAt += AGAIN_MS
            return true
        }
        return false
    }

    private fun reset() {
        drivingSince = 0L
        drivenMs = 0L
        nextAt = FIRST_MS
    }

    companion object {
        const val FIRST_MS = 2 * 3_600_000L
        const val AGAIN_MS = 3_600_000L
        const val BREAK_MS = 15 * 60_000L
    }
}
