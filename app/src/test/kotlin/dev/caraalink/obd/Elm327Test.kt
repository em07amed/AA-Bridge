package dev.caraalink.obd

import dev.caraalink.road.LatLon
import dev.caraalink.road.Trip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Elm327Test {
    @Test
    fun cleansEchoPromptAndSearching() {
        assertEquals("410C1AF8", Elm327.clean("010C\r410C1AF8\r\r>", "010C"))
        assertEquals("41000123", Elm327.clean("SEARCHING...\r41000123\r>", "0100"))
    }

    @Test
    fun decodesTheReadingsWeShow() {
        assertEquals(1726.0, Elm327.decode(Elm327.RPM, Elm327.mode01("410C1AF8", Elm327.RPM)!!)!!, 0.01)
        assertEquals(90.0, Elm327.decode(Elm327.COOLANT, Elm327.mode01("41 05 82", Elm327.COOLANT)!!)!!, 0.01)
        assertEquals(30.0, Elm327.decode(Elm327.MAP, Elm327.mode01("410B1E", Elm327.MAP)!!)!!, 0.01)
        assertEquals(2.5, Elm327.decode(Elm327.MAF, Elm327.mode01("411000FA", Elm327.MAF)!!)!!, 0.01)
        assertNull(Elm327.mode01("NO DATA", Elm327.RPM))
        assertNull(Elm327.mode01("UNABLE TO CONNECT", Elm327.RPM))
    }

    @Test
    fun readsTheFirstEcuWhenTwoAnswer() {
        assertEquals(0x82, Elm327.mode01("410582\n41057D", Elm327.COOLANT)!![0])
    }

    @Test
    fun supportedPidBitmask() {
        // BE1FA813: a common answer to 0100, with a MAF sensor and no MAP.
        val s = Elm327.supported("4100BE1FA813", 0x00)
        assertTrue(Elm327.COOLANT in s && Elm327.RPM in s && Elm327.MAF in s && Elm327.IAT in s)
        assertTrue(Elm327.MAP !in s)
        assertTrue(0x20 in s) // more PIDs in 0120
        assertEquals(FuelSource.MAF, FuelCalc.sourceFor(s))
        // BE3EA813: MAP and no MAF, like many small petrol engines: fuel from MAP, RPM and air temperature.
        val d = Elm327.supported("4100BE3EA813", 0x00)
        assertTrue(Elm327.MAP in d && Elm327.MAF !in d)
        assertEquals(FuelSource.SPEED_DENSITY, FuelCalc.sourceFor(d))
    }

    @Test
    fun voltsFromAtrv() {
        assertEquals(14.2, Elm327.volts("14.2V")!!, 0.001)
        assertEquals(12.0, Elm327.volts("12V")!!, 0.001)
        assertNull(Elm327.volts("?"))
    }

    @Test
    fun fuelFromMapAtIdleIsAboutALitreAnHour() {
        // Saga 1.3 idling: 800 rpm, 30 kPa, 30 °C.
        val lph = FuelCalc.litresPerHour(
            FuelSource.SPEED_DENSITY,
            mapOf(Elm327.RPM to 800.0, Elm327.MAP to 30.0, Elm327.IAT to 30.0),
            1.332, 0.80,
        )!!
        assertTrue("idle $lph L/h", lph in 0.4..1.2)
        assertEquals(0.0, FuelCalc.litresPerHour(FuelSource.MAF, mapOf(Elm327.RPM to 0.0, Elm327.MAF to 3.0), 1.3, 0.8)!!, 0.0)
        assertEquals(2.0, FuelCalc.litresPerHour(FuelSource.FUEL_RATE, mapOf(Elm327.FUEL_RATE to 2.0), 1.3, 0.8)!!, 0.0)
    }

    @Test
    fun tripAverageFuel() {
        val t = Trip(0)
        var lon = 31.3700
        // 2 km at 60 km/h, burning 6 L/h: 10 L/100 km.
        for (s in 0..120) {
            t.add(LatLon(31.04, lon), 60.0, s * 1000L)
            if (s > 0) t.addFuel(6.0, 1.0)
            lon += 16.67 / (111_320 * Math.cos(Math.toRadians(31.04)))
        }
        assertEquals(10.0, t.litresPer100!!, 0.5)
        t.addFuel(6.0, 60.0) // a 60 s gap: not guessed
        assertEquals(10.0, t.litresPer100!!, 0.5)
    }

    @Test
    fun decodesTheExtraReadings() {
        assertEquals(50.0, Elm327.decode(Elm327.LOAD, intArrayOf(0x80))!!, 0.5)
        assertEquals(10.0, Elm327.decode(Elm327.TIMING, intArrayOf(148))!!, 0.01)
        assertEquals(600.0, Elm327.decode(Elm327.RUNTIME, intArrayOf(0x02, 0x58))!!, 0.01)
        assertEquals(13.8, Elm327.decode(Elm327.ECU_VOLTS, intArrayOf(0x35, 0xE8))!!, 0.001)
        assertEquals(25.0, Elm327.decode(Elm327.AMBIENT, intArrayOf(65))!!, 0.01)
        assertEquals(101.0, Elm327.decode(Elm327.BARO, intArrayOf(101))!!, 0.01)
    }

    @Test
    fun carHealthFindings() {
        val ok = ObdReading(connected = true, coolantC = 90.0, volts = 14.1, rpm = 800.0, fuelPct = 60.0)
        assertEquals(0, CarHealth.check(ok).size)
        val bad = ObdReading(connected = true, coolantC = 108.0, volts = 12.4, rpm = 900.0, fuelPct = 10.0, mil = true, codes = listOf("P0171"),
            values = mapOf(Elm327.STFT1 to 18.0, Elm327.LTFT1 to 12.0))
        assertEquals(listOf(CarHealth.Kind.COOLANT_HOT, CarHealth.Kind.NOT_CHARGING, CarHealth.Kind.CHECK_ENGINE, CarHealth.Kind.FUEL_LOW, CarHealth.Kind.FUEL_MIXTURE),
            CarHealth.check(bad).map { it.kind })
        assertEquals("P0171", CarHealth.check(bad)[2].value)
        val off = ObdReading(connected = true, volts = 11.7, rpm = 0.0)
        assertEquals(listOf(CarHealth.Kind.BATTERY_LOW), CarHealth.check(off).map { it.kind })
        assertEquals(0, CarHealth.check(bad.copy(connected = false)).size)
    }
}
