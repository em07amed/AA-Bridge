package dev.caraalink.obd

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import dev.caraalink.R
import dev.caraalink.diagnostics.DiagnosticLogger
import dev.caraalink.settings.AppSettings
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/** The latest engine readings, or what is missing. */
data class ObdReading(
    val connected: Boolean = false,
    val coolantC: Double? = null,
    val volts: Double? = null,
    val rpm: Double? = null,
    /** Fuel flow right now, litres per hour; null when the car gives no way to work it out. */
    val lph: Double? = null,
    /** Fuel in the tank, %, when the car reports it. */
    val fuelPct: Double? = null,
    /** Check-engine light on. */
    val mil: Boolean = false,
    /** Stored trouble codes ("P0301"), read about once a minute. */
    val codes: List<String> = emptyList(),
    /** Every Mode 01 value read, by PID, in its usual unit. */
    val values: Map<Int, Double> = emptyMap(),
    /** PIDs the car says it supports. */
    val supported: Set<Int> = emptySet(),
    val at: Long = 0,
)

/**
 * Talks to an ELM327 Bluetooth (SPP) adapter while Android Auto is on the car
 * screen: engine temperature, battery volts, RPM and fuel flow. One thread
 * connects, reads in a loop and reconnects when the adapter drops (it powers
 * off with the ignition). Only one app can talk to the adapter at a time, so
 * Saga OBD has to be closed.
 */
object ObdLink {
    private val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private const val RETRY_MS = 10_000L

    @Volatile var latest = ObdReading()
        private set

    private const val HISTORY_MS = 10 * 60_000L
    private val history = ArrayDeque<ObdReading>()

    /** About one reading a second for the last ten minutes, oldest first, for the live charts. */
    fun history(): List<ObdReading> = synchronized(history) { history.toList() }

    private fun remember(r: ObdReading) = synchronized(history) {
        if (history.isNotEmpty() && r.at - history.last().at < 1_000) return
        history.addLast(r)
        while (history.isNotEmpty() && r.at - history.first().at > HISTORY_MS) history.removeFirst()
    }

    /** The live readings screen is open: read every supported PID, not just the ones the strip needs. */
    @Volatile var detailed = false

    /** Why there are no readings yet, as a string resource; null when connected or OBD is off. */
    @Volatile var problem: Int? = null
        private set

    @Volatile private var running = false
    /** Set from settings; the reading thread clears the codes (Mode 04) at its next turn. */
    @Volatile private var clearRequested = false
    /** Result of the last clear: true done, false refused, null none yet. */
    @Volatile var clearResult: Boolean? = null
        private set
    /** Android Auto is on the car screen (between start and stop), so a settings change can reconnect. */
    @Volatile private var wanted = false
    @Volatile private var socket: BluetoothSocket? = null
    private var thread: Thread? = null
    private var logger: DiagnosticLogger? = null

    @Synchronized
    fun start(context: Context, log: DiagnosticLogger?) {
        wanted = true
        logger = log
        launch(context.applicationContext)
    }

    @Synchronized
    fun stop() {
        wanted = false
        halt()
    }

    /** Whether the adapter is talking to the car right now. */
    val connected: Boolean get() = latest.connected

    /** Asks the reading thread to clear the trouble codes; false when not connected. */
    fun requestClear(): Boolean {
        if (!latest.connected) return false
        clearResult = null
        clearRequested = true
        return true
    }

    /** The driver turned OBD on or off, or picked another adapter, while driving. */
    @Synchronized
    fun settingsChanged(context: Context) {
        if (!wanted) return
        halt()
        launch(context.applicationContext)
    }

    private fun launch(ctx: Context) {
        val address = AppSettings.obdDevice(ctx)
        problem = when {
            !AppSettings.obdEnabled(ctx) -> null
            address.isNullOrBlank() -> R.string.obd_problem_no_device
            else -> R.string.obd_problem_connecting
        }
        if (running || !AppSettings.obdEnabled(ctx) || address.isNullOrBlank()) return
        running = true
        thread = Thread({ loop(ctx, address) }, "obd").apply { isDaemon = true; start() }
    }

    private fun halt() {
        running = false
        closeSocket()
        thread?.interrupt()
        thread = null
        latest = ObdReading()
        problem = null
    }

    private fun loop(ctx: Context, address: String) {
        while (running) {
            try {
                problem = R.string.obd_problem_connecting
                session(ctx, address)
            } catch (_: InterruptedException) {
                break
            } catch (e: Exception) {
                logger?.log("obd: ${e.javaClass.simpleName}: ${e.message}")
                problem = when {
                    e.message == "no Bluetooth permission" -> R.string.obd_problem_permission
                    e.message == "Bluetooth is off" -> R.string.obd_problem_bt_off
                    e.message == "ECU not answering" -> R.string.obd_problem_no_ecu
                    else -> R.string.obd_problem_no_adapter
                }
            }
            closeSocket()
            latest = ObdReading()
            try { Thread.sleep(RETRY_MS) } catch (_: InterruptedException) { break }
        }
    }

    @SuppressLint("MissingPermission")
    private fun session(ctx: Context, address: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ctx.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) throw IllegalStateException("no Bluetooth permission")
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter
            ?: throw IllegalStateException("no Bluetooth")
        if (!adapter.isEnabled) throw IllegalStateException("Bluetooth is off")
        val s = open(adapter.getRemoteDevice(address))
        socket = s
        val io = Io(s.inputStream, s.outputStream)
        val version = io.ask("ATZ", 3_000)
        Thread.sleep(300)
        for (c in Elm327.INIT) io.ask(c)
        logger?.log("obd: connected to $address ($version)")

        // Which PIDs the car answers, for the fuel method. The first request also finds the protocol (slow).
        val supported = HashSet<Int>()
        for (base in listOf(0x00, 0x20, 0x40)) {
            val r = io.ask("01%02X".format(base), 8_000)
            val got = Elm327.supported(r, base)
            supported += got
            if (base + 0x20 !in got) break
        }
        val fuel = FuelCalc.sourceFor(supported)
        val fast = listOf(Elm327.RPM) + FuelCalc.inputsFor(fuel)
        logger?.log("obd: ${supported.size} PIDs, fuel from $fuel")

        val values = HashMap<Int, Double>()
        var volts: Double? = null
        var mil = false
        var codes = emptyList<String>()
        var cycle = 0
        var failures = 0
        while (running) {
            val started = System.currentTimeMillis()
            val slow = listOf(Elm327.COOLANT) + (if (Elm327.FUEL_LEVEL in supported) listOf(Elm327.FUEL_LEVEL) else emptyList())
            val extra = if (detailed) Elm327.EXTRA.filter { it in supported && it !in fast && it !in slow } else emptyList()
            val pids = (if (cycle % 5 == 0 || detailed) fast + slow else fast) + extra
            var answered = 0
            for (pid in pids) {
                val r = io.ask("01%02X".format(pid))
                val v = Elm327.mode01(r, pid)?.let { Elm327.decode(pid, it) } ?: continue
                values[pid] = v
                answered++
            }
            if (cycle % 5 == 0) volts = Elm327.volts(io.ask("ATRV")) ?: volts
            if (clearRequested) {
                clearRequested = false
                val ok = io.ask("04", 5_000).contains("44")
                clearResult = ok
                logger?.log("obd: clear codes ${if (ok) "done" else "refused"}")
                cycle = 0 // read the codes again now
            }
            // Check-engine light and stored codes, about once a minute.
            if (cycle % 120 == 0) {
                val status = Dtc.milStatus(io.ask("0101"))
                if (status != null) {
                    mil = status.first
                    codes = if (status.second > 0 || mil) Dtc.parse(io.ask("03", 3_000)) else emptyList()
                    saveCodes(ctx, codes)
                }
            }
            // Ignition off: the adapter still answers but the ECU doesn't.
            failures = if (answered == 0) failures + 1 else 0
            if (failures >= 10) throw IOException("ECU not answering")
            problem = null
            latest = ObdReading(
                connected = true,
                coolantC = values[Elm327.COOLANT],
                volts = volts,
                rpm = values[Elm327.RPM],
                lph = FuelCalc.litresPerHour(fuel, values, AppSettings.obdDisplacement(ctx), 0.80),
                fuelPct = values[Elm327.FUEL_LEVEL],
                mil = mil,
                codes = codes,
                values = HashMap(values),
                supported = supported,
                at = System.currentTimeMillis(),
            )
            remember(latest)
            CarHealthLog.record(ctx, CarHealth.check(latest), latest.at)
            cycle++
            val rest = 500 - (System.currentTimeMillis() - started)
            if (rest > 0) Thread.sleep(rest)
        }
    }

    /** The last codes read, for the settings screen when the car is off. */
    private fun saveCodes(ctx: Context, codes: List<String>) {
        ctx.getSharedPreferences("road_alerts", Context.MODE_PRIVATE).edit()
            .putString("obd_codes", codes.joinToString(","))
            .putLong("obd_codes_at", System.currentTimeMillis())
            .apply()
    }

    fun savedCodes(ctx: Context): Pair<List<String>, Long> {
        val p = ctx.getSharedPreferences("road_alerts", Context.MODE_PRIVATE)
        val codes = p.getString("obd_codes", "").orEmpty().split(',').filter { it.isNotBlank() }
        return codes to p.getLong("obd_codes_at", 0)
    }

    @SuppressLint("MissingPermission")
    private fun open(device: BluetoothDevice): BluetoothSocket {
        val first = device.createRfcommSocketToServiceRecord(SPP)
        try {
            first.connect()
            return first
        } catch (e: IOException) {
            try { first.close() } catch (_: IOException) {}
        }
        // Many cheap ELM327 clones only accept channel 1.
        val fallback = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
            .invoke(device, 1) as BluetoothSocket
        fallback.connect()
        return fallback
    }

    private fun closeSocket() {
        try { socket?.close() } catch (_: IOException) {}
        socket = null
    }

    /** One command at a time: write it, read up to the ">" prompt. */
    private class Io(private val input: InputStream, private val output: OutputStream) {
        private val buf = ByteArray(512)

        fun ask(cmd: String, timeoutMs: Long = 1_500): String {
            while (input.available() > 0) input.read(buf) // anything left from a timed-out command
            output.write("$cmd\r".toByteArray(Charsets.US_ASCII))
            output.flush()
            val sb = StringBuilder()
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                if (input.available() > 0) {
                    val n = input.read(buf)
                    if (n < 0) throw IOException("adapter closed")
                    sb.append(String(buf, 0, n, Charsets.US_ASCII))
                    if (sb.contains('>')) return Elm327.clean(sb.toString(), cmd)
                } else {
                    Thread.sleep(10)
                }
            }
            return Elm327.clean(sb.toString(), cmd) // timed out: whatever came
        }
    }
}
