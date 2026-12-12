package dev.caraalink.settings

import android.content.Context
import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Moves the driver's data to another install (a new phone, or the app under a new name):
 * every settings file, the trip history, the maintenance log and the car picture, as one JSON
 * file. The offline roads pack is left out (it downloads again by itself).
 */
object Backup {
    private const val FORMAT = 1
    private val FILES = listOf("trips.json", "service.json", "car_picture.png")

    fun export(ctx: Context, to: Uri) {
        val prefs = JSONObject()
        val dir = File(ctx.applicationInfo.dataDir, "shared_prefs")
        for (f in dir.listFiles().orEmpty()) {
            val name = f.name.removeSuffix(".xml")
            if (!f.name.endsWith(".xml") || name.startsWith("androidx.") || name.startsWith("WebView")) continue
            val values = JSONObject()
            for ((k, v) in ctx.getSharedPreferences(name, Context.MODE_PRIVATE).all) {
                val typed = when (v) {
                    is Boolean -> JSONObject().put("t", "b").put("v", v)
                    is Int -> JSONObject().put("t", "i").put("v", v)
                    is Long -> JSONObject().put("t", "l").put("v", v)
                    is Float -> JSONObject().put("t", "f").put("v", v.toDouble())
                    is String -> JSONObject().put("t", "s").put("v", v)
                    is Set<*> -> JSONObject().put("t", "set").put("v", JSONArray(v.map { it.toString() }))
                    else -> null
                }
                typed?.let { values.put(k, it) }
            }
            prefs.put(name, values)
        }
        val files = JSONObject()
        for (n in FILES) {
            val f = File(ctx.filesDir, n)
            if (f.exists()) files.put(n, Base64.encodeToString(f.readBytes(), Base64.NO_WRAP))
        }
        val all = JSONObject().put("format", FORMAT).put("app", "Drive Bridge").put("at", System.currentTimeMillis())
            .put("prefs", prefs).put("files", files)
        ctx.contentResolver.openOutputStream(to, "wt")!!.use { it.write(all.toString().toByteArray()) }
    }

    /** Replaces this install's data with the file's. The app should restart afterwards. */
    fun import(ctx: Context, from: Uri) {
        val all = JSONObject(ctx.contentResolver.openInputStream(from)!!.use { it.readBytes().decodeToString() })
        require(all.optString("app") == "Drive Bridge" && all.optInt("format") == FORMAT) { "not a Drive Bridge backup" }
        val prefs = all.getJSONObject("prefs")
        for (name in prefs.keys()) {
            val values = prefs.getJSONObject(name)
            val e = ctx.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear()
            for (k in values.keys()) {
                val o = values.getJSONObject(k)
                when (o.getString("t")) {
                    "b" -> e.putBoolean(k, o.getBoolean("v"))
                    "i" -> e.putInt(k, o.getInt("v"))
                    "l" -> e.putLong(k, o.getLong("v"))
                    "f" -> e.putFloat(k, o.getDouble("v").toFloat())
                    "s" -> e.putString(k, o.getString("v"))
                    "set" -> e.putStringSet(k, o.getJSONArray("v").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() })
                }
            }
            e.commit()
        }
        val files = all.optJSONObject("files") ?: JSONObject()
        for (n in FILES) {
            val f = File(ctx.filesDir, n)
            if (files.has(n)) f.writeBytes(Base64.decode(files.getString(n), Base64.NO_WRAP)) else f.delete()
        }
    }
}
