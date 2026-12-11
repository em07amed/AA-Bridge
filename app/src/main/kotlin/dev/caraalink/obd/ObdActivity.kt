package dev.caraalink.obd

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.caraalink.R
import dev.caraalink.ui.theme.AaBridgeTheme
import dev.caraalink.ui.theme.Dash
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Every reading the OBD adapter gets from the car, live. While it is open, [ObdLink] reads all
 * the PIDs the car supports, not only the strip's. Readings come only while Android Auto is on
 * the car screen, as that is when the adapter is connected.
 */
class ObdActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AaBridgeTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Readings() }
            }
        }
    }

    override fun onResume() { super.onResume(); ObdLink.detailed = true }
    override fun onPause() { ObdLink.detailed = false; super.onPause() }
}

/** One line the live chart can draw: how to get its value from a reading, and how to show it. */
private enum class Series(val label: Int, val unit: String, val digits: Int, val pick: (ObdReading) -> Double?) {
    COOLANT(R.string.obd_l_coolant, "°", 0, { it.coolantC }),
    RPM(R.string.obd_l_rpm, "", 0, { it.rpm }),
    SPEED(R.string.obd_l_speed, " km/h", 0, { it.values[Elm327.SPEED] }),
    FLOW(R.string.obd_l_flow, " L/h", 2, { it.lph }),
    BATTERY(R.string.obd_l_battery, " V", 1, { it.volts }),
    LOAD(R.string.obd_l_load, "%", 0, { it.values[Elm327.LOAD] }),
    THROTTLE(R.string.obd_l_throttle, "%", 0, { it.values[Elm327.THROTTLE] }),
    INTAKE(R.string.obd_l_intake, "°", 0, { it.values[Elm327.IAT] }),
}

/** The chosen reading over the last ten minutes: a line with its latest, lowest and highest value. */
@Composable
private fun LiveChart(history: List<ObdReading>, latest: ObdReading) {
    val available = Series.values().filter { s -> s.pick(latest) != null || history.any { s.pick(it) != null } }
    if (available.isEmpty()) return
    var chosen by remember { mutableStateOf(Series.COOLANT) }
    val series = if (chosen in available) chosen else available.first()
    val points = history.mapNotNull { r -> series.pick(r)?.let { r.at to it } }
    Column(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Dash.Tile)
            .border(1.dp, Dash.TileBorder, RoundedCornerShape(16.dp))
            .padding(14.dp),
    ) {
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(available.size) { i ->
                val s = available[i]
                androidx.compose.material3.FilterChip(
                    selected = s == series,
                    onClick = { chosen = s },
                    label = { Text(stringResource(s.label), fontSize = 12.sp) },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        val now = points.lastOrNull()?.second
        val lo = points.minOfOrNull { it.second }
        val hi = points.maxOfOrNull { it.second }
        androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.Bottom) {
            Text(now?.let { f(it, series.digits) + series.unit } ?: "—", color = Dash.Teal, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.weight(1f))
            if (lo != null && hi != null) Text(
                stringResource(R.string.obd_chart_range, f(lo, series.digits), f(hi, series.digits)),
                color = Dash.Muted, fontSize = 12.sp,
            )
        }
        Spacer(Modifier.height(8.dp))
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(160.dp)) {
            val grid = Dash.TileBorder
            for (i in 0..3) {
                val y = size.height * i / 3f
                drawLine(grid, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), 1f)
            }
            if (points.size < 2) return@Canvas
            val t0 = points.first().first
            val span = (points.last().first - t0).coerceAtLeast(1L).toFloat()
            val min = lo!!
            val range = (hi!! - min).takeIf { it > 1e-6 } ?: 1.0
            fun at(p: Pair<Long, Double>) = androidx.compose.ui.geometry.Offset(
                (p.first - t0) / span * size.width,
                size.height - ((p.second - min) / range).toFloat() * size.height * 0.9f - size.height * 0.05f,
            )
            val line = androidx.compose.ui.graphics.Path()
            points.forEachIndexed { i, p -> val o = at(p); if (i == 0) line.moveTo(o.x, o.y) else line.lineTo(o.x, o.y) }
            val fill = androidx.compose.ui.graphics.Path().apply {
                addPath(line); lineTo(size.width, size.height); lineTo(0f, size.height); close()
            }
            drawPath(fill, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Dash.Teal.copy(alpha = 0.35f), Color.Transparent)))
            drawPath(line, Dash.Teal, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx()))
            drawCircle(Dash.Teal, 4.dp.toPx(), at(points.last()))
        }
        val minutes = points.takeIf { it.size >= 2 }?.let { ((it.last().first - it.first().first) / 60_000).toInt() } ?: 0
        Text(stringResource(R.string.obd_chart_window, maxOf(minutes, 1)), color = Dash.Muted, fontSize = 11.sp)
    }
}

private data class Tile(val label: Int, val value: String, val color: Color = Dash.Text)

private fun f(v: Double, digits: Int = 0) = String.format(Locale.US, "%.${digits}f", v)

private fun tiles(r: ObdReading): List<Tile> {
    val v = r.values
    val out = ArrayList<Tile>()
    fun add(label: Int, pid: Int, fmt: (Double) -> String, warn: (Double) -> Boolean = { false }) {
        v[pid]?.let { out += Tile(label, fmt(it), if (warn(it)) Dash.Red else Dash.Text) }
    }
    r.coolantC?.let { out += Tile(R.string.obd_l_coolant, f(it) + "°", if (it >= 105) Dash.Red else if (it < 65) Dash.Amber else Dash.Teal) }
    r.volts?.let { out += Tile(R.string.obd_l_battery, f(it, 1) + " V", if (it < 12.0) Dash.Red else Dash.Text) }
    r.rpm?.let { out += Tile(R.string.obd_l_rpm, f(it)) }
    add(R.string.obd_l_speed, Elm327.SPEED, { f(it) + " km/h" })
    r.lph?.let { lph ->
        val kmh = v[Elm327.SPEED]
        out += if (kmh != null && kmh > 5) Tile(R.string.obd_l_consumption, f(lph * 100 / kmh, 1) + " L/100")
        else Tile(R.string.obd_l_flow, f(lph, 2) + " L/h")
    }
    r.fuelPct?.let { out += Tile(R.string.obd_l_fuel, f(it) + "%", if (it <= 15) Dash.Red else Dash.Text) }
    add(R.string.obd_l_load, Elm327.LOAD, { f(it) + "%" })
    add(R.string.obd_l_throttle, Elm327.THROTTLE, { f(it) + "%" })
    add(R.string.obd_l_intake, Elm327.IAT, { f(it) + "°" })
    add(R.string.obd_l_oil, Elm327.OIL_TEMP, { f(it) + "°" }, { it >= 130 })
    add(R.string.obd_l_ambient, Elm327.AMBIENT, { f(it) + "°" })
    add(R.string.obd_l_map, Elm327.MAP, { f(it) + " kPa" })
    add(R.string.obd_l_baro, Elm327.BARO, { f(it) + " kPa" })
    add(R.string.obd_l_maf, Elm327.MAF, { f(it, 1) + " g/s" })
    add(R.string.obd_l_timing, Elm327.TIMING, { f(it, 1) + "°" })
    add(R.string.obd_l_stft, Elm327.STFT1, { (if (it > 0) "+" else "") + f(it, 1) + "%" }, { kotlin.math.abs(it) > 20 })
    add(R.string.obd_l_ltft, Elm327.LTFT1, { (if (it > 0) "+" else "") + f(it, 1) + "%" }, { kotlin.math.abs(it) > 20 })
    add(R.string.obd_l_ecu_volts, Elm327.ECU_VOLTS, { f(it, 1) + " V" })
    add(R.string.obd_l_runtime, Elm327.RUNTIME, { val s = it.toInt(); String.format(Locale.US, "%d:%02d", s / 60, s % 60) })
    add(R.string.obd_l_dist_cleared, Elm327.DIST_CLEARED, { f(it) + " km" })
    add(R.string.obd_l_dist_mil, Elm327.DIST_MIL, { f(it) + " km" }, { it > 0 })
    out += Tile(R.string.obd_l_mil, if (r.mil) "⚠ ON" else "OFF", if (r.mil) Dash.Red else Dash.Teal)
    out += Tile(R.string.obd_l_codes, if (r.codes.isEmpty()) "0" else r.codes.joinToString(" "), if (r.codes.isEmpty()) Dash.Teal else Dash.Red)
    return out
}

@Composable
private fun Readings() {
    var reading by remember { mutableStateOf(ObdLink.latest) }
    var problem by remember { mutableStateOf(ObdLink.problem) }
    var history by remember { mutableStateOf(ObdLink.history()) }
    LaunchedEffect(Unit) {
        while (true) {
            reading = ObdLink.latest
            history = ObdLink.history()
            problem = ObdLink.problem
            delay(500)
        }
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize().systemBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(span = { GridItemSpan(2) }) {
            Column {
                Text(stringResource(R.string.obd_live_title), style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(4.dp))
                val status = when {
                    reading.connected -> stringResource(R.string.obd_live_connected, reading.supported.size)
                    problem != null -> stringResource(problem!!)
                    else -> stringResource(R.string.obd_live_off)
                }
                Text(status, color = if (reading.connected) Dash.Teal else Dash.Muted, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (reading.connected || history.isNotEmpty()) item(span = { GridItemSpan(2) }) { LiveChart(history, reading) }
        if (reading.connected) items(tiles(reading)) { t ->
            Column(
                Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Dash.Tile)
                    .border(1.dp, Dash.TileBorder, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Text(stringResource(t.label), color = Dash.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(t.value, color = t.color, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2)
            }
        }
    }
}
