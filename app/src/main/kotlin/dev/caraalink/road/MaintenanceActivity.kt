package dev.caraalink.road

import android.app.DatePickerDialog
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.caraalink.R
import dev.caraalink.settings.AppSettings
import dev.caraalink.ui.theme.AaBridgeTheme
import dev.caraalink.ui.theme.Dash
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * The maintenance log: the oil change (last, next, km left, all editable), planned work, and
 * done work with what it cost. A done oil change moves the oil reminder on by itself.
 */
class MaintenanceActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AaBridgeTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Screen() }
            }
        }
    }
}

private val KIND_NAMES = mapOf(
    ServiceKind.OIL to R.string.svc_k_oil,
    ServiceKind.AIR_FILTER to R.string.svc_k_air,
    ServiceKind.AC_FILTER to R.string.svc_k_ac,
    ServiceKind.BRAKES to R.string.svc_k_brakes,
    ServiceKind.PLUGS to R.string.svc_k_plugs,
    ServiceKind.TIRES to R.string.svc_k_tires,
    ServiceKind.BATTERY to R.string.svc_k_battery,
    ServiceKind.COOLANT to R.string.svc_k_coolant,
    ServiceKind.GEARBOX_OIL to R.string.svc_k_gearbox,
    ServiceKind.BELT to R.string.svc_k_belt,
    ServiceKind.SERVICE to R.string.svc_k_service,
    ServiceKind.OTHER to R.string.svc_k_other,
)

private fun km(v: Number) = String.format(java.util.Locale.US, "%,d", v.toLong())
private fun money(v: Double) = String.format(java.util.Locale.US, "%,d", v.roundToInt())

@Composable
private fun Box(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Dash.Tile)
            .border(1.dp, Dash.TileBorder, RoundedCornerShape(16.dp)).padding(14.dp),
    ) { content() }
}

@Composable
private fun Screen() {
    val ctx = LocalContext.current
    var version by remember { mutableStateOf(0) }
    val all = remember(version) { ServiceLog.load(ctx) }
    val odo = remember(version) { OilChange.odometerKm(ctx) }
    val today = LocalDate.now()
    var editing by remember { mutableStateOf<ServiceRecord?>(null) }
    var askNumber by remember { mutableStateOf<Int?>(null) } // which number to type: 0 odometer, 1 last oil, 2 next oil

    editing?.let { r ->
        RecordForm(r, odo, onDismiss = { editing = null }, onSave = { ServiceLog.put(ctx, it); editing = null; version++ },
            onDelete = { ServiceLog.remove(ctx, r.id); editing = null; version++ })
    }
    askNumber?.let { which ->
        val start = when (which) {
            0 -> odo
            1 -> AppSettings.serviceLastOilKm(ctx)
            else -> OilChange.nextKm(ctx)
        }
        NumberDialog(
            title = stringResource(listOf(R.string.svc_odometer, R.string.svc_last_oil, R.string.svc_next_oil)[which]),
            start = start,
            onDismiss = { askNumber = null },
            onSave = { v ->
                when (which) {
                    0 -> { AppSettings.setServiceOdometer(ctx, v); OilChange.odometerSet(ctx) }
                    1 -> { AppSettings.setServiceLastOilKm(ctx, v); AppSettings.setServiceNextOilKm(ctx, null) }
                    else -> AppSettings.setServiceNextOilKm(ctx, v)
                }
                askNumber = null
                version++
            },
        )
    }

    val history = Maintenance.history(all)
    val upcoming = Maintenance.upcoming(all, odo, today)
    LazyColumn(
        Modifier.fillMaxSize().systemBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Text(stringResource(R.string.svc_title), style = MaterialTheme.typography.headlineSmall) }
        item {
            Box {
                Text("🛢 " + stringResource(R.string.svc_k_oil), color = Dash.Muted, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                val left = OilChange.remaining(ctx)
                Text(
                    left?.let { if (it < 0) stringResource(R.string.card_oil_over, (-it).roundToInt()) else stringResource(R.string.svc_left, km(it.roundToInt())) } ?: "—",
                    color = when { left == null -> Dash.Text; left < 0 -> Dash.Red; left < 500 -> Dash.Amber; else -> Dash.Teal },
                    fontSize = 26.sp, fontWeight = FontWeight.ExtraBold,
                )
                Spacer(Modifier.height(8.dp))
                val lastOil = Maintenance.lastOil(all)
                NumberRow(stringResource(R.string.svc_odometer), odo?.let { km(it.roundToInt()) }) { askNumber = 0 }
                NumberRow(
                    stringResource(R.string.svc_last_oil),
                    AppSettings.serviceLastOilKm(ctx)?.let { km(it) + (lastOil?.date?.let { d -> " • $d" } ?: "") },
                ) { askNumber = 1 }
                NumberRow(stringResource(R.string.svc_next_oil), OilChange.nextKm(ctx)?.let { km(it) }) { askNumber = 2 }
                Text(stringResource(R.string.svc_interval_note, km(AppSettings.serviceOilIntervalKm(ctx))), color = Dash.Muted, fontSize = 11.sp)
                Spacer(Modifier.height(8.dp))
                Button(onClick = { editing = ServiceRecord(System.currentTimeMillis(), ServiceKind.OIL, false, today, odo?.roundToInt()) }) {
                    Text(stringResource(R.string.svc_oil_done))
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { editing = ServiceRecord(System.currentTimeMillis(), ServiceKind.SERVICE, false, today, odo?.roundToInt()) }) {
                    Text(stringResource(R.string.svc_add_done))
                }
                OutlinedButton(onClick = { editing = ServiceRecord(System.currentTimeMillis(), ServiceKind.SERVICE, true) }) {
                    Text(stringResource(R.string.svc_add_planned))
                }
            }
        }
        item { Header(stringResource(R.string.svc_upcoming), null) }
        if (upcoming.isEmpty()) item { Text(stringResource(R.string.svc_none), color = Dash.Muted) }
        items(upcoming, key = { it.id }) { r -> RecordRow(r, odo, today) { editing = r } }
        item {
            Header(
                stringResource(R.string.svc_history),
                stringResource(R.string.svc_spent, money(Maintenance.spentIn(all, today.year)), today.year, money(Maintenance.spent(all))),
            )
        }
        if (history.isEmpty()) item { Text(stringResource(R.string.svc_none), color = Dash.Muted) }
        items(history, key = { it.id }) { r -> RecordRow(r, odo, today) { editing = r } }
    }
}

@Composable
private fun Header(title: String, sub: String?) {
    Column(Modifier.padding(top = 10.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        sub?.let { Text(it, color = Dash.Muted, fontSize = 12.sp) }
    }
}

@Composable
private fun NumberRow(label: String, value: String?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = Dash.Text, fontSize = 14.sp)
        Text((value ?: stringResource(R.string.svc_tap_to_set)) + "  ✎", color = if (value == null) Dash.Amber else Dash.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
private fun RecordRow(r: ServiceRecord, odo: Double?, today: LocalDate, onClick: () -> Unit) {
    val dueSoon = r.planned && Maintenance.due(listOf(r), odo, today).isNotEmpty()
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Dash.Tile)
            .border(1.dp, if (dueSoon) Dash.Amber else Dash.TileBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(KIND_NAMES.getValue(r.kind)) + if (r.notes.isNotBlank()) " • ${r.notes}" else "", fontWeight = FontWeight.Bold, maxLines = 1)
            val parts = listOfNotNull(
                r.date?.toString(),
                r.km?.let { km(it) + " " + stringResource(R.string.card_km) },
                if (r.planned && r.km != null && odo != null) stringResource(R.string.svc_left, km((r.km - odo).roundToInt())) else null,
            )
            Text(parts.joinToString(" • "), color = Dash.Muted, fontSize = 12.sp)
        }
        if (r.cost > 0) Text(
            money(r.cost) + " " + stringResource(R.string.trip_d_egp),
            color = if (r.planned) Dash.Muted else Dash.Teal, fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun NumberDialog(title: String, start: Double?, onDismiss: () -> Unit, onSave: (Double) -> Unit) {
    var text by remember { mutableStateOf(start?.roundToInt()?.toString() ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(text, { text = it.filter(Char::isDigit) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), suffix = { Text(stringResource(R.string.card_km)) })
        },
        confirmButton = { TextButton(onClick = { text.toDoubleOrNull()?.let(onSave) }) { Text(stringResource(R.string.license_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

/** Add or change one record. Planned work: due date and/or due km and an estimated cost. */
@Composable
private fun RecordForm(r: ServiceRecord, odo: Double?, onDismiss: () -> Unit, onSave: (ServiceRecord) -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    var kind by remember { mutableStateOf(r.kind) }
    var planned by remember { mutableStateOf(r.planned) }
    var date by remember { mutableStateOf(r.date) }
    var kmText by remember { mutableStateOf(r.km?.toString() ?: "") }
    var cost by remember { mutableStateOf(if (r.cost > 0) r.cost.roundToInt().toString() else "") }
    var notes by remember { mutableStateOf(r.notes) }
    val isNew = remember { ServiceLog.load(ctx).none { it.id == r.id } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (planned) R.string.svc_add_planned else R.string.svc_add_done)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(ServiceKind.values().toList()) { k ->
                        FilterChip(selected = k == kind, onClick = { kind = k }, label = { Text(stringResource(KIND_NAMES.getValue(k)), fontSize = 12.sp) })
                    }
                }
                OutlinedButton(onClick = {
                    val d = date ?: LocalDate.now()
                    DatePickerDialog(ctx, { _, y, m, day -> date = LocalDate.of(y, m + 1, day) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
                }, modifier = Modifier.fillMaxWidth()) {
                    Text((if (planned) stringResource(R.string.svc_due_date) else stringResource(R.string.svc_date)) + ": " + (date?.toString() ?: "—"))
                }
                OutlinedTextField(kmText, { kmText = it.filter(Char::isDigit) }, singleLine = true,
                    label = { Text(stringResource(if (planned) R.string.svc_due_km else R.string.svc_km)) },
                    supportingText = { odo?.let { Text(stringResource(R.string.svc_now_at, km(it.roundToInt()))) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(cost, { cost = it.filter(Char::isDigit) }, singleLine = true,
                    label = { Text(stringResource(if (planned) R.string.svc_cost_estimate else R.string.svc_cost)) },
                    suffix = { Text(stringResource(R.string.trip_d_egp)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.svc_notes)) })
                if (!isNew && planned) TextButton(onClick = {
                    // Planned work done today: becomes history, at today's date and odometer.
                    planned = false
                    date = LocalDate.now()
                    odo?.let { kmText = it.roundToInt().toString() }
                }) { Text("✓ " + stringResource(R.string.svc_mark_done), color = Dash.Teal) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(r.copy(kind = kind, planned = planned, date = date, km = kmText.toIntOrNull(), cost = cost.toDoubleOrNull() ?: 0.0, notes = notes.trim()))
            }) { Text(stringResource(R.string.license_save)) }
        },
        dismissButton = {
            Row {
                if (!isNew) TextButton(onClick = onDelete) { Text(stringResource(R.string.svc_delete), color = Color(0xFFEF4444)) }
                TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
            }
        },
    )
}
