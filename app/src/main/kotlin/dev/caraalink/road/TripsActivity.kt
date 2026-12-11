package dev.caraalink.road

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import android.app.DatePickerDialog
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Card
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.caraalink.R
import dev.caraalink.ui.theme.AaBridgeTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/** Every saved drive, grouped by month or filtered to one day; long-press one or tap its 🗑 to delete it. */
class TripsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AaBridgeTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Trips() }
            }
        }
    }
}

private fun one(v: Double) = String.format(Locale.US, "%.1f", v)

@Composable
private fun Trips() {
    val ctx = LocalContext.current
    var version by remember { mutableStateOf(0) }
    // The day picked in the filter (year, month 1-12, day), or null for every drive.
    var day by remember { mutableStateOf<Triple<Int, Int, Int>?>(null) }
    val all = remember(version) { TripLog.load(ctx) }
    val months = remember(all) { TripStats.byMonth(all, TimeZone.getDefault()) }
    val dayTrips = remember(all, day) { day?.let { (y, m, d) -> TripStats.onDay(all, y, m, d, TimeZone.getDefault()) } }
    val dayName = remember { SimpleDateFormat("EEEE d MMMM yyyy", Locale.getDefault()) }
    var deleting by remember { mutableStateOf<TripRecord?>(null) }
    var showing by remember { mutableStateOf<TripRecord?>(null) }
    var charts by remember { mutableStateOf(false) }
    val dayTime = remember { SimpleDateFormat("EEE d MMM • h:mm a", Locale.getDefault()) }

    deleting?.let { t ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            text = { Text(stringResource(R.string.trips_delete_confirm, dayTime.format(Date(t.start)))) },
            confirmButton = {
                TextButton(onClick = {
                    TripLog.remove(ctx, t.start)
                    deleting = null
                    version++
                }) { Text(stringResource(R.string.trips_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }

    showing?.let { t -> TripDetails(t, onClose = { showing = null }, onDelete = { showing = null; deleting = t }) }

    val monthName = remember { SimpleDateFormat("MMMM yyyy", Locale.getDefault()) }
    LazyColumn(
        modifier = Modifier.fillMaxSize().systemBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(stringResource(R.string.trips_title), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
            androidx.compose.material3.TabRow(selectedTabIndex = if (charts) 1 else 0) {
                androidx.compose.material3.Tab(selected = !charts, onClick = { charts = false }, text = { Text(stringResource(R.string.trips_tab_list)) })
                androidx.compose.material3.Tab(selected = charts, onClick = { charts = true }, text = { Text(stringResource(R.string.trips_tab_charts)) })
            }
            Spacer(Modifier.height(10.dp))
        }
        if (charts) {
            item { TripCharts(all) }
            return@LazyColumn
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // "All" is always there, highlighted when no day is picked.
                if (day == null) androidx.compose.material3.Button(onClick = {}) { Text(stringResource(R.string.trips_all)) }
                else OutlinedButton(onClick = { day = null }) { Text(stringResource(R.string.trips_all)) }
                OutlinedButton(onClick = {
                    val c = Calendar.getInstance()
                    day?.let { (y, m, d) -> c.set(y, m - 1, d) }
                    DatePickerDialog(ctx, { _, y, m, d -> day = Triple(y, m + 1, d) },
                        c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).apply {
                        datePicker.maxDate = System.currentTimeMillis()
                    }.show()
                }) { Text(stringResource(R.string.trips_pick_day)) }
            }
        }
        if (dayTrips != null) {
            val (y, m, d) = day!!
            item {
                val cal = Calendar.getInstance().apply { set(y, m - 1, d) }
                Column(Modifier.padding(top = 12.dp, bottom = 4.dp)) {
                    Text(dayName.format(cal.time), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (dayTrips.isEmpty()) Text(stringResource(R.string.trips_day_empty))
                    else Text(
                        stringResource(R.string.trips_month, dayTrips.size, Trip.km(dayTrips.sumOf { it.meters }),
                            one(dayTrips.sumOf { it.litres }), dayTrips.sumOf { it.cost }.roundToInt()),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            items(dayTrips) { t -> TripRow(t, dayTime, onOpen = { showing = t }, onDelete = { deleting = t }) }
            return@LazyColumn
        }
        if (months.isEmpty()) item { Text(stringResource(R.string.trips_empty)) }
        for ((m, trips) in months) {
            item {
                val cal = Calendar.getInstance().apply { set(m.year, m.month - 1, 1) }
                Column(Modifier.padding(top = 12.dp, bottom = 4.dp)) {
                    Text(monthName.format(cal.time), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        stringResource(R.string.trips_month, m.trips, Trip.km(m.meters), one(m.litres), m.cost.roundToInt()),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            items(trips) { t -> TripRow(t, dayTime, onOpen = { showing = t }, onDelete = { deleting = t }) }
        }
    }
}

@Composable
private fun stats(t: TripRecord): String {
    val minutes = ((t.end - t.start) / 60_000).toInt()
    return stringResource(R.string.trips_row, Trip.km(t.meters), Trip.duration(minutes), t.maxKmh, t.overCount) +
        if (t.litres > 0) stringResource(R.string.trips_row_fuel, one(t.litres), t.cost.roundToInt()) else ""
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TripRow(t: TripRecord, dayTime: SimpleDateFormat, onOpen: () -> Unit, onDelete: () -> Unit) {
    Card(Modifier.fillMaxWidth().combinedClickable(onClick = onOpen, onLongClick = onDelete)) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(12.dp)) {
                Text(dayTime.format(Date(t.start)), style = MaterialTheme.typography.titleSmall)
                Text(stats(t), style = MaterialTheme.typography.bodyMedium)
            }
            t.score?.let { ScoreBadge(it.value) }
            IconButton(onClick = onDelete) { Text("🗑") }
        }
    }
}

/** Everything saved about one drive. */
@Composable
private fun TripDetails(t: TripRecord, onClose: () -> Unit, onDelete: () -> Unit) {
    val date = remember { SimpleDateFormat("EEEE d MMMM yyyy", Locale.getDefault()) }
    val clock = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    val minutes = ((t.end - t.start) / 60_000).toInt()
    val hours = (t.end - t.start) / 3_600_000.0
    val avg = if (hours > 0) (t.meters / 1000 / hours).roundToInt() else 0
    val rows = buildList {
        add(stringResource(R.string.trip_d_time) to "${clock.format(Date(t.start))} ← ${clock.format(Date(t.end))}")
        add(stringResource(R.string.trip_d_distance) to Trip.km(t.meters) + " " + stringResource(R.string.card_km))
        val duration = if (minutes < 60) stringResource(R.string.trip_d_minutes, minutes.toString()) else Trip.duration(minutes)
        add(stringResource(R.string.trip_d_duration) to duration)
        add(stringResource(R.string.trip_d_avg) to "$avg km/h")
        add(stringResource(R.string.trip_d_max) to "${t.maxKmh} km/h")
        add(stringResource(R.string.trip_d_over) to t.overCount.toString())
        t.overSecs?.let { add(stringResource(R.string.trip_d_over_time) to Trip.duration((it / 60.0).roundToInt()) + " " + stringResource(R.string.trip_d_min_short)) }
        t.harshBrakes?.let { add(stringResource(R.string.trip_d_brakes) to it.toString()) }
        t.harshAccels?.let { add(stringResource(R.string.trip_d_accels) to it.toString()) }
        if (t.litres > 0) {
            add(stringResource(R.string.trip_d_fuel) to one(t.litres) + " L")
            if (t.meters > 0) add(stringResource(R.string.trip_d_per100) to one(t.litres * 100_000 / t.meters) + " L/100")
            add(stringResource(R.string.trip_d_cost) to t.cost.roundToInt().toString() + " " + stringResource(R.string.trip_d_egp))
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(date.format(Date(t.start))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                t.score?.let { sc ->
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        ScoreBadge(sc.value, 56)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(stringResource(GRADE_NAMES.getValue(sc.grade)), fontWeight = FontWeight.Bold, color = scoreColor(sc.value))
                            sc.reasons.firstOrNull()?.let { Text(stringResource(TIP_NAMES.getValue(it)), style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
                for ((k, v) in rows) Row(Modifier.fillMaxWidth()) {
                    Text(k, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(v, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(android.R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDelete) { Text(stringResource(R.string.trips_delete)) } },
    )
}

private val GRADE_NAMES = mapOf(
    DriverScore.Grade.EXCELLENT to R.string.score_excellent,
    DriverScore.Grade.GOOD to R.string.score_good,
    DriverScore.Grade.FAIR to R.string.score_fair,
    DriverScore.Grade.POOR to R.string.score_poor,
)

private val TIP_NAMES = mapOf(
    DriverScore.Reason.SPEEDING_TIME to R.string.score_tip_speeding_time,
    DriverScore.Reason.SPEEDING_STRETCHES to R.string.score_tip_speeding,
    DriverScore.Reason.HARSH_BRAKES to R.string.score_tip_brakes,
    DriverScore.Reason.HARSH_ACCELS to R.string.score_tip_accels,
    DriverScore.Reason.TOP_SPEED to R.string.score_tip_top,
)
