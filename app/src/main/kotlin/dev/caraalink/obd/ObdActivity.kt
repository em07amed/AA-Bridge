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
    LaunchedEffect(Unit) {
        while (true) {
            reading = ObdLink.latest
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
