package dev.caraalink.road

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import dev.caraalink.R
import dev.caraalink.settings.AppSettings
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Drawn over Android Auto on the car screen: a black strip across the top with the
 * limit sign (green ring, orange when over the limit, red when well over), the weather,
 * city, next prayer and engine readings; under it the next camera or speed bump and a
 * short note after an action. It sits in the same view tree that is encoded to the car,
 * so it needs no help from Android Auto. Tap the strip and speak (a limit, "رادار",
 * "مطب"), long-press it to mute; long-press the camera banner to remove it.
 */
@SuppressLint("ViewConstructor")
/** The black strip across the top of the car screen: its height as a share of the screen height. Android Auto is asked to keep its buttons out of it. */
object TopStrip {
    const val FRACTION = 0.07f
}

class RoadOverlay(context: Context) : FrameLayout(context) {

    private val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val radar = label()
    /** "Are you OK? Tap here" after a possible crash, with the seconds left. */
    private val crashAsk = label()
    private val bump = label()
    private val note = label()
    /**
     * One black strip across the top of the screen: outside temperature and city, the next
     * prayer, and the engine readings, in one line of regular-weight text.
     */
    private val bar = TextView(context).apply {
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        typeface = Typeface.DEFAULT
        includeFontPadding = false
        maxLines = 1
        textDirection = View.TEXT_DIRECTION_RTL
        ellipsize = android.text.TextUtils.TruncateAt.END
        setBackgroundColor(Color.BLACK)
    }
    private var barHeight = 0

    private var unit = 0f
    private var columnAtTop = true
    private var screenHeight = 0
    private var last = RoadState()
    // Redraw only when something changed: the state is republished every couple of
    // seconds, and this view tree is re-encoded to the car on every frame.
    private val listener: (RoadState) -> Unit = { s -> post { if (s != last) render(s) } }

    init {
        val corner = AppSettings.roadOverlayCorner(context)
        val left = corner.endsWith("left")
        val vertical = if (corner.startsWith("bottom")) Gravity.BOTTOM else Gravity.TOP
        val horizontal = if (left) Gravity.LEFT else Gravity.RIGHT
        column.gravity = horizontal
        column.addView(crashAsk)
        column.addView(radar)
        column.addView(bump)
        column.addView(note)
        addView(column, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, vertical or horizontal))
        addView(bar, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.TOP))
        columnAtTop = vertical == Gravity.TOP

        // The limit sign is in the strip now: tap the strip and say the limit (for roads with none,
        // or a wrong one), "رادار" or "مطب"; long-press it to mute.
        bar.setOnClickListener { VoiceLimit.listen(context) }
        bar.setOnLongClickListener { RoadAlerts.toggleMute(); true }
        radar.setOnClickListener { RoadAlerts.toggleMute() }
        radar.setOnLongClickListener { RoadAlerts.removeNextCamera(); true }
        render(last)
    }

    private fun label() = TextView(context).apply {
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        typeface = Typeface.DEFAULT_BOLD
        includeFontPadding = false
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        RoadAlerts.addListener(listener)
    }

    override fun onDetachedFromWindow() {
        RoadAlerts.removeListener(listener)
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // Everything scales with the short side of the car screen (720 px on a 1920x720 panel).
        val u = minOf(w, h) / 100f
        screenHeight = h
        if (u <= 0f || u == unit) return
        unit = u
        post { applySizes() }
    }

    private fun applySizes() {
        val u = unit
        val gap = (u * 1.5f).toInt()
        // Hug the screen edge; just enough to clear the rounded corner of the AA view.
        val m = (u * 0.8f).toInt().coerceAtLeast(2)
        // Exactly the rows Android Auto was asked to keep its buttons out of (TopStrip).
        barHeight = (screenHeight * TopStrip.FRACTION).toInt()
        bar.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, barHeight, Gravity.TOP)
        bar.setTextSize(TypedValue.COMPLEX_UNIT_PX, barHeight * 0.5f)
        bar.setPadding(gap * 2, 0, gap * 2, 0)
        // Under the strip when the signs sit at the top.
        (column.layoutParams as LayoutParams).setMargins(m, if (columnAtTop) m + barHeight else m, m, m)
        column.requestLayout()

        crashAsk.setTextSize(TypedValue.COMPLEX_UNIT_PX, u * 6f)
        crashAsk.setPadding(gap * 3, gap * 2, gap * 3, gap * 2)
        crashAsk.background = rounded(RED)
        crashAsk.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = gap }
        crashAsk.setOnClickListener { RoadAlerts.cancelCrash() }

        // Same chip as the temperature and city.
        radar.setTextSize(TypedValue.COMPLEX_UNIT_PX, u * 4.5f)
        radar.setPadding(gap * 2, gap, gap * 2, gap)
        radar.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = gap }

        bump.setTextSize(TypedValue.COMPLEX_UNIT_PX, u * 4.5f)
        bump.setPadding(gap * 2, gap, gap * 2, gap)
        bump.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = gap }
        bump.background = rounded(DARK)

        note.setTextSize(TypedValue.COMPLEX_UNIT_PX, u * 4.5f)
        note.setPadding(gap * 2, gap, gap * 2, gap)
        note.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = gap }
        note.background = rounded(0xCC111111.toInt())

        render(last)
    }

    private fun rounded(color: Int) = GradientDrawable().apply {
        cornerRadius = unit * 3f
        setColor(color)
    }

    private fun render(s: RoadState) {
        last = s

        val secs = s.crashSecs
        crashAsk.visibility = if (secs != null) View.VISIBLE else View.GONE
        if (secs != null) crashAsk.text = context.getString(R.string.crash_chip, secs)

        val cam = s.cameraM
        radar.visibility = if (cam != null && cam <= 1000) View.VISIBLE else View.GONE
        if (cam != null) {
            val rounded10 = (cam + 5) / 10 * 10
            radar.text = context.getString(R.string.road_camera_banner, rounded10) +
                (s.cameraLimit?.let { "  •  $it" } ?: "")
            radar.background = rounded(DARK)
        }

        val b = s.bumpM
        bump.visibility = if (b != null) View.VISIBLE else View.GONE
        if (b != null) bump.text = context.getString(R.string.road_bump_banner, (b + 5) / 10 * 10)

        renderBar(s)

        // A note after an action wins; otherwise the summary of the drive while parked.
        val noteText = s.note ?: s.trip
        note.visibility = if (noteText != null) View.VISIBLE else View.GONE
        note.text = noteText ?: ""

        // At night everything is a little dimmer, and the sign is not glaring white.
        val night = isNight()
        column.alpha = if (night) 0.8f else 1f

        column.visibility =
            if (radar.visibility == View.VISIBLE || bump.visibility == View.VISIBLE || crashAsk.visibility == View.VISIBLE ||
                note.visibility == View.VISIBLE
            ) View.VISIBLE
            else View.GONE
    }

    /**
     * The strip, right to left: limit sign • "☀️ 13°" • city • "🕌 2:35" • "🌡 84°" •
     * "🔋 13.1V" • "⛽ 5.7". Warnings are red.
     */
    private fun renderBar(s: RoadState) {
        val parts = ArrayList<Pair<String, Int>>()
        // Weather icon + temperature only; the sky word is dropped to save room.
        listOfNotNull(s.weather?.substringBefore(' '), s.tempC?.let { "$it°" })
            .joinToString(" ").takeIf { it.isNotEmpty() }?.let { parts += it to Color.WHITE }
        s.city?.let { parts += it to Color.WHITE }
        // The next prayer right after the city.
        // Icon + time only (the name is dropped to save room).
        s.prayer?.let { parts += "🕌 ${it.substringAfterLast(' ')}" to Color.WHITE }
        s.hijri?.let { parts += it to Color.WHITE }
        val o = s.obd
        o?.codes?.firstOrNull()?.let { parts += ("⚠ $it" + if (o.codes.size > 1) " +${o.codes.size - 1}" else "") to WARN }
        o?.coolantC?.roundToInt()?.let { t -> parts += "🌡 $t°" to (if (s.engineHot) WARN else Color.WHITE) }
        o?.volts?.let { parts += ("🔋 " + String.format(Locale.US, "%.1f", it) + "V") to (if (s.lowVolts) WARN else Color.WHITE) }
        o?.fuelPct?.let { parts += "🛢 ${it.roundToInt()}%" to (if (it <= 15) WARN else Color.WHITE) }
        s.fuelL100?.let { parts += ("⛽ " + String.format(Locale.US, "%.1f", it)) to Color.WHITE }
        o?.rpm?.let { parts += "⚙ ${it.roundToInt()}" to Color.WHITE }
        s.station?.let { parts += it to ORANGE }
        // OBD on but no readings: say why, so it isn't silently missing.
        if (o == null) s.obdProblem?.let { parts += ("🔧 " + context.getString(it)) to Color.WHITE }

        val text = android.text.SpannableStringBuilder()
        // The limit sign first, drawn like the road sign: white disc, ring green / orange (over) / red (well over),
        // grey with "?" on a road with no known limit.
        val limit = s.limit
        if (s.speedKmh != null && (limit != null || s.onRoad)) {
            val ring = when {
                limit == null -> GREY
                s.wayOver -> RED
                s.over -> ORANGE
                else -> GREEN
            }
            val label = limit?.toString() ?: "?"
            text.append(ISOLATE).append(label, LimitSpan(label, ring, if (isNight()) NIGHT_SIGN else Color.WHITE), 0)
            if (s.muted) text.append(" 🔇")
            text.append(POP)
        }
        // Each part is a bidi isolate, so Arabic and Latin inside one part (city, "Fajr 5:06")
        // can't swap places with its neighbours: the parts always read right to left in this order.
        for ((k, part) in parts.withIndex()) {
            if (k > 0 || text.isNotEmpty()) text.append("   •   ", android.text.style.ForegroundColorSpan(SEPARATOR), 0)
            text.append(ISOLATE).append(part.first, android.text.style.ForegroundColorSpan(part.second), 0).append(POP)
        }
        bar.text = text
        bar.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
    }

    private var nightAt = 0L
    private var night = false

    /** Same sun-based day/night as Android Auto's night mode; looked up at most once a minute. */
    private fun isNight(): Boolean {
        val now = System.currentTimeMillis()
        if (now - nightAt > 60_000) {
            nightAt = now
            night = runCatching { dev.caraalink.aa.NightMode.current(context) }.getOrNull() ?: false
        }
        return night
    }

    private companion object {
        val NIGHT_SIGN = 0xFFC8C8C8.toInt()
        /** Warnings in the plain-text readings (red that reads on the map). */
        val WARN = 0xFFFF5252.toInt()
        val SEPARATOR = 0xFF777777.toInt()
        /** First-strong isolate / pop directional isolate. */
        const val ISOLATE = "\u2068"
        const val POP = "\u2069"
        val RED = 0xFFE53935.toInt()
        val GREY = 0xFF9E9E9E.toInt()
        val ORANGE = 0xFFFB8C00.toInt()
        val BLUE = 0xFF1E88E5.toInt()
        val GREEN = 0xFF43A047.toInt()
        val DARK = 0xCC111111.toInt()
    }
}

/** A small road sign inside the strip's text: a disc with a coloured ring and the limit. */
private class LimitSpan(private val label: String, private val ring: Int, private val fill: Int) :
    android.text.style.ReplacementSpan() {
    override fun getSize(paint: android.graphics.Paint, text: CharSequence?, start: Int, end: Int, fm: android.graphics.Paint.FontMetricsInt?): Int =
        (paint.textSize * 1.6f).toInt()

    override fun draw(
        canvas: android.graphics.Canvas, text: CharSequence?, start: Int, end: Int,
        x: Float, top: Int, y: Int, bottom: Int, paint: android.graphics.Paint,
    ) {
        val d = paint.textSize * 1.5f
        val r = d / 2
        val cx = x + r
        val cy = (top + bottom) / 2f
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.style = android.graphics.Paint.Style.FILL
        p.color = fill
        canvas.drawCircle(cx, cy, r, p)
        p.style = android.graphics.Paint.Style.STROKE
        p.strokeWidth = r * 0.2f
        p.color = ring
        canvas.drawCircle(cx, cy, r - p.strokeWidth / 2, p)
        p.style = android.graphics.Paint.Style.FILL
        p.color = Color.BLACK
        p.typeface = Typeface.DEFAULT_BOLD
        p.textAlign = android.graphics.Paint.Align.CENTER
        p.textSize = paint.textSize * (if (label.length >= 3) 0.62f else 0.78f)
        val fmText = p.fontMetrics
        canvas.drawText(label, cx, cy - (fmText.ascent + fmText.descent) / 2, p)
    }
}
