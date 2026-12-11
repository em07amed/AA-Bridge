package dev.caraalink.road

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.net.Uri
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import androidx.core.app.NotificationCompat
import dev.caraalink.R
import dev.caraalink.settings.AppSettings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.sqrt

/**
 * The Android side of crash detection (off until the driver turns it on and gives a
 * number): the accelerometer while driving, the "are you OK?" notification, and, when
 * nobody answers in time, a notification that opens a ready message with the car's location
 * (and a dial button). Sending an SMS by itself needs SEND_SMS, which makes Play Protect block
 * the app, so the message is one tap away instead. [CrashLogic] decides.
 */
object CrashAlert {
    private const val CHANNEL_ID = "crash"
    private const val NOTIFICATION_ID = 4720
    const val ACTION_OK = "dev.caraalink.CRASH_OK"

    private var listener: SensorEventListener? = null

    fun ready(ctx: Context): Boolean =
        AppSettings.crashDetect(ctx) && !AppSettings.crashContact(ctx).isNullOrBlank()

    /** Jolts in g (gravity removed) go to [onJolt] on [handler]'s thread. */
    fun listen(ctx: Context, handler: Handler, onJolt: (Double) -> Unit) {
        stopListening(ctx)
        val sm = ctx.getSystemService(SensorManager::class.java) ?: return
        val sensor = sm.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION) ?: return
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val (x, y, z) = Triple(e.values[0], e.values[1], e.values[2])
                onJolt(sqrt((x * x + y * y + z * z).toDouble()) / SensorManager.GRAVITY_EARTH)
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_GAME, handler)
        listener = l
    }

    fun stopListening(ctx: Context) {
        val l = listener ?: return
        ctx.getSystemService(SensorManager::class.java)?.unregisterListener(l)
        listener = null
    }

    private fun channel(ctx: Context): NotificationManager? {
        val m = ctx.getSystemService(NotificationManager::class.java) ?: return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            m.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, ctx.getString(R.string.crash_channel), NotificationManager.IMPORTANCE_HIGH),
            )
        }
        return m
    }

    /** "Are you OK?" on the phone, with an "I'm OK" button. */
    fun ask(ctx: Context) {
        val m = channel(ctx) ?: return
        val ok = PendingIntent.getBroadcast(
            ctx, 0, Intent(ACTION_OK).setPackage(ctx.packageName),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        m.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_bridge)
                .setContentTitle(ctx.getString(R.string.crash_ask_title))
                .setContentText(ctx.getString(R.string.crash_ask_text, AppSettings.crashContact(ctx).orEmpty()))
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setOngoing(true)
                .addAction(0, ctx.getString(R.string.crash_ok), ok)
                .setContentIntent(ok)
                .build(),
        )
    }

    fun clear(ctx: Context) {
        ctx.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
    }

    /** The message text: where the car is and when. */
    fun message(ctx: Context, at: LatLon?, test: Boolean): String {
        val time = SimpleDateFormat("h:mm a", Locale.US).format(Date())
        val where = at?.let { String.format(Locale.US, "https://maps.google.com/?q=%.5f,%.5f", it.lat, it.lon) }
            ?: ctx.getString(R.string.crash_sms_no_location)
        return ctx.getString(if (test) R.string.crash_sms_test else R.string.crash_sms, time, where)
    }

    /** The messaging app, open on the chosen number with the message written; null without a number. */
    fun composeIntent(ctx: Context, at: LatLon?, test: Boolean): Intent? {
        val number = AppSettings.crashContact(ctx)?.takeIf { it.isNotBlank() } ?: return null
        return Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number)))
            .putExtra("sms_body", message(ctx, at, test))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** No answer: "Send my location" (opens the ready message) and "Call" on the phone. */
    fun needHelp(ctx: Context, at: LatLon?) {
        val m = channel(ctx) ?: return
        val send = composeIntent(ctx, at, test = false) ?: return
        val number = AppSettings.crashContact(ctx).orEmpty()
        val sendPi = PendingIntent.getActivity(ctx, 1, send, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val callPi = PendingIntent.getActivity(
            ctx, 2,
            Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        m.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_bridge)
                .setContentTitle(ctx.getString(R.string.crash_help_title))
                .setContentText(ctx.getString(R.string.crash_help_text, number))
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setContentIntent(sendPi)
                .addAction(0, ctx.getString(R.string.crash_help_send), sendPi)
                .addAction(0, ctx.getString(R.string.crash_help_call), callPi)
                .setAutoCancel(true)
                .build(),
        )
    }
}

/** The "I'm OK" button on the phone notification. */
class CrashOkReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == CrashAlert.ACTION_OK) RoadAlerts.cancelCrash()
    }
}
