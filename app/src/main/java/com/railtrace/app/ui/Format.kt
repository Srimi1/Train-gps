package com.railtrace.app.ui

import com.railtrace.app.data.TrainSummary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Category filters matching the actual `trains.type` codes inside `rail.db`. */
enum class TrainCategoryFilter(val label: String) {
    ALL("All"),
    PREMIUM("Vande Bharat / Rajdhani"),
    SUPERFAST("Superfast"),
    EXPRESS("Express"),
    PASSENGER("Passenger / Local"),
    FAVORITES("Favorites"),
    ;

    fun matches(train: TrainSummary, favorites: Set<String>): Boolean {
        if (this == ALL) return true
        if (this == FAVORITES) return favorites.contains(train.trainNo)
        val t = train.type.trim().uppercase(Locale.US)
        return when (this) {
            PREMIUM -> t in setOf("VB", "VBS", "NAMO", "RAJ", "SHTB", "JSHTB", "DRNT", "TEJ", "GTM")
            SUPERFAST -> t in setOf("SF", "AB", "SKR", "GR", "HUM", "ANT", "SUV", "YUVA")
            EXPRESS -> t in setOf("EXP", "MAIL", "SPL")
            PASSENGER -> t in setOf("PASS", "SUB", "MEMU", "DEMU", "EMU", "HYD", "DEL", "KLKT", "TOY", "")
            ALL, FAVORITES -> true
        }
    }
}

/** Formatting helpers shared across screens. */
object Fmt {
    val WEEKDAY_LETTERS: List<String> = listOf("M", "T", "W", "T", "F", "S", "S")
    val WEEKDAY_SHORT: List<String> = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    /** Epoch ms → Indian Railways clock (IST). */
    fun clock(ms: Long?): String =
        if (ms == null) "--:--" else SimpleDateFormat("HH:mm", Locale.getDefault()).apply { timeZone = java.util.TimeZone.getTimeZone("Asia/Kolkata") }.format(Date(ms))

    /** Relative schedule minutes since origin departure → clock "HH:mm". */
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

    /** Halt duration at a stop (e.g. "10m halt") or null when origin/terminus/0m. */
    fun haltDuration(arrMin: Int?, depMin: Int?): String? {
        if (arrMin == null || depMin == null) return null
        val diff = depMin - arrMin
        return if (diff > 0) "${diff}m halt" else null
    }

    fun dayLabel(day: Int?): String = if (day == null) "" else "Day $day"

    fun duration(min: Int): String {
        if (min <= 0) return "-"
        val h = min / 60
        val m = min % 60
        return when {
            h == 0 -> "${m}m"
            m == 0 -> "${h}h"
            else -> "${h}h ${m}m"
        }
    }

    fun rideDuration(startedAt: Long, endedAt: Long?): String {
        val end = endedAt ?: return "In progress"
        val mins = ((end - startedAt).coerceAtLeast(0L) / 60_000L).toInt()
        return if (mins < 1) "<1m" else duration(mins)
    }

    fun km(v: Double): String = if (v >= 100.0) "%,.0f km".format(Locale.US, v) else "%.1f km".format(Locale.US, v)

    fun speedKmh(speedKmh: Float?): String? {
        if (speedKmh == null || !speedKmh.isFinite()) return null
        return "${speedKmh.roundToInt()} km/h"
    }

    fun dateTime(ms: Long): String = SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(ms))

    fun date(ms: Long): String = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(ms))

    /** Compact human label for a 7-bit Mon=1..Sun=64 running-days bitmask. */
    fun runDaysShort(mask: Int?): String {
        if (mask == null) return ""
        val m = mask and 0x7F
        if (m == 0) return ""
        if (m == 0x7F) return "Daily"
        val active = (0..6).filter { (m and (1 shl it)) != 0 }
        if (active.size == 6) {
            val missingIdx = (0..6).first { (m and (1 shl it)) == 0 }
            return "Ex ${WEEKDAY_SHORT[missingIdx]}"
        }
        if (m == 0x1F) return "Mon–Fri"
        if (m == 0x60) return "Sat, Sun"
        return active.joinToString(", ") { WEEKDAY_SHORT[it] }
    }

    fun categoryLabel(type: String): String = when (type.trim().uppercase(Locale.US)) {
        "VB" -> "Vande Bharat"
        "VBS" -> "VB Sleeper"
        "NAMO" -> "Namo Bharat"
        "AB" -> "Amrit Bharat"
        "TEJ" -> "Tejas"
        "GTM" -> "Gatimaan"
        "RAJ" -> "Rajdhani"
        "SHTB" -> "Shatabdi"
        "JSHTB" -> "Jan Shatabdi"
        "DRNT" -> "Duronto"
        "SF" -> "Superfast"
        "SKR" -> "Sampark Kranti"
        "GR" -> "Garib Rath"
        "HUM" -> "Humsafar"
        "ANT" -> "Antyodaya"
        "SUV" -> "Suvidha"
        "YUVA" -> "Yuva"
        "EXP" -> "Express"
        "MAIL" -> "Mail"
        "SPL" -> "Special"
        "PASS" -> "Passenger"
        "SUB" -> "Suburban"
        "MEMU" -> "MEMU"
        "DEMU" -> "DEMU"
        "EMU" -> "EMU"
        "TOY" -> "Heritage"
        "HYD" -> "MMTS"
        "DEL" -> "Suburban"
        "KLKT" -> "Local"
        else -> type.ifBlank { "Train" }
    }
}
