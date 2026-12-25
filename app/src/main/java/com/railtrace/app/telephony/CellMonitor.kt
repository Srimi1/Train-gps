@file:Suppress("DEPRECATION")

package com.railtrace.app.telephony

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telephony.CellInfo
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * Event-driven cell scanner with a safety-net poll. Callbacks are delivered on the main thread.
 *  - API 31+: TelephonyCallback.CellInfoListener
 *  - API 26..30: PhoneStateListener (LISTEN_CELL_INFO)
 *  - plus a periodic read in case an OEM radio never fires change events.
 */
class CellMonitor(
    context: Context,
    private val onCells: (List<CellInfo>) -> Unit,
) {
    private val tm = context.applicationContext.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
    private val handler = Handler(Looper.getMainLooper())
    private val executor: Executor = Executors.newSingleThreadExecutor()
    private var registered: Any? = null

    @Volatile
    private var started = false

    private val pollTask = object : Runnable {
        override fun run() {
            if (!started) return
            emit(CellReader.read(tm))
            handler.postDelayed(this, POLL_MS)
        }
    }

    private fun emit(list: List<CellInfo>) {
        if (started) onCells(list)
    }

    fun start() {
        if (started) return
        started = true
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val cb = object : TelephonyCallback(), TelephonyCallback.CellInfoListener {
                    override fun onCellInfoChanged(cellInfo: MutableList<CellInfo>) {
                        handler.post { emit(cellInfo) }
                    }
                }
                tm.registerTelephonyCallback(executor, cb)
                registered = cb
            } else {
                val listener = createLegacyListener()
                tm.listen(listener, PhoneStateListener.LISTEN_CELL_INFO)
                registered = listener
            }
        } catch (_: Throwable) {
            // Permission missing or telephony unavailable: the poll below still tries.
        }
        executor.execute {
            val initial = CellReader.read(tm)
            handler.post { emit(initial) }
        }
        handler.postDelayed(pollTask, POLL_MS)
    }

    private fun createLegacyListener(): PhoneStateListener =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            object : PhoneStateListener(executor) {
                @Deprecated("Legacy API 26-30 callback")
                override fun onCellInfoChanged(cellInfo: MutableList<CellInfo>?) {
                    handler.post { emit(cellInfo ?: emptyList()) }
                }
            }
        } else {
            object : PhoneStateListener() {
                @Deprecated("Legacy API 26-30 callback")
                override fun onCellInfoChanged(cellInfo: MutableList<CellInfo>?) {
                    handler.post { emit(cellInfo ?: emptyList()) }
                }
            }
        }

    fun stop() {
        if (!started) return
        started = false
        handler.removeCallbacks(pollTask)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (registered as? TelephonyCallback)?.let { tm.unregisterTelephonyCallback(it) }
            } else {
                (registered as? PhoneStateListener)?.let { tm.listen(it, PhoneStateListener.LISTEN_NONE) }
            }
        } catch (_: Throwable) {
        }
        registered = null
        try {
            (executor as? java.util.concurrent.ExecutorService)?.shutdown()
        } catch (_: Throwable) {
        }
    }

    private companion object {
        const val POLL_MS = 12_000L
    }
}
