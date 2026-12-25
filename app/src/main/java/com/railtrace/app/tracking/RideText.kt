package com.railtrace.app.tracking

import com.railtrace.app.engine.FixSource
import com.railtrace.app.engine.RideSnapshot
import com.railtrace.app.engine.TrackStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Human-readable phrasing shared by the notification and the UI. */
object RideText {
    private fun clock(ms: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))

    fun delayPhrase(delayMin: Int?): String = when {
        delayMin == null -> "Delay unknown"
        delayMin >= 3 -> "+$delayMin min late"
        delayMin <= -3 -> "${-delayMin} min early"
        else -> "On time"
    }

    fun delaySuffix(delayMin: Int?): String = when {
        delayMin == null -> ""
        delayMin >= 3 -> " · +$delayMin min late"
        delayMin <= -3 -> " · ${-delayMin} min early"
        else -> " · on time"
    }

    fun sourceLabel(source: FixSource?, estimated: Boolean): String = when (source) {
        FixSource.GPS -> if (estimated) "GPS · interpolated" else "GPS fix"
        FixSource.CELL -> "Cell towers · inferred"
        FixSource.MANUAL -> "Manual anchor"
        null -> "Waiting for signal"
    }

    fun statusLabel(snap: RideSnapshot?): String = when (snap?.status) {
        null, TrackStatus.SEARCHING -> "Searching"
        TrackStatus.TRACKING -> "Tracking"
        TrackStatus.STALE -> "Signal stale"
        TrackStatus.ARRIVED -> "Arrived"
    }

    fun ageText(ageMs: Long): String = when {
        ageMs < 0 -> "just now"
        ageMs < 60_000L -> "${ageMs / 1000}s ago"
        ageMs < 3_600_000L -> "${ageMs / 60_000}m ago"
        else -> "${ageMs / 3_600_000L}h ago"
    }

    fun etaClock(ms: Long?): String = ms?.let { clock(it) } ?: "--:--"

    /** One-line summary used for the foreground notification. */
    fun statusLine(ride: ActiveRide, snap: RideSnapshot?): String {
        if (snap == null) return "Starting tracker…"
        val stops = ride.route.stops
        val next = snap.nextStopIdx?.let { stops.getOrNull(it) }
        return when (snap.status) {
            TrackStatus.ARRIVED -> {
                val last = stops.getOrNull(snap.currentStopIdx ?: stops.lastIndex)?.name ?: "destination"
                "Arrived at $last${delaySuffix(snap.delayMin)}"
            }
            TrackStatus.SEARCHING -> "Searching for signal… next ${next?.name ?: "-"}"
            else -> buildString {
                append("Next: ${next?.name ?: "-"}")
                snap.nextEtaAt?.let { append(" · ETA ${clock(it)}") }
                append(delaySuffix(snap.delayMin))
                if (snap.status == TrackStatus.STALE) append(" · signal stale")
            }
        }
    }
}
