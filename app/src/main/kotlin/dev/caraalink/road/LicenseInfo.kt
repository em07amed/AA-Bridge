package dev.caraalink.road

import java.time.LocalDate

/**
 * What the Egyptian vehicle licence (رخصة تسيير) says about the car. Read from a photo by
 * [LicenseScanner], checked by the driver, then kept in settings. The owner's name is never kept.
 */
data class LicenseInfo(
    val plate: String = "",
    val make: String = "",
    val model: String = "",
    val year: Int? = null,
    val body: String = "",
    val color: String = "",
    val cc: Int? = null,
    val cylinders: Int? = null,
    val fuel: String = "",
    val engineNo: String = "",
    val chassisNo: String = "",
    val trafficUnit: String = "",
    val issued: LocalDate? = null,
    val expires: LocalDate? = null,
    val inspectionYear: Int? = null,
) {
    /** "بروتون ساجا 2027". */
    fun carName(): String = listOf(make, model, year?.toString() ?: "").filter { it.isNotBlank() }.joinToString(" ")

    /** Engine size in litres for the OBD fuel maths (1332 cc → 1.332), or null when unknown or odd. */
    fun litres(): Double? = cc?.takeIf { it in 500..8000 }?.let { it / 1000.0 }

    companion object {
        private const val EASTERN = "٠١٢٣٤٥٦٧٨٩"
        private const val PERSIAN = "۰۱۲۳۴۵۶۷۸۹"

        /** Arabic-Indic (and Persian) digits to 0-9; everything else unchanged. */
        fun westernDigits(s: String): String = buildString(s.length) {
            for (c in s) {
                val i = EASTERN.indexOf(c).takeIf { it >= 0 } ?: PERSIAN.indexOf(c)
                append(if (i >= 0) '0' + i else c)
            }
        }

        /** The first whole number in [s] ("١٣٣٢ سم٣" → 1332, "4 سلندر" → 4), any digits. */
        fun number(s: String?): Int? =
            s?.let { Regex("\\d+").find(westernDigits(it))?.value?.toIntOrNull() }

        /**
         * A date written year first or day first, with / - or . ("2027-07-25", "٢٠٢٧/٠٧/٢٥",
         * "25/07/2027"); null when it is not a real date.
         */
        fun date(s: String?): LocalDate? {
            val d = Regex("\\d+").findAll(westernDigits(s ?: return null)).map { it.value.toInt() }.toList()
            if (d.size < 3) return null
            val (y, m, day) = if (d[0] > 31) Triple(d[0], d[1], d[2]) else Triple(d[2], d[1], d[0])
            return runCatching { LocalDate.of(y, m, day) }.getOrNull()
        }
    }
}
