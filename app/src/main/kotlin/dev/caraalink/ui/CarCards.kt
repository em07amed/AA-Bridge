package dev.caraalink.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.caraalink.R
import dev.caraalink.road.CarDate
import dev.caraalink.road.OilChange
import dev.caraalink.road.Trip
import dev.caraalink.road.TripLog
import dev.caraalink.road.TripStats
import dev.caraalink.road.TripsActivity
import dev.caraalink.settings.AppSettings
import dev.caraalink.ui.theme.Dash
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

private val DATE_NAMES = mapOf(
    CarDate.LICENSE to R.string.car_date_license,
    CarDate.INSURANCE to R.string.car_date_insurance,
    CarDate.INSPECTION to R.string.car_date_inspection,
    CarDate.WASH to R.string.car_date_wash,
)

/**
 * The car at a glance on the home screen: last drive, this month, oil, the next car date
 * and the OBD adapter. Trip cards open the history; the rest open settings.
 * [refresh] changes whenever the screen comes back, so the numbers are re-read.
 */
@Composable
fun CarCards(refresh: Int, onOpenSettings: () -> Unit) {
    val ctx = LocalContext.current
    val trips = remember(refresh) { TripLog.load(ctx) }
    val month = remember(trips) { TripStats.byMonth(trips, TimeZone.getDefault()).firstOrNull() }
    val oil = remember(refresh) { OilChange.remaining(ctx) }
    var bump by remember { mutableStateOf(0) }
    var renewing by remember { mutableStateOf<CarDate?>(null) }
    renewing?.let { d -> RenewDialog(d, onDone = { renewing = null; bump++ }) }
    val nextDate = remember(refresh, bump) {
        CarDate.values().mapNotNull { d -> AppSettings.carDate(ctx, d)?.let { d to CarDate.daysLeft(it, LocalDate.now()) } }
            .minByOrNull { it.second }
    }
    val obdOn = remember(refresh) { AppSettings.obdEnabled(ctx) }
    val openTrips = { ctx.startActivity(Intent(ctx, TripsActivity::class.java)) }
    val when_ = remember { SimpleDateFormat("EEE d MMM • h:mm a", Locale.getDefault()) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val last = trips.maxByOrNull { it.start }
            CarCard(
                "🚗 " + stringResource(R.string.card_last_trip),
                last?.let { Trip.km(it.meters) + " " + stringResource(R.string.card_km) } ?: "—",
                last?.let { t -> when_.format(Date(t.start)) + (t.score?.let { " • ⭐ ${it.value}" } ?: "") } ?: stringResource(R.string.card_no_trips),
                Modifier.weight(1f), onClick = openTrips,
            )
            CarCard(
                "📅 " + stringResource(R.string.card_this_month),
                month?.let { Trip.km(it.first.meters) + " " + stringResource(R.string.card_km) } ?: "—",
                month?.let { stringResource(R.string.card_month_sub, it.first.trips, it.first.cost.roundToInt()) } ?: " ",
                Modifier.weight(1f), onClick = openTrips,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CarCard(
                "🛢 " + stringResource(R.string.card_oil),
                oil?.let { if (it < 0) stringResource(R.string.card_oil_over, (-it).roundToInt()) else String.format(Locale.US, "%,d", it.roundToInt()) + " " + stringResource(R.string.card_km) }
                    ?: "—",
                if (oil == null) stringResource(R.string.card_set_in_settings) else stringResource(R.string.card_oil_sub),
                Modifier.weight(1f),
                valueColor = when {
                    oil == null -> Dash.Text
                    oil < 0 -> Dash.Red
                    oil < 500 -> Dash.Amber
                    else -> Dash.Teal
                },
                onClick = { ctx.startActivity(Intent(ctx, dev.caraalink.road.MaintenanceActivity::class.java)) },
            )
            CarCard(
                "🗓 " + (nextDate?.let { stringResource(DATE_NAMES.getValue(it.first)) } ?: stringResource(R.string.card_dates)),
                nextDate?.let {
                    when {
                        it.second < 0 -> stringResource(R.string.card_days_over, -it.second)
                        it.second == 0L -> stringResource(R.string.card_today)
                        else -> stringResource(R.string.card_days_left, it.second)
                    }
                } ?: "—",
                if (nextDate == null) stringResource(R.string.card_set_in_settings)
                else if (nextDate.second <= CarDate.WARN_DAYS) stringResource(R.string.card_tap_when_done) else " ",
                Modifier.weight(1f),
                valueColor = when {
                    nextDate == null -> Dash.Text
                    nextDate.second < 0 -> Dash.Red
                    nextDate.second <= CarDate.WARN_DAYS -> Dash.Amber
                    else -> Dash.Teal
                },
                onClick = { nextDate?.let { renewing = it.first } ?: onOpenSettings() },
            )
        }
        val car = remember(refresh) { AppSettings.license(ctx) }
        var showCar by remember { mutableStateOf(false) }
        if (showCar && car != null) MyCarDialog(car, onClose = { showCar = false; bump++ }, onOpenSettings = onOpenSettings)
        if (car != null) CarCard(
            "🚘 " + stringResource(R.string.card_my_car),
            car.plate.ifBlank { "—" },
            car.carName() + " • ⛽ " + stringResource(R.string.card_fuel_price, AppSettings.fuelPrice(ctx).let { if (it % 1 == 0.0) it.toLong().toString() else it.toString() }),
            Modifier.fillMaxWidth(),
            trailing = {
                val pic = remember(refresh, bump) { loadCarPicture(ctx) }
                pic?.let { androidx.compose.foundation.Image(it, null, Modifier.size(width = 96.dp, height = 56.dp)) } ?: CarPicture(carColor(car.color))
            },
            onClick = { showCar = true },
        )
        CarCard(
            "🔌 OBD",
            stringResource(if (obdOn) R.string.card_obd_on else R.string.card_obd_off),
            if (obdOn) AppSettings.obdDevice(ctx) ?: " " else stringResource(R.string.card_obd_hint),
            Modifier.fillMaxWidth(),
            valueColor = if (obdOn) Dash.Teal else Dash.Muted,
            onClick = if (obdOn) ({ ctx.startActivity(Intent(ctx, dev.caraalink.obd.ObdActivity::class.java)) }) else onOpenSettings,
        )
    }
}

@Composable
private fun CarCard(
    title: String,
    value: String,
    sub: String,
    modifier: Modifier,
    valueColor: Color = Dash.Text,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Dash.Tile)
            .border(1.dp, Dash.TileBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Dash.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(value, color = valueColor, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, color = Dash.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
    }
}

/** A colour for the car from the licence's colour words ("رمادي غامق" → dark grey). */
private fun carColor(name: String): Color {
    val base = listOf(
        "أبيض" to 0xFFF3F4F6, "ابيض" to 0xFFF3F4F6, "أسود" to 0xFF1F2937, "اسود" to 0xFF1F2937,
        "فضي" to 0xFFC0C4C8, "رمادي" to 0xFF9CA3AF, "أحمر" to 0xFFDC2626, "احمر" to 0xFFDC2626, "نبيتي" to 0xFF7F1D1D,
        "أزرق" to 0xFF2563EB, "ازرق" to 0xFF2563EB, "كحلي" to 0xFF1E3A8A, "أخضر" to 0xFF16A34A, "اخضر" to 0xFF16A34A,
        "بيج" to 0xFFD6C7A1, "بني" to 0xFF78350F, "ذهبي" to 0xFFCA8A04, "برتقالي" to 0xFFEA580C, "أصفر" to 0xFFFACC15, "اصفر" to 0xFFFACC15,
        "white" to 0xFFF3F4F6, "black" to 0xFF1F2937, "silver" to 0xFFC0C4C8, "grey" to 0xFF9CA3AF, "gray" to 0xFF9CA3AF,
        "red" to 0xFFDC2626, "blue" to 0xFF2563EB, "green" to 0xFF16A34A,
    ).firstOrNull { name.contains(it.first, ignoreCase = true) }?.second ?: return Dash.Teal
    val c = Color(base)
    return when {
        name.contains("غامق") || name.contains("dark", true) -> Color(c.red * 0.6f, c.green * 0.6f, c.blue * 0.6f)
        name.contains("فاتح") || name.contains("light", true) -> Color(c.red + (1 - c.red) * 0.4f, c.green + (1 - c.green) * 0.4f, c.blue + (1 - c.blue) * 0.4f)
        else -> c
    }
}

/** A side view of a saloon in the car's own colour (not the maker's badge). */
@Composable
private fun CarPicture(color: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(width = 96.dp, height = 48.dp)) {
        val w = size.width
        val h = size.height
        val body = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.04f, h * 0.70f)
            lineTo(w * 0.06f, h * 0.50f)
            quadraticBezierTo(w * 0.10f, h * 0.44f, w * 0.24f, h * 0.42f)
            lineTo(w * 0.36f, h * 0.20f)
            quadraticBezierTo(w * 0.40f, h * 0.14f, w * 0.48f, h * 0.14f)
            lineTo(w * 0.66f, h * 0.14f)
            quadraticBezierTo(w * 0.72f, h * 0.15f, w * 0.76f, h * 0.22f)
            lineTo(w * 0.86f, h * 0.42f)
            quadraticBezierTo(w * 0.96f, h * 0.45f, w * 0.97f, h * 0.56f)
            lineTo(w * 0.96f, h * 0.70f)
            close()
        }
        drawPath(body, color)
        // Windows.
        val glass = Color(0xFF0B1220)
        val win = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.29f, h * 0.42f); lineTo(w * 0.38f, h * 0.22f); lineTo(w * 0.55f, h * 0.22f); lineTo(w * 0.55f, h * 0.42f); close()
            moveTo(w * 0.58f, h * 0.42f); lineTo(w * 0.58f, h * 0.22f); lineTo(w * 0.70f, h * 0.22f); lineTo(w * 0.79f, h * 0.42f); close()
        }
        drawPath(win, glass)
        // Wheels.
        for (x in listOf(0.24f, 0.78f)) {
            drawCircle(Color(0xFF111111), h * 0.17f, androidx.compose.ui.geometry.Offset(w * x, h * 0.72f))
            drawCircle(Color(0xFF9CA3AF), h * 0.08f, androidx.compose.ui.geometry.Offset(w * x, h * 0.72f))
        }
    }
}

/** The driver's own picture for the car card (a photo of the car, a badge…), kept in the app's files. */
private fun carPictureFile(ctx: android.content.Context) = java.io.File(ctx.filesDir, "car_picture.png")

private fun loadCarPicture(ctx: android.content.Context): androidx.compose.ui.graphics.ImageBitmap? =
    carPictureFile(ctx).takeIf { it.exists() }?.let { runCatching { android.graphics.BitmapFactory.decodeFile(it.path)?.asImageBitmap() }.getOrNull() }

/** Copies the picked image, scaled to at most 512 px, into the app's files. */
private fun saveCarPicture(ctx: android.content.Context, uri: android.net.Uri): Boolean = runCatching {
    val src = ctx.contentResolver.openInputStream(uri)!!.use { android.graphics.BitmapFactory.decodeStream(it) }!!
    val k = minOf(1f, 512f / maxOf(src.width, src.height))
    val bmp = if (k < 1f) android.graphics.Bitmap.createScaledBitmap(src, (src.width * k).toInt(), (src.height * k).toInt(), true) else src
    java.io.FileOutputStream(carPictureFile(ctx)).use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
}.isSuccess

/** The car's details from the licence, and the fuel price used for each drive's cost. */
@Composable
private fun MyCarDialog(car: dev.caraalink.road.LicenseInfo, onClose: () -> Unit, onOpenSettings: () -> Unit) {
    val ctx = LocalContext.current
    var picture by remember { mutableStateOf(loadCarPicture(ctx)) }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri -> if (uri != null && saveCarPicture(ctx, uri)) picture = loadCarPicture(ctx) }
    var price by remember { mutableStateOf(AppSettings.fuelPrice(ctx).let { if (it % 1 == 0.0) it.toLong().toString() else it.toString() }) }
    val rows = listOfNotNull(
        car.plate.takeIf { it.isNotBlank() }?.let { R.string.license_plate to it },
        car.carName().takeIf { it.isNotBlank() }?.let { R.string.license_model to it },
        car.color.takeIf { it.isNotBlank() }?.let { R.string.license_color to it },
        car.cc?.let { R.string.license_cc to it.toString() },
        car.engineNo.takeIf { it.isNotBlank() }?.let { R.string.license_engine to it },
        car.chassisNo.takeIf { it.isNotBlank() }?.let { R.string.license_chassis to it },
        car.expires?.let { R.string.license_expires to it.toString() },
        car.inspectionYear?.let { R.string.license_inspection to it.toString() },
    )
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.card_my_car)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    picture?.let { androidx.compose.foundation.Image(it, null, Modifier.size(width = 96.dp, height = 56.dp)) } ?: CarPicture(carColor(car.color))
                    Spacer(Modifier.weight(1f))
                    Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                        androidx.compose.material3.TextButton(onClick = {
                            pick.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }) { Text(stringResource(R.string.car_pic_choose)) }
                        if (picture != null) androidx.compose.material3.TextButton(onClick = { carPictureFile(ctx).delete(); picture = null }) {
                            Text(stringResource(R.string.car_pic_remove), color = Dash.Muted)
                        }
                    }
                }
                for ((k, v) in rows) Row {
                    Text(stringResource(k), Modifier.weight(1f), fontSize = 13.sp, color = Dash.Muted)
                    Text(v, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((name, v) in listOf("80" to AppSettings.FUEL_80, "92" to AppSettings.FUEL_92, "95" to AppSettings.FUEL_95)) {
                        val text = v.toString().removeSuffix(".0")
                        androidx.compose.material3.FilterChip(
                            selected = price == text, onClick = { price = text },
                            label = { Text("$name • $text", fontSize = 12.sp) },
                        )
                    }
                }
                androidx.compose.material3.OutlinedTextField(
                    price, { price = it.filter { c -> c.isDigit() || c == '.' } }, singleLine = true,
                    label = { Text(stringResource(R.string.fuel_price_title)) },
                    supportingText = { Text(stringResource(R.string.fuel_price_note)) },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                price.toDoubleOrNull()?.takeIf { it > 0 }?.let { AppSettings.setFuelPrice(ctx, it) }
                onClose()
            }) { Text(stringResource(R.string.license_save)) }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { onClose(); onOpenSettings() }) { Text(stringResource(R.string.license_scan_title)) } },
    )
}

/**
 * "Done": the wash (or renewal) was done today, pick when the next one is. The wash offers
 * one, two or four weeks; the papers a year; any of them a date of your own.
 */
@Composable
private fun RenewDialog(d: CarDate, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val today = LocalDate.now()
    fun set(date: LocalDate) { AppSettings.setCarDate(ctx, d, date); onDone() }
    val quick = if (d == CarDate.WASH) {
        listOf(R.string.renew_1w to today.plusWeeks(1), R.string.renew_2w to today.plusWeeks(2), R.string.renew_1m to today.plusMonths(1))
    } else {
        listOf(R.string.renew_1y to (AppSettings.carDate(ctx, d)?.takeIf { it.isAfter(today.minusMonths(3)) } ?: today).plusYears(1))
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDone,
        title = { Text(stringResource(if (d == CarDate.WASH) R.string.renew_wash_title else R.string.renew_title, stringResource(DATE_NAMES.getValue(d)))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.renew_next))
                for ((label, date) in quick) androidx.compose.material3.OutlinedButton(onClick = { set(date) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(label) + " • " + date)
                }
                androidx.compose.material3.OutlinedButton(onClick = {
                    android.app.DatePickerDialog(ctx, { _, y, m, day -> set(LocalDate.of(y, m + 1, day)) }, today.year, today.monthValue - 1, today.dayOfMonth).show()
                }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.renew_pick)) }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onDone) { Text(stringResource(android.R.string.cancel)) } },
    )
}
