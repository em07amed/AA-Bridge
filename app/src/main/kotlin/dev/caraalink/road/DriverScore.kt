package dev.caraalink.road

import kotlin.math.min
import kotlin.math.roundToInt

/**
 * How well a drive went, 0-100: points off for time over the limit, each stretch over it,
 * hard stops, hard starts and a very high top speed. Rates are per 10 km (short drives
 * count as 5 km so one hard stop in a car park doesn't sink the score). [reasons] are the
 * biggest deductions, largest first, for the tip under the score.
 */
data class DriverScore(val value: Int, val reasons: List<Reason>) {
    enum class Reason { SPEEDING_TIME, SPEEDING_STRETCHES, HARSH_BRAKES, HARSH_ACCELS, TOP_SPEED }

    enum class Grade { EXCELLENT, GOOD, FAIR, POOR }

    val grade: Grade
        get() = when {
            value >= 85 -> Grade.EXCELLENT
            value >= 70 -> Grade.GOOD
            value >= 50 -> Grade.FAIR
            else -> Grade.POOR
        }

    companion object {
        fun of(t: TripRecord): DriverScore? {
            val brakes = t.harshBrakes ?: return null
            val accels = t.harshAccels ?: return null
            val overSecs = t.overSecs ?: return null
            val durationSecs = ((t.end - t.start) / 1000.0).coerceAtLeast(60.0)
            val per10 = 10.0 / (t.meters / 1000).coerceAtLeast(5.0)
            val off = linkedMapOf(
                Reason.SPEEDING_TIME to min(35.0, overSecs / durationSecs * 150),
                Reason.SPEEDING_STRETCHES to min(15.0, t.overCount * per10 * 3),
                Reason.HARSH_BRAKES to min(25.0, brakes * per10 * 8),
                Reason.HARSH_ACCELS to min(15.0, accels * per10 * 5),
                Reason.TOP_SPEED to min(15.0, (t.maxKmh - 140).coerceAtLeast(0) / 2.0),
            )
            val value = (100 - off.values.sum()).roundToInt().coerceIn(0, 100)
            val reasons = off.filter { it.value >= 3 }.entries.sortedByDescending { it.value }.map { it.key }
            return DriverScore(value, reasons)
        }
    }
}
