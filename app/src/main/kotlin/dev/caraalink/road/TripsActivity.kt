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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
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

/** Every saved drive, grouped by month; long-press one or tap its 🗑 to delete it. */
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
    val months = remember(version) { TripStats.byMonth(TripLog.load(ctx), TimeZone.getDefault()) }
    var deleting by remember { mutableStateOf<TripRecord?>(null) }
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

    val monthName = remember { SimpleDateFormat("MMMM yyyy", Locale.getDefault()) }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(stringResource(R.string.trips_title), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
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
            items(trips) { t -> TripRow(t, dayTime, onDelete = { deleting = t }) }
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
private fun TripRow(t: TripRecord, dayTime: SimpleDateFormat, onDelete: () -> Unit) {
    Card(Modifier.fillMaxWidth().combinedClickable(onClick = {}, onLongClick = onDelete)) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(12.dp)) {
                Text(dayTime.format(Date(t.start)), style = MaterialTheme.typography.titleSmall)
                Text(stats(t), style = MaterialTheme.typography.bodyMedium)
            }
            IconButton(onClick = onDelete) { Text("🗑") }
        }
    }
}
