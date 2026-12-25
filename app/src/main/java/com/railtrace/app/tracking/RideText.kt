package com.railtrace.app.tracking

import com.railtrace.app.engine.FixSource
import com.railtrace.app.engine.RideSnapshot
import com.railtrace.app.engine.TrackStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Human-readable phrasing shared by the notification and the UI. */
object RideText {
    private fun clock(ms: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).apply { timeZone = java.util.TimeZone.getTimeZone("Asia/Kolkata") }.format(Date(ms))

    fun delayPhrase(delayMin: Int?): String = when {
        delayMin == null -> "Delay unknown"
        delayMin >= 3 -> "+$delayMin min late"
        delayMin <= -3 -> "${-delayMin} min early"
        else -> "On time"
    }

    fun shortDelayBadge(delayMin: Int?): String = when {
        delayMin == null -> "--"
        delayMin >= 3 -> "+${delayMin}m"
        delayMin <= -3 -> "${delayMin}m"
        else -> "On time"
    }

    fun delaySuffix(delayMin: Int?): String = when {
        delayMin == null -> ""
        delayMin >= 3 -> " · +$delayMin min late"
        delayMin <= -3 -> " · ${-delayMin} min early"
        else -> " · on time"
    }

    fun sourceLabel(source: FixSource?, estimated: Boolean): String = when (source) {
        FixSource.GPS -> if (estimated) "GPS · est." else "GPS fix"
        FixSource.CELL -> "Cell towers"
        FixSource.MANUAL -> "Manual anchor"
        null -> "Waiting for signal"
    }

    fun sourceChip(snap: RideSnapshot?): String = when {
        snap == null || snap.source == null -> "Timetable only"
        snap.status == TrackStatus.STALE -> "Older fix · estimated"
        snap.source == FixSource.GPS -> snap.lastGpsAccuracy?.let { "GPS ±${it.roundToInt()}m" } ?: "GPS"
        snap.source == FixSource.CELL -> "Cell estimate"
        else -> "Manual anchor"
    }

    fun statusLabel(snap: RideSnapshot?): String = when (snap?.status) {
        null, TrackStatus.SEARCHING -> "TIMETABLE ONLY"
        TrackStatus.TRACKING -> if (snap.estimated) "ESTIMATED" else "GPS FIX"
        TrackStatus.STALE -> "SIGNAL STALE"
        TrackStatus.ARRIVED -> "ARRIVED"
    }

    fun ageText(ageMs: Long): String = when {
        ageMs < 0 -> "just now"
        ageMs < 5_000L -> "just now"
        ageMs < 60_000L -> "${ageMs / 1000}s ago"
        ageMs < 3_600_000L -> "${ageMs / 60_000}m ago"
        else -> "${ageMs / 3_600_000L}h ago"
    }

    fun countdownText(etaMs: Long?, nowMs: Long): String? {
        if (etaMs == null) return null
        val diffMin = ((etaMs - nowMs) / 60_000.0).roundToInt()
        return when {
            diffMin <= 0 -> "ETA passed"
            diffMin < 60 -> "in ~$diffMin min"
            else -> {
                val h = diffMin / 60
                val m = diffMin % 60
                if (m == 0) "in ~${h}h" else "in ~${h}h ${m}m"
            }
        }
    }

    fun etaClock(ms: Long?): String = ms?.let { clock(it) } ?: "--:--"

    /** Concise one-line summary used for the foreground notification and Home hero card. */
    fun statusLine(ride: ActiveRide, snap: RideSnapshot?): String {
        if (snap == null) return "Starting tracker…"
        val stops = ride.route.stops
        val next = snap.nextStopIdx?.let { stops.getOrNull(it) }
        return when (snap.status) {
            TrackStatus.ARRIVED -> {
                val last = stops.getOrNull(snap.currentStopIdx ?: stops.lastIndex)?.name ?: "destination"
                "Arrived at $last${delaySuffix(snap.delayMin)}"
            }
            TrackStatus.SEARCHING -> "Timetable estimate only · next ${next?.name ?: "-"}"
            else -> buildString {
                append("Next: ${next?.name ?: "-"}")
                snap.nextEtaAt?.let { append(" · ETA ${clock(it)}") }
                append(delaySuffix(snap.delayMin))
                if (snap.estimated) append(" · estimated")
                if (snap.status == TrackStatus.STALE) append(" · signal stale")
            }
        }
    }
}
