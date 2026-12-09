package dev.caraalink.road

/** The sky right now, from Open-Meteo's WMO weather code. Pure, so it is unit-tested. */
enum class Sky { CLEAR, PARTLY, CLOUDY, FOG, DRIZZLE, RAIN, SNOW, STORM;

    companion object {
        fun of(code: Int): Sky = when (code) {
            0 -> CLEAR
            1, 2 -> PARTLY
            3 -> CLOUDY
            45, 48 -> FOG
            in 51..57 -> DRIZZLE
            in 61..67, in 80..82 -> RAIN
            in 71..77, 85, 86 -> SNOW
            in 95..99 -> STORM
            else -> CLOUDY
        }
    }

    fun emoji(day: Boolean): String = when (this) {
        CLEAR -> if (day) "☀️" else "🌙"
        PARTLY -> if (day) "⛅" else "☁️"
        CLOUDY -> "☁️"
        FOG -> "🌫️"
        DRIZZLE -> "🌦️"
        RAIN -> "🌧️"
        SNOW -> "❄️"
        STORM -> "⛈️"
    }
}
