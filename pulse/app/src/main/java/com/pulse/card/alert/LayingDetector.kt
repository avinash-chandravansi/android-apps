package com.pulse.card.alert

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.Log
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Is the phone lying down (on a table, a desk, a bed), as opposed to in a pocket, a bag or your hand?
 *
 * Battery: the sensors are only switched on for about a second, at the moment an urgent notification arrives. Nothing runs in the background.
 * The phone counts as lying down when it is flat (gravity almost entirely along the screen normal), completely still, and not covered
 * (the proximity sensor is clear). A pocket is upright or tilted, moves with you and covers the sensor.
 */
object LayingDetector {
    private const val TAG = "UrgentAlert"
    private const val SAMPLE_MS = 1200L
    private const val FLAT_MIN = 7.8f      // m/s²: |z| of gravity when flat is ~9.8; this allows roughly 37° of tilt
    private const val STILL_MAX = 0.25f    // m/s²: shake allowed; a table is ~0.02, a hand 0.3 or more

    class Reading(val flat: Boolean, val still: Boolean, val covered: Boolean, val samples: Int, val z: Float, val shake: Float) {
        val layingDown get() = flat && still && !covered
        override fun toString() = "flat=$flat (z=%.1f) still=$still (shake=%.2f) covered=$covered samples=$samples".format(z, shake)
    }

    /** Blocks for about a second. Call from a background thread. */
    fun read(c: Context): Reading? {
        val sm = c.getSystemService(SensorManager::class.java) ?: return null
        val acc = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return null
        val prox = sm.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        val xs = ArrayList<Float>(); val ys = ArrayList<Float>(); val zs = ArrayList<Float>()
        var covered = false
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                synchronized(xs) {
                    if (e.sensor.type == Sensor.TYPE_ACCELEROMETER) { xs += e.values[0]; ys += e.values[1]; zs += e.values[2] }
                    else if (e.sensor.type == Sensor.TYPE_PROXIMITY) covered = e.values[0] < minOf(e.sensor.maximumRange, 5f)
                }
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        sm.registerListener(l, acc, SensorManager.SENSOR_DELAY_UI)
        if (prox != null) sm.registerListener(l, prox, SensorManager.SENSOR_DELAY_NORMAL)
        try { Thread.sleep(SAMPLE_MS) } finally { sm.unregisterListener(l) }
        synchronized(xs) {
            val n = xs.size; if (n < 6) return null
            val mx = xs.average().toFloat(); val my = ys.average().toFloat(); val mz = zs.average().toFloat()
            var worst = 0f
            for (i in 0 until n) worst = maxOf(worst, sqrt((xs[i] - mx) * (xs[i] - mx) + (ys[i] - my) * (ys[i] - my) + (zs[i] - mz) * (zs[i] - mz)))
            return Reading(flat = abs(mz) >= FLAT_MIN, still = worst <= STILL_MAX, covered = covered, samples = n, z = mz, shake = worst)
        }
    }

    /** Fails open: if the sensors give nothing, treat the phone as lying down so a critical alert is never swallowed. */
    fun isLayingDown(c: Context): Boolean {
        val r = runCatching { read(c) }.getOrNull()
        Log.i(TAG, "pocket check: ${r ?: "no sensor data, assuming lying down"}")
        return r?.layingDown ?: true
    }
}
