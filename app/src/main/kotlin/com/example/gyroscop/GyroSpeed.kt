package com.example.gyroscop

import android.hardware.Sensor

/**
 * The three selectable sampling rates.
 *
 * [periodUs] is the sampling period handed to SensorManager. Smaller means a
 * faster sensor and lower latency, at the cost of power.
 *
 * Note the 5000us boundary: Android caps apps at 200 Hz unless they declare
 * HIGH_SAMPLING_RATE_SENSORS, and requesting anything *below* 5000us without it
 * throws a SecurityException. Only [MAXIMUM] crosses that line.
 */
enum class GyroSpeed(val id: Int, val label: String, val periodUs: Int) {

    /** 100 Hz. Noticeably better than the system default, lightest on battery. */
    BALANCED(0, "Balanced", 10_000),

    /** 200 Hz. The fastest rate available without the high-rate permission. */
    HIGH(1, "High", 5_000),

    /**
     * Whatever the hardware can actually do, which is 416 Hz on this phone's
     * LSM6DSO. This is the behaviour the app had before the speed selector.
     */
    MAXIMUM(2, "Maximum", 0);

    /**
     * Human-readable rate. [MAXIMUM] resolves to the sensor's real ceiling,
     * derived from its minimum delay, rather than a hardcoded number.
     */
    fun describe(sensor: Sensor?): String {
        val us = if (periodUs == 0) sensor?.minDelay ?: 0 else periodUs
        if (us <= 0) return "max"
        return "${1_000_000 / us} Hz"
    }

    companion object {
        val DEFAULT = MAXIMUM

        fun fromId(id: Int): GyroSpeed = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}
