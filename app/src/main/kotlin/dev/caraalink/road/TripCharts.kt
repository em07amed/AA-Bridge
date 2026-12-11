package dev.caraalink.road

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.caraalink.R
import dev.caraalink.ui.theme.Dash
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** What the bars measure. */
private enum class Metric(val label: Int) { KM(R.string.chart_m_km), TRIPS(R.string.chart_m_trips), TIME(R.string.chart_m_time), COST(R.string.chart_m_cost), SCORE(R.string.chart_m_score) }

private fun Metric.of(b: Bucket): Double? = when (this) {
    Metric.KM -> b.meters / 1000
    Metric.TRIPS -> b.trips.size.toDouble()
    Metric.TIME -> b.minutes
    Metric.COST -> b.cost
    Metric.SCORE -> b.score
}

private fun Metric.fmt(v: Double): String = when (this) {
    Metric.KM -> if (v < 100) String.format(Locale.US, "%.1f", v) else v.roundToInt().toString()
    Metric.TIME -> Trip.duration(v.roundToInt())
    else -> v.roundToInt().toString()
}

/** Green for a good score, amber for fair, red for poor. */
fun scoreColor(v: Int): Color = when {
    v >= 85 -> Dash.Teal
    v >= 70 -> Color(0xFF86EFAC)
    v >= 50 -> Dash.Amber
    else -> Dash.Red
}

/** A round score badge: "86". */
@Composable
fun ScoreBadge(value: Int, size: Int = 40) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).border(2.dp, scoreColor(value), CircleShape),
        contentAlignment = Alignment.Center,
    ) { Text(value.toString(), color = scoreColor(value), fontWeight = FontWeight.ExtraBold, fontSize = (size * 0.38).sp) }
}

/** Bars for the last 14 days, 12 weeks or 12 months, with the totals of that range under them. */
@Composable
fun TripCharts(all: List<TripRecord>) {
    var period by remember { mutableStateOf(Period.DAY) }
    var metric by remember { mutableStateOf(Metric.KM) }
    val zone = ZoneId.systemDefault()
    val count = if (period == Period.DAY) 14 else 12
    val buckets = remember(all, period) { TripStats.buckets(all, period, count, LocalDate.now(zone), zone) }
    val values = buckets.map { metric.of(it) }
    val labelFmt = remember(period) {
        DateTimeFormatter.ofPattern(if (period == Period.MONTH) "MMM" else "d/M", Locale.getDefault())
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((p, l) in listOf(Period.DAY to R.string.chart_daily, Period.WEEK to R.string.chart_weekly, Period.MONTH to R.string.chart_monthly)) {
                FilterChip(selected = p == period, onClick = { period = p }, label = { Text(stringResource(l)) })
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(Metric.values().toList()) { m ->
                FilterChip(selected = m == metric, onClick = { metric = m }, label = { Text(stringResource(m.label), fontSize = 12.sp) })
            }
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Dash.Tile)
                .border(1.dp, Dash.TileBorder, RoundedCornerShape(16.dp)).padding(12.dp),
        ) {
            val max = values.filterNotNull().maxOrNull()?.takeIf { it > 0 } ?: 1.0
            val top = if (metric == Metric.SCORE) 100.0 else max
            val labels = buckets.map { labelFmt.format(it.start) }
            Canvas(Modifier.fillMaxWidth().height(200.dp)) {
                val n = values.size
                val labelH = 18.dp.toPx()
                val valueH = 14.dp.toPx()
                val chartH = size.height - labelH - valueH
                val slot = size.width / n
                val barW = slot * 0.62f
                val paint = android.graphics.Paint().apply {
                    isAntiAlias = true
                    textAlign = android.graphics.Paint.Align.CENTER
                    textSize = 9.sp.toPx()
                }
                for (i in 0..2) {
                    val y = valueH + chartH * i / 2f
                    drawLine(Dash.TileBorder, Offset(0f, y), Offset(size.width, y), 1f)
                }
                values.forEachIndexed { i, v ->
                    val cx = slot * i + slot / 2
                    if (v != null && v > 0) {
                        val h = (v / top).toFloat() * chartH
                        val color = if (metric == Metric.SCORE) scoreColor(v.roundToInt()) else Dash.Teal
                        drawRoundRect(color, Offset(cx - barW / 2, valueH + chartH - h), Size(barW, h), CornerRadius(4.dp.toPx()))
                        if (n <= 14) {
                            paint.color = android.graphics.Color.rgb(0xF2, 0xF5, 0xF3)
                            drawContext.canvas.nativeCanvas.drawText(metric.fmt(v), cx, valueH + chartH - h - 3.dp.toPx(), paint)
                        }
                    }
                    paint.color = android.graphics.Color.rgb(0x8E, 0x9A, 0x92)
                    if (n <= 12 || i % 2 == 1) drawContext.canvas.nativeCanvas.drawText(labels[i], cx, size.height - 4.dp.toPx(), paint)
                }
            }
        }
        // Totals for the whole range shown.
        val trips = buckets.flatMap { it.trips }
        val range = Bucket(buckets.first().start, trips)
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Dash.Tile)
                .border(1.dp, Dash.TileBorder, RoundedCornerShape(16.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                stringResource(
                    when (period) { Period.DAY -> R.string.chart_total_days; Period.WEEK -> R.string.chart_total_weeks; Period.MONTH -> R.string.chart_total_months },
                    count,
                ),
                color = Dash.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            )
            TotalRow(stringResource(R.string.chart_m_trips), trips.size.toString())
            TotalRow(stringResource(R.string.chart_m_km), Trip.km(range.meters) + " " + stringResource(R.string.card_km))
            TotalRow(stringResource(R.string.chart_m_time), Trip.duration(range.minutes.roundToInt()))
            if (range.cost > 0) TotalRow(stringResource(R.string.chart_m_cost), range.cost.roundToInt().toString() + " " + stringResource(R.string.trip_d_egp))
            range.score?.let { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.chart_avg_score), Modifier.weight(1f))
                    ScoreBadge(s.roundToInt(), 34)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun TotalRow(k: String, v: String) {
    Row { Text(k, Modifier.weight(1f)); Text(v, fontWeight = FontWeight.Bold) }
}
