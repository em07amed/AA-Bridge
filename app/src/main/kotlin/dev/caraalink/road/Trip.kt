package dev.caraalink.road

/**
 * One drive, from moving off to parking: what the summary on the car screen
 * and the phone notification show. Pure, so it is unit-tested on the JVM.
 */
class Trip(val startedAt: Long) {
    var meters = 0.0
        private set
    var maxKmh = 0.0
        private set
    /** Times the speed went over the limit (one per stretch, not per second). */
    var overCount = 0
        private set
    var cameras = 0
        private set
    var endedAt = startedAt
        private set
    private var prev: LatLon? = null

    /** Hard stops: speed falling by [HARSH_BRAKE] km/h a second or more (counted once per 5 s). */
    var harshBrakes = 0
        private set
    /** Hard starts: speed rising by [HARSH_ACCEL] km/h a second or more. */
    var harshAccels = 0
        private set
    /** Time spent over the limit, ms. */
    var overMs = 0L
        private set
    private var prevKmh: Double? = null
    private var lastHarsh = -60_000L

    /**
     * A GPS fix while the trip runs; [speeding] is true while over the limit. Jumps (a fix after a
     * tunnel, a bad fix) are not counted as driven.
     */
    fun add(at: LatLon, kmh: Double, now: Long, speeding: Boolean = false) {
        val dtMs = now - endedAt
        prevKmh?.let { before ->
            if (dtMs in 500..4_000) {
                val rate = (kmh - before) / (dtMs / 1000.0)
                if (now - lastHarsh >= 5_000) {
                    if (rate <= -HARSH_BRAKE) { harshBrakes++; lastHarsh = now }
                    else if (rate >= HARSH_ACCEL) { harshAccels++; lastHarsh = now }
                }
            }
            if (speeding && dtMs in 0..5_000) overMs += dtMs
        }
        prevKmh = kmh
        val p = prev
        if (p != null) {
            val d = RoadMath.distanceM(p, at)
            val secs = (now - endedAt) / 1000.0
            // At most ~200 km/h between fixes, plus a little GPS noise.
            if (d <= 15 + secs * 56) meters += d
        }
        prev = at
        endedAt = now

        if (kmh > maxKmh) maxKmh = kmh
    }

    /** Fuel burned, from the OBD adapter's fuel flow; 0 without one. */
    var litres = 0.0
        private set

    /** [lph] litres per hour for [secs] seconds. Gaps longer than 10 s (adapter dropped) are not guessed. */
    fun addFuel(lph: Double, secs: Double) {
        if (secs in 0.0..10.0 && lph in 0.0..60.0) litres += lph * secs / 3600
    }

    /** Average litres per 100 km, once there is enough distance and fuel to mean something. */
    val litresPer100: Double? get() = if (meters >= 1_000 && litres > 0) litres / (meters / 1000) * 100 else null

    fun overLimit() { overCount++ }

    fun camera() { cameras++ }

    val minutes: Int get() = ((endedAt - startedAt) / 60_000).toInt()

    /** Too short to be worth a summary: moving the car in a car park. */
    val worthSummary: Boolean get() = meters >= 500

    companion object {
        /** km/h lost per second that counts as a hard stop (about 0.34 g). */
        const val HARSH_BRAKE = 12.0
        /** km/h gained per second that counts as a hard start (about 0.31 g). */
        const val HARSH_ACCEL = 11.0

        /** "12.4" km, one decimal under 100 km. */
        fun km(meters: Double): String {
            val km = meters / 1000
            return if (km < 100) String.format(java.util.Locale.US, "%.1f", km) else km.toInt().toString()
        }

        /** "25 min" or "1:05". */
        fun duration(minutes: Int): String =
            if (minutes < 60) minutes.toString() else String.format(java.util.Locale.US, "%d:%02d", minutes / 60, minutes % 60)
    }
}
