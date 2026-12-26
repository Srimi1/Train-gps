package com.railtrace.app.tracking

import com.railtrace.app.BuildConfig
import com.railtrace.app.engine.FixSource
import com.railtrace.app.engine.RideSnapshot
import com.railtrace.app.journey.JourneyKey
import com.railtrace.app.journey.JourneyPath
import com.railtrace.app.journey.RailNetwork
import com.railtrace.app.sync.BackendClient
import com.railtrace.app.sync.TransportPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.UUID
import kotlin.math.round

data class SharingStatus(val active: Boolean = false, val message: String = "")

/** A consent is scoped to a single active ride and kept only in memory. */
object CommunitySharing {
    private const val BATCH_INTERVAL_MS = 30_000L
    private val endpoint = TransportPolicy.normalizeBackend(BuildConfig.COMMUNITY_URL, BuildConfig.DEBUG).orEmpty()
    private val client = BackendClient(endpoint)
    val available: Boolean get() = endpoint.isNotEmpty()
    private val _status = MutableStateFlow(SharingStatus())
    val status = _status.asStateFlow()

    private data class Session(
        val rideId: Long,
        val code: String,
        val rideToken: String,
        val trip: JourneyKey,
        val path: JourneyPath,
        val catalog: String,
    )

    private var session: Session? = null
    private var pending = ArrayDeque<BackendClient.CommunitySample>(4)
    private var lastSampleAt = 0L
    private var nextSendAt = 0L
    private var job: Job? = null

    /** These methods are called on the tracking controller's main coroutine scope. */
    fun start(ride: ActiveRide, date: LocalDate, invite: String): Boolean {
        if (!available || session != null || !TransportPolicy.validVersion(ride.catalogVersion)) return false
        val code = invite.trim().takeIf { value ->
            runCatching { UUID.fromString(value).toString().equals(value, ignoreCase = true) }.getOrDefault(false)
        } ?: return false
        val path = JourneyPath.from(ride.route.stops) ?: return false
        val key = JourneyKey(RailNetwork.IndianRailways, ride.trainNo, date)
        session = Session(ride.rideId, code, UUID.randomUUID().toString(), key, path, ride.catalogVersion)
        lastSampleAt = 0L
        nextSendAt = 0L
        pending.clear()
        _status.value = SharingStatus(true, "Waiting for an accurate onboard GPS fix")
        return true
    }

    fun sample(scope: CoroutineScope, ride: ActiveRide, snap: RideSnapshot, lat: Double, lng: Double, at: Long) {
        val sharing = session ?: return
        val accuracy = snap.lastGpsAccuracy?.toDouble() ?: return
        if (sharing.rideId != ride.rideId || snap.lastGpsAt != at || snap.source != FixSource.GPS ||
            snap.estimated || accuracy !in 1.0..60.0 || at - lastSampleAt < 10_000L) return
        val point = sharing.path.pointAt(snap.progressKm) ?: return
        val errorMeters = com.railtrace.app.data.RailRepository.haversineKm(lat, lng, point.lat, point.lng) * 1000
        if (errorMeters > maxOf(140.0, 3 * accuracy)) return
        lastSampleAt = at
        if (pending.size == 4) pending.removeFirst()
        pending.add(BackendClient.CommunitySample(at, round(snap.progressKm * 100.0) / 100.0, accuracy))
        if (at < nextSendAt || job?.isActive == true || pending.size < 2) return
        val batch = pending.filter { at - it.atMs <= 60_000L }
        pending.clear()
        nextSendAt = at + BATCH_INTERVAL_MS
        job = scope.launch {
            val result = withContext(Dispatchers.IO) {
                client.shareCommunity(sharing.code, sharing.rideToken, sharing.trip.id, sharing.catalog, batch)
            }
            if (session !== sharing) return@launch
            when (result) {
                "ok" -> _status.value = SharingStatus(true, "Sharing train progress")
                "not_enrolled" -> stop(scope, "Check the invite, journey date, and pilot hours.")
                "disabled", "limit" -> stop(scope, "Community sharing is paused")
                else -> {
                    nextSendAt = at + 60_000L
                    _status.value = SharingStatus(true, "Waiting to reconnect")
                }
            }
        }
    }

    fun stop(scope: CoroutineScope, message: String = "") {
        val sharing = session ?: return
        session = null
        pending.clear()
        job?.cancel()
        job = null
        _status.value = SharingStatus(false, message)
        scope.launch(Dispatchers.IO) { client.stopCommunity(sharing.code, sharing.rideToken) }
    }
}
