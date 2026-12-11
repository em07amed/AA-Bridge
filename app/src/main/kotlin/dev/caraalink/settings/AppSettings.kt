package dev.caraalink.settings

import dev.caraalink.wireless.RememberedCar
import android.content.Context
import androidx.preference.PreferenceManager

/**
 * Typed reads over the preferences declared in res/xml/root_preferences.xml.
 * Nothing in the capture/protocol pipeline consumes these yet — they're wired
 * up as that code lands (see claude/roadmap.md Phase 2/3). Keys here must
 * stay in sync with root_preferences.xml.
 */
object AppSettings {

    enum class ResolutionMode { AUTO, CUSTOM }
    enum class UsbRoleOverride { AUTO, FORCE_ACCESSORY, FORCE_HOST }
    enum class AaAudioRoute { BT_PREFERRED, DEVICE_ONLY, PHONE_DIRECT }
    enum class CarOrientation { AUTO, LANDSCAPE, PORTRAIT }
    enum class AaFillMode { FIT, FILL }

    private fun prefs(context: Context) =
        PreferenceManager.getDefaultSharedPreferences(context)

    fun setupComplete(context: Context): Boolean = prefs(context).getBoolean("setup_complete", false)
    fun setSetupComplete(context: Context, value: Boolean) = prefs(context).edit().putBoolean("setup_complete", value).apply()
    fun devModeConfirmed(context: Context): Boolean = prefs(context).getBoolean("dev_mode_confirmed", false)
    fun setDevModeConfirmed(context: Context, value: Boolean) = prefs(context).edit().putBoolean("dev_mode_confirmed", value).apply()
    fun carConnectedOnce(context: Context): Boolean = prefs(context).getBoolean("car_connected_once", false)
    fun setCarConnectedOnce(context: Context) = prefs(context).edit().putBoolean("car_connected_once", true).apply()

    fun supportHelped(context: Context): Boolean = prefs(context).getBoolean("support_helped", false)
    fun setSupportHelped(context: Context) = prefs(context).edit().putBoolean("support_helped", true).apply()
    fun supported(context: Context): Boolean = prefs(context).getBoolean("support_supported", false)
    fun setSupported(context: Context) = prefs(context).edit().putBoolean("support_supported", true).apply()
    fun supportPopupShownAt(context: Context): Long = prefs(context).getLong("support_popup_shown_at", 0L)
    fun setSupportPopupShownAt(context: Context, at: Long) = prefs(context).edit().putLong("support_popup_shown_at", at).apply()
    fun supportCarPageShownAt(context: Context): Long = prefs(context).getLong("support_car_page_shown_at", 0L)
    fun setSupportCarPageShownAt(context: Context, at: Long) = prefs(context).edit().putLong("support_car_page_shown_at", at).apply()

    /** Developer tools: as if Android Auto just worked and no ask was ever shown. */
    fun resetSupportAsks(context: Context) = prefs(context).edit()
        .putBoolean("support_helped", true).putBoolean("support_supported", false)
        .putLong("support_popup_shown_at", 0L).putLong("support_car_page_shown_at", 0L).apply()

    fun wirelessCar(context: Context): RememberedCar? {
        val p = prefs(context)
        val address = p.getString("wireless_car_address", null) ?: return null
        return RememberedCar(p.getString("wireless_car_name", null) ?: address, address)
    }

    fun setWirelessCar(context: Context, car: RememberedCar?) = prefs(context).edit()
        .putString("wireless_car_name", car?.name).putString("wireless_car_address", car?.address).apply()

    fun resolutionMode(context: Context): ResolutionMode =
        when (prefs(context).getString("video_resolution_mode", "auto")) {
            "custom" -> ResolutionMode.CUSTOM
            else -> ResolutionMode.AUTO
        }

    /** Only meaningful when [resolutionMode] is CUSTOM; null falls back to AUTO behavior. */
    fun customResolution(context: Context): Pair<Int, Int>? {
        val w = prefs(context).getString("video_resolution_custom_width", null)?.toIntOrNull()
        val h = prefs(context).getString("video_resolution_custom_height", null)?.toIntOrNull()
        return if (w != null && h != null) w to h else null
    }

    /**
     * Shape of the actual head unit panel -- picks which AA resolution set
     * is valid. Defaults to AUTO, which goes by what the car itself reported
     * in its `CONFIG_CAPTURE` ([dev.caraalink.link.CarScreenInfo]); the
     * manual landscape/portrait options stay for when that hasn't happened
     * yet (e.g. the on-phone preview before ever connecting to a car) or the
     * car is wrong/unavailable.
     */
    fun carOrientation(context: Context): CarOrientation =
        when (prefs(context).getString("car_orientation", "auto")) {
            "landscape" -> CarOrientation.LANDSCAPE
            "portrait" -> CarOrientation.PORTRAIT
            else -> CarOrientation.AUTO
        }

    fun frameRate(context: Context): Int =
        prefs(context).getString("video_frame_rate", "30")?.toIntOrNull() ?: 30

    fun videoBitrateKbps(context: Context): Int =
        prefs(context).getString("video_bitrate_kbps", "6000")?.toIntOrNull() ?: 6000

    /**
     * Auto-detect replicates the exact formula CarDisplay.attach() already
     * uses for the car's own virtual display -- scaled off the video's own
     * [width]x[height], not the phone's screen density (that sized the car
     * home screen correctly; the phone's own density has nothing to do with
     * how big things render on the car's panel). Manual is a straight AA
     * `density` value.
     */
    fun videoDpi(context: Context, width: Int, height: Int): Int {
        if (videoDpiAuto(context)) {
            return (minOf(width, height) / 720f * 213).toInt().coerceIn(120, 320)
        }
        return manualVideoDpi(context)
    }

    /** True if the auto-DPI formula is in use; false means a manual value was set. */
    fun videoDpiAuto(context: Context): Boolean = prefs(context).getBoolean("video_dpi_auto", true)

    fun manualVideoDpi(context: Context): Int =
        prefs(context).getString("video_dpi_manual", "160")?.toIntOrNull() ?: 160

    fun audioSampleRateHz(context: Context): Int =
        prefs(context).getString("audio_sample_rate", "48000")?.toIntOrNull() ?: 48000

    fun audioStereo(context: Context): Boolean =
        prefs(context).getBoolean("audio_stereo", true)

    fun autoReconnectUsb(context: Context): Boolean =
        prefs(context).getBoolean("auto_reconnect_usb", true)

    /** Debug-only. USB role is CONFIRMED (phone = accessory) — see claude/roadmap.md. */
    fun usbRoleOverride(context: Context): UsbRoleOverride =
        when (prefs(context).getString("usb_role_override", "auto")) {
            "accessory" -> UsbRoleOverride.FORCE_ACCESSORY
            "host" -> UsbRoleOverride.FORCE_HOST
            else -> UsbRoleOverride.AUTO
        }

    fun verboseLogging(context: Context): Boolean =
        prefs(context).getBoolean("debug_verbose_logging", false)

    fun debugOverlay(context: Context): Boolean =
        prefs(context).getBoolean("debug_overlay", false)

    fun autoSaveCrashLog(context: Context): Boolean =
        prefs(context).getBoolean("auto_save_crash_log", true)

    /**
     * When on (default), `AaServiceDiscovery.configFromSettings()` computes
     * `width_margin`/`height_margin` automatically from the car's real
     * reported screen size (CarScreenInfo) vs. the chosen AA resolution's
     * aspect ratio, instead of leaving it at 0 (plain letterbox/pillarbox)
     * or requiring a manually-typed debug value. The per-side-vs-total
     * semantics of the wire field are still unconfirmed (claude/roadmap.md)
     * -- turn this off if a live test shows the crop going the wrong way.
     */
    fun aaAutoCrop(context: Context): Boolean =
        prefs(context).getBoolean("aa_auto_crop", true)

    /**
     * Separate from Custom resolution (which is an exact owner-typed WxH):
     * a one-tap "send AA a smaller frame" toggle. AA's own adaptive bitrate
     * is out of our control (confirmed: no bitrate field in its
     * VideoConfiguration proto at all -- see AaServiceDiscovery docs), so
     * the one lever left for blockiness is fewer pixels per frame at the
     * same bitrate. Only applies to the plain auto-resolution path --
     * Custom resolution still wins outright when it's set.
     */
    fun videoDownscale720p(context: Context): Boolean =
        prefs(context).getBoolean("video_downscale_720p", true)

    /** Moves every install once onto 720p at 30 fps, which tested much faster than 1080p at 60. */
    fun applyFastVideoDefaults(context: Context) {
        val p = prefs(context)
        if (p.getBoolean("fast_video_defaults", false)) return
        p.edit().putBoolean("video_downscale_720p", true).putString("video_frame_rate", "30")
            .putBoolean("fast_video_defaults", true).apply()
    }

    /**
     * AA only offers 9 fixed resolutions (see AaServiceDiscovery), none of
     * which matches CarbitLink's own 2.67:1 panel (confirmed: 1920x720) --
     * so AA's video can never exactly fill that screen no matter which of
     * the 9 is picked. FIT (default) letterboxes/pillarboxes so nothing is
     * ever cropped; FILL scales up to cover the whole panel at the cost of
     * clipping some of AA's UI off the top/bottom or sides.
     */
    fun aaFillMode(context: Context): AaFillMode =
        when (prefs(context).getString("aa_fill_mode", "fit")) {
            "fill" -> AaFillMode.FILL
            else -> AaFillMode.FIT
        }

    fun aaAudioRoute(context: Context): AaAudioRoute =
        when (prefs(context).getString("aa_audio_route", "phone_direct")) {
            "device_only" -> AaAudioRoute.DEVICE_ONLY
            "bt_preferred" -> AaAudioRoute.BT_PREFERRED
            else -> AaAudioRoute.PHONE_DIRECT
        }

    /** Checks the alerts fork's releases (em07amed/AA-Bridge), not upstream's. */
    fun updateAutoCheck(context: Context): Boolean =
        prefs(context).getBoolean("update_auto_check", true)

    // ---- Speed & radar alerts (dev.caraalink.road.RoadAlerts) ----

    fun roadSpeedAlerts(context: Context): Boolean =
        prefs(context).getBoolean("road_speed_alerts", true)

    /** Use the road's own limit from OpenStreetMap when it is known. */
    fun roadUseOsmLimit(context: Context): Boolean =
        prefs(context).getBoolean("road_use_osm_limit", true)

    /** Limit used when no road is known (off by default: a wrong number is worse than none); null = off. */
    fun roadManualLimit(context: Context): Int? =
        prefs(context).getString("road_manual_limit", "0")?.toIntOrNull()?.takeIf { it > 0 }

    /** km/h over the limit before warning (GPS speed reads a little under the dashboard). */
    fun roadTolerance(context: Context): Int =
        prefs(context).getString("road_tolerance", "5")?.toIntOrNull() ?: 5

    fun roadCameraAlerts(context: Context): Boolean =
        prefs(context).getBoolean("road_camera_alerts", true)

    fun roadBumpAlerts(context: Context): Boolean =
        prefs(context).getBoolean("road_bump_alerts", true)

    fun roadTripSummary(context: Context): Boolean =
        prefs(context).getBoolean("road_trip_summary", true)

    /** Engine readings from an ELM327 Bluetooth adapter, off until the driver picks one. */
    fun obdEnabled(context: Context): Boolean =
        prefs(context).getBoolean("obd_enabled", false)

    /** Bluetooth address of the paired ELM327 adapter. */
    fun obdDevice(context: Context): String? =
        prefs(context).getString("obd_device", null)

    /** Pounds per litre of the driver's fuel (95-octane is 24 EGP since October 2026). */
    /** Pump prices per litre after the December 2026 rise: 80, 92 and 95. */
    const val FUEL_80 = 22.75
    const val FUEL_92 = 24.50
    const val FUEL_95 = 26.50

    fun setFuelPrice(context: Context, egp: Double) {
        prefs(context).edit().putString("fuel_price", if (egp % 1 == 0.0) egp.toLong().toString() else egp.toString()).apply()
    }

    fun fuelPrice(context: Context): Double =
        prefs(context).getString("fuel_price", null)?.toDoubleOrNull()?.takeIf { it > 0 } ?: FUEL_95

    /** Odometer the driver entered, km. */
    fun serviceOdometer(context: Context): Double? =
        prefs(context).getString("service_odometer", null)?.toDoubleOrNull()?.takeIf { it >= 0 }

    /** Odometer at the last oil change, km. */
    fun serviceLastOilKm(context: Context): Double? =
        prefs(context).getString("service_last_oil", null)?.toDoubleOrNull()?.takeIf { it >= 0 }

    fun serviceOilIntervalKm(context: Context): Double =
        prefs(context).getString("service_oil_interval", null)?.toDoubleOrNull()?.takeIf { it >= 500 } ?: 10000.0

    /** Where the driver says the next oil change is due, km; null means last change + interval. */
    fun serviceNextOilKm(context: Context): Double? =
        prefs(context).getString("service_next_oil", null)?.toDoubleOrNull()?.takeIf { it > 0 }

    fun setServiceNextOilKm(context: Context, km: Double?) {
        prefs(context).edit().apply { if (km == null) remove("service_next_oil") else putString("service_next_oil", km.toLong().toString()) }.apply()
    }

    fun setServiceOdometer(context: Context, km: Double) {
        prefs(context).edit().putString("service_odometer", km.toLong().toString()).apply()
    }

    fun setServiceLastOilKm(context: Context, km: Double) {
        prefs(context).edit().putString("service_last_oil", km.toLong().toString()).apply()
    }

    fun carDate(context: Context, d: dev.caraalink.road.CarDate): java.time.LocalDate? =
        dev.caraalink.road.CarDate.parse(prefs(context).getString(d.key, null))

    fun setCarDate(context: Context, d: dev.caraalink.road.CarDate, date: java.time.LocalDate?) {
        prefs(context).edit().apply { if (date == null) remove(d.key) else putString(d.key, date.toString()) }.apply()
    }

    /** Crash detection: off until the driver turns it on and gives a number. */
    fun crashDetect(context: Context): Boolean = prefs(context).getBoolean("crash_detect", false)

    fun crashContact(context: Context): String? = prefs(context).getString("crash_contact", null)?.trim()

    /** "Two hours of driving: take a break" (then every hour) until a 15-minute stop. */
    fun restReminder(context: Context): Boolean =
        prefs(context).getBoolean("rest_reminder", true)

    /** Next prayer and its time next to the temperature and city. */
    fun prayerOnScreen(context: Context): Boolean =
        prefs(context).getBoolean("prayer_on_screen", true)

    /** "10 minutes to Asr" said before each prayer. */
    fun prayerReminder(context: Context): Boolean =
        prefs(context).getBoolean("prayer_reminder", true)

    /** Engine size in litres, for fuel use on cars without a MAF sensor (Proton Saga 1.3 by default). */
    fun obdDisplacement(context: Context): Double =
        prefs(context).getString("obd_displacement", null)?.toDoubleOrNull()?.takeIf { it in 0.5..8.0 } ?: 1.332

    /** "voice", "beep" or "off". */
    fun roadAlertSound(context: Context): String =
        prefs(context).getString("road_alert_sound", "voice") ?: "voice"

    /** Tell Android Auto the car is parked when GPS speed has been ~0 for a few seconds. */
    fun roadReportParked(context: Context): Boolean =
        prefs(context).getBoolean("road_report_parked", true)

    /** Language of spoken alerts: "ar" (default), "en", or "app" (the app's language). */
    fun roadVoiceLanguage(context: Context): String =
        prefs(context).getString("road_voice_language", "ar") ?: "ar"

    /** Outside temperature and city on the car screen. */
    fun roadShowWeather(context: Context): Boolean =
        prefs(context).getBoolean("road_show_weather", true)

    fun roadOverlay(context: Context): Boolean =
        prefs(context).getBoolean("road_overlay", true)

    /** "top_right", "top_left", "bottom_right" or "bottom_left". */
    fun roadOverlayCorner(context: Context): String =
        prefs(context).getString("road_overlay_corner", "top_right") ?: "top_right"

    /** The driver's Gemini API key, used only to read the car licence photo. */
    fun geminiKey(context: Context): String? =
        prefs(context).getString("gemini_key", null)?.trim()?.takeIf { it.isNotEmpty() }

    /** The car's details from the licence, or null before a scan. */
    fun license(context: Context): dev.caraalink.road.LicenseInfo? {
        val raw = prefs(context).getString("car_license", null) ?: return null
        return runCatching {
            val o = org.json.JSONObject(raw)
            fun s(k: String) = o.optString(k, "")
            fun n(k: String) = if (o.has(k) && !o.isNull(k)) o.optInt(k) else null
            dev.caraalink.road.LicenseInfo(
                plate = s("plate"), make = s("make"), model = s("model"), year = n("year"), body = s("body"),
                color = s("color"), cc = n("cc"), cylinders = n("cylinders"), fuel = s("fuel"),
                engineNo = s("engine_no"), chassisNo = s("chassis_no"), trafficUnit = s("traffic_unit"),
                issued = dev.caraalink.road.LicenseInfo.date(s("issued")),
                expires = dev.caraalink.road.LicenseInfo.date(s("expires")),
                inspectionYear = n("inspection_year"),
            )
        }.getOrNull()
    }

    fun setLicense(context: Context, l: dev.caraalink.road.LicenseInfo) {
        val o = org.json.JSONObject()
            .put("plate", l.plate).put("make", l.make).put("model", l.model).put("year", l.year ?: org.json.JSONObject.NULL)
            .put("body", l.body).put("color", l.color).put("cc", l.cc ?: org.json.JSONObject.NULL)
            .put("cylinders", l.cylinders ?: org.json.JSONObject.NULL).put("fuel", l.fuel)
            .put("engine_no", l.engineNo).put("chassis_no", l.chassisNo).put("traffic_unit", l.trafficUnit)
            .put("issued", l.issued?.toString() ?: "").put("expires", l.expires?.toString() ?: "")
            .put("inspection_year", l.inspectionYear ?: org.json.JSONObject.NULL)
        prefs(context).edit().putString("car_license", o.toString()).apply()
    }

    fun setObdDisplacement(context: Context, litres: Double) {
        prefs(context).edit().putString("obd_displacement", String.format(java.util.Locale.US, "%.3f", litres)).apply()
    }

    /** "ar" (the default), "en", or "system" for the phone's language. */
    fun appLanguage(context: Context): String = prefs(context).getString("app_language", "ar") ?: "ar"

    /** Puts the app in its chosen language; a no-op when it already is. */
    fun applyLanguage(context: Context) {
        val want = when (val tag = appLanguage(context)) {
            "system" -> androidx.core.os.LocaleListCompat.getEmptyLocaleList()
            else -> androidx.core.os.LocaleListCompat.forLanguageTags(tag)
        }
        if (androidx.appcompat.app.AppCompatDelegate.getApplicationLocales().toLanguageTags() != want.toLanguageTags()) {
            androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(want)
        }
    }

    /** One-time fixes to stored settings; each runs once on its own. */
    fun migrateOilInterval(context: Context) {
        val p = prefs(context)
        // The oil interval was 5000 km by default; the driver's car does 10000.
        if (!p.getBoolean("oil_interval_10k_done", false)) p.edit().apply {
            if (p.getString("service_oil_interval", null) == "5000") putString("service_oil_interval", "10000")
            putBoolean("oil_interval_10k_done", true)
        }.apply()
        // December 2026 fuel rise: the old 95 default (24) becomes the new 95 price.
        if (!p.getBoolean("fuel_dec26_done", false)) p.edit().apply {
            if (p.getString("fuel_price", null)?.toDoubleOrNull() == 24.0) putString("fuel_price", "26.5")
            putBoolean("fuel_dec26_done", true)
        }.apply()
    }
}
