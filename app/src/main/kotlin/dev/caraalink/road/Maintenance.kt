package dev.caraalink.road

import java.time.LocalDate

/** Kinds of car work; the label is a string resource looked up by the screen. */
enum class ServiceKind { OIL, AIR_FILTER, AC_FILTER, BRAKES, PLUGS, TIRES, BATTERY, COOLANT, GEARBOX_OIL, BELT, SERVICE, OTHER }

/**
 * One piece of car work. Done work has the [date] and [km] it was done at; planned work
 * ([planned] = true) has a [date] and/or [km] it is due at. [cost] is in pounds (planned: an estimate).
 */
data class ServiceRecord(
    val id: Long,
    val kind: ServiceKind,
    val planned: Boolean,
    val date: LocalDate? = null,
    val km: Int? = null,
    val cost: Double = 0.0,
    val notes: String = "",
)

object Maintenance {
    /** Done work, newest first. */
    fun history(all: List<ServiceRecord>): List<ServiceRecord> =
        all.filter { !it.planned }.sortedWith(compareByDescending<ServiceRecord> { it.date }.thenByDescending { it.km })

    /** Planned work, soonest first: by km left when known, else by days left. */
    fun upcoming(all: List<ServiceRecord>, odometerKm: Double?, today: LocalDate): List<ServiceRecord> =
        all.filter { it.planned }.sortedBy { dueScore(it, odometerKm, today) }

    /** A rough "how soon" for sorting: km left, or days left × 30 km. */
    private fun dueScore(r: ServiceRecord, odo: Double?, today: LocalDate): Double {
        val byKm = if (r.km != null && odo != null) r.km - odo else null
        val byDays = r.date?.let { java.time.temporal.ChronoUnit.DAYS.between(today, it) * 30.0 }
        return listOfNotNull(byKm, byDays).minOrNull() ?: Double.MAX_VALUE
    }

    /** Planned work that is due within [kmAhead] km or [daysAhead] days (or overdue). */
    fun due(all: List<ServiceRecord>, odometerKm: Double?, today: LocalDate, kmAhead: Int = 500, daysAhead: Long = 7): List<ServiceRecord> =
        all.filter { r ->
            r.planned && (
                (r.km != null && odometerKm != null && r.km - odometerKm <= kmAhead) ||
                    (r.date != null && !r.date.isAfter(today.plusDays(daysAhead)))
                )
        }

    /** Money spent on done work in [year]. */
    fun spentIn(all: List<ServiceRecord>, year: Int): Double = all.filter { !it.planned && it.date?.year == year }.sumOf { it.cost }

    /** Money spent on all done work. */
    fun spent(all: List<ServiceRecord>): Double = all.filter { !it.planned }.sumOf { it.cost }

    /** The newest done oil change, if any. */
    fun lastOil(all: List<ServiceRecord>): ServiceRecord? = history(all).firstOrNull { it.kind == ServiceKind.OIL }

    /** Where the next oil change is due: the driver's own figure, else the last one plus the interval. */
    fun nextOilKm(lastKm: Double?, intervalKm: Double, override: Double?): Double? = override ?: lastKm?.plus(intervalKm)
}
