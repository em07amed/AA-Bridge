package dev.caraalink.road

import android.icu.util.IslamicCalendar
import java.util.Date

/**
 * Today's Hijri date for the strip ("19 جمادى الآخرة"), from Android's own Umm al-Qura
 * calendar. Egypt's Dar al-Ifta can be a day apart at the start of a month (it goes by
 * the moon sighting). Worked out at most once a minute.
 */
object Hijri {
    private val MONTHS = listOf(
        "محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة",
        "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة",
    )

    private var cachedAt = 0L
    private var cached: String? = null

    fun today(now: Long): String? {
        if (now - cachedAt < 60_000 && cached != null) return cached
        cachedAt = now
        cached = runCatching {
            val cal = IslamicCalendar()
            cal.calculationType = IslamicCalendar.CalculationType.ISLAMIC_UMALQURA
            cal.time = Date(now)
            "${cal.get(IslamicCalendar.DAY_OF_MONTH)} ${MONTHS[cal.get(IslamicCalendar.MONTH)]}"
        }.getOrNull()
        return cached
    }
}
