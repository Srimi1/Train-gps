package com.railtrace.app.journey

import com.railtrace.app.data.TrainSummary
import com.railtrace.app.engine.RouteStop
import com.railtrace.app.engine.TrainRoute
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class JourneyTrackingTest {
    private val saturday = LocalDate.of(2026, 12, 26)
    private val service = TrainSummary(
        "15126", "Patna Kashi", "JShtb", "PNBE", "Patna Jn", "BNRS", "Banaras",
        30.0, 90, 23 * 60 + 30, 60, 3, runDaysMask = 32,
    )
    private val trip = ScheduledJourney(JourneyKey(RailNetwork.IndianRailways, service.trainNo, saturday), service)
    private val nodes = listOf(
        RouteStop(0, "PNBE", "Patna Jn", 1, null, 0, 0.0, 25.6, 85.14),
        RouteStop(1, "PASS", "Passing point", null, null, null, 9.0, 25.62, 85.05),
        RouteStop(2, "DNR", "Danapur", 2, 45, 50, 15.0, 25.65, 85.03),
        RouteStop(3, "BNRS", "Banaras", 2, 90, null, 30.0, 25.57, 84.96),
    )
    private val path = JourneyPath.from(nodes)!!
    private val catalog = "2026.12.4"

    @Test fun operatingDayIsOriginDayEvenAfterMidnight() {
        val time = trip.startMs + 48 * 60_000L
        assertEquals(listOf(trip), Journeys.active(listOf(service), time))
        assertTrue(Journeys.active(listOf(service), time + 86_400_000L).isEmpty())
        assertTrue(Journeys.active(listOf(service.copy(runDaysMask = null)), time).isEmpty())
        assertTrue(Journeys.active(listOf(service), trip.endMs).isEmpty())
    }

    @Test fun ticketIdentifiesTheOvernightOriginTrip() {
        val text = "PNR: 1234567890\nTrain No./Name: 15126 / Patna Kashi\nDate of Journey: 27-Dec-2026\n" +
            "Boarding At: Danapur (DNR)\nPassenger: Example"
        val ticket = TicketSearch.parse(text)!!
        val railRoute = TrainRoute(service.trainNo, service.name, service.type, nodes, 30.0, service.depClock, 90)
        assertEquals("15126", ticket.trainNo)
        assertEquals("DNR", ticket.boardingCode)
        assertEquals(listOf(trip), Journeys.fromBoardingDate(service, railRoute, ticket.date, ticket.boardingCode))
        assertNull(TicketSearch.parse("PNR: 1512612345 DOJ: 27-12-2026"))
        assertNull(TicketSearch.parse(text.replace("27-Dec-2026", "31-Feb-2026")))
        assertEquals(saturday, TicketSearch.parseDate("२६-१२-२०२६"))
    }

    @Test fun estimateFollowsIntermediateGeometryAndWaitsAtStation() {
        val progress = path.estimate(trip, trip.startMs + 27 * 60_000L)!!
        assertEquals(9.0, progress.km, 0.001)
        assertEquals(85.05, path.pointAt(progress.km)!!.lng, 0.001)
        val dwell = path.estimate(trip, trip.startMs + 48 * 60_000L)!!
        assertEquals(TrainMotion.ESTIMATED_STOP, dwell.motion)
        assertEquals("DNR", dwell.stopCode)
        assertNull(path.estimate(trip, trip.startMs - 1))
    }

    @Test fun expiryAndVersionMismatchRemoveLiveLabel() {
        val now = trip.startMs + 44 * 60_000L
        val update = PublicPosition(trip.key.id, catalog, 14.5, PositionSource.COMMUNITY, now, now + 90_000, TrainMotion.MOVING)
        assertEquals(PositionSource.COMMUNITY, locateJourney(trip, path, update, catalog, now).source)
        assertEquals(PositionSource.ESTIMATED, locateJourney(trip, path, update, catalog, now + 90_000).source)
        assertEquals(PositionSource.ESTIMATED, locateJourney(trip, path, update, "2026.12.5", now).source)
    }

    @Test fun platformsRequireAFreshMatchingStationCall() {
        val now = trip.startMs + 46 * 60_000L
        val platform = PlatformUpdate(trip.key.id, "DNR", 2, "4A", now, now + 90_000)
        assertTrue(platform.appliesTo(trip, nodes[2], now))
        assertFalse(platform.appliesTo(trip, nodes[2], now + 90_000))
        assertFalse(platform.appliesTo(trip, nodes[2].copy(seq = 4), now))
        assertFalse(platform.copy(tripId = "another").appliesTo(trip, nodes[2], now))
        assertFalse(platform.copy(stationCode = "PASS", stopSeq = 1).appliesTo(trip, nodes[1], now))
        assertFalse(platform.copy(number = "null").appliesTo(trip, nodes[2], now))
    }

    @Test fun officialHoldingAndTimetableStopUseDifferentStates() {
        val now = trip.startMs + 46 * 60_000L
        val hold = PublicPosition(trip.key.id, catalog, 12.1, PositionSource.RAILWAY, now, now + 90_000, TrainMotion.HOLDING)
        assertEquals(TrainMotion.HOLDING, locateJourney(trip, path, hold, catalog, now).motion)
        assertEquals(TrainMotion.ESTIMATED_STOP, locateJourney(trip, path, null, catalog, now).motion)
        val cancelled = hold.copy(km = null, correction = true, motion = TrainMotion.CANCELLED)
        val stopped = locateJourney(trip, path, cancelled, catalog, now)
        assertEquals(TrainMotion.CANCELLED, stopped.motion)
        assertNull(stopped.point)
    }
}
