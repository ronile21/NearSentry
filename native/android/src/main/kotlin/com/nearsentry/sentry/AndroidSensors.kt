package com.nearsentry.sentry

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlin.math.sqrt

/**
 * 0.1.0.6 - phone accelerometer as optional motion evidence. Runs only while protection is armed and
 * batches deliveries (up to 5 s) so the CPU is not woken per sample. Absent sensor = UNAVAILABLE.
 */
class AndroidMotionSource(context: Context) : MotionSource {
    private val manager = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val sensor: Sensor? = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private var registered: SensorEventListener? = null

    override fun capability() =
        if (sensor != null) MotionCapability.AVAILABLE else MotionCapability.UNAVAILABLE

    override fun start(listener: (MotionSample) -> Unit) {
        val sm = manager ?: return
        val s = sensor ?: return
        stop()
        val l = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val v = event.values
                val magnitude = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
                listener(MotionSample(SystemClock.elapsedRealtime(), magnitude))
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        registered = l
        // 200 ms period, up to 5 s of batching; delivered on the main thread (coordinator thread).
        sm.registerListener(l, s, 200_000, 5_000_000, Handler(Looper.getMainLooper()))
    }

    override fun stop() {
        registered?.let { manager?.unregisterListener(it) }
        registered = null
    }
}

/**
 * 0.1.0.10 / 0.1.0.35 - last known location, only when the owner granted a location permission.
 * It never requests location updates: it reads what Android already has.
 */
class AndroidLocationSource(context: Context) : LocationSource {
    private val appContext = context.applicationContext
    private val manager = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    private fun granted() =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    override fun capability() = when {
        manager == null -> LocationCapability.UNAVAILABLE
        !granted() -> LocationCapability.NO_PERMISSION
        else -> LocationCapability.AVAILABLE
    }

    @Suppress("MissingPermission")
    override fun lastFix(): LocationFix? {
        val lm = manager ?: return null
        if (!granted()) return null
        val candidates = ArrayList<Location>()
        for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)) {
            try {
                if (lm.isProviderEnabled(provider) || provider == LocationManager.PASSIVE_PROVIDER) {
                    lm.getLastKnownLocation(provider)?.let { candidates += it }
                }
            } catch (_: SecurityException) {
                // Permission revoked between the check and the call.
            } catch (_: IllegalArgumentException) {
                // Provider does not exist on this device.
            }
        }
        val best = candidates.maxByOrNull { it.time } ?: return null
        return LocationFix(best.latitude, best.longitude, if (best.hasAccuracy()) best.accuracy else Float.MAX_VALUE, best.time, best.provider ?: "unknown")
    }
}
