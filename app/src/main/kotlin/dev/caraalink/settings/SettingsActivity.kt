package dev.caraalink.settings

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat

class SettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            supportFragmentManager
                .beginTransaction()
                .replace(android.R.id.content, RootPreferenceFragment())
                .commit()
        }
    }

    class RootPreferenceFragment : PreferenceFragmentCompat() {

        private val exportTo = registerForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"),
        ) { uri ->
            if (uri == null) return@registerForActivityResult
            val ctx = requireContext()
            val ok = runCatching { Backup.export(ctx, uri) }
            android.widget.Toast.makeText(
                ctx, if (ok.isSuccess) getString(dev.caraalink.R.string.backup_exported) else ok.exceptionOrNull().toString(),
                android.widget.Toast.LENGTH_LONG,
            ).show()
        }

        private val importFrom = registerForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
        ) { uri ->
            if (uri == null) return@registerForActivityResult
            val ctx = requireContext()
            androidx.appcompat.app.AlertDialog.Builder(ctx)
                .setMessage(dev.caraalink.R.string.backup_import_confirm)
                .setPositiveButton(dev.caraalink.R.string.backup_import_title) { _, _ ->
                    val ok = runCatching { Backup.import(ctx, uri) }
                    if (ok.isSuccess) {
                        android.widget.Toast.makeText(ctx, dev.caraalink.R.string.backup_imported, android.widget.Toast.LENGTH_LONG).show()
                        // Start again so every screen and service reads the imported data.
                        ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.let {
                            startActivity(Intent.makeRestartActivityTask(it.component))
                        }
                        Runtime.getRuntime().exit(0)
                    } else {
                        android.widget.Toast.makeText(ctx, getString(dev.caraalink.R.string.backup_import_failed), android.widget.Toast.LENGTH_LONG).show()
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        private val takeLicence = registerForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
        ) { r ->
            if (r.resultCode == android.app.Activity.RESULT_OK) {
                readLicence(android.net.Uri.fromFile(java.io.File(java.io.File(requireContext().cacheDir, "scan"), "licence.jpg")))
            }
        }

        /** "Scan the car licence": key check, camera, then Gemini, then a form to check before saving. */
        private fun setupLicense() {
            val ctx = requireContext()
            findPreference<androidx.preference.EditTextPreference>("gemini_key")?.apply {
                setOnBindEditTextListener { it.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD }
                summaryProvider = Preference.SummaryProvider<androidx.preference.EditTextPreference> { p ->
                    if (p.text.isNullOrBlank()) getString(dev.caraalink.R.string.gemini_key_summary) else getString(dev.caraalink.R.string.gemini_key_set)
                }
            }
            val scan = findPreference<Preference>("license_scan") ?: return
            AppSettings.license(ctx)?.let { l ->
                scan.summary = listOf(l.plate, l.carName()).filter { it.isNotBlank() }.joinToString(" • ")
            }
            scan.setOnPreferenceClickListener {
                if (AppSettings.geminiKey(ctx) == null) {
                    androidx.appcompat.app.AlertDialog.Builder(ctx)
                        .setMessage(dev.caraalink.R.string.license_need_key)
                        .setPositiveButton(dev.caraalink.R.string.license_get_key) { _, _ ->
                            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://aistudio.google.com/apikey")))
                        }
                        .setNegativeButton(android.R.string.cancel, null)
                        .show()
                    return@setOnPreferenceClickListener true
                }
                runCatching { takeLicence.launch(Intent(ctx, dev.caraalink.road.LicenseCameraActivity::class.java)) }.onFailure {
                    android.widget.Toast.makeText(ctx, it.toString(), android.widget.Toast.LENGTH_LONG).show()
                }
                true
            }
        }

        private fun readLicence(uri: android.net.Uri) {
            val ctx = requireContext()
            val wait = androidx.appcompat.app.AlertDialog.Builder(ctx).setMessage(dev.caraalink.R.string.license_reading).setCancelable(false).show()
            Thread {
                val result = runCatching { dev.caraalink.road.LicenseScanner.read(ctx, uri, AppSettings.geminiKey(ctx)) }
                // The photo is not kept.
                java.io.File(java.io.File(ctx.cacheDir, "scan"), "licence.jpg").delete()
                activity?.runOnUiThread {
                    wait.dismiss()
                    if (!isAdded) return@runOnUiThread
                    result.onSuccess { reviewLicence(it) }.onFailure { e ->
                        val msg = when ((e as? dev.caraalink.road.LicenseScanner.ScanError)?.reason) {
                            dev.caraalink.road.LicenseScanner.ScanError.Reason.BAD_KEY -> getString(dev.caraalink.R.string.license_bad_key)
                            dev.caraalink.road.LicenseScanner.ScanError.Reason.NOT_A_LICENCE -> getString(dev.caraalink.R.string.license_not_found)
                            else -> getString(dev.caraalink.R.string.license_network) + "\n" + (e.message ?: "")
                        }
                        androidx.appcompat.app.AlertDialog.Builder(ctx).setMessage(msg).setPositiveButton(android.R.string.ok, null).show()
                    }
                }
            }.start()
        }

        /** Every field the scan read, editable; Save keeps them and fills the licence date and engine size. */
        private fun reviewLicence(l: dev.caraalink.road.LicenseInfo) {
            val ctx = requireContext()
            val pad = (16 * resources.displayMetrics.density).toInt()
            val form = android.widget.LinearLayout(ctx).apply { orientation = android.widget.LinearLayout.VERTICAL; setPadding(pad, pad / 2, pad, 0) }
            fun field(label: Int, value: String, numeric: Boolean = false): android.widget.EditText {
                form.addView(android.widget.TextView(ctx).apply { setText(label); textSize = 12f; setPadding(0, pad / 2, 0, 0) })
                return android.widget.EditText(ctx).apply {
                    setText(value)
                    if (numeric) inputType = android.text.InputType.TYPE_CLASS_NUMBER
                    form.addView(this)
                }
            }
            val plate = field(dev.caraalink.R.string.license_plate, l.plate)
            val make = field(dev.caraalink.R.string.license_make, l.make)
            val model = field(dev.caraalink.R.string.license_model, l.model)
            val year = field(dev.caraalink.R.string.license_year, l.year?.toString() ?: "", true)
            val color = field(dev.caraalink.R.string.license_color, l.color)
            val cc = field(dev.caraalink.R.string.license_cc, l.cc?.toString() ?: "", true)
            val engine = field(dev.caraalink.R.string.license_engine, l.engineNo)
            val chassis = field(dev.caraalink.R.string.license_chassis, l.chassisNo)
            val expires = field(dev.caraalink.R.string.license_expires, l.expires?.toString() ?: "")
            val inspection = field(dev.caraalink.R.string.license_inspection, l.inspectionYear?.toString() ?: "", true)
            androidx.appcompat.app.AlertDialog.Builder(ctx)
                .setTitle(dev.caraalink.R.string.license_check_title)
                .setView(android.widget.ScrollView(ctx).apply { addView(form) })
                .setPositiveButton(dev.caraalink.R.string.license_save) { _, _ ->
                    val saved = l.copy(
                        plate = plate.text.toString().trim(),
                        make = make.text.toString().trim(),
                        model = model.text.toString().trim(),
                        year = year.text.toString().toIntOrNull(),
                        color = color.text.toString().trim(),
                        cc = dev.caraalink.road.LicenseInfo.number(cc.text.toString()),
                        engineNo = engine.text.toString().trim(),
                        chassisNo = chassis.text.toString().trim(),
                        expires = dev.caraalink.road.LicenseInfo.date(expires.text.toString()),
                        inspectionYear = inspection.text.toString().toIntOrNull(),
                    )
                    AppSettings.setLicense(ctx, saved)
                    saved.expires?.let { AppSettings.setCarDate(ctx, dev.caraalink.road.CarDate.LICENSE, it) }
                    saved.litres()?.let { litres ->
                        AppSettings.setObdDisplacement(ctx, litres)
                        findPreference<androidx.preference.EditTextPreference>("obd_displacement")?.text =
                            String.format(java.util.Locale.US, "%.3f", litres)
                    }
                    setupCarDates()
                    setupLicense()
                    android.widget.Toast.makeText(ctx, dev.caraalink.R.string.license_saved, android.widget.Toast.LENGTH_LONG).show()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        private fun setupCrash() {
            val ctx = requireContext()
            findPreference<androidx.preference.EditTextPreference>("crash_contact")?.apply {
                setOnBindEditTextListener { it.inputType = android.text.InputType.TYPE_CLASS_PHONE }
                summaryProvider = Preference.SummaryProvider<androidx.preference.EditTextPreference> { p ->
                    p.text?.takeIf { it.isNotBlank() } ?: getString(dev.caraalink.R.string.crash_contact_unset)
                }
            }
            findPreference<Preference>("crash_test")?.setOnPreferenceClickListener {
                val intent = dev.caraalink.road.CrashAlert.composeIntent(ctx, null, test = true)
                if (intent == null) {
                    android.widget.Toast.makeText(ctx, dev.caraalink.R.string.crash_contact_unset, android.widget.Toast.LENGTH_LONG).show()
                } else {
                    runCatching { startActivity(intent) }
                }
                true
            }
        }

        private val askBluetooth = registerForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
        ) { fillObdDevices() }

        private fun bluetoothAllowed(): Boolean =
            android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S ||
                requireContext().checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED

        private fun ago(t: Long): String = android.text.format.DateUtils.getRelativeTimeSpanString(t).toString()

        private fun km(v: Double): String = String.format(java.util.Locale.US, "%,d", v.toLong())

        /** Stored trouble codes and when they were read. */
        private fun refreshCodes() {
            val pref = findPreference<Preference>("obd_codes") ?: return
            val (codes, at) = dev.caraalink.obd.ObdLink.savedCodes(requireContext())
            pref.summary = when {
                at == 0L -> getString(dev.caraalink.R.string.obd_codes_never)
                codes.isEmpty() -> getString(dev.caraalink.R.string.obd_codes_none, ago(at))
                else -> getString(dev.caraalink.R.string.obd_codes_found, codes.joinToString(", "), ago(at))
            }
        }

        private fun showCodes() {
            val ctx = requireContext()
            val (codes, _) = dev.caraalink.obd.ObdLink.savedCodes(ctx)
            val text = if (codes.isEmpty()) getString(dev.caraalink.R.string.obd_codes_never).takeIf {
                dev.caraalink.obd.ObdLink.savedCodes(ctx).second == 0L
            } ?: getString(dev.caraalink.R.string.obd_codes_none, ago(dev.caraalink.obd.ObdLink.savedCodes(ctx).second))
            else codes.joinToString("\n\n") { "$it\n" + dev.caraalink.obd.Dtc.meaning(it) }
            val b = androidx.appcompat.app.AlertDialog.Builder(ctx)
                .setTitle(dev.caraalink.R.string.obd_codes_title)
                .setMessage(text)
                .setNegativeButton(android.R.string.cancel, null)
            if (codes.isNotEmpty()) b.setPositiveButton(dev.caraalink.R.string.obd_codes_clear) { _, _ -> confirmClear() }
            b.show()
        }

        private fun confirmClear() {
            val ctx = requireContext()
            androidx.appcompat.app.AlertDialog.Builder(ctx)
                .setMessage(dev.caraalink.R.string.obd_codes_clear_confirm)
                .setPositiveButton(dev.caraalink.R.string.obd_codes_clear) { _, _ ->
                    val sent = dev.caraalink.obd.ObdLink.requestClear()
                    android.widget.Toast.makeText(
                        ctx,
                        if (sent) dev.caraalink.R.string.obd_codes_cleared else dev.caraalink.R.string.obd_codes_not_connected,
                        android.widget.Toast.LENGTH_LONG,
                    ).show()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        /** Odometer and the next oil change, on the "I changed the oil" row. */
        private fun refreshService() {
            val pref = findPreference<Preference>("service_oil_done") ?: return
            val ctx = requireContext()
            val odo = dev.caraalink.road.OilChange.odometerKm(ctx)
            val left = dev.caraalink.road.OilChange.remaining(ctx)
            pref.summary = when {
                odo == null || left == null -> getString(dev.caraalink.R.string.service_status_unset)
                left < 0 -> getString(dev.caraalink.R.string.service_status_overdue, km(odo), km(-left))
                else -> getString(dev.caraalink.R.string.service_status, km(odo), km(left))
            }
        }

        /** Each car date: its date and how far off it is; tap for a date picker (with "Clear"). */
        private fun setupCarDates() {
            val ctx = requireContext()
            for (d in dev.caraalink.road.CarDate.values()) {
                val pref = findPreference<Preference>(d.key) ?: continue
                fun refresh() {
                    val date = AppSettings.carDate(ctx, d)
                    pref.summary = if (date == null) getString(dev.caraalink.R.string.car_date_unset) else {
                        val days = dev.caraalink.road.CarDate.daysLeft(date, java.time.LocalDate.now())
                        getString(
                            dev.caraalink.R.string.car_date_set,
                            date.toString(),
                            when {
                                days > 0 -> getString(dev.caraalink.R.string.car_date_in, days.toInt())
                                days == 0L -> getString(dev.caraalink.R.string.car_date_today_short)
                                else -> getString(dev.caraalink.R.string.car_date_ago, (-days).toInt())
                            },
                        )
                    }
                }
                refresh()
                pref.setOnPreferenceClickListener {
                    val start = AppSettings.carDate(ctx, d) ?: java.time.LocalDate.now()
                    android.app.DatePickerDialog(ctx, { _, y, m, day ->
                        AppSettings.setCarDate(ctx, d, java.time.LocalDate.of(y, m + 1, day))
                        refresh()
                    }, start.year, start.monthValue - 1, start.dayOfMonth).apply {
                        setButton(android.content.DialogInterface.BUTTON_NEUTRAL, getString(dev.caraalink.R.string.car_date_clear)) { _, _ ->
                            AppSettings.setCarDate(ctx, d, null)
                            refresh()
                        }
                    }.show()
                    true
                }
            }
        }

        /** The paired Bluetooth devices to pick the ELM327 adapter from. */
        @android.annotation.SuppressLint("MissingPermission")
        private fun fillObdDevices() {
            val pref = findPreference<androidx.preference.ListPreference>("obd_device") ?: return
            if (!bluetoothAllowed()) {
                pref.entries = emptyArray()
                pref.entryValues = emptyArray()
                pref.summary = getString(dev.caraalink.R.string.obd_device_no_permission)
                return
            }
            val devices = runCatching {
                requireContext().getSystemService(android.bluetooth.BluetoothManager::class.java)
                    ?.adapter?.bondedDevices?.toList().orEmpty()
            }.getOrDefault(emptyList()).sortedBy { it.name ?: it.address }
            pref.entries = devices.map { (it.name ?: it.address) as CharSequence }.toTypedArray()
            pref.entryValues = devices.map { it.address as CharSequence }.toTypedArray()
            pref.summary = pref.entry ?: getString(dev.caraalink.R.string.obd_device_none)
        }

        // AA has no mid-session resolution/DPI renegotiation (confirmed --
        // see claude/roadmap.md): the only way a changed setting here takes
        // effect on an already-running AA session is a full reconnect,
        // which CarSession arms dev.caraalink.aa.AaReconnectBus to do.
        private val videoSettingKeys = setOf(
            "car_orientation", "video_resolution_mode", "video_resolution_custom_width",
            "video_resolution_custom_height", "video_frame_rate", "video_dpi_auto", "video_dpi_manual",
            "aa_auto_crop", "video_downscale_720p",
        )
        private val prefsListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "obd_enabled" || key == "obd_device" || key == "obd_displacement") {
                dev.caraalink.obd.ObdLink.settingsChanged(requireContext())
            }
            if (key == "service_odometer") dev.caraalink.road.OilChange.odometerSet(requireContext())
            if (key?.startsWith("service_") == true) refreshService()
            if (key in videoSettingKeys) {
                updateDpiSummary()
                val reconnect = dev.caraalink.aa.AaReconnectBus.onVideoSettingsChanged
                if (reconnect != null) {
                    Toast.makeText(requireContext(), "Reconnecting Android Auto with the new setting…", Toast.LENGTH_SHORT).show()
                    reconnect()
                }
            }
        }

        override fun onResume() {
            super.onResume()
            preferenceManager.sharedPreferences?.registerOnSharedPreferenceChangeListener(prefsListener)
        }

        override fun onPause() {
            preferenceManager.sharedPreferences?.unregisterOnSharedPreferenceChangeListener(prefsListener)
            super.onPause()
        }

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            setPreferencesFromResource(dev.caraalink.R.xml.root_preferences, rootKey)
            updateDpiSummary()

            findPreference<Preference>("developer_tools")?.setOnPreferenceClickListener {
                startActivity(Intent(requireContext(), dev.caraalink.diagnostics.DeveloperToolsActivity::class.java))
                true
            }
            fillObdDevices()
            refreshCodes()
            refreshService()
            setupCarDates()
            setupLicense()
            setupCrash()
            findPreference<androidx.preference.ListPreference>("app_language")?.setOnPreferenceChangeListener { _, v ->
                // Saved first, then applied: the activity is recreated in the new language.
                androidx.preference.PreferenceManager.getDefaultSharedPreferences(requireContext()).edit().putString("app_language", v as String).commit()
                AppSettings.applyLanguage(requireContext())
                true
            }
            findPreference<Preference>("obd_codes")?.setOnPreferenceClickListener { showCodes(); true }
            findPreference<Preference>("service_log")?.setOnPreferenceClickListener {
                startActivity(Intent(requireContext(), dev.caraalink.road.MaintenanceActivity::class.java)); true
            }
            findPreference<Preference>("obd_live")?.setOnPreferenceClickListener {
                startActivity(Intent(requireContext(), dev.caraalink.obd.ObdActivity::class.java)); true
            }
            findPreference<Preference>("backup_export")?.setOnPreferenceClickListener {
                val day = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                exportTo.launch("drive-bridge-backup-$day.json"); true
            }
            findPreference<Preference>("backup_import")?.setOnPreferenceClickListener {
                importFrom.launch(arrayOf("application/json", "application/octet-stream", "*/*")); true
            }
            findPreference<Preference>("trips_history")?.setOnPreferenceClickListener {
                startActivity(android.content.Intent(requireContext(), dev.caraalink.road.TripsActivity::class.java))
                true
            }
            findPreference<Preference>("service_oil_done")?.setOnPreferenceClickListener {
                val ctx = requireContext()
                val odo = dev.caraalink.road.OilChange.odometerKm(ctx)
                if (odo == null) {
                    android.widget.Toast.makeText(ctx, dev.caraalink.R.string.service_status_unset, android.widget.Toast.LENGTH_LONG).show()
                } else {
                    AppSettings.setServiceLastOilKm(ctx, odo)
                    findPreference<androidx.preference.EditTextPreference>("service_last_oil")?.text = odo.toLong().toString()
                    android.widget.Toast.makeText(ctx, getString(dev.caraalink.R.string.service_oil_done_toast, km(odo)), android.widget.Toast.LENGTH_LONG).show()
                }
                refreshService()
                true
            }
            for (key in listOf("fuel_price", "service_odometer", "service_last_oil", "service_oil_interval", "obd_displacement")) {
                findPreference<androidx.preference.EditTextPreference>(key)?.setOnBindEditTextListener {
                    it.inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                }
            }
            findPreference<Preference>("obd_enabled")?.setOnPreferenceChangeListener { _, on ->
                if (on == true && !bluetoothAllowed()) askBluetooth.launch(android.Manifest.permission.BLUETOOTH_CONNECT)
                true
            }
            findPreference<androidx.preference.ListPreference>("obd_device")?.setOnPreferenceChangeListener { pref, value ->
                val list = pref as androidx.preference.ListPreference
                list.summary = list.entries.getOrNull(list.findIndexOfValue(value as String)) ?: getString(dev.caraalink.R.string.obd_device_none)
                true
            }
            findPreference<Preference>("road_parking")?.let { pref ->
                val app = requireContext().applicationContext
                val spot = dev.caraalink.road.TripNotifier.parking(app)
                pref.summary = if (spot == null) getString(dev.caraalink.R.string.road_parking_none)
                else getString(
                    dev.caraalink.R.string.road_parking_summary,
                    android.text.format.DateUtils.getRelativeTimeSpanString(spot.time).toString(),
                )
                pref.setOnPreferenceClickListener {
                    val s = dev.caraalink.road.TripNotifier.parking(app) ?: return@setOnPreferenceClickListener true
                    runCatching { startActivity(dev.caraalink.road.TripNotifier.mapsIntent(app, s.at)) }
                    true
                }
            }
            findPreference<Preference>("car_profiles")?.setOnPreferenceClickListener {
                showCarProfilesDialog()
                true
            }
            findPreference<Preference>("road_pack")?.let { pref ->
                val app = requireContext().applicationContext
                pref.summary = dev.caraalink.road.RoadPackManager.status(app)
                pref.setOnPreferenceClickListener {
                    Thread({ dev.caraalink.road.RoadPackManager.update(app, force = true) }, "road-pack").start()
                    // Refresh the summary while it checks and downloads.
                    val main = android.os.Handler(android.os.Looper.getMainLooper())
                    val started = System.currentTimeMillis()
                    main.postDelayed(object : Runnable {
                        override fun run() {
                            if (!isAdded) return
                            pref.summary = dev.caraalink.road.RoadPackManager.status(app)
                            val busy = dev.caraalink.road.RoadPackManager.progress != null
                            if (busy || System.currentTimeMillis() - started < 8_000) main.postDelayed(this, 1_000)
                        }
                    }, 500)
                    true
                }
            }
            findPreference<Preference>("check_for_updates_now")?.setOnPreferenceClickListener {
                dev.caraalink.update.UpdateChecker.checkNow(requireContext(), manual = true)
                true
            }
        }

        private fun showCarProfilesDialog() {
            val context = requireContext()
            val profiles = CarProfiles.listProfiles(context)
            val items = (profiles + "+ Save current settings as...").toTypedArray()
            android.app.AlertDialog.Builder(context)
                .setTitle("Car profiles")
                .setItems(items) { _, index ->
                    if (index == profiles.size) {
                        promptSaveProfile()
                    } else {
                        showProfileActionsDialog(profiles[index])
                    }
                }
                .setNegativeButton("Close", null)
                .show()
        }

        private fun promptSaveProfile() {
            val context = requireContext()
            val input = android.widget.EditText(context).apply { hint = "e.g. My Car" }
            android.app.AlertDialog.Builder(context)
                .setTitle("Save current settings as")
                .setView(input)
                .setPositiveButton("Save") { _, _ ->
                    val name = input.text.toString().trim()
                    if (name.isNotEmpty()) {
                        CarProfiles.saveProfile(context, name)
                        Toast.makeText(context, "Saved \"$name\"", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        private fun showProfileActionsDialog(name: String) {
            val context = requireContext()
            android.app.AlertDialog.Builder(context)
                .setTitle(name)
                .setItems(arrayOf("Load", "Delete")) { _, which ->
                    if (which == 0) {
                        CarProfiles.loadProfile(context, name)
                        Toast.makeText(context, "Loaded \"$name\" -- reconnecting if AA is active", Toast.LENGTH_SHORT).show()
                    } else {
                        CarProfiles.deleteProfile(context, name)
                        Toast.makeText(context, "Deleted \"$name\"", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        /**
         * Shows the actual computed density value so the owner can see what's
         * really being sent while calibrating manually -- empirically (not
         * the simple dp=px*density/160 model originally assumed), a HIGHER
         * declared density makes AA's UI look SMALLER on a real car screen,
         * confirmed from live testing. No confirmed correct target value
         * yet, so this doesn't change the formula, just makes the current
         * number visible instead of hidden.
         */
        private fun updateDpiSummary() {
            val context = requireContext()
            val config = dev.caraalink.aa.AaServiceDiscovery.configFromSettings(context)
            findPreference<androidx.preference.SwitchPreferenceCompat>("video_dpi_auto")?.summary =
                "Scale density to the chosen resolution (currently sending density=${config.density})"
            findPreference<Preference>("video_dpi_manual")?.summary =
                "Only used when auto-detect is off (currently sending density=${config.density})"
        }
    }
}
