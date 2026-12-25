package com.railtrace.app.tracking

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.location.Location
import android.os.Build
import android.telephony.CellInfo
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.railtrace.app.MainActivity
import com.railtrace.app.R
import com.railtrace.app.data.RailRepository
import com.railtrace.app.data.Settings
import com.railtrace.app.data.UserDb
import com.railtrace.app.engine.CellKey
import com.railtrace.app.engine.EngineOptions
import com.railtrace.app.engine.FixSource
import com.railtrace.app.engine.RideEngine
import com.railtrace.app.engine.RideSnapshot
import com.railtrace.app.engine.TrainRoute
import com.railtrace.app.sync.SurveyUploader
import com.railtrace.app.telephony.CellMonitor
import com.railtrace.app.telephony.CellObservation
import com.railtrace.app.telephony.CellReader
import com.railtrace.app.telephony.GpsMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

/** The ride currently being tracked (also persisted in UserDb). */
data class ActiveRide(
    val rideId: Long,
    val trainNo: String,
    val trainName: String,
    val boardStopIdx: Int,
    val startedAt: Long,
    val route: TrainRoute,
)

private data class GpsFix(val lat: Double, val lng: Double, val acc: Double, val ts: Long)

/**
 * Process-wide tracking session: feeds GPS + cell observations into [RideEngine], publishes
 * snapshots, records station crossings + survey samples, and keeps the foreground service
 * notification current. All engine calls are serialized on a dedicated single thread.
 */
object TrackingController {
    const val NOTIF_ID = 4201
    private const val CHANNEL_ID = "tracking"
    private const val TICK_MS = 5_000L
    private const val NOTIFY_MIN_INTERVAL_MS = 4_000L
    private const val SURVEY_SAMPLE_INTERVAL_MS = 20_000L
    private const val SURVEY_MAX_FIX_AGE_MS = 30_000L

    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engineDispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(r, "railtrace-engine").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    private val _active = MutableStateFlow<ActiveRide?>(null)
    val active: StateFlow<ActiveRide?> = _active.asStateFlow()
    private val _snapshot = MutableStateFlow<RideSnapshot?>(null)
    val snapshot: StateFlow<RideSnapshot?> = _snapshot.asStateFlow()

    private var repo: RailRepository? = null
    private var engine: RideEngine? = null
    @Volatile private var generation = 0L
    @Volatile private var starting = false
    @Volatile private var lastMarkIdx = -1
    @Volatile private var lastGpsFix: GpsFix? = null
    @Volatile private var lastNotifyAt = 0L
    @Volatile private var lastNotifyKey = ""
    @Volatile private var lastUploadAttempt = 0L
    @Volatile private var uploading = false
    private var tickerJob: Job? = null
    private var gpsMonitor: GpsMonitor? = null
    private var cellMonitor: CellMonitor? = null
    private val sampleTimes = HashMap<CellKey, Long>()

    /** Called from Application.onCreate. */
    fun init(context: Context) {
        app = context.applicationContext
        repo = RailRepository(app)
        ensureChannel(app)
    }

    // ------------------------------------------------------------------ ride lifecycle

    fun startRide(
        context: Context,
        trainNo: String,
        boardStopIdx: Int,
        onDone: (String?) -> Unit = {},
    ) {
        if (_active.value != null || starting) {
            onDone("A ride is already active")
            return
        }
        starting = true
        val ctx = context.applicationContext
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                try {
                    RailRepository(ctx).trainDetail(trainNo)
                } catch (t: Throwable) {
                    null
                }
            }
            if (loaded == null) {
                starting = false
                onDone("Could not load train $trainNo")
                return@launch
            }
            val (summary, route) = loaded
            if (route.stops.size < 2) {
                starting = false
                onDone("Train $trainNo has no usable route")
                return@launch
            }
            val board = boardStopIdx.coerceIn(0, route.stops.lastIndex)
            val startedAt = System.currentTimeMillis()
            val gen = ++generation
            val eng = withContext(engineDispatcher) {
                RideEngine(route, EngineOptions(), startedAt, board)
            }
            val rideId = withContext(Dispatchers.IO) {
                try {
                    UserDb(ctx).insertRide(
                        trainNo = trainNo,
                        trainName = summary.name,
                        boardCode = route.stops[board].code,
                        boardName = route.stops[board].name,
                        boardSeq = board,
                        startedAt = startedAt,
                    )
                } catch (_: Throwable) {
                    -1L
                }
            }
            engine = eng
            lastMarkIdx = board
            lastGpsFix = null
            lastNotifyAt = 0L
            lastNotifyKey = ""
            lastUploadAttempt = 0L
            synchronized(sampleTimes) { sampleTimes.clear() }
            val ride = ActiveRide(rideId, trainNo, summary.name, board, startedAt, route)
            _active.value = ride
            _snapshot.value = withContext(engineDispatcher) { eng.snapshot(startedAt) }
            starting = false
            startMonitors(ctx, gen)
            startTicker()
            try {
                ContextCompat.startForegroundService(
                    ctx,
                    Intent(ctx, TrainTrackingService::class.java).setAction(TrainTrackingService.ACTION_START),
                )
            } catch (_: Throwable) {
                // The ride still works in-process; only the keep-alive notification is missing.
            }
            onDone(null)
        }
    }

    fun stopRide(reason: String = "user", stopService: Boolean = true) {
        starting = false
        tickerJob?.cancel()
        tickerJob = null
        gpsMonitor?.stop()
        gpsMonitor = null
        cellMonitor?.stop()
        cellMonitor = null
        scope.launch {
            val ride = _active.value
            generation++
            if (ride != null) {
                val finalSnap = withContext(engineDispatcher) {
                    engine = null
                    _snapshot.value
                }
                _active.value = null
                _snapshot.value = null
                val surveyOn = try { Settings(app).surveyEnabled } catch (_: Throwable) { false }
                withContext(Dispatchers.IO) {
                    try {
                        UserDb(app).finishRide(ride.rideId, System.currentTimeMillis(), finalSnap?.delayMin, reason)
                    } catch (_: Throwable) {
                    }
                    if (surveyOn) {
                        try {
                            SurveyUploader.uploadPending(app)
                        } catch (_: Throwable) {
                        }
                    }
                }
            }
            if (stopService) {
                try {
                    app.stopService(Intent(app, TrainTrackingService::class.java))
                } catch (_: Throwable) {
                }
            }
        }
    }

    /** Called by the service when it is destroyed. If a ride is still open, close it cleanly. */
    fun onServiceDestroyed() {
        if (_active.value != null) stopRide(reason = "interrupted", stopService = false)
    }

    private fun startMonitors(ctx: Context, gen: Long) {
        val gps = GpsMonitor(ctx) { loc -> onGps(loc) }
        gpsMonitor = gps
        val cells = CellMonitor(ctx) { infos -> onCells(infos) }
        cellMonitor = cells
        try {
            gps.start()
        } catch (_: Throwable) {
        }
        try {
            cells.start()
        } catch (_: Throwable) {
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                delay(TICK_MS)
                try {
                    tick()
                } catch (_: Throwable) {
                }
            }
        }
    }

    // ------------------------------------------------------------------ engine events

    private fun onGps(location: Location) {
        val gen = generation
        if (_active.value == null) return
        val now = System.currentTimeMillis()
        val ts = if (now - location.time in 0..45_000L) location.time else now
        val lat = location.latitude
        val lng = location.longitude
        val acc = if (location.hasAccuracy()) location.accuracy else 80f
        if (acc <= 60f) lastGpsFix = GpsFix(lat, lng, acc.toDouble(), now)
        scope.launch {
            withContext(engineDispatcher) {
                if (gen != generation) return@withContext
                val eng = engine ?: return@withContext
                eng.onGps(ts, lat, lng, acc)
                publish(eng, gen)
            }
        }
    }

    private fun onCells(infos: List<CellInfo>) {
        val gen = generation
        if (_active.value == null) return
        val obs = CellReader.toObservation(infos) ?: return
        val repository = repo ?: return
        val lookup: (CellKey) -> List<com.railtrace.app.engine.TowerCandidate> = { key ->
            try {
                repository.lookupTower(key)
            } catch (_: Throwable) {
                emptyList()
            }
        }
        scope.launch {
            withContext(engineDispatcher) {
                if (gen != generation) return@withContext
                val eng = engine ?: return@withContext
                eng.onCells(obs.ts, obs.keys, obs.registered, lookup)
                publish(eng, gen)
            }
        }
        recordSurvey(obs)
    }

    /** Manual "the train is at this station right now" anchor. */
    fun manualAnchor(stopIdx: Int) {
        val gen = generation
        scope.launch {
            withContext(engineDispatcher) {
                if (gen != generation) return@withContext
                val eng = engine ?: return@withContext
                val now = System.currentTimeMillis()
                eng.onManual(now, stopIdx)
                publish(eng, gen, forceNotify = true)
            }
        }
    }

    private suspend fun tick() {
        val gen = generation
        withContext(engineDispatcher) {
            if (gen != generation) return@withContext
            val eng = engine ?: return@withContext
            publish(eng, gen)
        }
        maybeUpload(force = false)
    }

    /** Engine-thread only. */
    private suspend fun publish(eng: RideEngine, gen: Long, forceNotify: Boolean = false) {
        val now = System.currentTimeMillis()
        val snap = eng.snapshot(now)
        if (gen != generation) return
        _snapshot.value = snap
        recordMarkIfNeeded(gen, snap)
        maybeNotify(gen, snap, forceNotify)
    }

    private fun recordMarkIfNeeded(gen: Long, snap: RideSnapshot) {
        val ride = _active.value ?: return
        val source = snap.source ?: return
        val idx = snap.lastStationIdx
        if (idx == lastMarkIdx) return
        lastMarkIdx = idx
        val stop = ride.route.stops.getOrNull(idx) ?: return
        val observedAt = snap.lastFixAt ?: System.currentTimeMillis()
        scope.launch(Dispatchers.IO) {
            if (gen != generation) return@launch
            try {
                UserDb(app).insertMark(
                    rideId = ride.rideId,
                    code = stop.code,
                    name = stop.name,
                    seq = stop.seq,
                    ts = observedAt,
                    delayMin = snap.delayMin,
                    source = source.name,
                )
            } catch (_: Throwable) {
            }
        }
    }

    // ------------------------------------------------------------------ survey recording / upload

    private fun recordSurvey(obs: CellObservation) {
        val fix = lastGpsFix ?: return
        if (obs.ts - fix.ts > SURVEY_MAX_FIX_AGE_MS) return
        val enabled = try { Settings(app).surveyEnabled } catch (_: Throwable) { false }
        if (!enabled) return
        val gen = generation
        val picked = ArrayList<Pair<CellKey, Long>>()
        synchronized(sampleTimes) {
            if (sampleTimes.size > 600) sampleTimes.clear()
            for (k in obs.keys.take(8)) {
                if (k.mcc != 404) continue
                val last = sampleTimes[k] ?: 0L
                if (obs.ts - last < SURVEY_SAMPLE_INTERVAL_MS) continue
                sampleTimes[k] = obs.ts
                picked.add(k to fix.ts)
            }
        }
        if (picked.isEmpty()) return
        val acc = fix.acc
        val lat = fix.lat
        val lng = fix.lng
        scope.launch(Dispatchers.IO) {
            if (gen != generation) return@launch
            try {
                val db = UserDb(app)
                for ((k, ts) in picked) db.insertSurveySample(k, lat, lng, acc, ts)
            } catch (_: Throwable) {
            }
        }
    }

    private suspend fun maybeUpload(force: Boolean) {
        val s = Settings(app)
        if (!force && !s.surveyEnabled) return
        if (s.backendUrl.isBlank()) return
        val now = System.currentTimeMillis()
        if (!force && now - lastUploadAttempt < 60_000L) return
        if (uploading) return
        lastUploadAttempt = now
        uploading = true
        try {
            val pending = withContext(Dispatchers.IO) {
                try {
                    UserDb(app).surveyCount()
                } catch (_: Throwable) {
                    0
                }
            }
            if (pending >= 40 || (force && pending > 0)) {
                withContext(Dispatchers.IO) {
                    try {
                        SurveyUploader.uploadPending(app)
                    } catch (_: Throwable) {
                    }
                }
            }
        } finally {
            uploading = false
        }
    }

    /** Manual upload triggered from Settings. Callback receives the human-readable outcome. */
    fun uploadNow(onDone: (String) -> Unit) {
        scope.launch {
            val msg = withContext(Dispatchers.IO) {
                try {
                    SurveyUploader.uploadPending(app).message
                } catch (t: Throwable) {
                    "Upload failed: ${t.message ?: t.javaClass.simpleName}"
                }
            }
            onDone(msg)
        }
    }

    // ------------------------------------------------------------------ notification

    private fun ensureChannel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val ch = NotificationChannel(CHANNEL_ID, "Live ride tracking", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Ongoing train position while a ride is being tracked"
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(ch)
        }
    }

    private fun maybeNotify(gen: Long, snap: RideSnapshot, force: Boolean) {
        val ride = _active.value ?: return
        if (gen != generation) return
        val now = System.currentTimeMillis()
        val key = listOf(
            snap.status, snap.source, snap.delayMin, snap.nextStopIdx, snap.estimated,
            snap.nextEtaAt?.div(60_000L), snap.currentStopIdx, snap.arrived,
        ).joinToString("|")
        if (!force && key == lastNotifyKey && now - lastNotifyAt < 60_000L) return
        if (!force && now - lastNotifyAt < NOTIFY_MIN_INTERVAL_MS) return
        lastNotifyKey = key
        lastNotifyAt = now
        try {
            val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIF_ID, buildNotification(ride, snap))
        } catch (_: Throwable) {
        }
    }

    private fun buildNotification(ride: ActiveRide, snap: RideSnapshot?): Notification {
        ensureChannel(app)
        val contentIntent = PendingIntent.getActivity(
            app,
            1,
            Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getForegroundService(
            app,
            2,
            Intent(app, TrainTrackingService::class.java).setAction(TrainTrackingService.ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = "${ride.trainNo} ${ride.trainName}"
        val line = RideText.statusLine(ride, snap)
        return NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_train)
            .setContentTitle(title)
            .setContentText(line)
            .setStyle(NotificationCompat.BigTextStyle().bigText(line))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(contentIntent)
            .addAction(0, "End ride", stopIntent)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    /** Notification to hand to startForeground; null when there is no active ride. */
    fun notificationForService(context: Context): Notification? {
        val ride = _active.value ?: return null
        return try {
            buildNotification(ride, _snapshot.value)
        } catch (_: Throwable) {
            null
        }
    }
}
