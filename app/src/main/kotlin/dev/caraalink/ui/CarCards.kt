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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
    val nextDate = remember(refresh) {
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
                oil?.let { if (it < 0) stringResource(R.string.card_oil_over, (-it).roundToInt()) else "${it.roundToInt()} " + stringResource(R.string.card_km) }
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
                    if (it.second < 0) stringResource(R.string.card_days_over, -it.second) else stringResource(R.string.card_days_left, it.second)
                } ?: "—",
                if (nextDate == null) stringResource(R.string.card_set_in_settings) else " ",
                Modifier.weight(1f),
                valueColor = when {
                    nextDate == null -> Dash.Text
                    nextDate.second < 0 -> Dash.Red
                    nextDate.second <= CarDate.WARN_DAYS -> Dash.Amber
                    else -> Dash.Teal
                },
                onClick = onOpenSettings,
            )
        }
        val car = remember(refresh) { AppSettings.license(ctx) }
        if (car != null) CarCard(
            "🚘 " + stringResource(R.string.card_my_car),
            car.plate.ifBlank { "—" },
            car.carName(),
            Modifier.fillMaxWidth(),
            onClick = onOpenSettings,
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
    onClick: () -> Unit,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Dash.Tile)
            .border(1.dp, Dash.TileBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(title, color = Dash.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        Text(value, color = valueColor, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(sub, color = Dash.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
