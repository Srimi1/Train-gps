package com.railtrace.app.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Formatting helpers shared across screens. */
object Fmt {
    /** Epoch ms → local "HH:mm". */
    fun clock(ms: Long?): String =
        if (ms == null) "--:--" else SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))

    /** Relative schedule minutes since origin departure → clock "HH:mm" (optionally with "+Nd"). */
    fun scheduleClock(originDepClockMin: Int, relMin: Int?): String {
        if (relMin == null) return "--:--"
        val total = originDepClockMin.coerceAtLeast(0) + relMin
        val m = Math.floorMod(total, 1440)
        return "%02d:%02d".format(Locale.US, m / 60, m % 60)
    }

    /** Day offset (+0, +1, …) of a relative schedule minute. */
    fun dayOffset(originDepClockMin: Int, relMin: Int?): Int {
        if (relMin == null) return 0
        return (originDepClockMin.coerceAtLeast(0) + relMin) / 1440
    }

    /** "+1d", "+2d", … suffix when a relative schedule time runs past midnight. */
    fun daySuffix(originDepClockMin: Int, relMin: Int?): String {
        val off = dayOffset(originDepClockMin, relMin)
        return if (off >= 1) " +${off}d" else ""
    }

    fun dayLabel(day: Int?): String = if (day == null) "" else "Day $day"

    fun duration(min: Int): String {
        if (min <= 0) return "-"
        val h = min / 60
        val m = min % 60
        return if (m == 0) "${h}h" else "${h}h ${m}m"
    }

    fun km(v: Double): String = if (v >= 100.0) "%,.0f km".format(Locale.US, v) else "%.1f km".format(Locale.US, v)

    fun dateTime(ms: Long): String = SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(ms))

    fun date(ms: Long): String = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(ms))
}
