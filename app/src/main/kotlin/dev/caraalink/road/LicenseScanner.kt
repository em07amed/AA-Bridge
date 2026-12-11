package dev.caraalink.road

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import android.media.ExifInterface
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Reads the car licence photo with Gemini. On-device OCR (ML Kit) has no Arabic, and Tesseract
 * misreads the licence's Arabic-Indic digits, so the dates and numbers need a model that can
 * read them. The photo is sent once, with the driver's own API key, and is not kept.
 */
object LicenseScanner {
    /** Tried when the model list can't be read. Google renames models often, so the list comes first. */
    private val FALLBACK = listOf("gemini-flash-latest", "gemini-3.8-flash", "gemini-3.6-flash", "gemini-3.5-flash-lite")
    private const val MAX_SIDE = 1600

    private const val PROMPT = """This is a photo of an Egyptian vehicle licence card (رخصة تسيير).
Read it and answer with JSON only, using these keys (empty string or null when not on the card):
plate (the plate letters and numbers in the box at the top, Arabic letters spaced, digits as 0-9, e.g. "ك ف د 1387"),
make, model (as written, Arabic), year (model year, number), body (e.g. ليموزين), color (whole colour, e.g. رمادي غامق),
cc (engine size number from "سم٣"), cylinders (number), fuel (e.g. بنزين), engine_no (after موتور), chassis_no (after شاسيه),
traffic_unit (وحدة مرور ...), issued (تاريخ الاصدار as YYYY-MM-DD), expires (تاريخ الانتهاء as YYYY-MM-DD),
inspection_year (الفحص الفني, number).
Convert every Arabic-Indic digit to 0-9. Do not include the owner's name."""

    class ScanError(val reason: Reason, message: String? = null) : Exception(message) {
        enum class Reason { NO_KEY, BAD_KEY, NETWORK, NOT_A_LICENCE }
    }

    /** Blocking: call off the main thread. */
    fun read(ctx: Context, photo: Uri, apiKey: String?): LicenseInfo {
        if (apiKey.isNullOrBlank()) throw ScanError(ScanError.Reason.NO_KEY)
        val jpeg = shrink(ctx, photo)
        val body = JSONObject().put(
            "contents",
            JSONArray().put(
                JSONObject().put(
                    "parts",
                    JSONArray()
                        .put(JSONObject().put("text", PROMPT))
                        .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", Base64.encodeToString(jpeg, Base64.NO_WRAP)))),
                ),
            ),
        ).put("generationConfig", JSONObject().put("responseMimeType", "application/json").put("temperature", 0))
            .toString()

        var last: Exception? = null
        val models = (listOfNotNull(GeminiModels.pick(listModels(apiKey))) + FALLBACK).distinct()
        for (model in models) {
            val conn = (URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 60_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("x-goog-api-key", apiKey.trim())
            }
            try {
                conn.outputStream.use { it.write(body.toByteArray()) }
                val code = conn.responseCode
                if (code == 404) { last = ScanError(ScanError.Reason.NETWORK, "model $model not found"); continue }
                if (code == 400 || code == 401 || code == 403) {
                    val err = conn.errorStream?.bufferedReader()?.readText().orEmpty()
                    throw ScanError(if (err.contains("API key", true) || code != 400) ScanError.Reason.BAD_KEY else ScanError.Reason.NETWORK, err.take(300))
                }
                if (code !in 200..299) throw ScanError(ScanError.Reason.NETWORK, "HTTP $code")
                val text = JSONObject(conn.inputStream.bufferedReader().readText())
                    .getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
                return fromJson(JSONObject(text.trim().removePrefix("```json").removeSuffix("```").trim()))
            } catch (e: ScanError) {
                throw e
            } catch (e: Exception) {
                last = e
            } finally {
                conn.disconnect()
            }
        }
        throw ScanError(ScanError.Reason.NETWORK, last?.message)
    }

    /** Names of the models this key can use with generateContent; empty when the list can't be read. */
    private fun listModels(apiKey: String): List<String> = runCatching {
        val conn = (URL("https://generativelanguage.googleapis.com/v1beta/models?pageSize=200").openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("x-goog-api-key", apiKey.trim())
        }
        try {
            if (conn.responseCode == 400 || conn.responseCode == 401 || conn.responseCode == 403) {
                throw ScanError(ScanError.Reason.BAD_KEY, conn.errorStream?.bufferedReader()?.readText()?.take(300))
            }
            val arr = JSONObject(conn.inputStream.bufferedReader().readText()).optJSONArray("models") ?: JSONArray()
            (0 until arr.length()).map { arr.getJSONObject(it) }
                .filter { m -> m.optJSONArray("supportedGenerationMethods")?.let { a -> (0 until a.length()).any { a.getString(it) == "generateContent" } } == true }
                .map { it.getString("name").removePrefix("models/") }
        } finally {
            conn.disconnect()
        }
    }.getOrElse { if (it is ScanError) throw it else emptyList() }

    private fun JSONObject.str(k: String) = optString(k, "").takeIf { it != "null" }?.trim().orEmpty()

    fun fromJson(o: JSONObject): LicenseInfo {
        val info = LicenseInfo(
            plate = LicenseInfo.westernDigits(o.str("plate")),
            make = o.str("make"),
            model = o.str("model"),
            year = LicenseInfo.number(o.str("year"))?.takeIf { it in 1950..2100 },
            body = o.str("body"),
            color = o.str("color"),
            cc = LicenseInfo.number(o.str("cc")),
            cylinders = LicenseInfo.number(o.str("cylinders")),
            fuel = o.str("fuel"),
            engineNo = LicenseInfo.westernDigits(o.str("engine_no")),
            chassisNo = LicenseInfo.westernDigits(o.str("chassis_no")),
            trafficUnit = o.str("traffic_unit"),
            issued = LicenseInfo.date(o.str("issued")),
            expires = LicenseInfo.date(o.str("expires")),
            inspectionYear = LicenseInfo.number(o.str("inspection_year"))?.takeIf { it in 2000..2100 },
        )
        if (info.expires == null && info.plate.isBlank() && info.make.isBlank()) throw ScanError(ScanError.Reason.NOT_A_LICENCE)
        return info
    }

    /** The photo, upright, at most [MAX_SIDE] px on its long side, as JPEG. */
    private fun shrink(ctx: Context, photo: Uri): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(photo)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        var bmp = ctx.contentResolver.openInputStream(photo)!!.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: throw ScanError(ScanError.Reason.NOT_A_LICENCE, "unreadable photo")
        val turn = ctx.contentResolver.openInputStream(photo)?.use {
            when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } ?: 0f
        val scale = MAX_SIDE.toFloat() / maxOf(bmp.width, bmp.height)
        if (turn != 0f || scale < 1f) {
            val m = Matrix().apply { if (scale < 1f) postScale(scale, scale); postRotate(turn) }
            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        }
        return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
    }
}
