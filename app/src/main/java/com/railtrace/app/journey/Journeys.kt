package com.railtrace.app.journey

import com.railtrace.app.data.TrainSummary
import com.railtrace.app.engine.RouteStop
import com.railtrace.app.engine.TrainRoute
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.cos

/** All timetable offsets are measured from the service's departure at its origin. */
data class RailNetwork(val country: String, val operator: String, val zone: ZoneId) {
    companion object {
        val IndianRailways = RailNetwork("IN", "IR", ZoneId.of("Asia/Kolkata"))
    }
}

data class JourneyKey(val network: RailNetwork, val trainNo: String, val originDate: LocalDate) {
    val id: String get() = "${network.country}:${network.operator}:$trainNo:$originDate"
}

data class ScheduledJourney(val key: JourneyKey, val service: TrainSummary) {
    val startMs: Long = key.originDate.atStartOfDay(key.network.zone)
        .plusMinutes(service.depClock.toLong()).toInstant().toEpochMilli()
    val endMs: Long = startMs + service.durationMin * 60_000L
}

object Journeys {
    private const val DAY_MINUTES = 1440

    // Unknown operating days stay searchable. They are excluded from the moving timetable layer.
    fun operates(service: TrainSummary, date: LocalDate): Boolean {
        val mask = service.runDaysMask ?: return false
        return mask and (1 shl (date.dayOfWeek.value - 1)) != 0
    }

    fun active(
        services: List<TrainSummary>,
        atMs: Long,
        network: RailNetwork = RailNetwork.IndianRailways,
    ): List<ScheduledJourney> {
        val today = Instant.ofEpochMilli(atMs).atZone(network.zone).toLocalDate()
        return buildList {
            for (service in services) {
                if (service.depClock !in 0 until DAY_MINUTES || service.durationMin !in 1..10_080) continue
                val lookback = (service.depClock + service.durationMin) / DAY_MINUTES
                for (days in 0..lookback) {
                    val date = today.minusDays(days.toLong())
                    if (!operates(service, date)) continue
                    val trip = ScheduledJourney(JourneyKey(network, service.trainNo, date), service)
                    if (atMs in trip.startMs until trip.endMs) add(trip)
                }
            }
        }
    }

    fun fromBoardingDate(
        service: TrainSummary,
        route: TrainRoute,
        boardingDate: LocalDate,
        boardingCode: String?,
        network: RailNetwork = RailNetwork.IndianRailways,
    ): List<ScheduledJourney> {
        if (service.depClock !in 0 until DAY_MINUTES || service.durationMin !in 1..10_080) return emptyList()
        val candidates = route.stops.filter { it.schedDep != null }
        val boardingStops = if (boardingCode.isNullOrBlank()) candidates
            else candidates.filter { it.code.equals(boardingCode, ignoreCase = true) }
        return boardingStops.asSequence()
            .mapNotNull { it.schedDep?.takeIf { offset -> offset in 0..service.durationMin } }
            .map { dateOffset -> boardingDate.minusDays(((service.depClock + dateOffset) / DAY_MINUTES).toLong()) }
            .distinct()
            .filter { service.runDaysMask == null || operates(service, it) }
            .sortedDescending()
            .map { ScheduledJourney(JourneyKey(network, service.trainNo, it), service) }
            .toList()
    }
}

enum class PositionSource(val label: String) {
    ESTIMATED("Estimated"), COMMUNITY("Live · Passenger GPS"), RAILWAY("Live · Railway"),
    SIMULATED("Simulated live · GPS")
}

enum class TrainMotion(val label: String) {
    MOVING("Moving"), STATION_STOP("Station stop"), ESTIMATED_STOP("Estimated stop"),
    HOLDING("Holding"), STOPPED_UNKNOWN("Stopped · reason unknown"),
    CANCELLED("Cancelled"), DIVERTED("Diverted")
}

data class GeoPoint(val lat: Double, val lng: Double)
data class MapPosition(val lat: Double, val lng: Double, val heading: Double)
data class RouteProgress(val km: Double, val motion: TrainMotion, val stopCode: String? = null)

data class PublicPosition(
    val tripId: String,
    val catalogVersion: String,
    val km: Double?,
    val source: PositionSource,
    val observedMs: Long,
    val expiresMs: Long,
    val motion: TrainMotion,
    val correction: Boolean = false,
) {
    fun fresh(atMs: Long): Boolean =
        observedMs in (atMs - 180_000L)..(atMs + 5_000L) &&
            atMs < expiresMs && expiresMs - observedMs in 1..180_000L
}

data class TrainLocation(
    val point: MapPosition?,
    val km: Double?,
    val source: PositionSource?,
    val motion: TrainMotion?,
    val observedMs: Long?,
    val stopCode: String? = null,
)

/** A platform assignment is scoped to one dated station call, including repeat visits. */
data class PlatformUpdate(
    val tripId: String,
    val stationCode: String,
    val stopSeq: Int,
    val number: String,
    val observedMs: Long,
    val expiresMs: Long,
) {
    fun appliesTo(journey: ScheduledJourney, stop: RouteStop, now: Long): Boolean =
        stop.hasTime && tripId == journey.key.id && stationCode == stop.code && stopSeq == stop.seq &&
            number.matches(platformPattern) && observedMs in (now - 180_000L)..(now + 5_000L) &&
            now < expiresMs && expiresMs - observedMs in 1..180_000L

    private companion object {
        val platformPattern = Regex("[A-Z0-9]{1,6}")
    }
}

class JourneyPath private constructor(
    private val distances: DoubleArray,
    private val latitudes: DoubleArray,
    private val longitudes: DoubleArray,
    private val stops: List<RouteStop>,
) {
    val points: List<GeoPoint> get() = distances.indices.map { GeoPoint(latitudes[it], longitudes[it]) }
    val totalKm: Double get() = distances.last()
    val firstKm: Double get() = distances.first()

    fun pointAt(km: Double): MapPosition? {
        if (!km.isFinite() || km !in (distances.first() - 0.001)..(distances.last() + 0.001)) return null
        val search = distances.binarySearch(km)
        val right = (if (search >= 0) search + 1 else -search - 1).coerceIn(1, distances.lastIndex)
        val left = right - 1
        val fraction = ((km - distances[left]) / (distances[right] - distances[left])).coerceIn(0.0, 1.0)
        val latitude = latitudes[left] + (latitudes[right] - latitudes[left]) * fraction
        val deltaLongitude = longitudes[right] - longitudes[left]
        val longitude = longitudes[left] + deltaLongitude * fraction
        val heading = Math.toDegrees(kotlin.math.atan2(
            deltaLongitude * cos(Math.toRadians(latitude)), latitudes[right] - latitudes[left],
        ))
        return MapPosition(latitude, longitude, heading)
    }

    fun estimate(journey: ScheduledJourney, atMs: Long): RouteProgress? {
        val elapsed = (atMs - journey.startMs) / 60_000.0
        if (elapsed !in 0.0..journey.service.durationMin.toDouble() || stops.size < 2) return null
        var low = 0
        var high = stops.size
        while (low < high) {
            val middle = (low + high) / 2
            if (stops[middle].schedArr!!.toDouble() <= elapsed) low = middle + 1 else high = middle
        }
        val stop = stops.getOrNull(low - 1) ?: return null
        val departure = stop.schedDep!!.toDouble()
        if (elapsed <= departure) return RouteProgress(stop.distanceKm, TrainMotion.ESTIMATED_STOP, stop.code)
        val next = stops.getOrNull(low) ?: return null
        val travel = next.schedArr!!.toDouble() - departure
        val travelKm = next.distanceKm - stop.distanceKm
        if (travel <= 0.0 || travelKm <= 0.0 || travelKm * 60.0 / travel > 250.0) return null
        return RouteProgress(stop.distanceKm + travelKm * ((elapsed - departure) / travel), TrainMotion.MOVING)
    }

    fun closestTimedStop(km: Double, maxKm: Double): RouteStop? =
        stops.minByOrNull { abs(it.distanceKm - km) }?.takeIf { abs(it.distanceKm - km) <= maxKm }

    companion object {
        fun from(nodes: List<RouteStop>): JourneyPath? {
            val geographic = ArrayList<RouteStop>(nodes.size)
            var lastDistance = -1.0
            for (node in nodes) {
                val lat = node.lat ?: continue
                val lng = node.lng ?: continue
                if (lat !in -90.0..90.0 || lng !in -180.0..180.0 ||
                    !node.distanceKm.isFinite() || node.distanceKm <= lastDistance) continue
                geographic += node
                lastDistance = node.distanceKm
            }
            if (geographic.size < 2) return null
            val scheduled = ArrayList<RouteStop>()
            var previous: RouteStop? = null
            for (node in nodes) {
                val arrival = node.schedArr ?: continue
                val departure = node.schedDep ?: continue
                if (arrival < 0 || departure < arrival || !node.distanceKm.isFinite() ||
                    node.distanceKm < 0.0 || previous?.let {
                        arrival < it.schedDep!! || node.distanceKm < it.distanceKm
                    } == true) return null
                scheduled += node
                previous = node
            }
            return JourneyPath(
                DoubleArray(geographic.size) { geographic[it].distanceKm },
                DoubleArray(geographic.size) { geographic[it].lat!! },
                DoubleArray(geographic.size) { geographic[it].lng!! },
                scheduled,
            )
        }
    }
}

fun locateJourney(
    journey: ScheduledJourney,
    path: JourneyPath?,
    report: PublicPosition?,
    catalogVersion: String,
    atMs: Long,
): TrainLocation {
    val latest = report?.takeIf { it.tripId == journey.key.id && it.catalogVersion == catalogVersion }
    if (latest?.source == PositionSource.RAILWAY && latest.correction && latest.fresh(atMs)) {
        return TrainLocation(null, null, null, latest.motion, latest.observedMs)
    }
    if (latest != null && latest.fresh(atMs) && latest.km != null && path != null) {
        val point = path.pointAt(latest.km)
        if (point != null) {
            val stop = if (latest.motion == TrainMotion.STATION_STOP) {
                path.closestTimedStop(latest.km, 1.0)
            } else null
            return TrainLocation(point, latest.km, latest.source, latest.motion, latest.observedMs, stop?.code)
        }
    }
    if (path == null || latest?.correction == true) {
        return TrainLocation(null, null, null, latest?.motion, latest?.observedMs)
    }
    val estimate = path.estimate(journey, atMs)
    val point = estimate?.let { path.pointAt(it.km) }
    if (point == null) return TrainLocation(null, null, null, null, latest?.observedMs)
    return TrainLocation(point, estimate.km, PositionSource.ESTIMATED, estimate.motion, latest?.observedMs, estimate.stopCode)
}
