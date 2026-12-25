package com.railtrace.app.engine

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure-Kotlin offline tracking engine. It turns two noisy streams (cell-tower identities and
 * raw GPS fixes) plus manual anchors into a single belief about where the train is on its route,
 * and how late it is running.
 *
 * Design notes:
 *  - All times are epoch milliseconds (phone clock). Schedules are converted to absolute times
 *    with a `baseMidnightMs` anchor that is chosen so the boarding stop's scheduled time is within
 *    ±12h of the ride start, and can be re-anchored on the first manual fix.
 *  - Station progress is monotonic (`floorKm`) unless the user explicitly corrects it.
 *  - Delay is the median of the last few station-crossing offsets; between fixes, position is
 *    interpolated from the (delay-shifted) timetable.
 */
class RideEngine(
    val route: TrainRoute,
    private val opts: EngineOptions = EngineOptions(),
    val startedAt: Long,
    boardStopIdx: Int,
) {
    private val stops: List<RouteStop> = route.stops
    private val n: Int = stops.size
    /** Route distance per stop (running max, so it is non-decreasing). */
    private val dist: DoubleArray = DoubleArray(n)
    val totalKm: Double
    val boardStopIdx: Int = boardStopIdx.coerceIn(0, max(0, n - 1))

    // ---- Route geometry (equirectangular projection into km) ----
    private var lon0 = 0.0
    private var refLat = 20.0
    private val polyX: DoubleArray
    private val polyY: DoubleArray
    private val polyRouteKm: DoubleArray
    private val stopIndexesByCode: Map<String, List<Int>>

    // ---- Schedule anchor ----
    private var baseMidnightMs: Long

    // ---- Tracking state ----
    private var lastStationIdx: Int = boardStopIdx
    private var floorKm: Double
    private var lastProgressTs: Long
    private var anchorKm: Double
    private var anchorTs: Long
    private var lastFixTs: Long? = null
    private var source: FixSource? = null
    private var lastGpsTs: Long? = null
    private var lastGpsAcc: Float? = null
    private var lastGpsLat: Double? = null
    private var lastGpsLng: Double? = null
    private var prevAcceptedGpsTs: Long? = null
    private var prevAcceptedGpsKm: Double? = null
    private var smoothedSpeedKmh: Float? = null
    private var lastCellTs: Long? = null
    private var lastCellLabel: String? = null
    private var lastMatchScore: Double = 0.0
    private var arrivalConfirmed = false
    private val delaySamples = ArrayDeque<Double>()

    init {
        require(n > 0) { "Route has no stops" }
        var mx = 0.0
        for (i in 0 until n) {
            mx = max(mx, stops[i].distanceKm)
            dist[i] = mx
        }
        totalKm = mx
        floorKm = dist[this.boardStopIdx]
        lastProgressTs = startedAt
        anchorKm = floorKm
        anchorTs = startedAt

        stopIndexesByCode = HashMap<String, MutableList<Int>>().also { m ->
            for (i in 0 until n) m.getOrPut(stops[i].code) { ArrayList(2) }.add(i)
        }

        // Polyline from stops that have coordinates (skipping duplicate consecutive points).
        val xs = ArrayList<Double>(n)
        val ys = ArrayList<Double>(n)
        val ks = ArrayList<Double>(n)
        val valid = stops.filter { it.lat != null && it.lng != null }
        if (valid.isNotEmpty()) {
            refLat = valid.sumOf { it.lat!! } / valid.size
            lon0 = valid.first().lng!!
            val cosLat = cos(Math.toRadians(refLat))
            for (i in 0 until n) {
                val s = stops[i]
                val la = s.lat ?: continue
                val lo = s.lng ?: continue
                val x = (lo - lon0) * 111.32 * cosLat
                val y = (la - refLat) * 110.57
                if (xs.isNotEmpty() && abs(x - xs.last()) < 1e-9 && abs(y - ys.last()) < 1e-9) continue
                xs.add(x); ys.add(y); ks.add(dist[i])
            }
        }
        polyX = xs.toDoubleArray()
        polyY = ys.toDoubleArray()
        polyRouteKm = ks.toDoubleArray()

        baseMidnightMs = computeBaseMidnight(startedAt, this.boardStopIdx)
    }

    // ------------------------------------------------------------------ schedule helpers

    private fun computeBaseMidnight(ts: Long, idx: Int): Long {
        val boardDep = stops[idx].schedDep ?: 0
        val clockAtBoard = route.originDepClockMin + boardDep
        val dayStart = localMidnight(ts)
        var schedBoard = dayStart + (Math.floorMod(clockAtBoard, 1440)).toLong() * MIN_MS
        if (schedBoard - ts > DAY_MS / 2) schedBoard -= DAY_MS
        else if (ts - schedBoard > DAY_MS / 2) schedBoard += DAY_MS
        return schedBoard - clockAtBoard.toLong() * MIN_MS
    }

    private fun localMidnight(ts: Long): Long {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata"))
        cal.timeInMillis = ts
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    /** Absolute epoch ms at which the train is scheduled to arrive (or depart) at stop [idx]. */
    fun scheduledMs(idx: Int, useDep: Boolean = false): Long? {
        if (idx !in 0 until n) return null
        val s = stops[idx]
        val m = if (useDep) s.schedDep else s.schedArr
        if (m == null) return null
        return baseMidnightMs + (route.originDepClockMin + m).toLong() * MIN_MS
    }

    private fun schedRefMs(idx: Int, refMin: Int): Long =
        baseMidnightMs + (route.originDepClockMin + refMin).toLong() * MIN_MS

    /** Expected arrival at stop [idx] using the current smoothed delay (or 0 when unknown). */
    fun expectedArrMs(idx: Int): Long? = scheduledMs(idx, useDep = false)?.plus(delayMs())

    fun expectedDepMs(idx: Int): Long? = scheduledMs(idx, useDep = true)?.plus(delayMs())

    private fun delayMs(): Long = ((smoothedDelay() ?: 0.0) * MIN_MS).toLong()

    fun baseMidnight(): Long = baseMidnightMs

    private fun smoothedDelay(): Double? {
        if (delaySamples.isEmpty()) return null
        val arr = delaySamples.toList().takeLast(opts.delayWindow).sorted()
        val m = arr.size
        return if (m % 2 == 1) arr[m / 2] else (arr[m / 2 - 1] + arr[m / 2]) / 2.0
    }

    private fun spreadDelay(): Double {
        if (delaySamples.isEmpty()) return 0.0
        val arr = delaySamples.toList().takeLast(opts.delayWindow)
        return arr.max() - arr.min()
    }

    // ------------------------------------------------------------------ delay samples

    private fun addDelaySample(idx: Int, ts: Long, src: FixSource) {
        val s = stops[idx]
        if (!s.hasTime) return
        val refMin = when (src) {
            FixSource.GPS -> s.schedArr ?: s.schedDep!!
            else -> s.schedMid!!
        }
        val sched = schedRefMs(idx, refMin)
        var offset = (ts - sched).toDouble() / MIN_MS
        if (src == FixSource.MANUAL && delaySamples.isEmpty() && offset < -90.0) {
            // The user's anchor is ground truth: the schedule anchor must be off. Re-base it.
            baseMidnightMs += ts - sched
            offset = 0.0
        }
        if (offset < -90.0 || offset > 1440.0) return
        delaySamples.addLast(offset)
        while (delaySamples.size > opts.maxDelaySamples) delaySamples.removeFirst()
    }

    // ------------------------------------------------------------------ GPS

    private data class Snap(val routeKm: Double, val perpM: Double)

    private fun snapToRoute(lat: Double, lng: Double, minKm: Double, maxKm: Double): Snap? {
        if (polyX.size < 2) return null
        val cosLat = cos(Math.toRadians(refLat))
        val x = (lng - lon0) * 111.32 * cosLat
        val y = (lat - refLat) * 110.57
        var bestD2 = Double.MAX_VALUE
        var bestT = 0.0
        var bestSeg = -1
        for (i in 0 until polyX.size - 1) {
            val ax = polyX[i]; val ay = polyY[i]
            val bx = polyX[i + 1]; val by = polyY[i + 1]
            val dx = bx - ax; val dy = by - ay
            val len2 = dx * dx + dy * dy
            if (len2 <= 1e-12) continue
            var t = ((x - ax) * dx + (y - ay) * dy) / len2
            if (t < 0.0) t = 0.0 else if (t > 1.0) t = 1.0
            val candidateKm = polyRouteKm[i] + t * (polyRouteKm[i + 1] - polyRouteKm[i])
            if (candidateKm < minKm || candidateKm > maxKm) continue
            val px = ax + t * dx; val py = ay + t * dy
            val d2 = (x - px) * (x - px) + (y - py) * (y - py)
            if (d2 < bestD2) {
                bestD2 = d2; bestT = t; bestSeg = i
            }
        }
        if (bestSeg < 0) return null
        val km = polyRouteKm[bestSeg] + bestT * (polyRouteKm[bestSeg + 1] - polyRouteKm[bestSeg])
        return Snap(km, sqrt(bestD2) * 1000.0)
    }

    fun onGps(ts: Long, lat: Double, lng: Double, accuracyM: Float, reportedSpeedMs: Float? = null) {
        // Never let malformed or out-of-order readings move the train or refresh confidence.
        if (!lat.isFinite() || !lng.isFinite() || lat !in -90.0..90.0 || lng !in -180.0..180.0 ||
            !accuracyM.isFinite() || accuracyM <= 0f || accuracyM > opts.gpsMaxAccuracyM ||
            ts < startedAt - 45_000L || (lastFixTs != null && ts <= lastFixTs!!)) return
        if (arrivalConfirmed) return
        val firstFix = lastFixTs == null
        val elapsedMin = (ts - lastProgressTs).coerceAtLeast(0L).toDouble() / MIN_MS
        val staleAnchor = ts - lastProgressTs > REACQUIRE_MS
        // Resolve intersections and parallel/reversing route sections by feasible progress.
        val maxKm = if (firstFix || staleAnchor) totalKm
            else min(totalKm, floorKm + opts.maxSpeedKmh / 60.0 * elapsedMin + 5.0)
        val snap = snapToRoute(lat, lng, max(0.0, floorKm - 4.0), maxKm) ?: return
        // Long straight chords between sparse stops can miss a real curve. Permit the
        // configured route corridor but avoid accepting a distant endpoint of another segment.
        if (snap.perpM > min(opts.gpsMaxOffRouteM, max(5_000.0, accuracyM * 5.0))) return
        val km = snap.routeKm.coerceIn(0.0, totalKm)
        if (!firstFix && !staleAnchor && km - floorKm > opts.maxSpeedKmh / 60.0 * elapsedMin + 5.0) return
        lastGpsTs = ts
        lastGpsAcc = accuracyM

        // Update smoothed GPS speed (prefer hardware Doppler speed when valid, else route delta/dt).
        val rawSpeedKmh: Float? = when {
            reportedSpeedMs != null && reportedSpeedMs.isFinite() && reportedSpeedMs >= 0f -> {
                (reportedSpeedMs * 3.6f).coerceIn(0f, opts.maxSpeedKmh.toFloat())
            }
            else -> {
                val prevTs = prevAcceptedGpsTs
                val prevKm = prevAcceptedGpsKm
                if (prevTs != null && prevKm != null) {
                    val dtSec = (ts - prevTs) / 1000.0
                    if (dtSec in 2.0..180.0) {
                        val deltaKm = max(0.0, km - prevKm)
                        ((deltaKm / dtSec) * 3600.0).toFloat().coerceIn(0f, opts.maxSpeedKmh.toFloat())
                    } else null
                } else null
            }
        }
        if (rawSpeedKmh != null) {
            val prev = smoothedSpeedKmh
            smoothedSpeedKmh = if (prev == null) rawSpeedKmh else (0.45f * rawSpeedKmh + 0.55f * prev)
        }
        prevAcceptedGpsTs = ts
        prevAcceptedGpsKm = km
        lastGpsLat = lat
        lastGpsLng = lng

        anchorKm = km
        anchorTs = ts
        floorKm = max(floorKm, km)
        lastProgressTs = ts
        lastFixTs = ts
        source = FixSource.GPS
        lastMatchScore = 0.95

        // Station crossings: any stop now within tolerance ahead of the floor.
        val reach = km + opts.gpsCrossToleranceKm
        var newIdx = lastStationIdx
        for (i in lastStationIdx + 1 until n) {
            if (dist[i] > reach) break
            if (stops[i].hasTime) newIdx = i
        }
        // A schedule or broad cell radius must not confirm destination arrival.
        val terminal = stops.last()
        if (km >= totalKm - 0.35 && accuracyM <= 100f &&
            terminal.lat != null && terminal.lng != null &&
            distanceToMeters(lat, lng, terminal.lat, terminal.lng) <= 350.0) {
            arrivalConfirmed = true
            newIdx = n - 1
        } else if (newIdx == n - 1) newIdx = (n - 2 downTo lastStationIdx).firstOrNull { stops[it].hasTime } ?: lastStationIdx
        if (newIdx > lastStationIdx) {
            var best = -1
            var bestGap = Double.MAX_VALUE
            for (j in (lastStationIdx + 1)..newIdx) {
                if (!stops[j].hasTime) continue
                val gap = abs(dist[j] - km)
                if (gap < bestGap) { bestGap = gap; best = j }
            }
            if (best >= 0 && bestGap <= 8.0) addDelaySample(best, ts, FixSource.GPS)
            lastStationIdx = newIdx
        }
    }

    private fun distanceToMeters(lat: Double, lng: Double, targetLat: Double, targetLng: Double): Double {
        val dx = (lng - targetLng) * 111_320.0 * cos(Math.toRadians((lat + targetLat) / 2))
        val dy = (lat - targetLat) * 110_570.0
        return sqrt(dx * dx + dy * dy)
    }

    // ------------------------------------------------------------------ cell towers

    /**
     * Feed a batch of observed cells (from one scan). [lookup] returns the stations linked to a
     * tower key in the offline database.
     */
    fun onCells(ts: Long, cells: List<CellKey>, registered: CellKey?, lookup: (CellKey) -> List<TowerCandidate>) {
        if (ts < startedAt || (lastCellTs != null && ts <= lastCellTs!!) || arrivalConfirmed) return
        lastCellTs = ts
        lastCellLabel = (registered ?: cells.firstOrNull())?.shortLabel()
        // GPS is higher quality; never replace an active accurate fix with a cell approximation.
        if (lastGpsTs?.let { ts - it in 0L..GPS_FRESH_MS } == true) return
        if (lastFixTs?.let { ts <= it } == true) return
        val ordered = ArrayList<CellKey>(cells.size + 1)
        if (registered != null) ordered.add(registered)
        for (c in cells) if (c != registered) ordered.add(c)

        val anchorTsForReach = max(lastProgressTs, startedAt)
        val elapsedMin = (ts - anchorTsForReach).coerceAtLeast(0L).toDouble() / MIN_MS
        val reachKm = floorKm + opts.maxSpeedKmh / 60.0 * elapsedMin + opts.cellReachExtraKm
        val curDelay = smoothedDelay()
        val seen = HashSet<Int>()

        var bestIdx = -1
        var bestScore = 0.0
        val limit = min(ordered.size, 14)
        for (ki in 0 until limit) {
            val key = ordered[ki]
            val cands = try { lookup(key) } catch (_: Throwable) { null } ?: continue
            for (c in cands) {
                val idxs = stopIndexesByCode[c.stationCode] ?: continue
                for (i in idxs) {
                    if (i <= lastStationIdx || i == n - 1) continue
                    if (!stops[i].hasTime) continue
                    if (!seen.add(i)) continue
                    val gapKm = dist[i] - floorKm
                    if (gapKm < -0.5) continue
                    if (dist[i] > reachKm) continue
                    val sched = schedRefMs(i, stops[i].schedMid!!)
                    val rawDelta = (ts - sched).toDouble() / MIN_MS
                    if (delaySamples.isEmpty() && rawDelta < -60.0) continue
                    if (rawDelta < -90.0 || rawDelta > 1440.0) continue
                    val delta = rawDelta - (curDelay ?: 0.0)

                    val sDist = 1.0 / (1.0 + c.distM / 500.0)
                    val sSeq = exp(-max(0.0, gapKm) / 60.0)
                    val sTime = exp(-max(0.0, abs(delta) - 15.0) / 60.0)
                    val sKey = if (key == registered) 1.0 else 0.75
                    val score = (0.55 * sDist + 0.25 * sSeq + 0.20 * sTime) * sKey
                    if (score > bestScore) {
                        bestScore = score
                        bestIdx = i
                    }
                }
            }
        }
        if (bestIdx >= 0 && bestScore >= opts.cellAcceptScore) {
            val newKm = max(floorKm, dist[bestIdx])
            addDelaySample(bestIdx, ts, FixSource.CELL)
            lastStationIdx = bestIdx
            floorKm = newKm
            anchorKm = newKm
            anchorTs = ts
            lastProgressTs = ts
            lastFixTs = ts
            source = FixSource.CELL
            lastMatchScore = bestScore
        }
    }

    // ------------------------------------------------------------------ manual anchor

    fun onManual(ts: Long, stopIdx: Int) {
        val idx = stopIdx.coerceIn(0, n - 1)
        arrivalConfirmed = idx == n - 1
        prevAcceptedGpsTs = null
        prevAcceptedGpsKm = null
        smoothedSpeedKmh = null
        lastGpsTs = null
        lastGpsLat = null
        lastGpsLng = null
        lastGpsAcc = null
        addDelaySample(idx, ts, FixSource.MANUAL)
        lastStationIdx = idx
        floorKm = dist[idx]
        anchorKm = dist[idx]
        anchorTs = ts
        lastProgressTs = ts
        lastFixTs = ts
        source = FixSource.MANUAL
        lastMatchScore = 1.0
    }

    // ------------------------------------------------------------------ snapshot

    /** Position at time [ts] according to the delay-shifted timetable. */
    private fun scheduleProgressAt(ts: Long, delayMin: Double): Double {
        if (totalKm <= 0.0) return 0.0
        val elapsed = (ts - baseMidnightMs).toDouble() / MIN_MS - route.originDepClockMin - delayMin
        if (elapsed <= 0.0) return 0.0
        var prevTime = 0.0
        var prevDist = 0.0
        var havePrev = false
        for (i in 0 until n) {
            val s = stops[i]
            if (!s.hasTime) continue
            var a = (s.arrMin ?: s.depMin!!).toDouble()
            var d = (s.depMin ?: s.arrMin!!).toDouble()
            if (havePrev) {
                if (a < prevTime) a = prevTime
                if (d < a) d = a
            }
            if (elapsed < a) {
                if (!havePrev) return dist[i]
                val span = a - prevTime
                if (span <= 0.0) return dist[i]
                val f = ((elapsed - prevTime) / span).coerceIn(0.0, 1.0)
                return prevDist + f * (dist[i] - prevDist)
            }
            if (elapsed <= d) return dist[i]
            prevTime = d
            prevDist = dist[i]
            havePrev = true
        }
        return totalKm
    }

    private fun lastIndexAtOrBefore(km: Double): Int {
        var idx = boardStopIdx
        for (i in boardStopIdx + 1 until n) {
            if (dist[i] > km + 0.05) break
            if (stops[i].hasTime) idx = i
        }
        return idx
    }

    fun currentDelayMin(): Int? = smoothedDelay()?.roundToInt()

    fun snapshot(now: Long = System.currentTimeMillis()): RideSnapshot {
        val delayEst = smoothedDelay()
        val delayForInterp = delayEst ?: 0.0

        val schedNow = scheduleProgressAt(now, delayForInterp)
        val schedAtAnchor = scheduleProgressAt(anchorTs, delayForInterp)
        var progress = anchorKm + max(0.0, schedNow - schedAtAnchor)
        if (progress > totalKm) progress = totalKm
        if (progress < floorKm) progress = min(floorKm, totalKm)

        val fixTs = lastFixTs
        val age = if (fixTs != null) now - fixTs else Long.MAX_VALUE
        val freshWindow = when (source) {
            FixSource.GPS -> GPS_FRESH_MS
            FixSource.CELL -> CELL_FRESH_MS
            FixSource.MANUAL -> MANUAL_FRESH_MS
            null -> 0L
        }
        val fresh = fixTs != null && age in 0L..freshWindow

        var estimated = true
        if (fresh && source == FixSource.GPS) {
            progress = anchorKm.coerceIn(0.0, totalKm)
            estimated = false
        }
        if (progress > totalKm) progress = totalKm

        val hasDistance = totalKm > 0.5
        val arrived = arrivalConfirmed
        if (arrived) {
            progress = totalKm
            estimated = false
        }

        val status = when {
            arrived -> TrackStatus.ARRIVED
            fixTs == null -> TrackStatus.SEARCHING
            fresh -> TrackStatus.TRACKING
            else -> TrackStatus.STALE
        }

        val curIdx: Int
        val nextIdx: Int?
        if (hasDistance) {
            val candidate = lastIndexAtOrBefore(progress)
            curIdx = if (arrived) n - 1 else if (candidate == n - 1) {
                (n - 2 downTo 0).firstOrNull { stops[it].hasTime } ?: candidate
            } else candidate
            nextIdx = if (!arrived) ((curIdx + 1) until n).firstOrNull { stops[it].hasTime } else null
        } else {
            curIdx = lastStationIdx
            nextIdx = ((lastStationIdx + 1) until n).firstOrNull { stops[it].hasTime }
        }

        val nextEta = nextIdx?.let { expectedArrMs(it) }

        val confidence: Float = when {
            arrived -> 1f
            fixTs == null -> 0f
            fresh -> when (source) {
                FixSource.GPS -> if ((lastGpsAcc ?: 50f) <= 50f) 0.95f else 0.8f
                FixSource.CELL -> (0.55f + 0.35f * lastMatchScore.toFloat()).coerceAtMost(0.9f)
                FixSource.MANUAL -> 0.9f
                null -> 0f
            }
            else -> (0.5f * exp(-(age - freshWindow).coerceAtLeast(0L).toDouble() / 300_000.0)).toFloat()
        }

        val gpsAge = prevAcceptedGpsTs?.let { now - it } ?: Long.MAX_VALUE
        val liveSpeed: Float? = when {
            arrived -> 0f
            gpsAge in 0L..GPS_FRESH_MS -> smoothedSpeedKmh
            else -> null
        }

        return RideSnapshot(
            status = status,
            source = source,
            currentStopIdx = curIdx,
            nextStopIdx = nextIdx,
            progressKm = progress,
            totalKm = totalKm,
            measuredKm = anchorKm.takeIf { lastFixTs != null },
            lastStationIdx = lastStationIdx,
            boardStopIdx = boardStopIdx,
            lastFixAt = fixTs,
            delayMin = delayEst?.roundToInt(),
            delaySamples = delaySamples.size,
            delaySpreadMin = spreadDelay().roundToInt(),
            confidence = confidence,
            estimated = estimated,
            arrived = arrived,
            startedAt = startedAt,
            now = now,
            nextEtaAt = nextEta,
            lastCellLabel = lastCellLabel,
            lastGpsAccuracy = lastGpsAcc,
            lastGpsAt = lastGpsTs,
            lastCellAt = lastCellTs,
            speedKmh = liveSpeed,
            lastGpsLat = lastGpsLat,
            lastGpsLng = lastGpsLng,
        )
    }

    companion object {
        private const val MIN_MS = 60_000L
        private const val DAY_MS = 86_400_000L
        private const val GPS_FRESH_MS = 75_000L
        private const val CELL_FRESH_MS = 360_000L
        private const val MANUAL_FRESH_MS = 600_000L
        private const val REACQUIRE_MS = 10 * 60_000L
    }
}
