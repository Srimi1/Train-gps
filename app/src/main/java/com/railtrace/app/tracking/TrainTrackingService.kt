package com.railtrace.app.tracking

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat

/**
 * Minimal foreground service: it owns the ongoing notification and a partial wake lock so the
 * tracking controller keeps receiving cell + GPS updates while the screen is off.
 */
class TrainTrackingService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        try {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RailTrace:tracking").apply {
                setReferenceCounted(false)
                acquire(12 * 60 * 60 * 1000L)
            }
        } catch (_: Throwable) {
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                TrackingController.stopRide("user")
                return START_NOT_STICKY
            }
            ACTION_REACHED_NEXT -> {
                TrackingController.anchorNextStop()
                return START_STICKY
            }
        }
        val notif = TrackingController.notificationForService(this)
        if (notif == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            ServiceCompat.startForeground(this, TrackingController.NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } catch (_: Throwable) {
            try {
                ServiceCompat.startForeground(this, TrackingController.NOTIF_ID, notif, 0)
            } catch (_: Throwable) {
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Throwable) {
        }
        wakeLock = null
        super.onDestroy()
        TrackingController.onServiceDestroyed()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.railtrace.app.action.START_TRACKING"
        const val ACTION_STOP = "com.railtrace.app.action.STOP_TRACKING"
        const val ACTION_REACHED_NEXT = "com.railtrace.app.action.REACHED_NEXT"
    }
}
