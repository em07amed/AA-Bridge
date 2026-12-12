package dev.caraalink.obd

/**
 * Readings that are not normal, from one OBD reading. Pure, so it is unit-tested; the app
 * keeps what it finds (see [CarHealthLog]) so the home screen can show it after the drive.
 */
object CarHealth {
    enum class Kind { COOLANT_HOT, OIL_HOT, BATTERY_LOW, NOT_CHARGING, OVERCHARGING, CHECK_ENGINE, FUEL_LOW, FUEL_MIXTURE }

    /** One finding; [value] is what was read ("108°", "11.6 V", "P0171 P0300"). */
    data class Issue(val kind: Kind, val value: String)

    const val COOLANT_HOT = 105.0
    const val OIL_HOT = 130.0
    const val BATTERY_LOW = 12.0
    const val CHARGING_LOW = 13.0
    const val CHARGING_HIGH = 15.0
    const val FUEL_LOW = 15.0
    const val TRIM_LIMIT = 25.0

    fun check(r: ObdReading): List<Issue> {
        if (!r.connected) return emptyList()
        val out = ArrayList<Issue>()
        val running = (r.rpm ?: 0.0) >= 500
        r.coolantC?.let { if (it >= COOLANT_HOT) out += Issue(Kind.COOLANT_HOT, "${it.toInt()}°") }
        r.values[Elm327.OIL_TEMP]?.let { if (it >= OIL_HOT) out += Issue(Kind.OIL_HOT, "${it.toInt()}°") }
        r.volts?.let { v ->
            val text = String.format(java.util.Locale.US, "%.1f V", v)
            when {
                running && v > CHARGING_HIGH -> out += Issue(Kind.OVERCHARGING, text)
                running && v < CHARGING_LOW -> out += Issue(Kind.NOT_CHARGING, text)
                r.rpm != null && !running && v < BATTERY_LOW -> out += Issue(Kind.BATTERY_LOW, text)
            }
        }
        if (r.mil || r.codes.isNotEmpty()) out += Issue(Kind.CHECK_ENGINE, r.codes.joinToString(" ").ifEmpty { "MIL" })
        r.fuelPct?.let { if (it <= FUEL_LOW) out += Issue(Kind.FUEL_LOW, "${it.toInt()}%") }
        val st = r.values[Elm327.STFT1]
        val lt = r.values[Elm327.LTFT1]
        if (running && st != null && lt != null && kotlin.math.abs(st + lt) > TRIM_LIMIT) {
            out += Issue(Kind.FUEL_MIXTURE, String.format(java.util.Locale.US, "%+.0f%%", st + lt))
        }
        return out
    }
}
