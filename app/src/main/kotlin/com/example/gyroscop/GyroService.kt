package com.example.gyroscop

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.Log

/**
 * Holds the gyroscope open at the chosen sampling rate with batching disabled,
 * so that any other app reading the gyroscope (a game, for example) reads from a
 * faster, lower-latency stream.
 *
 * Android drives each physical sensor at the fastest rate any client requested,
 * so raising the rate here raises it for every reader on the device.
 *
 * Runs in its own process (android:process=":gyro" in the manifest) so the
 * resident background footprint is just this service, a few MB, rather than a
 * whole UI stack.
 */
class GyroService : Service(), SensorEventListener {

    companion object {
        const val ACTION_STOP = "com.example.gyroscop.action.STOP"
        const val EXTRA_SPEED_ID = "speed_id"

        private const val TAG = "HyperGyro"
        private const val NOTIFICATION_ID = 1
        private const val CHANNEL_ID = "hypergyro"

        /** Rates below this need HIGH_SAMPLING_RATE_SENSORS. */
        private const val UNPRIVILEGED_FLOOR_US = 5_000
    }

    private var sensorManager: SensorManager? = null
    private var gyroscope: Sensor? = null
    private var sensorThread: HandlerThread? = null
    private var handler: Handler? = null

    private var activeSpeed: GyroSpeed? = null
    private var isForeground = false

    override fun onCreate() {
        super.onCreate()

        val manager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        sensorManager = manager
        gyroscope = manager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

        createNotificationChannel()

        if (gyroscope == null) {
            Log.w(TAG, "No gyroscope on this device; nothing to hold open.")
            return
        }

        val thread = HandlerThread("hypergyro-sensor").apply { start() }
        sensorThread = thread
        handler = Handler(thread.looper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Always launched with startForegroundService(), which obliges us to call
        // startForeground() promptly even on the stop path. Skipping it there
        // raises ForegroundServiceDidNotStartInTimeException on Android 12+.
        if (!isForeground) {
            startForeground(NOTIFICATION_ID, buildNotification(null))
            isForeground = true
        }

        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        val requested = GyroSpeed.fromId(
            intent?.getIntExtra(EXTRA_SPEED_ID, GyroSpeed.DEFAULT.id) ?: GyroSpeed.DEFAULT.id
        )

        if (requested != activeSpeed) {
            applySpeed(requested)
        }

        // REDELIVER rather than STICKY so a service restart brings the chosen
        // speed back with it instead of arriving with a null intent.
        return START_REDELIVER_INTENT
    }

    private fun applySpeed(speed: GyroSpeed) {
        val manager = sensorManager ?: return
        val sensor = gyroscope ?: return
        val target = handler ?: return

        // Drop the old registration first, otherwise the faster of the two rates
        // wins and switching to a slower setting appears to do nothing.
        manager.unregisterListener(this)

        val applied = if (register(manager, sensor, speed.periodUs, target)) {
            speed
        } else {
            // Only reachable if the platform refuses a sub-5ms request despite
            // HIGH_SAMPLING_RATE_SENSORS being declared. The 200 Hz cap is still
            // better than leaving the sensor at its default.
            Log.w(TAG, "${speed.label} refused; falling back to the 200 Hz cap.")
            register(manager, sensor, UNPRIVILEGED_FLOOR_US, target)
            GyroSpeed.HIGH
        }

        activeSpeed = applied
        if (isForeground) {
            notificationManager()?.notify(NOTIFICATION_ID, buildNotification(applied))
        }
    }

    private fun register(
        manager: SensorManager,
        sensor: Sensor,
        periodUs: Int,
        target: Handler
    ): Boolean = try {
        // maxReportLatencyUs = 0 disables batching, and matters as much as the
        // sampling period: with a non-zero report latency the HAL may buffer
        // samples in its FIFO before delivery, adding latency to the very stream
        // we want kept fresh. SENSOR_DELAY_FASTEST alone does not disable it.
        val ok = manager.registerListener(this, sensor, periodUs, 0, target)
        if (ok) Log.i(TAG, "Gyroscope registered at ${periodUs}us, batching off.")
        ok
    } catch (e: SecurityException) {
        Log.w(TAG, "Rate ${periodUs}us refused: ${e.message}")
        false
    } catch (e: RuntimeException) {
        Log.w(TAG, "Rate ${periodUs}us failed: ${e.message}")
        false
    }

    override fun onDestroy() {
        sensorManager?.unregisterListener(this)
        sensorThread?.quitSafely()
        sensorThread = null
        handler = null
        sensorManager = null
        gyroscope = null
        activeSpeed = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /**
     * Intentionally empty. The point is to keep the sensor registered at a high
     * rate, not to consume the samples. Any work here would run up to several
     * hundred times a second while the user is gaming.
     */
    override fun onSensorChanged(event: SensorEvent?) = Unit

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun notificationManager() =
        getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    private fun buildNotification(speed: GyroSpeed?): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this).setPriority(Notification.PRIORITY_LOW)
        }

        val detail = speed?.let { "${it.label} - ${it.describe(gyroscope)}" }
            ?: "Starting"

        return builder
            .setContentTitle("HyperGyro active")
            .setContentText(detail)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setOngoing(true)
            .setShowWhen(false)
            .setContentIntent(openAppIntent())
            // Lets the service be stopped without opening the app at all.
            .addAction(stopAction())
            .build()
    }

    private fun openAppIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(this, 1, intent, immutableFlags())
    }

    private fun stopAction(): Notification.Action {
        val intent = Intent(this, GyroService::class.java).apply {
            action = ACTION_STOP
        }

        val pending = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(this, 0, intent, immutableFlags())
        } else {
            PendingIntent.getService(this, 0, intent, immutableFlags())
        }

        // A real icon rather than null; some OEM system UIs fail to inflate an
        // action built with a null Icon and take down the posting process.
        val icon = Icon.createWithResource(
            this,
            android.R.drawable.ic_menu_close_clear_cancel
        )
        return Notification.Action.Builder(icon, "Stop", pending).build()
    }

    private fun immutableFlags(): Int {
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags = flags or PendingIntent.FLAG_IMMUTABLE
        }
        return flags
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return

        // IMPORTANCE_LOW rather than MIN: a foreground service notification has
        // to be displayable, and MIN lets the system suppress it.
        val channel = NotificationChannel(
            CHANNEL_ID,
            "HyperGyro service",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }

        notificationManager()?.createNotificationChannel(channel)
    }
}
