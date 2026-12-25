package com.railtrace.app.ui

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.location.LocationManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.railtrace.app.BuildConfig
import com.railtrace.app.data.RailRepository
import com.railtrace.app.data.RideMarkRecord
import com.railtrace.app.data.RideRecord
import com.railtrace.app.data.Settings
import com.railtrace.app.data.StationSummary
import com.railtrace.app.data.ThemeMode
import com.railtrace.app.data.TrainSummary
import com.railtrace.app.data.UserDb
import com.railtrace.app.engine.RideSnapshot
import com.railtrace.app.engine.TrainRoute
import com.railtrace.app.sync.BackendClient
import com.railtrace.app.sync.PackUpdater
import com.railtrace.app.sync.SurveyUploader
import com.railtrace.app.tracking.RideText
import com.railtrace.app.tracking.TrackingController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

data class HomeState(
    val loading: Boolean = true,
    val meta: Map<String, String> = emptyMap(),
    val trains: Int = 0,
    val stations: Int = 0,
    val towers: Int = 0,
    val stops: Int = 0,
    val recent: List<RideRecord> = emptyList(),
    val favorites: List<TrainSummary> = emptyList(),
    val recentSearches: List<String> = emptyList(),
    val surveyQueue: Int = 0,
    val dbVersion: String = "",
    val uploadSummary: String = "",
    val uploadedTotal: Int = 0,
    val backendConfigured: Boolean = false,
    val surveyEnabled: Boolean = false,
    val error: String? = null,
)

data class DetailState(
    val loading: Boolean = true,
    val summary: TrainSummary? = null,
    val route: TrainRoute? = null,
    val error: String? = null,
)

data class RideDetailState(
    val loading: Boolean = true,
    val ride: RideRecord? = null,
    val marks: List<RideMarkRecord> = emptyList(),
    val error: String? = null,
)

data class PackProgressState(
    val running: Boolean = false,
    val percent: Int = 0,
    val stage: String = "",
)

data class BackendHealthState(
    val checked: Boolean = false,
    val ok: Boolean = false,
    val summary: String = "",
    val stats: BackendClient.BackendStats? = null,
)

data class DebugState(
    val loading: Boolean = true,
    val meta: Map<String, String> = emptyMap(),
    val trains: Int = 0,
    val stations: Int = 0,
    val towers: Int = 0,
    val surveyQueue: Int = 0,
    val backendUrl: String = "",
    val usingDefaultBackend: Boolean = true,
    val dbVersion: String = "",
    val uploadSummary: String = "",
    val uploadedTotal: Int = 0,
    val surveyEnabled: Boolean = false,
    val deviceIdShort: String = "",
    val snapshot: RideSnapshot? = null,
    val activeTrain: String? = null,
    val error: String? = null,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx = app.applicationContext
    private val repo = RailRepository(ctx)
    private val userDb = UserDb(ctx)

    private val _themeMode = MutableStateFlow(Settings(ctx).themeMode)
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _keepScreenOn = MutableStateFlow(Settings(ctx).keepScreenOnLive)
    val keepScreenOn: StateFlow<Boolean> = _keepScreenOn.asStateFlow()

    private val _showOnboarding = MutableStateFlow(!Settings(ctx).onboardingDone)
    val showOnboarding: StateFlow<Boolean> = _showOnboarding.asStateFlow()

    private val _favoriteNos = MutableStateFlow<Set<String>>(emptySet())
    val favoriteNos: StateFlow<Set<String>> = _favoriteNos.asStateFlow()

    private val _recentSearches = MutableStateFlow<List<String>>(emptyList())
    val recentSearches: StateFlow<List<String>> = _recentSearches.asStateFlow()

    private val _home = MutableStateFlow(HomeState())
    val home: StateFlow<HomeState> = _home.asStateFlow()

    private val _search = MutableStateFlow<List<TrainSummary>>(emptyList())
    val search: StateFlow<List<TrainSummary>> = _search.asStateFlow()
    private val _searching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = _searching.asStateFlow()

    private val _stationSuggestions = MutableStateFlow<List<StationSummary>>(emptyList())
    val stationSuggestions: StateFlow<List<StationSummary>> = _stationSuggestions.asStateFlow()

    private val _betweenResults = MutableStateFlow<List<TrainSummary>>(emptyList())
    val betweenResults: StateFlow<List<TrainSummary>> = _betweenResults.asStateFlow()
    private val _searchingBetween = MutableStateFlow(false)
    val searchingBetween: StateFlow<Boolean> = _searchingBetween.asStateFlow()

    private val _detail = MutableStateFlow(DetailState())
    val detail: StateFlow<DetailState> = _detail.asStateFlow()

    private val _history = MutableStateFlow<List<RideRecord>>(emptyList())
    val history: StateFlow<List<RideRecord>> = _history.asStateFlow()

    private val _rideDetail = MutableStateFlow(RideDetailState())
    val rideDetail: StateFlow<RideDetailState> = _rideDetail.asStateFlow()

    private val _packProgress = MutableStateFlow(PackProgressState())
    val packProgress: StateFlow<PackProgressState> = _packProgress.asStateFlow()

    private val _backendHealth = MutableStateFlow(BackendHealthState())
    val backendHealth: StateFlow<BackendHealthState> = _backendHealth.asStateFlow()

    private val _debug = MutableStateFlow(DebugState())
    val debug: StateFlow<DebugState> = _debug.asStateFlow()

    private var searchJob: Job? = null
    private var stationJob: Job? = null
    private var betweenJob: Job? = null
    private var detailJob: Job? = null
    private var rideDetailJob: Job? = null

    init {
        refreshHome()
    }

    private fun surveyCount(): Int = try {
        userDb.surveyCount()
    } catch (_: Throwable) {
        0
    }

    // ------------------------------------------------------------------ preferences

    fun setThemeMode(mode: ThemeMode) {
        Settings(ctx).themeMode = mode
        _themeMode.value = mode
    }

    fun setKeepScreenOn(enabled: Boolean) {
        Settings(ctx).keepScreenOnLive = enabled
        _keepScreenOn.value = enabled
    }

    fun dismissOnboarding() {
        Settings(ctx).onboardingDone = true
        _showOnboarding.value = false
    }

    fun reopenOnboarding() {
        _showOnboarding.value = true
    }

    // ------------------------------------------------------------------ favorites & recents

    fun toggleFavorite(trainNo: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                try {
                    userDb.toggleFavorite(trainNo)
                } catch (_: Throwable) {
                }
            }
            refreshHome()
        }
    }

    fun recordSearch(query: String) {
        val clean = query.trim()
        if (clean.length < 2) return
        viewModelScope.launch {
            val recents = withContext(Dispatchers.IO) {
                try {
                    userDb.recordSearch(clean)
                    userDb.recentSearches(8)
                } catch (_: Throwable) {
                    emptyList()
                }
            }
            _recentSearches.value = recents
            _home.value = _home.value.copy(recentSearches = recents)
        }
    }

    fun clearRecentSearches() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                try {
                    userDb.clearRecentSearches()
                } catch (_: Throwable) {
                }
            }
            _recentSearches.value = emptyList()
            _home.value = _home.value.copy(recentSearches = emptyList())
        }
    }

    // ------------------------------------------------------------------ home

    fun refreshHome() {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val meta = repo.meta()
                    val s = Settings(ctx)
                    val favNos = try { userDb.favoriteTrainNos() } catch (_: Throwable) { emptyList() }
                    val favSummaries = try { repo.trainsByNumbers(favNos) } catch (_: Throwable) { emptyList() }
                    val recents = try { userDb.recentSearches(8) } catch (_: Throwable) { emptyList() }
                    val rides = try { userDb.recentRides(6) } catch (_: Throwable) { emptyList() }
                    Triple(
                        favNos.toSet(),
                        recents,
                        HomeState(
                            loading = false,
                            meta = meta,
                            trains = meta["trains"]?.toIntOrNull() ?: repo.trainCount(),
                            stations = meta["stations"]?.toIntOrNull() ?: repo.stationCount(),
                            towers = meta["towers"]?.toIntOrNull() ?: repo.towerCount(),
                            stops = meta["stops"]?.toIntOrNull() ?: 0,
                            recent = rides,
                            favorites = favSummaries,
                            recentSearches = recents,
                            surveyQueue = surveyCount(),
                            dbVersion = PackUpdater.currentVersion(ctx),
                            uploadSummary = s.lastUploadSummary,
                            uploadedTotal = s.uploadedTotal,
                            backendConfigured = s.backendUrl.isNotBlank(),
                            surveyEnabled = s.surveyEnabled,
                        ),
                    )
                } catch (t: Throwable) {
                    Triple(
                        emptySet<String>(),
                        emptyList<String>(),
                        HomeState(loading = false, error = t.message ?: t.javaClass.simpleName),
                    )
                }
            }
            _favoriteNos.value = result.first
            _recentSearches.value = result.second
            _home.value = result.third
        }
    }

    // ------------------------------------------------------------------ search & station-to-station

    fun search(query: String, favoritesOnly: Boolean = false) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _searching.value = true
            val res = withContext(Dispatchers.IO) {
                try {
                    when {
                        favoritesOnly && query.isBlank() -> {
                            val favNos = userDb.favoriteTrainNos()
                            repo.trainsByNumbers(favNos)
                        }
                        query.isBlank() -> repo.browseTrains(60)
                        else -> repo.searchTrains(query, 100)
                    }
                } catch (_: Throwable) {
                    emptyList()
                }
            }
            _search.value = res
            _searching.value = false
        }
    }

    fun searchStations(query: String) {
        stationJob?.cancel()
        stationJob = viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    repo.searchStations(query, 25)
                } catch (_: Throwable) {
                    emptyList()
                }
            }
            _stationSuggestions.value = res
        }
    }

    fun searchBetweenStations(fromCode: String, toCode: String) {
        betweenJob?.cancel()
        if (fromCode.isBlank() || toCode.isBlank() || fromCode.equals(toCode, ignoreCase = true)) {
            _betweenResults.value = emptyList()
            _searchingBetween.value = false
            return
        }
        betweenJob = viewModelScope.launch {
            _searchingBetween.value = true
            val res = withContext(Dispatchers.IO) {
                try {
                    repo.trainsBetweenStations(fromCode, toCode, 120)
                } catch (_: Throwable) {
                    emptyList()
                }
            }
            _betweenResults.value = res
            _searchingBetween.value = false
        }
    }

    // ------------------------------------------------------------------ train detail & nearest GPS stop

    fun loadDetail(trainNo: String) {
        detailJob?.cancel()
        _detail.value = DetailState(loading = true)
        detailJob = viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    repo.trainDetail(trainNo)
                } catch (_: Throwable) {
                    null
                }
            }
            _detail.value = if (res == null) {
                DetailState(loading = false, error = "Train $trainNo was not found in the offline database")
            } else {
                DetailState(loading = false, summary = res.first, route = res.second)
            }
        }
    }

    /**
     * Reads the freshest available GPS/network fix from LocationManager and finds the closest
     * stop along [route]. Returns (stopIdx, distanceKm) or an error message.
     */
    @SuppressLint("MissingPermission")
    fun findNearestStop(route: TrainRoute, onResult: (Int?, Double?, String?) -> Unit) {
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                try {
                    val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
                    val gps = try { lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) } catch (_: Throwable) { null }
                    val net = try { lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) } catch (_: Throwable) { null }
                    val now = android.os.SystemClock.elapsedRealtimeNanos()
                    val best = listOfNotNull(gps, net).filter {
                        it.hasAccuracy() && it.accuracy.isFinite() && it.accuracy in 1f..300f &&
                            it.elapsedRealtimeNanos > 0L && now - it.elapsedRealtimeNanos in 0L..45_000_000_000L
                    }.minByOrNull { it.accuracy }
                    if (best == null) {
                        Triple(null, null, "No recent GPS fix yet. Enable Location or pick your station manually.")
                    } else {
                        val found = RailRepository.findNearestStopIndex(route, best.latitude, best.longitude)
                        if (found == null) {
                            Triple(null, null, "This train's stops lack GPS coordinates.")
                        } else {
                            Triple(found.first, found.second, null)
                        }
                    }
                } catch (_: SecurityException) {
                    Triple(null, null, "Grant Location permission to find your nearest station.")
                } catch (t: Throwable) {
                    Triple(null, null, t.message ?: "Location lookup failed")
                }
            }
            onResult(outcome.first, outcome.second, outcome.third)
        }
    }

    // ------------------------------------------------------------------ history

    fun refreshHistory() {
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) {
                try {
                    userDb.recentRides(100)
                } catch (_: Throwable) {
                    emptyList()
                }
            }
            _history.value = list
        }
    }

    fun loadRideDetail(rideId: Long) {
        rideDetailJob?.cancel()
        _rideDetail.value = RideDetailState(loading = true)
        rideDetailJob = viewModelScope.launch {
            val state = withContext(Dispatchers.IO) {
                try {
                    val ride = userDb.rideById(rideId)
                    if (ride == null) {
                        RideDetailState(loading = false, error = "Ride record not found")
                    } else {
                        val marks = userDb.rideMarks(rideId)
                        RideDetailState(loading = false, ride = ride, marks = marks)
                    }
                } catch (t: Throwable) {
                    RideDetailState(loading = false, error = t.message ?: "Failed to load ride")
                }
            }
            _rideDetail.value = state
        }
    }

    fun deleteRide(rideId: Long, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                try {
                    userDb.deleteRide(rideId)
                } catch (_: Throwable) {
                }
            }
            refreshHistory()
            refreshHome()
            onDone()
        }
    }

    // ------------------------------------------------------------------ tracking & alarms

    fun startRide(trainNo: String, boardStopIdx: Int, onDone: (String?) -> Unit) {
        TrackingController.startRide(ctx, trainNo, boardStopIdx, onDone)
    }

    fun stopRide() {
        TrackingController.stopRide("user")
    }

    fun manualAnchor(stopIdx: Int) {
        TrackingController.manualAnchor(stopIdx)
    }

    fun setWakeUpAlarm(stopIdx: Int, leadKm: Double, leadMin: Int) {
        TrackingController.setWakeUpAlarm(stopIdx, leadKm, leadMin)
    }

    fun clearWakeUpAlarm() {
        TrackingController.clearWakeUpAlarm()
    }

    // ------------------------------------------------------------------ supabase backend & packs

    fun testBackend(onDone: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val s = Settings(ctx)
                val client = BackendClient(s.backendUrl, s.supabaseAnonKey)
                val (ok, msg) = client.health()
                val stats = if (ok) client.stats() else null
                BackendHealthState(checked = true, ok = ok, summary = msg, stats = stats)
            }
            _backendHealth.value = result
            val toast = if (result.ok) {
                val st = result.stats
                if (st != null) {
                    "Connected (${result.summary}) · ${st.samples} samples · ${st.towers} towers"
                } else {
                    "Connected (${result.summary})"
                }
            } else {
                "Backend check failed: ${result.summary}"
            }
            onDone(result.ok, toast)
        }
    }

    fun uploadNow(onDone: (String) -> Unit) {
        viewModelScope.launch {
            val msg = withContext(Dispatchers.IO) {
                try {
                    SurveyUploader.uploadPending(ctx).message
                } catch (t: Throwable) {
                    "Upload failed: ${t.message ?: t.javaClass.simpleName}"
                }
            }
            onDone(msg)
            refreshHome()
        }
    }

    fun checkPackUpdate(onDone: (String) -> Unit) {
        if (_packProgress.value.running) return
        viewModelScope.launch {
            _packProgress.value = PackProgressState(running = true, percent = 5, stage = "Checking Supabase for pack updates…")
            val msg = withContext(Dispatchers.IO) {
                val s = Settings(ctx)
                if (s.backendUrl.isBlank()) return@withContext "Set a backend URL first"
                val info = try {
                    BackendClient(s.backendUrl, s.supabaseAnonKey).latestPack()
                } catch (_: Throwable) {
                    null
                }
                if (info == null) return@withContext "No newer database pack is published yet (using ${PackUpdater.currentVersion(ctx)})"
                if (info.version == PackUpdater.currentVersion(ctx)) {
                    return@withContext "Database is already up to date (${info.version})"
                }
                when (
                    val res = PackUpdater.install(ctx, info) { pct, stage ->
                        _packProgress.value = PackProgressState(running = true, percent = pct, stage = stage)
                    }
                ) {
                    is PackUpdater.Result.Installed -> "Installed database pack ${res.version}"
                    is PackUpdater.Result.UpToDate -> "Already up to date (${res.version})"
                    is PackUpdater.Result.Failed -> "Update failed: ${res.message}"
                }
            }
            _packProgress.value = PackProgressState(running = false, percent = 0, stage = "")
            onDone(msg)
            refreshHome()
        }
    }

    // ------------------------------------------------------------------ diagnostics

    fun refreshDebug() {
        viewModelScope.launch {
            val ride = TrackingController.active.value
            val state = withContext(Dispatchers.IO) {
                try {
                    val meta = repo.meta()
                    val s = Settings(ctx)
                    DebugState(
                        loading = false,
                        meta = meta,
                        trains = meta["trains"]?.toIntOrNull() ?: repo.trainCount(),
                        stations = meta["stations"]?.toIntOrNull() ?: repo.stationCount(),
                        towers = meta["towers"]?.toIntOrNull() ?: repo.towerCount(),
                        surveyQueue = surveyCount(),
                        backendUrl = s.backendUrl.ifBlank { "(not set)" },
                        usingDefaultBackend = s.isUsingDefaultBackend,
                        dbVersion = PackUpdater.currentVersion(ctx),
                        uploadSummary = s.lastUploadSummary.ifBlank { "(none)" },
                        uploadedTotal = s.uploadedTotal,
                        surveyEnabled = s.surveyEnabled,
                        deviceIdShort = s.deviceId.take(8) + "…",
                        snapshot = TrackingController.snapshot.value,
                        activeTrain = ride?.let { "${it.trainNo} ${it.trainName} from ${it.route.stops[it.boardStopIdx].name}" },
                    )
                } catch (t: Throwable) {
                    DebugState(loading = false, error = t.message ?: t.javaClass.simpleName)
                }
            }
            _debug.value = state
        }
    }

    fun buildDiagnosticsText(): String {
        val d = _debug.value
        val s = TrackingController.snapshot.value
        val ride = TrackingController.active.value
        return buildString {
            appendLine("=== RailTrace Diagnostics ===")
            appendLine("App: v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("DB: ${d.dbVersion} | trains=${d.trains} stations=${d.stations} towers=${d.towers}")
            appendLine("Backend: ${d.backendUrl} (default=${d.usingDefaultBackend})")
            appendLine("Survey: enabled=${d.surveyEnabled} queued=${d.surveyQueue} uploaded=${d.uploadedTotal}")
            appendLine("Last upload: ${d.uploadSummary}")
            appendLine("Device ID: ${d.deviceIdShort}")
            if (ride != null) {
                appendLine("--- Active Ride ---")
                appendLine("Train: ${ride.trainNo} ${ride.trainName}")
                appendLine("Boarded: ${ride.route.stops[ride.boardStopIdx].code} (${ride.route.stops[ride.boardStopIdx].name})")
                if (s != null) {
                    appendLine("Status: ${s.status} | Source: ${s.source} | Est: ${s.estimated}")
                    appendLine("Progress: ${"%.2f".format(Locale.US, s.progressKm)} / ${"%.2f".format(Locale.US, s.totalKm)} km")
                    appendLine("Speed: ${Fmt.speedKmh(s.speedKmh) ?: "-"} | Conf: ${(s.confidence * 100).toInt()}%")
                    appendLine("Delay: ${RideText.delayPhrase(s.delayMin)} (samples=${s.delaySamples}, spread=${s.delaySpreadMin})")
                    appendLine("Stops: last=${s.lastStationIdx} cur=${s.currentStopIdx} next=${s.nextStopIdx}")
                    appendLine("GPS Acc: ${s.lastGpsAccuracy?.let { "%.0fm".format(Locale.US, it) } ?: "-"}")
                    appendLine("Cell: ${s.lastCellLabel ?: "-"}")
                }
            } else {
                appendLine("Active Ride: idle")
            }
        }
    }
}
