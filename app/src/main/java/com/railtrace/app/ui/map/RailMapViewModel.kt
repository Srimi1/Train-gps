package com.railtrace.app.ui.map

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.railtrace.app.BuildConfig
import com.railtrace.app.data.RailRepository
import com.railtrace.app.data.TrainSummary
import com.railtrace.app.engine.TrainRoute
import com.railtrace.app.journey.GeoPoint
import com.railtrace.app.journey.JourneyKey
import com.railtrace.app.journey.JourneyPath
import com.railtrace.app.journey.Journeys
import com.railtrace.app.journey.PublicPosition
import com.railtrace.app.journey.RailNetwork
import com.railtrace.app.journey.ScheduledJourney
import com.railtrace.app.journey.TicketJourney
import com.railtrace.app.journey.locateJourney
import com.railtrace.app.sync.BackendClient
import com.railtrace.app.sync.TransportPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate

internal data class RailSegment(val a: GeoPoint, val b: GeoPoint)

internal data class FleetState(
    val loading: Boolean = true,
    val land: List<FloatArray> = emptyList(),
    val catalogVersion: String = "",
    val journeys: List<ScheduledJourney> = emptyList(),
    val paths: Map<String, JourneyPath> = emptyMap(),
    val network: List<RailSegment> = emptyList(),
    val reports: Map<String, PublicPosition> = emptyMap(),
    val lastKnown: Map<String, PublicPosition> = emptyMap(),
    val feedStatus: String = "disabled",
    val error: Boolean = false,
)

internal data class FindResult(
    val service: TrainSummary,
    val route: TrainRoute,
    val choices: List<ScheduledJourney>,
)

internal data class FollowJourney(val journey: ScheduledJourney, val route: TrainRoute, val path: JourneyPath?)

internal data class FleetFrame(
    val startMs: Long = 0L,
    val trains: List<MapTrain> = emptyList(),
    val unavailable: Int = 0,
    val live: Int = 0,
    val simulated: Int = 0,
)

internal class RailMapViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = RailRepository(app)
    private val endpoint = TransportPolicy.normalizeBackend(BuildConfig.COMMUNITY_URL, BuildConfig.DEBUG).orEmpty()
    private val client = BackendClient(endpoint)
    val privatePilot: Boolean get() = client.privatePilot
    private var viewerCode: String? = null

    fun setViewerCode(code: String?) {
        if (viewerCode == code) return
        viewerCode = code
        stop()
        _fleet.value = _fleet.value.copy(reports = emptyMap(), lastKnown = emptyMap(), feedStatus = "disabled")
        start()
    }
    private var services = emptyList<TrainSummary>()
    private val _fleet = MutableStateFlow(FleetState())
    val fleet = _fleet.asStateFlow()
    private var job: Job? = null

    fun start() {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            try {
                val land = if (_fleet.value.land.isEmpty()) {
                    withContext(Dispatchers.IO) { loadWorldLand(getApplication()) }
                } else _fleet.value.land
                _fleet.value = _fleet.value.copy(land = land)
                var lastCatalogCheck = 0L
                var nextPollAt = 0L
                while (isActive) {
                    val now = System.currentTimeMillis()
                    val reload = now - lastCatalogCheck >= 60_000L || services.isEmpty()
                    val current = _fleet.value
                    if (reload) {
                        val (version, catalog) = withContext(Dispatchers.IO) {
                            val version = repo.meta()["db_version"].orEmpty()
                            version to if (version == current.catalogVersion && services.isNotEmpty()) services
                            else repo.scheduledServices()
                        }
                        services = catalog
                        if (version != current.catalogVersion) {
                            _fleet.value = FleetState(land = land, catalogVersion = version)
                            nextPollAt = 0L
                        }
                        lastCatalogCheck = now
                    }
                    if (endpoint.isNotBlank() && now >= nextPollAt) {
                        val version = _fleet.value.catalogVersion
                        val feed = withContext(Dispatchers.IO) { client.communityPositions(version, viewerCode) }
                        val state = _fleet.value
                        val fresh = feed.positions.filter { it.fresh(now) }.associateBy { it.tripId }
                        val previous = state.lastKnown.filterValues { now - it.observedMs < 6 * 3_600_000L }
                        val reports = when (feed.status) {
                            "ok" -> fresh
                            "limit", "disabled", "viewer_required", "not_enrolled" -> emptyMap()
                            else -> state.reports.filterValues { it.fresh(now) }
                        }
                        _fleet.value = state.copy(reports = reports, lastKnown = previous + fresh, feedStatus = feed.status)
                        nextPollAt = now + when (feed.status) {
                            "ok" -> if (privatePilot) 10_000L else 30_000L
                            "limit", "disabled" -> 300_000L
                            else -> 60_000L
                        }
                    }
                    val state = _fleet.value
                    val active = withContext(Dispatchers.Default) {
                        val fromSchedule = Journeys.active(services, now)
                        val ids = fromSchedule.map { it.key.id }.toHashSet()
                        val byNumber = services.associateBy { it.trainNo }
                        fromSchedule + state.reports.values.mapNotNull { position ->
                            if (position.tripId in ids || !position.fresh(now) || position.correction) return@mapNotNull null
                            val parts = position.tripId.split(':')
                            if (parts.size != 4 || parts[0] != "IN" || parts[1] != "IR") return@mapNotNull null
                            val service = byNumber[parts[2]] ?: return@mapNotNull null
                            val date = runCatching { LocalDate.parse(parts[3]) }.getOrNull() ?: return@mapNotNull null
                            ScheduledJourney(JourneyKey(RailNetwork.IndianRailways, service.trainNo, date), service)
                        }
                    }
                    val needed = active.map { it.service.trainNo }.distinct()
                    val missing = needed.filterNot(state.paths::containsKey)
                    val paths = if (missing.isNotEmpty()) withContext(Dispatchers.IO) {
                        state.paths.filterKeys(needed.toHashSet()::contains) + repo.journeyPaths(missing)
                    } else state.paths
                    val rails = if (paths !== state.paths) withContext(Dispatchers.Default) { network(paths.values) }
                        else state.network
                    _fleet.value = state.copy(loading = false, journeys = active, paths = paths, network = rails, error = false)
                    // A running service list can change at a timetable minute boundary.
                    delay(10_000L)
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _fleet.value = _fleet.value.copy(loading = false, error = true)
            }
        }
    }

    private fun network(paths: Collection<JourneyPath>): List<RailSegment> {
        val links = LinkedHashSet<RailSegment>()
        for (path in paths) {
            val points = path.points
            for (i in 1 until points.size) {
                val a = points[i - 1]
                val b = points[i]
                if (kotlin.math.abs(a.lat - b.lat) > .95 || kotlin.math.abs(a.lng - b.lng) > 1.15) continue
                links.add(if (a.lat < b.lat || (a.lat == b.lat && a.lng <= b.lng)) RailSegment(a, b) else RailSegment(b, a))
            }
        }
        return links.toList()
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    suspend fun find(number: String, journeyDate: LocalDate?, ticket: TicketJourney?): FindResult? = withContext(Dispatchers.IO) {
        val (service, route) = repo.trainDetail(number) ?: return@withContext null
        val network = RailNetwork.IndianRailways
        val now = System.currentTimeMillis()
        val today = Instant.ofEpochMilli(now).atZone(network.zone).toLocalDate()
        val active = Journeys.active(listOf(service), now, network)
        val boardCode = when (ticket?.boardingCode) {
            "MUV", "BSBS" -> "BNRS"
            "MGS" -> "DDU"
            "ALD" -> "PRYJ"
            "ALY" -> "PRRB"
            else -> ticket?.boardingCode
        }
        val choices = when {
            ticket != null -> Journeys.fromBoardingDate(service, route, ticket.date, boardCode, network)
            journeyDate != null -> {
                if (service.runDaysMask != null && !Journeys.operates(service, journeyDate)) emptyList()
                else listOf(ScheduledJourney(JourneyKey(network, number, journeyDate), service))
            }
            active.isNotEmpty() -> active
            else -> (0L..7L).asSequence().map(today::plusDays)
                .filter { service.runDaysMask == null || Journeys.operates(service, it) }
                .map { ScheduledJourney(JourneyKey(network, number, it), service) }
                .firstOrNull { it.endMs > now }?.let(::listOf).orEmpty()
        }
        FindResult(service, route, choices)
    }

    suspend fun follow(journey: ScheduledJourney, loaded: TrainRoute? = null): FollowJourney? = withContext(Dispatchers.IO) {
        val route = loaded ?: repo.trainDetail(journey.service.trainNo)?.second ?: return@withContext null
        FollowJourney(journey, route, JourneyPath.from(route.stops))
    }
}

internal fun FleetState.currentReport(id: String): PublicPosition? =
    reports[id] ?: lastKnown[id]?.let { old ->
        // Preserve the previous update timestamp. An omitted community position can no longer be Live.
        old.copy(expiresMs = old.observedMs)
    }

internal fun FleetState.frame(now: Long, advance: Boolean): FleetFrame {
    var live = 0
    var simulated = 0
    var unavailable = 0
    val markers = buildList(journeys.size) {
        for (journey in journeys) {
            val path = paths[journey.service.trainNo]
            val report = currentReport(journey.key.id)
            val location = locateJourney(journey, path, report, catalogVersion, now)
            if (location.point == null) {
                if (location.motion?.name != "CANCELLED" && location.motion?.name != "DIVERTED") unavailable++
            } else {
                when (location.source) {
                    com.railtrace.app.journey.PositionSource.SIMULATED -> simulated++
                    com.railtrace.app.journey.PositionSource.COMMUNITY, com.railtrace.app.journey.PositionSource.RAILWAY -> live++
                    else -> Unit
                }
                val next = if (advance && location.source == com.railtrace.app.journey.PositionSource.ESTIMATED) {
                    locateJourney(journey, path, report, catalogVersion, now + 1_000L).point
                } else null
                add(MapTrain(journey, location, next))
            }
        }
    }
    return FleetFrame(now, markers, unavailable, live, simulated)
}
