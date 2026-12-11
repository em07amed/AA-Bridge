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
    /** Hard stops, hard starts and seconds over the limit; null on drives saved before the score. */
    val harshBrakes: Int? = null,
    val harshAccels: Int? = null,
    val overSecs: Int? = null,
) {
    /** The driver's score for this drive, 0-100, or null on drives saved before the score. */
    val score: DriverScore? get() = DriverScore.of(this)
}

/** Totals for one calendar month of the history. */
data class MonthTotals(val year: Int, val month: Int, val trips: Int, val meters: Double, val litres: Double, val cost: Double)

/** Days, weeks (Saturday to Friday) or months, for the charts. */
enum class Period { DAY, WEEK, MONTH }

/** The drives that started in one day, week or month; [start] is its first day. */
data class Bucket(val start: java.time.LocalDate, val trips: List<TripRecord>) {
    val meters get() = trips.sumOf { it.meters }
    val minutes get() = trips.sumOf { (it.end - it.start) / 60_000.0 }
    val cost get() = trips.sumOf { it.cost }
    val litres get() = trips.sumOf { it.litres }
    /** Average score, weighted by distance, of the drives that have one. */
    val score: Double? get() {
        val scored = trips.mapNotNull { t -> t.score?.let { it.value to t.meters.coerceAtLeast(1.0) } }
        if (scored.isEmpty()) return null
        return scored.sumOf { it.first * it.second } / scored.sumOf { it.second }
    }
}

object TripStats {
    /**
     * The last [count] days, weeks or months up to [today], oldest first, each with its drives
     * (empty ones included, so the chart shows the gaps).
     */
    fun buckets(trips: List<TripRecord>, period: Period, count: Int, today: java.time.LocalDate, zone: java.time.ZoneId): List<Bucket> {
        fun startOf(d: java.time.LocalDate): java.time.LocalDate = when (period) {
            Period.DAY -> d
            Period.WEEK -> d.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.SATURDAY))
            Period.MONTH -> d.withDayOfMonth(1)
        }
        fun step(d: java.time.LocalDate, n: Long): java.time.LocalDate = when (period) {
            Period.DAY -> d.minusDays(n)
            Period.WEEK -> d.minusWeeks(n)
            Period.MONTH -> d.minusMonths(n)
        }
        val last = startOf(today)
        val starts = (count - 1 downTo 0).map { step(last, it.toLong()) }
        val byStart = trips.groupBy { startOf(java.time.Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate()) }
        return starts.map { Bucket(it, byStart[it].orEmpty().sortedBy { t -> t.start }) }
    }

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

