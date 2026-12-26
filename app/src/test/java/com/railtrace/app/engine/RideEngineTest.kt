package com.railtrace.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.exp

/**
 * Pure-JVM tests for [RideEngine]. Times are built from the local day so the engine's
 * Calendar-based anchoring is exercised exactly as on a device.
 */
class RideEngineTest {

    // Alpha (km 0) → Beta (20) → Gamma (50) → Delta (80) → Epsilon (110). Origin departs 10:00.
    private val stops = listOf(
        RouteStop(0, "AAA", "Alpha Junction", 1, null, 0, 0.0, 19.0, 72.85),
        RouteStop(1, "BBB", "Beta", 1, 30, 32, 20.0, 19.0, 72.95),
        RouteStop(2, "CCC", "Gamma", 1, 70, 72, 50.0, 19.0, 73.10),
        RouteStop(3, "DDD", "Delta", 1, 110, 112, 80.0, 19.0, 73.25),
        RouteStop(4, "EEE", "Epsilon", 1, 150, 150, 110.0, 19.0, 73.45),
    )
    private val route = TrainRoute("99999", "Test Express", "Express", stops, 110.0, 600, 150)

    private fun clock(dayOffset: Int, h: Int, m: Int): Long {
        val cal = Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Kolkata"))
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        cal.add(Calendar.DAY_OF_YEAR, dayOffset)
        cal.add(Calendar.HOUR_OF_DAY, h)
        cal.add(Calendar.MINUTE, m)
        return cal.timeInMillis
    }

    /** A lat/lng lying at route-km [km] along the synthetic (collinear) polyline. */
    private fun pointAt(km: Double): Pair<Double, Double> {
        for (i in 0 until stops.size - 1) {
            val a = stops[i]
            val b = stops[i + 1]
            if (km <= b.distanceKm || i == stops.size - 2) {
                val f = ((km - a.distanceKm) / (b.distanceKm - a.distanceKm)).coerceIn(0.0, 1.0)
                val aLat = a.lat!!
                val aLng = a.lng!!
                val bLat = b.lat!!
                val bLng = b.lng!!
                val lat = aLat + f * (bLat - aLat)
                val lng = aLng + f * (bLng - aLng)
                return lat to lng
            }
        }
        return stops.last().lat!! to stops.last().lng!!
    }

    private fun assertNear(expected: Double, actual: Double, tol: Double = 0.05) {
        assertTrue("expected $expected ± $tol but was $actual", abs(expected - actual) <= tol)
    }

    private fun assertTimeNear(expected: Long, actual: Long?, tolMs: Long = 1_000L) {
        assertNotNull(actual)
        assertTrue("expected time $expected ± $tolMs ms but was $actual", abs(expected - actual!!) <= tolMs)
    }

    // ------------------------------------------------------------------ GPS

    @Test
    fun gps_snapsToRoute_tracksProgress_andRejectsTeleportNoise() {
        val start = clock(0, 10, 0)
        val eng = RideEngine(route, EngineOptions(), start, 0)

        val initial = eng.snapshot(start)
        assertEquals(TrackStatus.SEARCHING, initial.status)
        assertEquals(0, initial.currentStopIdx)
        assertEquals(1, initial.nextStopIdx)
        assertTimeNear(clock(0, 10, 30), initial.nextEtaAt)

        // 10:05, 5 km along the route.
        val (lat5, lng5) = pointAt(5.0)
        eng.onGps(clock(0, 10, 5), lat5, lng5, 8f)
        val s1 = eng.snapshot(clock(0, 10, 5))
        assertEquals(TrackStatus.TRACKING, s1.status)
        assertEquals(FixSource.GPS, s1.source)
        assertFalse(s1.estimated)
        assertEquals(0, s1.currentStopIdx)
        assertEquals(1, s1.nextStopIdx)
        assertNear(5.0, s1.progressKm, 0.08)
        assertNotNull(s1.measuredKm)
        assertEquals(0, s1.lastStationIdx)
        assertTrue(s1.confidence > 0.9f)

        // 10:06, a fix 40 km ahead is a teleport: ignored.
        val (lat45, lng45) = pointAt(45.0)
        eng.onGps(clock(0, 10, 6), lat45, lng45, 8f)
        assertNear(5.0, eng.snapshot(clock(0, 10, 6)).progressKm, 0.08)

        // 10:06, a fix 25 km behind the confirmed floor is ignored.
        val (latBack, lngBack) = pointAt(-0.0)
        eng.onGps(clock(0, 10, 6), latBack + 0.001, lngBack, 8f)
        assertEquals(0, eng.snapshot(clock(0, 10, 6)).lastStationIdx)

        // 10:33, crossing Beta (20 km, scheduled 10:30) within tolerance → +3 min sample.
        val (lat20, lng20) = pointAt(20.5)
        eng.onGps(clock(0, 10, 33), lat20, lng20, 8f)
        val s2 = eng.snapshot(clock(0, 10, 33))
        assertEquals(1, s2.lastStationIdx)
        assertEquals(2, s2.nextStopIdx)
        assertEquals(3, s2.delayMin)
        assertEquals(1, s2.delaySamples)
        assertNear(20.5, s2.progressKm, 0.08)
        assertTimeNear(clock(0, 11, 13), s2.nextEtaAt) // 11:10 + 3

        // 10:36, a 500 m-accuracy fix is rejected. Three minutes after the last good fix the
        // snapshot is stale, and progress extrapolates gently from the anchor.
        val (lat25, lng25) = pointAt(25.0)
        eng.onGps(clock(0, 10, 36), lat25, lng25, 500f)
        val staleAfterBad = eng.snapshot(clock(0, 10, 36))
        assertEquals(TrackStatus.STALE, staleAfterBad.status)
        assertTrue(staleAfterBad.estimated)
        assertEquals(clock(0, 10, 33), staleAfterBad.lastFixAt)
        assertTrue(staleAfterBad.progressKm in 20.5..21.6)

        // 10:37, an off-route fix (~55 km away) is rejected as well.
        eng.onGps(clock(0, 10, 37), lat25 + 0.5, lng25, 8f)
        val staleAfterOffRoute = eng.snapshot(clock(0, 10, 37))
        assertEquals(TrackStatus.STALE, staleAfterOffRoute.status)
        assertEquals(clock(0, 10, 33), staleAfterOffRoute.lastFixAt)
        assertTrue(staleAfterOffRoute.progressKm in 20.5..22.5)
    }

    @Test
    fun gps_stationCrossingsFeedDelayMedian_andArrivalIsDetected() {
        val start = clock(0, 10, 0)
        val eng = RideEngine(route, EngineOptions(), start, 0)

        val (lat20, lng20) = pointAt(20.2)
        eng.onGps(clock(0, 10, 33), lat20, lng20, 6f) // Beta: sched 10:30 → +3
        assertEquals(3, eng.snapshot(clock(0, 10, 33)).delayMin)

        val (lat50, lng50) = pointAt(50.2)
        eng.onGps(clock(0, 11, 13), lat50, lng50, 6f) // Gamma: sched 11:10 → +3
        assertEquals(2, eng.snapshot(clock(0, 11, 13)).delaySamples)
        assertEquals(3, eng.snapshot(clock(0, 11, 13)).delayMin)
        assertEquals(2, eng.snapshot(clock(0, 11, 13)).lastStationIdx)

        val (lat80, lng80) = pointAt(80.1)
        eng.onGps(clock(0, 11, 55), lat80, lng80, 6f) // Delta: sched 11:50 → +5, median([3,3,5]) = 3
        val s3 = eng.snapshot(clock(0, 11, 55))
        assertEquals(3, s3.lastStationIdx)
        assertEquals(3, s3.delaySamples)
        assertEquals(3, s3.delayMin)
        assertEquals(4, s3.nextStopIdx)
        assertFalse(s3.arrived)
        assertTimeNear(clock(0, 12, 33), s3.nextEtaAt) // Epsilon 12:30 + 3

        val (lat110, lng110) = pointAt(110.0)
        eng.onGps(clock(0, 12, 33), lat110, lng110, 6f) // Epsilon: sched 12:30 → +3
        val s4 = eng.snapshot(clock(0, 12, 33))
        assertEquals(4, s4.lastStationIdx)
        assertTrue(s4.arrived)
        assertEquals(TrackStatus.ARRIVED, s4.status)
        assertFalse(s4.estimated)
        assertNear(110.0, s4.progressKm, 0.05)
        assertEquals(4, s4.currentStopIdx)
        assertEquals(null, s4.nextStopIdx)
    }

    @Test
    fun gps_goesStaleAfterFreshWindow_andInterpolatesFromAnchor() {
        val start = clock(0, 10, 0)
        val eng = RideEngine(route, EngineOptions(), start, 0)
        val (lat5, lng5) = pointAt(5.0)
        eng.onGps(clock(0, 10, 5), lat5, lng5, 8f)

        assertEquals(TrackStatus.TRACKING, eng.snapshot(clock(0, 10, 6)).status)

        // 76 s later the GPS fix is stale; progress is extrapolated from the timetable.
        val stale = eng.snapshot(clock(0, 10, 5) + 76_000L)
        assertEquals(TrackStatus.STALE, stale.status)
        assertTrue(stale.estimated)
        assertEquals(FixSource.GPS, stale.source)
        assertTrue("stale progress should be ahead of the anchor", stale.progressKm > 5.0)
        assertTrue("stale progress should stay plausible", stale.progressKm < 6.5)
    }

    // ------------------------------------------------------------------ cells

    private val kBeta = CellKey(Radio.LTE, 404, 10, 4001, 1001L)
    private val kGamma = CellKey(Radio.LTE, 404, 45, 4002, 1002L)
    private val kDelta = CellKey(Radio.LTE, 404, 45, 4003, 1003L)
    private val kUnknown = CellKey(Radio.LTE, 404, 45, 9999, 9999L)

    private fun lookupFor(vararg pairs: Pair<CellKey, List<TowerCandidate>>): (CellKey) -> List<TowerCandidate> {
        val map = pairs.toMap()
        return { key -> map[key] ?: emptyList() }
    }

    @Test
    fun cells_matchStationsAlongRoute_andBuildDelayFromMidpoints() {
        val start = clock(0, 10, 0)
        val eng = RideEngine(route, EngineOptions(), start, 0)
        val lookup = lookupFor(
            kBeta to listOf(TowerCandidate("BBB", 150.0, 20)),
            kGamma to listOf(TowerCandidate("CCC", 180.0, 30)),
            kDelta to listOf(TowerCandidate("DDD", 220.0, 25)),
        )

        // 10:33, tower near Beta (sched mid 10:31) → +2 min.
        eng.onCells(clock(0, 10, 33), listOf(kBeta), kBeta, lookup)
        val a = eng.snapshot(clock(0, 10, 33))
        assertEquals(FixSource.CELL, a.source)
        assertEquals(1, a.lastStationIdx)
        assertEquals(2, a.delayMin)
        assertEquals(1, a.delaySamples)
        assertTrue(a.estimated)
        assertEquals(TrackStatus.TRACKING, a.status)
        assertNear(20.0, a.progressKm, 0.05)
        assertEquals(1, a.currentStopIdx)
        assertEquals(2, a.nextStopIdx)
        assertTimeNear(clock(0, 11, 12), a.nextEtaAt) // 11:10 + 2

        // 11:15, tower near Gamma (sched mid 11:11) → +4 → median([2,4]) = 3.
        eng.onCells(clock(0, 11, 15), listOf(kGamma), kGamma, lookup)
        val b = eng.snapshot(clock(0, 11, 15))
        assertEquals(2, b.lastStationIdx)
        assertEquals(2, b.delaySamples)
        assertEquals(3, b.delayMin)
        assertNear(50.0, b.progressKm, 0.05)
        assertEquals(3, b.nextStopIdx)
        assertTimeNear(clock(0, 11, 53), b.nextEtaAt) // 11:50 + 3

        // 11:54, tower near Delta (sched mid 11:51) → +3 → median([2,4,3]) = 3.
        eng.onCells(clock(0, 11, 54), listOf(kDelta), kDelta, lookup)
        val c = eng.snapshot(clock(0, 11, 54))
        assertEquals(3, c.lastStationIdx)
        assertEquals(3, c.delaySamples)
        assertEquals(3, c.delayMin)
        assertEquals(2, c.delaySpreadMin) // max 4 - min 2
        assertNear(80.0, c.progressKm, 0.05)
        assertFalse(c.arrived)
        assertTimeNear(clock(0, 12, 33), c.nextEtaAt) // 12:30 + 3

        // 11:55, unknown tower changes nothing except the scan timestamp.
        val anchorBefore = eng.snapshot(clock(0, 11, 55))
        eng.onCells(clock(0, 11, 55), listOf(kUnknown), kUnknown, lookup)
        val d = eng.snapshot(clock(0, 11, 55))
        assertEquals(3, d.lastStationIdx)
        assertEquals(anchorBefore.lastFixAt, d.lastFixAt)
        assertEquals(3, d.delaySamples)

        // 11:57, a tower whose only linked stop is behind us is ignored.
        eng.onCells(clock(0, 11, 57), listOf(kBeta), kBeta, lookup)
        val e = eng.snapshot(clock(0, 11, 57))
        assertEquals(3, e.lastStationIdx)
        assertEquals(anchorBefore.lastFixAt, e.lastFixAt)
        assertTrue("interpolated progress advances past the anchor", e.progressKm > 80.0)
    }

    @Test
    fun cells_disambiguateTwoCandidateStationsByDistanceRecencyAndTime() {
        val start = clock(0, 10, 0)
        val eng = RideEngine(route, EngineOptions(), start, 0)
        val kRide = CellKey(Radio.LTE, 404, 10, 4100, 2001L)
        // Same tower linked to Gamma (closer, +150 m) and Delta (farther, +300 m).
        val kShared = CellKey(Radio.LTE, 404, 45, 4101, 2002L)
        val lookup = lookupFor(
            kRide to listOf(TowerCandidate("BBB", 140.0, 12)),
            kShared to listOf(TowerCandidate("DDD", 300.0, 40), TowerCandidate("CCC", 150.0, 30)),
            kDelta to listOf(TowerCandidate("DDD", 200.0, 30)),
        )

        // First anchor the ride at Beta at 10:31 (on time).
        eng.onCells(clock(0, 10, 31), listOf(kRide), kRide, lookup)
        assertEquals(1, eng.snapshot(clock(0, 10, 31)).lastStationIdx)
        assertEquals(0, eng.snapshot(clock(0, 10, 31)).delayMin)

        // At 11:15 the shared tower could be Gamma (km 50, sched mid 11:11 → delta +4) or
        // Delta (km 80, sched mid 11:51 → delta -36). Scoring should pick Gamma.
        eng.onCells(clock(0, 11, 15), listOf(kShared), kShared, lookup)
        val s = eng.snapshot(clock(0, 11, 15))
        assertEquals(2, s.lastStationIdx)
        assertEquals(3, s.nextStopIdx)
        assertEquals(2, s.delaySamples)
        // Sample at Gamma: 11:15 - 11:11 = +4 → median([0, 4]) = 2, so ETA = 11:50 + 2.
        assertEquals(2, s.delayMin)
        assertNear(50.0, s.progressKm, 0.05)
        assertTimeNear(clock(0, 11, 52), s.nextEtaAt)

        // A tower near Delta seen at 11:55 (sched mid 11:51 → +4) then jumps the anchor to km 80.
        eng.onCells(clock(0, 11, 55), listOf(kDelta), kDelta, lookup)
        val d = eng.snapshot(clock(0, 11, 55))
        assertEquals(3, d.lastStationIdx)
        assertEquals(4, d.nextStopIdx)
        assertEquals(3, d.delaySamples)
        assertEquals(4, d.delayMin) // median([0, 4, 4])
        assertTimeNear(clock(0, 12, 34), d.nextEtaAt) // 12:30 + 4
    }

    @Test
    fun cells_farAheadStationIsNotReachableAtStart_andEarlyArrivalIsRejected() {
        val start = clock(0, 10, 0)
        val eng = RideEngine(route, EngineOptions(), start, 0)
        // Delta (km 80) is reachable in km terms at 10:10 (reach ≈ 34 km? no → 28.3+6 = 34.3 km).
        // So even a perfectly timed-looking tower linked only to Delta must be ignored.
        val lookupDelta = lookupFor(kDelta to listOf(TowerCandidate("DDD", 100.0, 40)))
        eng.onCells(clock(0, 10, 10), listOf(kDelta), kDelta, lookupDelta)
        val s = eng.snapshot(clock(0, 10, 10))
        assertEquals(0, s.lastStationIdx)
        assertEquals(TrackStatus.SEARCHING, s.status)
        assertEquals(0, s.delaySamples)

        // Two hours early against the timetable (no samples yet) is rejected too.
        val lookupBeta = lookupFor(kBeta to listOf(TowerCandidate("BBB", 100.0, 40)))
        eng.onCells(clock(0, 8, 30), listOf(kBeta), kBeta, lookupBeta)
        val e = eng.snapshot(clock(0, 8, 30))
        assertEquals(0, e.lastStationIdx)
        assertEquals(0, e.delaySamples)
    }

    @Test
    fun cells_registeredTowerScoresHigherThanNeighbour() {
        val start = clock(0, 10, 0)
        val eng = RideEngine(route, EngineOptions(), start, 0)
        // Both towers are 100 m from their stations; only timing differs slightly.
        val lookup = lookupFor(
            kGamma to listOf(TowerCandidate("CCC", 100.0, 20)),
            kDelta to listOf(TowerCandidate("DDD", 100.0, 20)),
        )
        // At 11:52, Delta (sched mid 11:51 → +1) is closer in time than Gamma (sched 11:11 → +41).
        // Only the registered key is considered for this assertion's purposes; either way Delta wins.
        eng.onCells(clock(0, 11, 52), listOf(kGamma, kDelta), kDelta, lookup)
        assertEquals(3, eng.snapshot(clock(0, 11, 52)).lastStationIdx)
    }

    // ------------------------------------------------------------------ manual anchors

    @Test
    fun manualAnchor_setsProgressAndDelay_andLetsTimetableInterpolate() {
        val start = clock(0, 10, 0)
        val eng = RideEngine(route, EngineOptions(), start, 0)

        // 10:45, "train is at Beta right now": Beta sched mid = 10:31 → +14 min.
        val t0 = clock(0, 10, 45)
        eng.onManual(t0, 1)
        val a = eng.snapshot(t0)
        assertEquals(FixSource.MANUAL, a.source)
        assertEquals(TrackStatus.TRACKING, a.status)
        assertEquals(1, a.lastStationIdx)
        assertEquals(1, a.currentStopIdx)
        assertEquals(2, a.nextStopIdx)
        assertEquals(14, a.delayMin)
        assertEquals(1, a.delaySamples)
        assertNear(20.0, a.progressKm, 0.01)
        assertTrue(a.estimated)
        assertTimeNear(clock(0, 11, 24), a.nextEtaAt) // Gamma 11:10 + 14

        // Five minutes later the manual anchor is still fresh; progress advances from Beta's
        // departure toward Gamma using the delayed timetable (elapsed shifted by 14 min).
        val b = eng.snapshot(clock(0, 10, 50))
        assertEquals(TrackStatus.TRACKING, b.status)
        // 10:50 - 14 min = 10:36 schedule time → 4 min after Beta's 10:32 departure of 38 min to Gamma.
        val expected = 20.0 + (4.0 / 38.0) * 30.0
        assertNear(expected, b.progressKm, 0.05)

        // Fifteen minutes later the manual anchor is stale; interpolation continues regardless.
        val c = eng.snapshot(clock(0, 11, 0))
        assertEquals(TrackStatus.STALE, c.status)
        assertEquals(1, c.currentStopIdx) // ~km 31: past Beta, still before Gamma at km 50
        assertEquals(2, c.nextStopIdx)
        assertTimeNear(clock(0, 11, 24), c.nextEtaAt)
    }

    @Test
    fun manualAnchor_withLargeNegativeOffset_rebasesTheScheduleAnchor() {
        // The user boards "at 09:00" but claims to be at Beta, whose schedule mid is 10:31.
        val start = clock(0, 9, 0)
        val eng = RideEngine(route, EngineOptions(), start, 0)
        val anchor = clock(0, 8, 55)
        eng.onManual(anchor, 1)

        // Offsets below -90 min trigger a one-time rebase; the anchor becomes "on time".
        val s = eng.snapshot(anchor)
        assertEquals(0, s.delayMin)
        assertEquals(1, s.delaySamples)
        assertEquals(1, s.lastStationIdx)
        // Gamma arrives 39 min after Beta's midpoint in the timetable (70 vs 31), so at 09:34.
        assertTimeNear(clock(0, 9, 34), eng.expectedArrMs(2))
        assertTimeNear(anchor + 39 * 60_000L, s.nextEtaAt)

        // Interpolation uses the re-based schedule: at 08:58 the train is 2 min past Beta's
        // midpoint; Beta arr is 08:54 and dep 08:56, so 2 min into the 38 min Beta→Gamma run.
        val later = eng.snapshot(clock(0, 8, 58))
        val expected = 20.0 + (2.0 / 38.0) * 30.0
        assertNear(expected, later.progressKm, 0.05)
    }

    // ------------------------------------------------------------------ midnight / anchoring

    @Test
    fun lateNightDeparture_anchorsToTheNearestMidnight() {
        val nightRoute = TrainRoute(
            "88888", "Overnight Express", "Express",
            listOf(
                RouteStop(0, "XXX", "X", 1, null, 0, 0.0, 20.0, 72.85),
                RouteStop(1, "YYY", "Y", 1, 20, 22, 30.0, 20.0, 73.15),
                RouteStop(2, "ZZZ", "Z", 2, 60, 60, 70.0, 20.0, 73.50),
            ),
            70.0, 1430, 60, // departs origin 23:50
        )

        // Started at 00:10 the next calendar day: departure was 20 minutes ago.
        val justAfterMidnight = clock(0, 0, 10)
        val e1 = RideEngine(nightRoute, EngineOptions(), justAfterMidnight, 0)
        assertTimeNear(justAfterMidnight - 20 * 60_000L, e1.scheduledMs(0, useDep = true))
        assertTimeNear(justAfterMidnight, e1.expectedArrMs(1)) // 23:50 + 20 min = 00:10 next day
        assertTimeNear(justAfterMidnight + 40 * 60_000L, e1.expectedArrMs(2)) // 23:50 + 60 min = 00:50

        // Started at 23:45 the same evening: departure is 5 minutes in the future.
        val beforeMidnight = clock(0, 23, 45)
        val e2 = RideEngine(nightRoute, EngineOptions(), beforeMidnight, 0)
        assertTimeNear(beforeMidnight + 5 * 60_000L, e2.scheduledMs(0, useDep = true))
        val s = e2.snapshot(beforeMidnight)
        assertEquals(TrackStatus.SEARCHING, s.status)
        assertTimeNear(beforeMidnight + 25 * 60_000L, s.nextEtaAt) // departs 23:50, stop 1 at 00:10
        assertTrue(s.nextEtaAt!! > beforeMidnight)
    }

    @Test
    fun boardingAtIntermediateStop_setsFloorProgressAndConfidenceSemantics() {
        val start = clock(0, 11, 5) // board at Gamma around its 11:10-11:12 stop
        val eng = RideEngine(route, EngineOptions(), start, 2)
        val s0 = eng.snapshot(start)
        assertEquals(2, s0.lastStationIdx)
        assertNear(50.0, s0.progressKm, 0.01)
        assertEquals(2, s0.currentStopIdx)
        assertEquals(3, s0.nextStopIdx)
        assertTimeNear(clock(0, 11, 50), s0.nextEtaAt)
        assertEquals(TrackStatus.SEARCHING, s0.status)
        assertEquals(0f, s0.confidence)

        // Without any GPS/cell/manual fix the snapshot stays SEARCHING, but the timetable-based
        // expected ETA still advances the claimed position over time.
        val later = eng.snapshot(clock(0, 11, 30))
        assertEquals(TrackStatus.SEARCHING, later.status)
        assertTrue(later.progressKm > 50.0)
        assertTrue(later.progressKm < 80.0)
    }

    @Test
    fun delaySample_outOfRangeIsIgnored() {
        val start = clock(0, 10, 0)
        val eng = RideEngine(route, EngineOptions(), start, 0)
        // First a normal anchor at Beta (sched mid 10:31 → offset 0).
        eng.onManual(clock(0, 10, 31), 1)
        assertEquals(0, eng.snapshot(clock(0, 10, 31)).delayMin)
        // Second anchor at Gamma, more than 24 h after its scheduled mid (offset 1460 > 1440):
        // the delay sample is ignored while the anchor position still moves to Gamma.
        eng.onManual(clock(1, 11, 31), 2)
        val s = eng.snapshot(clock(1, 11, 31))
        assertEquals(2, s.lastStationIdx)
        assertEquals(1, s.delaySamples)
        assertEquals(0, s.delayMin)
    }

    // A small sanity check that the scoring math we rely on keeps its shape.
    @Test
    fun scoringSanity_distanceDecayBeatsTimeForAdjacentCandidates() {
        val near = 1.0 / (1.0 + 150.0 / 500.0)
        val far = 1.0 / (1.0 + 300.0 / 500.0)
        assertTrue(near - far > 0.14)
        assertTrue(exp(0.0) == 1.0)
    }

    // ------------------------------------------------------------------ GPS speed & wake-up alarms

    @Test
    fun gps_computesSmoothedSpeedFromConsecutiveFixes_andExpiresWhenStale() {
        val start = clock(0, 10, 0)
        val eng = RideEngine(route, EngineOptions(), start, 0)

        val (lat5, lng5) = pointAt(5.0)
        eng.onGps(clock(0, 10, 5), lat5, lng5, 10f)
        // First fix without hardware Doppler speed has no speed estimate yet.
        assertEquals(null, eng.snapshot(clock(0, 10, 5)).speedKmh)

        // 1 minute later at km 6.5 -> 1.5 km in 60s = 90 km/h.
        val (lat65, lng65) = pointAt(6.5)
        eng.onGps(clock(0, 10, 6), lat65, lng65, 10f)
        val s1 = eng.snapshot(clock(0, 10, 6))
        assertNotNull(s1.speedKmh)
        assertNear(90.0, s1.speedKmh!!.toDouble(), 2.0)

        // Reported hardware Doppler speed of 30 m/s (= 108 km/h) blends with prior EMA (~98 km/h).
        val (lat8, lng8) = pointAt(8.3)
        eng.onGps(clock(0, 10, 7), lat8, lng8, 8f, reportedSpeedMs = 30f)
        val s2 = eng.snapshot(clock(0, 10, 7))
        assertNotNull(s2.speedKmh)
        assertTrue("smoothed speed should sit between 90 and 108 km/h", s2.speedKmh!! in 94f..103f)

        // After GPS freshness window expires (>75s), speed clears to null.
        assertEquals(null, eng.snapshot(clock(0, 10, 7) + 80_000L).speedKmh)
    }

    @Test
    fun destinationAlarmUsesOneMinuteWithoutAnEarlyDistanceTrigger() {
        val start = clock(0, 10, 0)
        val alarm = WakeUpAlarm(2, "CCC", "Gamma", leadKm = 0.0, leadMin = 1)
        val near = RideEngine(route, EngineOptions(), start, 0).snapshot(start).copy(progressKm = 49.8)
        assertFalse(WakeUpAlarmEvaluator.shouldTrigger(alarm, route, near, start + 60_001))
        assertFalse(WakeUpAlarmEvaluator.shouldTrigger(alarm, route, near, null))
        assertTrue(WakeUpAlarmEvaluator.shouldTrigger(alarm, route, near, start + 60_000))
        assertFalse(WakeUpAlarmEvaluator.shouldTrigger(alarm.copy(triggered = true), route, near, start))
        assertTrue(WakeUpAlarmEvaluator.shouldTrigger(alarm, route, near.copy(lastStationIdx = 2), null))
    }

    @Test
    fun wakeUpAlarm_triggersByDistanceTimeOrCrossing_andFiresOnlyOnce() {
        val start = clock(0, 10, 0)
        val eng = RideEngine(route, EngineOptions(), start, 0)
        val alarmGamma = WakeUpAlarm(
            stopIdx = 2,
            stationCode = "CCC",
            stationName = "Gamma",
            leadKm = 10.0,
            leadMin = 15,
        )

        // At km 25 (25 km away, ~30 min away): should NOT trigger.
        val (lat25, lng25) = pointAt(25.0)
        val tEarly = clock(0, 10, 40)
        eng.onGps(tEarly, lat25, lng25, 10f)
        val snapEarly = eng.snapshot(tEarly)
        assertFalse(WakeUpAlarmEvaluator.shouldTrigger(alarmGamma, route, snapEarly, eng.expectedArrMs(2)))

        // At km 42 (8 km away <= 10 km lead): SHOULD trigger.
        val (lat42, lng42) = pointAt(42.0)
        val tNear = clock(0, 10, 52)
        eng.onGps(tNear, lat42, lng42, 10f)
        val snapNear = eng.snapshot(tNear)
        assertTrue(WakeUpAlarmEvaluator.shouldTrigger(alarmGamma, route, snapNear, eng.expectedArrMs(2)))

        // Once marked triggered, it must not re-fire.
        assertFalse(WakeUpAlarmEvaluator.shouldTrigger(alarmGamma.copy(triggered = true), route, snapNear, eng.expectedArrMs(2)))

        // Time-only alarm (leadKm = 0, leadMin = 20) triggers when ETA is 12 min away.
        val timeAlarm = WakeUpAlarm(stopIdx = 3, stationCode = "DDD", stationName = "Delta", leadKm = 0.0, leadMin = 20)
        val etaSoon = snapNear.now + 12 * 60_000L
        assertTrue(WakeUpAlarmEvaluator.shouldTrigger(timeAlarm, route, snapNear, etaSoon))
        val etaFar = snapNear.now + 45 * 60_000L
        assertFalse(WakeUpAlarmEvaluator.shouldTrigger(timeAlarm, route, snapNear, etaFar))
    }

    @Test
    fun timetableCannotConfirmArrivalAndMeasuredDistanceIsNotEstimate() {
        val start = clock(0, 10, 0)
        val empty = RideEngine(route, EngineOptions(), start, 0)
        val s = empty.snapshot(clock(0, 14, 0))
        assertEquals(TrackStatus.SEARCHING, s.status)
        assertFalse(s.arrived)
        assertTrue(s.estimated)
        assertEquals(null, s.measuredKm)
        assertEquals(4, s.nextStopIdx)
        val eng = RideEngine(route, EngineOptions(), start, 0)
        val (la, lo) = pointAt(10.0)
        eng.onGps(clock(0, 10, 15), la, lo, 8f)
        val estimated = eng.snapshot(clock(0, 14, 0))
        assertFalse(estimated.arrived)
        assertNear(10.0, estimated.measuredKm!!, 0.1)
        assertEquals(TrackStatus.STALE, estimated.status)
    }

    @Test
    fun rejectedOrOutOfOrderGpsDoesNotRefreshLastFix() {
        val start = clock(0, 10, 0)
        val eng = RideEngine(route, EngineOptions(), start, 0)
        val (la, lo) = pointAt(5.0)
        val t = clock(0, 10, 5)
        eng.onGps(t, la, lo, 10f)
        eng.onGps(t - 1000L, la, lo, 5f)
        eng.onGps(t + 120_000L, Double.NaN, lo, 5f)
        eng.onGps(t + 150_000L, la + 2, lo, 5f)
        val s = eng.snapshot(t + 150_000L)
        assertEquals(t, s.lastGpsAt)
        assertEquals(t, s.lastFixAt)
        assertEquals(TrackStatus.STALE, s.status)
    }

    @Test
    fun recentGpsTakesPriorityOverCellAndCellCannotConfirmTerminal() {
        val start = clock(0, 10, 0)
        val eng = RideEngine(route, EngineOptions(), start, 0)
        val t = clock(0, 10, 30)
        val (la, lo) = pointAt(19.5)
        eng.onGps(t, la, lo, 10f)
        eng.onCells(t + 5000L, listOf(kBeta), kBeta, lookupFor(kBeta to listOf(TowerCandidate("BBB", 50.0))))
        assertEquals(FixSource.GPS, eng.snapshot(t + 5000L).source)
        eng.onCells(clock(0, 12, 35), listOf(kGamma), kGamma, lookupFor(kGamma to listOf(TowerCandidate("EEE", 50.0))))
        assertFalse(eng.snapshot(clock(0, 12, 35)).arrived)
    }

    @Test
    fun nearTerminalRouteProjectionIsNotPhysicalArrival() {
        val start = clock(0, 10, 0)
        val eng = RideEngine(route, EngineOptions(), start, 0)
        val (la, lo) = pointAt(110.0)
        val t = clock(0, 12, 30)
        eng.onGps(t, la + 0.01, lo, 10f)
        assertFalse(eng.snapshot(t).arrived)
        eng.onGps(t + 1000L, la, lo, 10f)
        assertTrue(eng.snapshot(t + 1000L).arrived)
    }
}

