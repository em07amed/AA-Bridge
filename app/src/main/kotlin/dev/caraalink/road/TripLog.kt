package dev.caraalink.road

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The trip history, as a small JSON file in the app's private storage (newest
 * last, the most recent 1000 kept), and the kilometres driven for the
 * oil-change reminder.
 */
object TripLog {
    private const val MAX = 1000

    private fun file(ctx: Context) = File(ctx.filesDir, "trips.json")

    @Synchronized
    fun add(ctx: Context, r: TripRecord) {
        val all = load(ctx).toMutableList()
        all += r
        save(ctx, all)
    }

    @Synchronized
    fun remove(ctx: Context, start: Long) {
        save(ctx, load(ctx).filter { it.start != start })
    }

    private fun save(ctx: Context, all: List<TripRecord>) {
        val keep = all.takeLast(MAX)
        val arr = JSONArray()
        for (t in keep) arr.put(
            JSONObject()
                .put("start", t.start).put("end", t.end).put("m", t.meters)
                .put("max", t.maxKmh).put("over", t.overCount).put("l", t.litres).put("cost", t.cost)
                .apply {
                    t.harshBrakes?.let { put("hb", it) }
                    t.harshAccels?.let { put("ha", it) }
                    t.overSecs?.let { put("os", it) }
                },
        )
        val f = file(ctx)
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(f)
    }

    @Synchronized
    fun load(ctx: Context): List<TripRecord> {
        val f = file(ctx)
        if (!f.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText())
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                TripRecord(
                    o.getLong("start"), o.getLong("end"), o.getDouble("m"), o.optInt("max"), o.optInt("over"),
                    o.optDouble("l", 0.0), o.optDouble("cost", 0.0),
                    if (o.has("hb")) o.getInt("hb") else null,
                    if (o.has("ha")) o.getInt("ha") else null,
                    if (o.has("os")) o.getInt("os") else null,
                )
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun clear(ctx: Context) {
        file(ctx).delete()
    }
}

/**
 * Oil-change reminder from the kilometres driven: the driver enters the
 * odometer once and where the last oil change was; each drive adds its
 * distance. The arithmetic is [TripStats.oilRemainingKm].
 */
object OilChange {
    private const val PREFS = "road_alerts"

    /** The odometer now, from what the driver entered plus what was driven since. Null until it is entered. */
    fun odometerKm(ctx: Context): Double? {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val set = dev.caraalink.settings.AppSettings.serviceOdometer(ctx) ?: return null
        return set + p.getFloat("driven_since_odo_m", 0f) / 1000.0
    }

    /** Adds a drive's distance. */
    fun addDriven(ctx: Context, meters: Double) {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.edit().putFloat("driven_since_odo_m", (p.getFloat("driven_since_odo_m", 0f) + meters).toFloat()).apply()
    }

    /** The driver typed a new odometer reading: count from there. */
    fun odometerSet(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putFloat("driven_since_odo_m", 0f).apply()
    }

    /** Kilometres left, or null when the odometer or the last change isn't set. */
    fun remaining(ctx: Context): Double? {
        val odo = odometerKm(ctx) ?: return null
        val next = nextKm(ctx) ?: return null
        return next - odo
    }

    /** Where the next oil change is due, km: the driver's own figure, else the last change + the interval. */
    fun nextKm(ctx: Context): Double? {
        val s = dev.caraalink.settings.AppSettings
        return Maintenance.nextOilKm(s.serviceLastOilKm(ctx), s.serviceOilIntervalKm(ctx), s.serviceNextOilKm(ctx))
    }
}
