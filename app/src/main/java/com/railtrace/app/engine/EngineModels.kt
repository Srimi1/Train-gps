package com.railtrace.app.engine

/** Radio access technology of a cell observation. Matches the `radio` column in the bundled DB. */
enum class Radio {
    GSM, UMTS, LTE, NR;

    companion object {
        fun parse(s: String?): Radio? = entries.firstOrNull { it.name.equals(s, ignoreCase = true) }
    }
}

/**
 * Unique identity of a cell as observed by Android's TelephonyManager.
 * `area` is LAC (GSM/UMTS) or TAC (LTE/NR); `cell` is CID / CI / NCI.
 */
data class CellKey(
    val radio: Radio,
    val mcc: Int,
    val mnc: Int,
    val area: Int,
    val cell: Long,
) {
    fun shortLabel(): String = "${radio.name} $mcc-$mnc/$area/$cell"
}

enum class FixSource { GPS, CELL, MANUAL }

enum class TrackStatus { SEARCHING, TRACKING, STALE, ARRIVED }

/**
 * One stop of a train's route.
 * arrMin/depMin are minutes after the train's scheduled departure from its origin,
 * so midnight rollovers and multi-day trains are already resolved.
 */
data class RouteStop(
    val seq: Int,
    val code: String,
    val name: String,
    val day: Int?,
    val arrMin: Int?,
    val depMin: Int?,
    val distanceKm: Double,
    val lat: Double?,
    val lng: Double?,
) {
    val hasTime: Boolean get() = arrMin != null || depMin != null
    val schedArr: Int? get() = arrMin ?: depMin
    val schedDep: Int? get() = depMin ?: arrMin
    val schedMid: Int? get() = if (arrMin != null && depMin != null) (arrMin + depMin) / 2 else schedArr
}

data class TrainRoute(
    val trainNo: String,
    val name: String,
    val type: String,
    val stops: List<RouteStop>,
    val totalKm: Double,
    /** Clock minute (0..1439) of scheduled departure from the origin station. */
    val originDepClockMin: Int,
    val durationMin: Int,
)

/** A station linked to a cell tower in the bundled tower database. */
data class TowerCandidate(
    val stationCode: String,
    val distM: Double,
    val samples: Int = 0,
)

/** Station wake-up alarm configured by the rider during an active ride. */
data class WakeUpAlarm(
    val stopIdx: Int,
    val stationCode: String,
    val stationName: String,
    /** Trigger when remaining distance along route is <= leadKm (0 disables distance trigger). */
    val leadKm: Double = 10.0,
    /** Trigger when ETA countdown to the stop is <= leadMin minutes (0 disables time trigger). */
    val leadMin: Int = 15,
    val triggered: Boolean = false,
)

/** Pure-Kotlin evaluator for station wake-up alarm trigger conditions. */
object WakeUpAlarmEvaluator {
    fun shouldTrigger(
        alarm: WakeUpAlarm,
        route: TrainRoute,
        snapshot: RideSnapshot,
        expectedStopEtaMs: Long? = null,
    ): Boolean {
        if (alarm.triggered) return false
        val target = route.stops.getOrNull(alarm.stopIdx) ?: return false

        // Already crossed or arrived at/past the target stop.
        if (snapshot.arrived) return true
        val curIdx = snapshot.currentStopIdx
        if (curIdx != null && curIdx >= alarm.stopIdx) return true
        if (snapshot.lastStationIdx >= alarm.stopIdx) return true

        // Distance-based trigger when route distances are known.
        if (alarm.leadKm > 0.0 && target.distanceKm > 0.0) {
            val remainingKm = target.distanceKm - snapshot.progressKm
            if (remainingKm <= alarm.leadKm) return true
        }

        // Time-based trigger when delay-adjusted ETA to the target stop is known.
        if (alarm.leadMin > 0 && expectedStopEtaMs != null && snapshot.now > 0L) {
            val remainingMs = expectedStopEtaMs - snapshot.now
            if (remainingMs <= alarm.leadMin * 60_000L) return true
        }

        return false
    }
}

/** Snapshot of what the engine currently believes. Immutable; safe to hand to the UI. */
data class RideSnapshot(
    val status: TrackStatus = TrackStatus.SEARCHING,
    val source: FixSource? = null,
    /** Last stop whose distance is <= current progress. */
    val currentStopIdx: Int? = null,
    val nextStopIdx: Int? = null,
    val progressKm: Double = 0.0,
    val totalKm: Double = 0.0,
    /** Progress directly established by a fix (GPS position or matched station); null until first fix. */
    val measuredKm: Double? = null,
    /** Highest stop index confirmed by a fix. Starts at the boarding stop. */
    val lastStationIdx: Int = 0,
    val boardStopIdx: Int = 0,
    val lastFixAt: Long? = null,
    /** Smoothed delay in minutes, positive = late. Null until enough evidence exists. */
    val delayMin: Int? = null,
    val delaySamples: Int = 0,
    val delaySpreadMin: Int = 0,
    val confidence: Float = 0f,
    /** True when the current position comes from schedule interpolation rather than a fresh direct fix. */
    val estimated: Boolean = true,
    val arrived: Boolean = false,
    val startedAt: Long = 0L,
    val now: Long = 0L,
    val nextEtaAt: Long? = null,
    val lastCellLabel: String? = null,
    val lastGpsAccuracy: Float? = null,
    val lastGpsAt: Long? = null,
    val lastCellAt: Long? = null,
    /** Smoothed live GPS speed in km/h while GPS is fresh; null when unavailable or stale. */
    val speedKmh: Float? = null,
    /** Last accepted GPS coordinates for offline route map accuracy ring rendering. */
    val lastGpsLat: Double? = null,
    val lastGpsLng: Double? = null,
)

data class EngineOptions(
    val maxSpeedKmh: Double = 170.0,
    /** GPS points further than this from the route polyline are treated as off-route noise. */
    val gpsMaxOffRouteM: Double = 15_000.0,
    val gpsMaxAccuracyM: Float = 300f,
    /** A GPS fix this close (along-route km) to a timed stop counts as passing that station. */
    val gpsCrossToleranceKm: Double = 1.0,
    /** Extra slack when deciding whether a tower's station is reachable yet. */
    val cellReachExtraKm: Double = 6.0,
    val cellAcceptScore: Double = 0.42,
    /** Window of delay samples kept in memory. */
    val maxDelaySamples: Int = 9,
    val delayWindow: Int = 5,
)
