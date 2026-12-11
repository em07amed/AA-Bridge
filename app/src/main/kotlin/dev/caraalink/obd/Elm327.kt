package dev.caraalink.obd

/**
 * ELM327 replies and OBD-II Mode 01 decoding, ported from Saga OBD's
 * elm327.dart / pids.dart / fuel.dart. Pure, so it is unit-tested on the JVM.
 */
object Elm327 {
    /** Commands sent once after connecting: reset, then no echo, no linefeeds, no spaces, no headers, adaptive timing, auto protocol. */
    val INIT = listOf("ATE0", "ATL0", "ATS0", "ATH0", "ATAT1", "ATSP0")

    const val COOLANT = 0x05
    const val STFT1 = 0x06
    const val LTFT1 = 0x07
    const val MAP = 0x0B
    const val RPM = 0x0C
    const val SPEED = 0x0D
    const val IAT = 0x0F
    const val MAF = 0x10
    const val FUEL_RATE = 0x5E
    const val FUEL_LEVEL = 0x2F
    const val LOAD = 0x04
    const val TIMING = 0x0E
    const val THROTTLE = 0x11
    const val RUNTIME = 0x1F
    const val DIST_MIL = 0x21
    const val DIST_CLEARED = 0x31
    const val BARO = 0x33
    const val ECU_VOLTS = 0x42
    const val AMBIENT = 0x46
    const val OIL_TEMP = 0x5C

    /** Read only while the live readings screen is open. */
    val EXTRA = listOf(SPEED, LOAD, THROTTLE, IAT, MAP, MAF, TIMING, STFT1, LTFT1, BARO, AMBIENT, OIL_TEMP, ECU_VOLTS, RUNTIME, DIST_MIL, DIST_CLEARED)

    private val ERRORS = listOf(
        "NO DATA", "?", "STOPPED", "UNABLE TO CONNECT", "CAN ERROR", "BUS ERROR",
        "BUS INIT", "ERROR", "BUFFER FULL", "DATA ERROR",
    )

    /** The lines of a reply up to the ">" prompt, without the echoed command and "SEARCHING...". */
    fun clean(raw: String, cmd: String): String =
        raw.replace('>', '\n').replace('\r', '\n').split('\n')
            .map { it.trim().uppercase() }
            .filter { it.isNotEmpty() && it != cmd.uppercase() && !it.startsWith("SEARCHING") }
            .joinToString("\n")

    fun isError(resp: String): Boolean = resp.isEmpty() || ERRORS.any { resp.contains(it) }

    /** Data bytes (A, B, ...) of the first ECU that answered a Mode 01 request for [pid]; "410C1AF8" -> [0x1A, 0xF8]. */
    fun mode01(resp: String, pid: Int): IntArray? {
        if (isError(resp)) return null
        val prefix = "41" + "%02X".format(pid)
        for (line in resp.split('\n')) {
            val hex = line.replace(" ", "")
            val i = hex.indexOf(prefix)
            if (i < 0) continue
            val data = hex.substring(i + prefix.length)
            val bytes = IntArray(data.length / 2) { data.substring(it * 2, it * 2 + 2).toIntOrNull(16) ?: return null }
            if (bytes.isNotEmpty()) return bytes
        }
        return null
    }

    /** PIDs a "0100" / "0120" / "0140" bitmask reply says the car supports. */
    fun supported(resp: String, base: Int): Set<Int> {
        val b = mode01(resp, base) ?: return emptySet()
        if (b.size < 4) return emptySet()
        val out = HashSet<Int>()
        for (i in 0 until 32) if ((b[i / 8] shr (7 - i % 8)) and 1 == 1) out += base + i + 1
        return out
    }

    /** The value of [pid] from its data bytes, in its usual unit; null for PIDs this app doesn't read. */
    fun decode(pid: Int, d: IntArray): Double? {
        fun a() = d.getOrNull(0)?.toDouble()
        fun ab() = if (d.size >= 2) (d[0] * 256 + d[1]).toDouble() else null
        return when (pid) {
            COOLANT, IAT -> a()?.minus(40) // °C
            STFT1, LTFT1 -> a()?.let { it / 1.28 - 100 } // %
            MAP, SPEED -> a() // kPa, km/h
            RPM -> ab()?.div(4)
            MAF -> ab()?.div(100) // g/s
            FUEL_RATE -> ab()?.div(20) // L/h
            FUEL_LEVEL, LOAD, THROTTLE -> a()?.let { it * 100 / 255 } // %
            TIMING -> a()?.let { it / 2 - 64 } // ° before TDC
            RUNTIME, DIST_MIL, DIST_CLEARED -> ab() // s, km, km
            BARO -> a() // kPa
            ECU_VOLTS -> ab()?.div(1000) // V
            AMBIENT, OIL_TEMP -> a()?.minus(40) // °C
            else -> null
        }
    }

    /** "12.6V" from ATRV. */
    fun volts(resp: String): Double? =
        Regex("""(\d{1,2}(?:\.\d{1,2})?)\s*V""").find(resp.uppercase())?.groupValues?.get(1)?.toDoubleOrNull()
}

/** How the car's fuel use is worked out, best first. */
enum class FuelSource { FUEL_RATE, MAF, SPEED_DENSITY, NONE }

object FuelCalc {
    private const val STOICH_AFR = 14.7 // petrol
    private const val DENSITY_G_PER_L = 740.0
    private const val AIR_MOLAR_MASS = 28.97
    private const val GAS_CONSTANT = 8.314

    fun sourceFor(supported: Set<Int>): FuelSource = when {
        Elm327.FUEL_RATE in supported -> FuelSource.FUEL_RATE
        Elm327.MAF in supported -> FuelSource.MAF
        Elm327.MAP in supported && Elm327.RPM in supported && Elm327.IAT in supported -> FuelSource.SPEED_DENSITY
        else -> FuelSource.NONE
    }

    /** PIDs to read every cycle for [s] (RPM is always read). */
    fun inputsFor(s: FuelSource): List<Int> = when (s) {
        FuelSource.FUEL_RATE -> listOf(Elm327.FUEL_RATE)
        FuelSource.MAF -> listOf(Elm327.MAF, Elm327.STFT1, Elm327.LTFT1)
        FuelSource.SPEED_DENSITY -> listOf(Elm327.MAP, Elm327.IAT, Elm327.STFT1, Elm327.LTFT1)
        FuelSource.NONE -> emptyList()
    }

    /**
     * Litres per hour from the latest values, or null when inputs are missing.
     * [displacementL] and [ve] (volumetric efficiency) are only used without a MAF sensor.
     */
    fun litresPerHour(s: FuelSource, v: Map<Int, Double>, displacementL: Double, ve: Double): Double? {
        val rpm = v[Elm327.RPM]
        if (rpm != null && rpm < 50) return 0.0 // engine off
        val mafGs = when (s) {
            FuelSource.FUEL_RATE -> return v[Elm327.FUEL_RATE]
            FuelSource.MAF -> v[Elm327.MAF]
            FuelSource.SPEED_DENSITY -> {
                val map = v[Elm327.MAP]
                val iat = v[Elm327.IAT]
                if (rpm == null || map == null || iat == null) return null
                val imap = rpm * map / (iat + 273.15) / 2
                imap / 60 * ve * displacementL * AIR_MOLAR_MASS / GAS_CONSTANT
            }
            FuelSource.NONE -> null
        } ?: return null
        // The ECU's own fuel trims, when it reports them.
        val trim = (v[Elm327.STFT1] ?: 0.0) + (v[Elm327.LTFT1] ?: 0.0)
        val fuelGs = mafGs / STOICH_AFR * (1 + trim / 100)
        return fuelGs * 3600 / DENSITY_G_PER_L
    }
}
