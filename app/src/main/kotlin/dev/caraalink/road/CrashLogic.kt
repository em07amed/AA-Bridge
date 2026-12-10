package dev.caraalink.road

/**
 * Decides whether the car may have crashed: a jolt of [IMPACT_G] or more on the phone
 * while moving at [MIN_KMH] or faster, followed within [STOP_WITHIN_MS] by the car
 * standing still. Hard braking alone (under 1 g) never gets near the jolt; a phone
 * dropped in a parked car fails the speed test. Pure, so it is unit-tested.
 */
class CrashLogic {
    private var impactAt = 0L
    private var lastKmh = 0.0

    /** A GPS speed. Returns true once, when an impact is followed by a stop. */
    fun onSpeed(now: Long, kmh: Double): Boolean {
        lastKmh = kmh
        if (impactAt == 0L) return false
        if (now - impactAt > STOP_WITHIN_MS) {
            impactAt = 0L
            return false
        }
        if (kmh <= STOPPED_KMH) {
            impactAt = 0L
            return true
        }
        return false
    }

    /** An acceleration sample, in g, without gravity. */
    fun onJolt(now: Long, g: Double) {
        if (g >= IMPACT_G && lastKmh >= MIN_KMH && impactAt == 0L) impactAt = now
    }

    companion object {
        const val IMPACT_G = 4.0
        const val MIN_KMH = 25.0
        const val STOPPED_KMH = 5.0
        const val STOP_WITHIN_MS = 10_000L
        /** Time to answer "are you OK?" before the message goes out. */
        const val ANSWER_MS = 60_000L
    }
}
