package dev.caraalink.road

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/**
 * Prayer times from the sun's position, worked out on the phone (no network),
 * with the Egyptian General Authority of Survey method: Fajr at 19.5°, Isha at
 * 17.5°, standard Asr. The same calculation as PrayTimes.org. Pure, so it is
 * unit-tested.
 */
object PrayerTimes {
    enum class Prayer { FAJR, DHUHR, ASR, MAGHRIB, ISHA }

    private const val FAJR_ANGLE = 19.5
    private const val ISHA_ANGLE = 17.5

    /** Local clock hours (e.g. 14.6 = 14:36) for [year]-[month]-[day] at [lat], [lon], [tzHours] from UTC. */
    fun times(lat: Double, lon: Double, year: Int, month: Int, day: Int, tzHours: Double): Map<Prayer, Double> {
        val jd = julian(year, month, day) - lon / (15 * 24)
        fun noon(t: Double) = fixHour(12 - sun(jd + t).second)
        fun angleTime(angle: Double, t: Double, before: Boolean): Double {
            val decl = sun(jd + t).first
            val n = noon(t)
            val x = (-dsin(angle) - dsin(decl) * dsin(lat)) / (dcos(decl) * dcos(lat))
            val tt = dacos(x.coerceIn(-1.0, 1.0)) / 15
            return n + if (before) -tt else tt
        }
        fun asr(t: Double): Double {
            val decl = sun(jd + t).first
            val angle = -darccot(1 + dtan(abs(lat - decl)))
            return angleTime(angle, t, false)
        }
        val raw = mapOf(
            Prayer.FAJR to angleTime(FAJR_ANGLE, 5.0 / 24, true),
            Prayer.DHUHR to noon(12.0 / 24),
            Prayer.ASR to asr(13.0 / 24),
            Prayer.MAGHRIB to angleTime(0.833, 18.0 / 24, false),
            Prayer.ISHA to angleTime(ISHA_ANGLE, 18.0 / 24, false),
        )
        return raw.mapValues { (_, h) -> h + tzHours - lon / 15 }
    }

    /** The next prayer after [now] and its time (epoch ms), in [zone]. */
    fun next(lat: Double, lon: Double, now: Long, zone: TimeZone): Pair<Prayer, Long> {
        for (dayOffset in 0..1) {
            val cal = Calendar.getInstance(zone).apply {
                timeInMillis = now
                add(Calendar.DAY_OF_MONTH, dayOffset)
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            val midnight = cal.timeInMillis
            val tz = zone.getOffset(midnight + 12 * 3_600_000L) / 3_600_000.0
            val t = times(lat, lon, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH), tz)
            for (p in Prayer.values()) {
                val at = midnight + (t.getValue(p) * 3_600_000).toLong()
                if (at > now) return p to at
            }
        }
        error("no prayer in two days")
    }

    // --- sun position (degrees) ---

    /** Declination and equation of time for Julian day [jd]. */
    private fun sun(jd: Double): Pair<Double, Double> {
        val d = jd - 2451545.0
        val g = fixAngle(357.529 + 0.98560028 * d)
        val q = fixAngle(280.459 + 0.98564736 * d)
        val l = fixAngle(q + 1.915 * dsin(g) + 0.020 * dsin(2 * g))
        val e = 23.439 - 0.00000036 * d
        val ra = darctan2(dcos(e) * dsin(l), dcos(l)) / 15
        val eqt = q / 15 - fixHour(ra)
        val decl = darcsin(dsin(e) * dsin(l))
        return decl to eqt
    }

    private fun julian(year: Int, month: Int, day: Int): Double {
        var y = year
        var m = month
        if (m <= 2) { y -= 1; m += 12 }
        val a = floor(y / 100.0)
        val b = 2 - a + floor(a / 4)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + day + b - 1524.5
    }

    private fun dsin(d: Double) = sin(Math.toRadians(d))
    private fun dcos(d: Double) = cos(Math.toRadians(d))
    private fun dtan(d: Double) = tan(Math.toRadians(d))
    private fun darcsin(x: Double) = Math.toDegrees(asin(x))
    private fun dacos(x: Double) = Math.toDegrees(acos(x))
    private fun darctan2(y: Double, x: Double) = Math.toDegrees(atan2(y, x))
    private fun darccot(x: Double) = Math.toDegrees(atan(1 / x))
    private fun fixAngle(a: Double) = a - 360 * floor(a / 360)
    private fun fixHour(a: Double) = a - 24 * floor(a / 24)
}
