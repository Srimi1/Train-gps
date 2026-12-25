package com.railtrace.app.telephony

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.HandlerThread
import android.os.Looper

/**
 * Raw GPS/network location updates via LocationManager (no Play Services needed).
 * Callbacks arrive on a background looper; post to the main thread before touching app state.
 */
class GpsMonitor(
    context: Context,
    private val onLocation: (Location) -> Unit,
) {
    private val lm = context.applicationContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val thread = HandlerThread("railtrace-gps").apply { start() }
    private var listener: LocationListener? = null
    private var started = false

    @SuppressLint("MissingPermission")
    fun start() {
        if (started) return
        started = true
        val looper: Looper = thread.looper
        val l = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                onLocation(location)
            }

            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}

            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        }
        listener = l
        for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            try {
                if (lm.isProviderEnabled(provider) || provider == LocationManager.GPS_PROVIDER) {
                    lm.requestLocationUpdates(provider, 1000L, 0f, l, looper)
                }
            } catch (_: Throwable) {
            }
        }
        try {
            val last = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (last != null && System.currentTimeMillis() - last.time < 120_000L) onLocation(last)
        } catch (_: Throwable) {
        }
    }

    fun stop() {
        if (!started) return
        started = false
        try {
            listener?.let { lm.removeUpdates(it) }
        } catch (_: Throwable) {
        }
        listener = null
        thread.quitSafely()
    }
}
