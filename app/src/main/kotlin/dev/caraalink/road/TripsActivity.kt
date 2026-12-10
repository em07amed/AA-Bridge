package dev.caraalink.road

import android.content.Context
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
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
import androidx.compose.ui.viewinterop.AndroidView
import dev.caraalink.R
import dev.caraalink.ui.theme.AaBridgeTheme
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/** Every saved drive, grouped by month; tap one for its route on a map, long-press to delete it. */
class TripsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // OpenStreetMap asks apps to identify themselves; tiles are cached in the app's own storage.
        Configuration.getInstance().apply {
            userAgentValue = packageName
            osmdroidBasePath = java.io.File(cacheDir, "osmdroid")
            osmdroidTileCache = java.io.File(cacheDir, "osmdroid/tiles")
        }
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
    var open by remember { mutableStateOf<TripRecord?>(null) }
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
                    open = null
                    version++
                }) { Text(stringResource(R.string.trips_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }

    val shown = open
    if (shown != null) {
        BackHandler { open = null }
        TripDetail(shown, dayTime, onDelete = { deleting = shown })
        return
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
            items(trips) { t -> TripRow(t, dayTime, onOpen = { open = t }, onDelete = { deleting = t }) }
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
        Column(Modifier.padding(12.dp)) {
            Text(dayTime.format(Date(t.start)), style = MaterialTheme.typography.titleSmall)
            Text(stats(t), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** One drive: its route on an OpenStreetMap map, the numbers, and a delete button. */
@Composable
private fun TripDetail(t: TripRecord, dayTime: SimpleDateFormat, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    val track = remember(t.start) { TripLog.track(ctx, t.start) }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(dayTime.format(Date(t.start)), style = MaterialTheme.typography.titleLarge)
        Text(stats(t), style = MaterialTheme.typography.bodyMedium)
        if (track.size >= 2) {
            AndroidView(
                factory = { c -> routeMap(c, track) },
                modifier = Modifier.fillMaxWidth().weight(1f),
                onRelease = { it.onDetach() },
            )
        } else {
            Text(stringResource(R.string.trips_no_route), modifier = Modifier.weight(1f))
        }
        Button(
            onClick = onDelete,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.trips_delete)) }
    }
}

private fun routeMap(c: Context, track: List<LatLon>): MapView {
    val map = MapView(c)
    map.setTileSource(TileSourceFactory.MAPNIK)
    map.setMultiTouchControls(true)
    val points = track.map { GeoPoint(it.lat, it.lon) }
    map.overlays += Polyline(map).apply {
        setPoints(points)
        outlinePaint.color = AndroidColor.rgb(0x1E, 0x88, 0xE5)
        outlinePaint.strokeWidth = 10f
    }
    for ((p, title) in listOf(points.first() to c.getString(R.string.trips_start), points.last() to c.getString(R.string.trips_end))) {
        map.overlays += Marker(map).apply {
            position = p
            this.title = title
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        }
    }
    // Fit the whole route once the view has its size.
    map.addOnFirstLayoutListener { _, _, _, _, _ ->
        map.zoomToBoundingBox(BoundingBox.fromGeoPoints(points).increaseByScale(1.2f), false)
    }
    return map
}
