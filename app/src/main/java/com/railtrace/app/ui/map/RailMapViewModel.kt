package com.railtrace.app.ui.map

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.railtrace.app.BuildConfig
import com.railtrace.app.data.RailRepository
import com.railtrace.app.data.TrainSummary
import com.railtrace.app.engine.TrainRoute
import com.railtrace.app.engine.RouteStop
import com.railtrace.app.journey.PlatformUpdate
import com.railtrace.app.journey.JourneyKey
import com.railtrace.app.journey.JourneyPath
import com.railtrace.app.journey.Journeys
import com.railtrace.app.journey.PublicPosition
import com.railtrace.app.journey.RailNetwork
import com.railtrace.app.journey.ScheduledJourney
import com.railtrace.app.journey.TicketJourney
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

internal data class FleetState(
    val loading: Boolean = true,
    val catalogVersion: String = "",
    val platforms: List<PlatformUpdate> = emptyList(),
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

internal data class FollowJourney(val journey: ScheduledJourney, val route: TrainRoute, val path: JourneyPath?,
    val boardingCode: String? = null, val destinationCode: String? = null, val boardDate: LocalDate? = null,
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
        _fleet.value = FleetState(catalogVersion = _fleet.value.catalogVersion)
        start()
    }
    private val _fleet = MutableStateFlow(FleetState())
    val fleet = _fleet.asStateFlow()
    private var job: Job? = null

    fun start() {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            try {
                var lastCatalogCheck = 0L
                var nextPollAt = 0L
                while (isActive) {
                    val now = System.currentTimeMillis()
                    if (now - lastCatalogCheck >= 60_000L) {
                        val version = withContext(Dispatchers.IO) { repo.meta()["db_version"].orEmpty() }
                        if (version != _fleet.value.catalogVersion) {
                            _fleet.value = FleetState(catalogVersion = version)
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
                        _fleet.value = state.copy(
                            reports = reports,
                            lastKnown = previous + fresh,
                            feedStatus = feed.status,
                            platforms = if (feed.status == "ok") feed.platforms else emptyList(),
                        )
                        nextPollAt = now + when (feed.status) {
                            "ok" -> if (privatePilot) 10_000L else 30_000L
                            "limit", "disabled" -> 300_000L
                            else -> 60_000L
                        }
                    }
                    _fleet.value = _fleet.value.copy(loading = false, error = false)
                    delay(10_000L)
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _fleet.value = _fleet.value.copy(loading = false, error = true)
            }
        }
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
        val boardCode = ticket?.boardingCode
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

internal fun FleetState.platformFor(journey: ScheduledJourney, stop: RouteStop, now: Long): String? =
    platforms.firstOrNull { it.appliesTo(journey, stop, now) }?.number
