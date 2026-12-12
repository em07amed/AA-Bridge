package dev.caraalink.obd

import android.content.Context
import org.json.JSONObject

/**
 * What [CarHealth] found, kept until the driver taps "seen": each kind with the last value and
 * when it was first and last read. A kind seen again after being dismissed shows up again.
 */
object CarHealthLog {
    data class Entry(val kind: CarHealth.Kind, val value: String, val first: Long, val last: Long)

    private const val PREFS = "car_health"
    private const val KEY = "issues"
    private var lastSave = 0L

    @Synchronized
    fun load(ctx: Context): List<Entry> {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val o = JSONObject(raw)
            o.keys().asSequence().mapNotNull { k ->
                val e = o.getJSONObject(k)
                runCatching { CarHealth.Kind.valueOf(k) }.getOrNull()?.let { Entry(it, e.getString("v"), e.getLong("f"), e.getLong("l")) }
            }.sortedByDescending { it.last }.toList()
        }.getOrDefault(emptyList())
    }

    /** When the OBD last gave a reading, ms; 0 when never. */
    fun lastCheck(ctx: Context): Long = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("checked", 0)

    /** Records the findings of one reading (at most every 10 s), and when the car was last read. */
    @Synchronized
    fun record(ctx: Context, issues: List<CarHealth.Issue>, now: Long) {
        if (now - lastSave < 10_000) return
        lastSave = now
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.edit().putLong("checked", now).apply()
        if (issues.isEmpty()) return
        val o = runCatching { JSONObject(p.getString(KEY, null) ?: "{}") }.getOrDefault(JSONObject())
        for (i in issues) {
            val first = o.optJSONObject(i.kind.name)?.optLong("f", now) ?: now
            o.put(i.kind.name, JSONObject().put("v", i.value).put("f", first).put("l", now))
        }
        p.edit().putString(KEY, o.toString()).apply()
    }

    /** "Seen": clears them all. */
    @Synchronized
    fun clear(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }
}
