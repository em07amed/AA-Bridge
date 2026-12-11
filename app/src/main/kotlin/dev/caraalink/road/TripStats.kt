package dev.caraalink.road

import java.util.Calendar

/** One finished drive, as kept in the trip history. */
data class TripRecord(
    val start: Long,
    val end: Long,
    val meters: Double,
    val maxKmh: Int,
    val overCount: Int,
    /** Fuel burned, from the OBD adapter; 0 without one. */
    val litres: Double,
    /** Cost of that fuel, in pounds, at the price set when the drive ended. */
    val cost: Double,
)

/** Totals for one calendar month of the history. */
data class MonthTotals(val year: Int, val month: Int, val trips: Int, val meters: Double, val litres: Double, val cost: Double)

object TripStats {
    /** Months, newest first, each with its drives. */
    fun byMonth(trips: List<TripRecord>, zone: java.util.TimeZone): List<Pair<MonthTotals, List<TripRecord>>> {
        val cal = Calendar.getInstance(zone)
        return trips.sortedByDescending { it.start }
            .groupBy { cal.timeInMillis = it.start; cal.get(Calendar.YEAR) * 100 + cal.get(Calendar.MONTH) + 1 }
            .map { (ym, list) ->
                MonthTotals(ym / 100, ym % 100, list.size, list.sumOf { it.meters }, list.sumOf { it.litres }, list.sumOf { it.cost }) to list
            }
    }

    /** Drives that started on the day [year]-[month]-[day] (month 1-12) in [zone], newest first. */
    fun onDay(trips: List<TripRecord>, year: Int, month: Int, day: Int, zone: java.util.TimeZone): List<TripRecord> {
        val cal = Calendar.getInstance(zone)
        return trips.filter {
            cal.timeInMillis = it.start
            cal.get(Calendar.YEAR) == year && cal.get(Calendar.MONTH) + 1 == month && cal.get(Calendar.DAY_OF_MONTH) == day
        }.sortedByDescending { it.start }
    }

    /** Pounds for [litres] at [pricePerLitre]. */
    fun cost(litres: Double, pricePerLitre: Double): Double = litres * pricePerLitre

    /** Kilometres left to the next oil change at [odometerKm] (negative when overdue). */
    fun oilRemainingKm(odometerKm: Double, lastChangeKm: Double, intervalKm: Double): Double =
        lastChangeKm + intervalKm - odometerKm
}

