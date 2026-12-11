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
        val dec1 = TripStats.onDay(trips, 2026, 12, 1, cairo)
        assertEquals(1, dec1.size)
        assertEquals(12_000.0, dec1[0].meters, 0.1)
        assertEquals(0, TripStats.onDay(trips, 2026, 12, 2, cairo).size)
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
    fun restAfterTwoHoursThenEveryHourUntilABreak() {
        val c = RestClock()
        val min = 60_000L
        var said = mutableListOf<Long>()
        fun drive(from: Long, to: Long, moving: Boolean) {
            var t = from
            while (t < to) { if (c.tick(t, moving)) said += t / min; t += 10_000 }
        }
        drive(0, 110 * min, true)
        drive(110 * min, 115 * min, false)     // a 5-minute stop doesn't count as a break
        drive(115 * min, 190 * min, true)
        assertEquals(listOf(120L, 180L), said)
        drive(190 * min, 210 * min, false)     // a 20-minute break starts again
        said = mutableListOf()
        drive(210 * min, 320 * min, true)
        assertEquals(emptyList<Long>(), said)
        drive(320 * min, 335 * min, true)
        assertEquals(listOf(330L), said)
    }

    @Test
    fun carDatesDueWithinAWeek() {
        val today = java.time.LocalDate.of(2026, 12, 10)
        val due = CarDate.due(
            mapOf(
                CarDate.LICENSE to java.time.LocalDate.of(2026, 12, 15),
                CarDate.INSURANCE to java.time.LocalDate.of(2027, 3, 1),
                CarDate.WASH to java.time.LocalDate.of(2026, 12, 8),
            ),
            today,
        )
        assertEquals(listOf(CarDate.WASH to -2L, CarDate.LICENSE to 5L), due)
        assertEquals(java.time.LocalDate.of(2026, 12, 15), CarDate.parse("2026-12-15"))
        assertEquals(null, CarDate.parse("bad"))
    }

    @Test
    fun crashNeedsAJoltAtSpeedThenAStop() {
        val c = CrashLogic()
        c.onSpeed(0, 60.0)
        c.onJolt(500, 6.0)
        assertTrue(!c.onSpeed(1_000, 30.0))
        assertTrue(c.onSpeed(3_000, 2.0))            // stopped 2.5 s after the impact
        // Hard braking: under 1 g, no crash.
        val b = CrashLogic()
        b.onSpeed(0, 80.0); b.onJolt(100, 0.9)
        assertTrue(!b.onSpeed(4_000, 0.0))
        // A phone dropped while parked: big jolt, no speed.
        val d = CrashLogic()
        d.onSpeed(0, 0.0); d.onJolt(100, 8.0)
        assertTrue(!d.onSpeed(1_000, 0.0))
        // A pothole at speed and driving on: no stop within 10 s.
        val e = CrashLogic()
        e.onSpeed(0, 70.0); e.onJolt(100, 4.5)
        for (t in 1..12) assertTrue(!e.onSpeed(t * 1_000L, 65.0))
        assertTrue(!e.onSpeed(13_000, 0.0))
    }

    @Test
    fun licenceFieldsFromArabicDigits() {
        assertEquals("2027/07/25", LicenseInfo.westernDigits("٢٠٢٧/٠٧/٢٥"))
        assertEquals(java.time.LocalDate.of(2027, 7, 25), LicenseInfo.date("٢٠٢٧/٠٧/٢٥"))
        assertEquals(java.time.LocalDate.of(2027, 7, 25), LicenseInfo.date("25-07-2027"))
        assertEquals(java.time.LocalDate.of(2026, 7, 29), LicenseInfo.date("2026-07-29"))
        assertEquals(null, LicenseInfo.date("2027/02/30"))
        assertEquals(1332, LicenseInfo.number("١٣٣٢ سم٣"))
        assertEquals(4, LicenseInfo.number("٤ سلندر"))
        val car = LicenseInfo(make = "بروتون", model = "ساجا", year = 2027, cc = 1332)
        assertEquals("بروتون ساجا 2027", car.carName())
        assertEquals(1.332, car.litres()!!, 1e-9)
        assertEquals(null, LicenseInfo(cc = 40).litres())
    }

    @Test
    fun maintenanceLog() {
        val d = java.time.LocalDate.of(2026, 12, 11)
        val all = listOf(
            ServiceRecord(1, ServiceKind.OIL, false, d.minusMonths(5), 40_000, 1200.0),
            ServiceRecord(2, ServiceKind.OIL, false, d.minusMonths(1), 49_800, 1500.0),
            ServiceRecord(3, ServiceKind.BRAKES, false, java.time.LocalDate.of(2025, 3, 1), 30_000, 900.0),
            ServiceRecord(4, ServiceKind.PLUGS, true, null, 60_000, 400.0),
            ServiceRecord(5, ServiceKind.BATTERY, true, d.plusDays(3), null, 2500.0),
        )
        assertEquals(2L, Maintenance.lastOil(all)!!.id)
        assertEquals(2700.0, Maintenance.spentIn(all, 2026), 0.01)
        assertEquals(3600.0, Maintenance.spent(all), 0.01)
        assertEquals(listOf(5L, 4L), Maintenance.upcoming(all, 50_000.0, d).map { it.id })
        assertEquals(listOf(5L), Maintenance.due(all, 50_000.0, d).map { it.id })
        assertEquals(listOf(4L, 5L), Maintenance.due(all, 59_600.0, d).map { it.id })
        assertEquals(59_800.0, Maintenance.nextOilKm(49_800.0, 10_000.0, null)!!, 0.0)
        assertEquals(58_000.0, Maintenance.nextOilKm(49_800.0, 10_000.0, 58_000.0)!!, 0.0)
    }

    @Test
    fun driverScore() {
        val h = 3_600_000L
        val calm = TripRecord(0, h, 60_000.0, 110, 0, 0.0, 0.0, harshBrakes = 0, harshAccels = 0, overSecs = 0)
        assertEquals(100, calm.score!!.value)
        assertEquals(DriverScore.Grade.EXCELLENT, calm.score!!.grade)
        // 20 km, a quarter of the hour over the limit, 2 stretches, 3 hard stops, 1 hard start, 150 top.
        val rough = TripRecord(0, h, 20_000.0, 150, 2, 0.0, 0.0, harshBrakes = 3, harshAccels = 1, overSecs = 900)
        val s = rough.score!!
        // off: time min(35, .25*150=37.5)=35; stretches 2*.5*3=3; brakes 3*.5*8=12; accels 1*.5*5=2.5; top 5 → 57.5 → 42.5
        assertEquals(43, s.value)
        assertEquals(DriverScore.Grade.POOR, s.grade)
        assertEquals(DriverScore.Reason.SPEEDING_TIME, s.reasons.first())
        assertEquals(null, TripRecord(0, h, 1.0, 1, 0, 0.0, 0.0).score)
        // Hard stop detection from GPS speeds.
        val t = Trip(0)
        t.add(LatLon(30.0, 31.0), 80.0, 1_000)
        t.add(LatLon(30.0001, 31.0), 60.0, 2_000) // -20 km/h in 1 s
        t.add(LatLon(30.0002, 31.0), 45.0, 3_000) // within 5 s: not counted again
        t.add(LatLon(30.0003, 31.0), 50.0, 4_000, speeding = true)
        assertEquals(1, t.harshBrakes)
        assertEquals(1_000L, t.overMs)
    }

    @Test
    fun tripBuckets() {
        val zone = java.time.ZoneId.of("Africa/Cairo")
        fun at(y: Int, m: Int, d: Int) = java.time.LocalDate.of(y, m, d).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val trips = listOf(
            TripRecord(at(2026, 12, 11), at(2026, 12, 11) + 600_000, 5_000.0, 60, 0, 0.0, 10.0),
            TripRecord(at(2026, 12, 9), at(2026, 12, 9) + 600_000, 7_000.0, 60, 0, 0.0, 20.0),
            TripRecord(at(2026, 11, 2), at(2026, 11, 2) + 600_000, 3_000.0, 60, 0, 0.0, 5.0),
        )
        val today = java.time.LocalDate.of(2026, 12, 11) // a Friday
        val days = TripStats.buckets(trips, Period.DAY, 7, today, zone)
        assertEquals(7, days.size)
        assertEquals(today, days.last().start)
        assertEquals(5_000.0, days.last().meters, 0.1)
        assertEquals(7_000.0, days[4].meters, 0.1)
        val weeks = TripStats.buckets(trips, Period.WEEK, 4, today, zone)
        assertEquals(java.time.LocalDate.of(2026, 12, 5), weeks.last().start) // Saturday
        assertEquals(2, weeks.last().trips.size)
        val months = TripStats.buckets(trips, Period.MONTH, 3, today, zone)
        assertEquals(listOf(1, 2), months.takeLast(2).map { it.trips.size })
        assertEquals(30.0, months.last().cost, 0.01)
    }

    @Test
    fun picksTheNewestFlashModel() {
        val names = listOf("gemini-2.0-flash", "gemini-3.6-flash", "gemini-3.8-flash", "gemini-3.8-flash-tts", "gemini-3.5-flash-lite",
            "gemini-3.9-flash-preview", "gemini-flash-latest", "gemini-3.1-pro", "gemini-nano-banana-2.1")
        assertEquals("gemini-3.8-flash", GeminiModels.pick(names))
        assertEquals("gemini-flash-latest", GeminiModels.pick(listOf("gemini-flash-latest", "gemini-3.1-pro")))
        assertEquals("gemini-3.5-flash-lite", GeminiModels.pick(listOf("gemini-3.5-flash-lite")))
        assertEquals(null, GeminiModels.pick(listOf("gemini-3.1-pro")))
    }
}
