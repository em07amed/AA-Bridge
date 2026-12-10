package dev.caraalink.road

import dev.caraalink.obd.Dtc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class ExtrasTest {
    private fun hm(h: Double) = String.format("%d:%02d", h.toInt(), Math.round((h - h.toInt()) * 60).toInt())

    @Test
    fun prayerTimesCairoMatchThePublishedTimetable() {
        // Published for Cairo, 9 December: Fajr 5:07, Dhuhr 11:47, Asr 2:36 pm, Maghrib 4:55 pm.
        val t = PrayerTimes.times(30.0444, 31.2357, 2026, 12, 9, 2.0)
        fun near(p: PrayerTimes.Prayer, expected: Double) =
            assertTrue("$p ${hm(t.getValue(p))}", kotlin.math.abs(t.getValue(p) - expected) <= 3.0 / 60)
        near(PrayerTimes.Prayer.FAJR, 5 + 7 / 60.0)
        near(PrayerTimes.Prayer.DHUHR, 11 + 47 / 60.0)
        near(PrayerTimes.Prayer.ASR, 14 + 36 / 60.0)
        near(PrayerTimes.Prayer.MAGHRIB, 16 + 55 / 60.0)
        assertTrue(t.getValue(PrayerTimes.Prayer.ISHA) in 18.0..18.6)
    }

    @Test
    fun nextPrayerRollsOverToTomorrowsFajr() {
        val cairo = TimeZone.getTimeZone("Africa/Cairo")
        val cal = java.util.Calendar.getInstance(cairo).apply { clear(); set(2026, 11, 9, 23, 0) }
        val (p, at) = PrayerTimes.next(30.0444, 31.2357, cal.timeInMillis, cairo)
        assertEquals(PrayerTimes.Prayer.FAJR, p)
        assertTrue(at - cal.timeInMillis in 5 * 3_600_000L..7 * 3_600_000L)
        cal.set(java.util.Calendar.HOUR_OF_DAY, 13)
        assertEquals(PrayerTimes.Prayer.ASR, PrayerTimes.next(30.0444, 31.2357, cal.timeInMillis, cairo).first)
    }

    @Test
    fun troubleCodesFromCanAndOlderReplies() {
        assertEquals(listOf("P0301", "P0420"), Dtc.parse("430203010420"))              // CAN single frame: count then codes
        assertEquals(listOf("P0133"), Dtc.parse("43013300000000"))                      // ISO 9141: three per line
        assertEquals(listOf("P0171", "P0300", "C0035"), Dtc.parse("00A\n0:43030171030040\n1:35000000000000"))
        assertEquals(emptyList<String>(), Dtc.parse("NO DATA"))
        assertEquals("U0100", Dtc.code(0xC1, 0x00))
        assertEquals(true to 2, Dtc.milStatus("410182070000"))
        assertTrue(Dtc.meaning("P0301").contains("السلندر الأول"))
        assertTrue(Dtc.meaning("P0399").contains("الإشعال"))
    }

    @Test
    fun monthlyTotalsAndOil() {
        val cairo = TimeZone.getTimeZone("Africa/Cairo")
        fun at(m: Int, d: Int) = java.util.Calendar.getInstance(cairo).apply { clear(); set(2026, m - 1, d, 9, 0) }.timeInMillis
        val trips = listOf(
            TripRecord(at(11, 30), at(11, 30) + 600_000, 5_000.0, 80, 1, 0.4, 9.6),
            TripRecord(at(12, 1), at(12, 1) + 600_000, 12_000.0, 95, 0, 0.9, 21.6),
            TripRecord(at(12, 8), at(12, 8) + 600_000, 8_000.0, 70, 2, 0.6, 14.4),
        )
        val months = TripStats.byMonth(trips, cairo)
        assertEquals(12, months[0].first.month)
        assertEquals(2, months[0].first.trips)
        assertEquals(20_000.0, months[0].first.meters, 0.1)
        assertEquals(36.0, months[0].first.cost, 0.01)
        assertEquals(1, months[1].first.trips)
        assertEquals(24.0, TripStats.cost(1.0, 24.0), 0.0)
        assertEquals(400.0, TripStats.oilRemainingKm(54_600.0, 50_000.0, 5_000.0), 0.01)
        assertEquals(-100.0, TripStats.oilRemainingKm(55_100.0, 50_000.0, 5_000.0), 0.01)
    }

    @Test
    fun skyFromWeatherCode() {
        assertEquals(Sky.CLEAR, Sky.of(0))
        assertEquals(Sky.PARTLY, Sky.of(2))
        assertEquals(Sky.FOG, Sky.of(45))
        assertEquals(Sky.RAIN, Sky.of(63))
        assertEquals(Sky.RAIN, Sky.of(81))
        assertEquals(Sky.STORM, Sky.of(95))
        assertEquals("🌙", Sky.CLEAR.emoji(false))
    }

    @Test
    fun tripKeepsAThinnedRoute() {
        val t = Trip(0)
        var lon = 31.3700
        for (sec in 0 until 600) { // 10 minutes at ~36 km/h: ~10 m per fix
            t.add(LatLon(31.04, lon), 36.0, sec * 1000L)
            lon += 10.0 / (111_320 * Math.cos(Math.toRadians(31.04)))
        }
        // ~6 km with a point every 30-40 m (fixes are 10 m apart).
        assertTrue("${t.track.size}", t.track.size in 140..210)
        assertEquals(31.3700, t.track.first().lon, 1e-9)
    }
}
