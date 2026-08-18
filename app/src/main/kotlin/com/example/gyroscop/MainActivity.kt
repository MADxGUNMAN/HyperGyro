package com.example.gyroscop

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.CompoundButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

class MainActivity : Activity() {

    private companion object {
        const val PREFS = "hypergyro"
        const val KEY_SPEED = "speed_id"
        const val NOTIFICATION_REQUEST = 1
    }

    private lateinit var prefs: SharedPreferences

    private lateinit var statusPill: LinearLayout
    private lateinit var statusDot: View
    private lateinit var statusText: TextView
    private lateinit var dial: View
    private lateinit var dialIcon: ImageView
    private lateinit var subtitle: TextView
    private lateinit var toggle: Switch
    private lateinit var toggleTitle: TextView
    private lateinit var toggleSub: TextView
    private lateinit var infoRate: TextView
    private lateinit var infoBattery: TextView

    /** Chip container -> the speed it selects. */
    private lateinit var chips: Map<View, GyroSpeed>

    private var gyroscope: Sensor? = null
    private var selected = GyroSpeed.DEFAULT

    /** Guards the listener while the switch is being set programmatically. */
    private var bindingUi = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        selected = GyroSpeed.fromId(prefs.getInt(KEY_SPEED, GyroSpeed.DEFAULT.id))

        gyroscope = (getSystemService(Context.SENSOR_SERVICE) as? SensorManager)
            ?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

        bindViews()
        buildChips()
        requestNotificationPermissionIfNeeded()

        if (gyroscope == null) {
            subtitle.setText(R.string.no_gyro)
            toggle.isEnabled = false
            chips.keys.forEach { it.isEnabled = false }
        }
    }

    override fun onResume() {
        super.onResume()
        // The service outlives this screen and can be stopped from its
        // notification, so the UI is re-synced every time it comes forward.
        render(isServiceRunning())
    }

    private fun bindViews() {
        statusPill = findViewById(R.id.status_pill)
        statusDot = findViewById(R.id.status_dot)
        statusText = findViewById(R.id.status_text)
        dial = findViewById(R.id.dial)
        dialIcon = findViewById(R.id.dial_icon)
        subtitle = findViewById(R.id.subtitle)
        toggle = findViewById(R.id.toggle)
        toggleTitle = findViewById(R.id.toggle_title)
        toggleSub = findViewById(R.id.toggle_sub)
        infoRate = findViewById(R.id.info_rate)
        infoBattery = findViewById(R.id.info_battery)

        toggle.setOnCheckedChangeListener { _: CompoundButton, checked: Boolean ->
            if (bindingUi) return@setOnCheckedChangeListener
            if (checked) startGyroService() else stopGyroService()
            render(checked)
        }
    }

    private fun buildChips() {
        chips = mapOf(
            findViewById<View>(R.id.speed_balanced) to GyroSpeed.BALANCED,
            findViewById<View>(R.id.speed_high) to GyroSpeed.HIGH,
            findViewById<View>(R.id.speed_maximum) to GyroSpeed.MAXIMUM
        )

        chips.forEach { (view, speed) ->
            view.findViewById<TextView>(R.id.chip_label).text = speed.label
            view.findViewById<TextView>(R.id.chip_rate).text = speed.describe(gyroscope)
            view.setOnClickListener { select(speed) }
        }
    }

    private fun select(speed: GyroSpeed) {
        if (speed == selected) return
        selected = speed
        prefs.edit().putInt(KEY_SPEED, speed.id).apply()

        // Applying a new rate to an already-running service is just another
        // start command; the service re-registers the sensor.
        val running = isServiceRunning()
        if (running) startGyroService()
        render(running)
    }

    private fun render(active: Boolean) {
        val accent = getColor(R.color.accent)
        val statusColor = getColor(if (active) R.color.active else R.color.inactive)
        val statusFill = getColor(if (active) R.color.active_fill else R.color.inactive_fill)

        bindingUi = true
        toggle.isChecked = active
        bindingUi = false

        statusText.setText(if (active) R.string.status_active else R.string.status_inactive)
        statusText.setTextColor(statusColor)
        tintSolid(statusDot, statusColor)
        tintCard(statusPill, statusFill, statusColor)

        tintRing(dial, if (active) accent else getColor(R.color.ring_idle))
        dialIcon.alpha = if (active) 1f else 0.35f

        toggleTitle.setText(if (active) R.string.toggle_on else R.string.toggle_off)
        toggleSub.setText(if (active) R.string.toggle_on_sub else R.string.toggle_off_sub)

        infoRate.text = if (active) selected.describe(gyroscope).uppercase()
        else getString(R.string.rate_default)

        infoBattery.text = if (!active) {
            getString(R.string.battery_normal)
        } else when (selected) {
            GyroSpeed.BALANCED -> "LOW"
            GyroSpeed.HIGH -> "MEDIUM"
            GyroSpeed.MAXIMUM -> "HIGHER"
        }

        chips.forEach { (view, speed) -> view.isSelected = speed == selected }
    }

    // Mutating the drawable in place keeps one drawable per state instead of a
    // separate XML file for every colour combination. mutate() prevents the
    // change leaking into other views sharing the same constant state.
    private fun tintSolid(view: View, color: Int) {
        (view.background.mutate() as? GradientDrawable)?.setColor(color)
    }

    private fun tintCard(view: View, fill: Int, stroke: Int) {
        (view.background.mutate() as? GradientDrawable)?.apply {
            setColor(fill)
            setStroke(dp(1), stroke)
        }
    }

    private fun tintRing(view: View, color: Int) {
        (view.background.mutate() as? GradientDrawable)?.setStroke(dp(3), color)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt().coerceAtLeast(1)

    private fun startGyroService() {
        val intent = Intent(this, GyroService::class.java)
            .putExtra(GyroService.EXTRA_SPEED_ID, selected.id)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    private fun stopGyroService() {
        stopService(Intent(this, GyroService::class.java))
    }

    /**
     * The service runs in a separate process, so its state cannot be read from a
     * static field. getRunningServices reports only the caller's own services on
     * API 26+, which is all that is needed here.
     */
    private fun isServiceRunning(): Boolean {
        val manager = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return false
        val name = GyroService::class.java.name

        @Suppress("DEPRECATION")
        return try {
            manager.getRunningServices(Int.MAX_VALUE).any { it.service.className == name }
        } catch (e: SecurityException) {
            false
        }
    }

    /** Android 13+ suppresses the foreground service notification without this. */
    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

        val granted = checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

        if (!granted) {
            requestPermissions(
                arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                NOTIFICATION_REQUEST
            )
        }
    }
}
