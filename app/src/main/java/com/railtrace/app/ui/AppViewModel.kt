package com.railtrace.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.railtrace.app.data.RailRepository
import com.railtrace.app.data.RideRecord
import com.railtrace.app.data.Settings
import com.railtrace.app.data.TrainSummary
import com.railtrace.app.data.UserDb
import com.railtrace.app.engine.RideSnapshot
import com.railtrace.app.engine.TrainRoute
import com.railtrace.app.sync.BackendClient
import com.railtrace.app.sync.PackUpdater
import com.railtrace.app.sync.SurveyUploader
import com.railtrace.app.tracking.TrackingController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class HomeState(
    val loading: Boolean = true,
    val meta: Map<String, String> = emptyMap(),
    val trains: Int = 0,
    val stations: Int = 0,
    val towers: Int = 0,
    val stops: Int = 0,
    val recent: List<RideRecord> = emptyList(),
    val surveyQueue: Int = 0,
    val dbVersion: String = "",
    val uploadSummary: String = "",
    val uploadedTotal: Int = 0,
    val error: String? = null,
)

data class DetailState(
    val loading: Boolean = true,
    val summary: TrainSummary? = null,
    val route: TrainRoute? = null,
    val error: String? = null,
)

data class DebugState(
    val loading: Boolean = true,
    val meta: Map<String, String> = emptyMap(),
    val trains: Int = 0,
    val stations: Int = 0,
    val towers: Int = 0,
    val surveyQueue: Int = 0,
    val backendUrl: String = "",
    val dbVersion: String = "",
    val uploadSummary: String = "",
    val snapshot: RideSnapshot? = null,
    val activeTrain: String? = null,
    val error: String? = null,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx = app.applicationContext
    private val repo = RailRepository(ctx)
    private val userDb = UserDb(ctx)

    private val _home = MutableStateFlow(HomeState())
    val home: StateFlow<HomeState> = _home.asStateFlow()

    private val _search = MutableStateFlow<List<TrainSummary>>(emptyList())
    val search: StateFlow<List<TrainSummary>> = _search.asStateFlow()
    private val _searching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = _searching.asStateFlow()

    private val _detail = MutableStateFlow(DetailState())
    val detail: StateFlow<DetailState> = _detail.asStateFlow()

    private val _debug = MutableStateFlow(DebugState())
    val debug: StateFlow<DebugState> = _debug.asStateFlow()

    private var searchJob: Job? = null
    private var detailJob: Job? = null

    private fun surveyCount(): Int = try {
        userDb.surveyCount()
    } catch (_: Throwable) {
        0
    }

    // ------------------------------------------------------------------ home

    fun refreshHome() {
        viewModelScope.launch {
            val state = withContext(Dispatchers.IO) {
                try {
                    val meta = repo.meta()
                    val s = Settings(ctx)
                    HomeState(
                        loading = false,
                        meta = meta,
                        trains = meta["trains"]?.toIntOrNull() ?: repo.trainCount(),
                        stations = meta["stations"]?.toIntOrNull() ?: repo.stationCount(),
                        towers = meta["towers"]?.toIntOrNull() ?: repo.towerCount(),
                        stops = meta["stops"]?.toIntOrNull() ?: 0,
                        recent = userDb.recentRides(8),
                        surveyQueue = surveyCount(),
                        dbVersion = PackUpdater.currentVersion(ctx),
                        uploadSummary = s.lastUploadSummary,
                        uploadedTotal = s.uploadedTotal,
                    )
                } catch (t: Throwable) {
                    HomeState(loading = false, error = t.message ?: t.javaClass.simpleName)
                }
            }
            _home.value = state
        }
    }

    // ------------------------------------------------------------------ search / detail

    fun search(query: String) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _searching.value = true
            val res = withContext(Dispatchers.IO) {
                try {
                    if (query.isBlank()) repo.browseTrains(45) else repo.searchTrains(query, 80)
                } catch (_: Throwable) {
                    emptyList()
                }
            }
            _search.value = res
            _searching.value = false
        }
    }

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

    // ------------------------------------------------------------------ tracking

    fun startRide(trainNo: String, boardStopIdx: Int, onDone: (String?) -> Unit) {
        TrackingController.startRide(ctx, trainNo, boardStopIdx, onDone)
    }

    fun stopRide() {
        TrackingController.stopRide("user")
    }

    fun manualAnchor(stopIdx: Int) {
        TrackingController.manualAnchor(stopIdx)
    }

    // ------------------------------------------------------------------ backend / packs

    fun testBackend(onDone: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                BackendClient(Settings(ctx).backendUrl).health()
            }
            onDone(res.first, res.second)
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
        viewModelScope.launch {
            val msg = withContext(Dispatchers.IO) {
                val s = Settings(ctx)
                if (s.backendUrl.isBlank()) return@withContext "Set a backend URL first"
                val info = try {
                    BackendClient(s.backendUrl).latestPack()
                } catch (_: Throwable) {
                    null
                }
                if (info == null) return@withContext "No database pack is published on the backend"
                if (info.version == PackUpdater.currentVersion(ctx)) {
                    return@withContext "Already up to date (${info.version})"
                }
                when (val res = PackUpdater.install(ctx, info)) {
                    is PackUpdater.Result.Installed -> "Installed database pack ${res.version}"
                    is PackUpdater.Result.UpToDate -> "Already up to date (${res.version})"
                    is PackUpdater.Result.Failed -> "Update failed: ${res.message}"
                }
            }
            onDone(msg)
            refreshHome()
        }
    }

    // ------------------------------------------------------------------ debug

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
                        dbVersion = PackUpdater.currentVersion(ctx),
                        uploadSummary = s.lastUploadSummary.ifBlank { "(none)" },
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
}
