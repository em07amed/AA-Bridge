package dev.caraalink.road

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Dates the driver keeps for the car (registration renewal, insurance, inspection,
 * next wash), stored as "yyyy-MM-dd". A reminder is due from [WARN_DAYS] days before
 * until the date has been changed. Pure, so it is unit-tested.
 */
enum class CarDate(val key: String) {
    LICENSE("remind_license"),
    INSURANCE("remind_insurance"),
    INSPECTION("remind_inspection"),
    WASH("remind_wash");

    companion object {
        const val WARN_DAYS = 7L

        fun parse(text: String?): LocalDate? = text?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

        /** Days from [today] to [date]; negative once it has passed. */
        fun daysLeft(date: LocalDate, today: LocalDate): Long = ChronoUnit.DAYS.between(today, date)

        /** The dates due within [WARN_DAYS] (or already past), soonest first. */
        fun due(dates: Map<CarDate, LocalDate>, today: LocalDate): List<Pair<CarDate, Long>> =
            dates.map { (k, d) -> k to daysLeft(d, today) }.filter { it.second <= WARN_DAYS }.sortedBy { it.second }
    }
}
