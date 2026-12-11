package dev.caraalink.road

import android.content.Context
import dev.caraalink.settings.AppSettings
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/** The maintenance log (done and planned work), as JSON in the app's files. */
object ServiceLog {
    private fun file(ctx: Context) = File(ctx.filesDir, "service.json")

    @Synchronized
    fun load(ctx: Context): List<ServiceRecord> {
        val f = file(ctx)
        if (!f.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                ServiceRecord(
                    id = o.getLong("id"),
                    kind = runCatching { ServiceKind.valueOf(o.getString("kind")) }.getOrDefault(ServiceKind.OTHER),
                    planned = o.optBoolean("planned"),
                    date = o.optString("date").takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                    km = if (o.has("km") && !o.isNull("km")) o.getInt("km") else null,
                    cost = o.optDouble("cost", 0.0),
                    notes = o.optString("notes"),
                )
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    private fun save(ctx: Context, all: List<ServiceRecord>) {
        val arr = JSONArray()
        for (r in all) arr.put(
            JSONObject().put("id", r.id).put("kind", r.kind.name).put("planned", r.planned)
                .put("date", r.date?.toString() ?: "").put("km", r.km ?: JSONObject.NULL)
                .put("cost", r.cost).put("notes", r.notes),
        )
        val f = file(ctx)
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(f)
    }

    /** Adds or replaces (same id) a record. A done oil change also moves the oil reminder on. */
    fun put(ctx: Context, r: ServiceRecord) {
        save(ctx, load(ctx).filter { it.id != r.id } + r)
        if (!r.planned && r.kind == ServiceKind.OIL && r.km != null) {
            val last = Maintenance.lastOil(load(ctx))
            if (last?.id == r.id) {
                AppSettings.setServiceLastOilKm(ctx, r.km.toDouble())
                // A "next oil at" typed before this change no longer applies.
                AppSettings.serviceNextOilKm(ctx)?.let { if (it <= r.km) AppSettings.setServiceNextOilKm(ctx, null) }
            }
        }
    }

    fun remove(ctx: Context, id: Long) = save(ctx, load(ctx).filter { it.id != id })
}
