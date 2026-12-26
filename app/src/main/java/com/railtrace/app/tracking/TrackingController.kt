package com.railtrace.app.tracking

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.location.Location
import android.os.Build
import android.os.SystemClock
import android.media.AudioAttributes
import android.media.RingtoneManager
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
import com.railtrace.app.engine.RideEngine
import com.railtrace.app.engine.RideSnapshot
import com.railtrace.app.engine.TrackStatus
import com.railtrace.app.engine.TrainRoute
import com.railtrace.app.engine.WakeUpAlarm
import com.railtrace.app.engine.WakeUpAlarmEvaluator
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
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** The ride currently being tracked (also persisted in UserDb). */
data class ActiveRide(
    val rideId: Long,
    val trainNo: String,
    val trainName: String,
    val boardStopIdx: Int,
    val startedAt: Long,
    val route: TrainRoute,
    val catalogVersion: String = "",
)

private data class GpsFix(val lat: Double, val lng: Double, val acc: Double, val ts: Long)

/**
 * Process-wide tracking session: feeds GPS + cell observations into [RideEngine], publishes
 * snapshots, records station crossings + survey samples, evaluates station wake-up alarms, and
 * keeps the foreground service notification current. All engine calls run on a dedicated thread.
 */
object TrackingController {
    const val NOTIF_ID = 4201
    const val ALARM_NOTIF_ID = 4202
    private const val CHANNEL_ID = "tracking"
    private const val ALARM_CHANNEL_ID = "wakeup_alarm"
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
    private val _wakeUpAlarm = MutableStateFlow<WakeUpAlarm?>(null)
    val wakeUpAlarm: StateFlow<WakeUpAlarm?> = _wakeUpAlarm.asStateFlow()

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
        ensureChannels(app)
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
                } catch (_: Throwable) {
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
            _wakeUpAlarm.value = null
            synchronized(sampleTimes) { sampleTimes.clear() }
            val catalog = withContext(Dispatchers.IO) {
                runCatching { RailRepository(ctx).meta()["db_version"].orEmpty() }.getOrDefault("")
            }
            val ride = ActiveRide(rideId, trainNo, summary.name, board, startedAt, route, catalog)
            _active.value = ride
            _snapshot.value = withContext(engineDispatcher) { eng.snapshot(startedAt) }
            starting = false
            startMonitors(ctx)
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

    fun startCommunitySharing(date: java.time.LocalDate, code: String): Boolean =
        _active.value?.let { CommunitySharing.start(it, date, code) } ?: false

    fun stopCommunitySharing() = CommunitySharing.stop(scope)

    fun stopRide(reason: String = "user", stopService: Boolean = true) {
        stopCommunitySharing()
        starting = false
        tickerJob?.cancel()
        tickerJob = null
        gpsMonitor?.stop()
        gpsMonitor = null
        cellMonitor?.stop()
        cellMonitor = null
        _wakeUpAlarm.value = null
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

    private fun startMonitors(ctx: Context) {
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

    // ------------------------------------------------------------------ wake-up alarm

    fun canNotifyAlarm(context: Context): Boolean {
        ensureChannels(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return manager.areNotificationsEnabled() &&
            (manager.getNotificationChannel(ALARM_CHANNEL_ID)?.importance ?: 0) > NotificationManager.IMPORTANCE_NONE
    }

    fun setWakeUpAlarm(stopIdx: Int, leadKm: Double, leadMin: Int) {
        val ride = _active.value ?: return
        val stop = ride.route.stops.getOrNull(stopIdx) ?: return
        _wakeUpAlarm.value = WakeUpAlarm(
            stopIdx = stopIdx,
            stationCode = stop.code,
            stationName = stop.name,
            leadKm = leadKm.coerceAtLeast(0.0),
            leadMin = leadMin.coerceAtLeast(0),
            triggered = false,
        )
        // Re-check immediately in case the train is already inside the lead threshold.
        val gen = generation
        scope.launch {
            withContext(engineDispatcher) {
                val eng = engine ?: return@withContext
                val snap = _snapshot.value ?: return@withContext
                checkWakeUpAlarm(gen, ride, eng, snap)
            }
        }
    }

    fun clearWakeUpAlarm() {
        _wakeUpAlarm.value = null
        try {
            val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(ALARM_NOTIF_ID)
        } catch (_: Throwable) {
        }
    }

    private fun checkWakeUpAlarm(gen: Long, ride: ActiveRide, eng: RideEngine, snap: RideSnapshot) {
        if (gen != generation) return
        val alarm = _wakeUpAlarm.value ?: return
        if (alarm.triggered) return
        val etaMs = eng.expectedArrMs(alarm.stopIdx)
        if (WakeUpAlarmEvaluator.shouldTrigger(alarm, ride.route, snap, etaMs)) {
            if (!_wakeUpAlarm.compareAndSet(alarm, alarm.copy(triggered = true))) return
            fireWakeUpNotification(ride, alarm, snap, etaMs)
        }
    }

    private fun fireWakeUpNotification(ride: ActiveRide, alarm: WakeUpAlarm, snap: RideSnapshot, etaMs: Long?) {
        try {
            ensureChannels(app)
            val openLiveIntent = PendingIntent.getActivity(
                app,
                11,
                Intent(app, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_OPEN_LIVE, true)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val targetStop = ride.route.stops.getOrNull(alarm.stopIdx)
            val remKm = targetStop?.let { (it.distanceKm - snap.progressKm).coerceAtLeast(0.0) }
            val near = snap.lastStationIdx < alarm.stopIdx && !snap.arrived
            val body = buildString {
                append("Train ${ride.trainNo} · ${alarm.stationName} (${alarm.stationCode})")
                if (!snap.estimated && remKm != null && remKm > 0.2) append(" · ${"%.1f".format(Locale.US, remKm)} km away")
                etaMs?.let { append(" · Estimated arrival ${RideText.etaClock(it)}") }
            }
            val notif = NotificationCompat.Builder(app, ALARM_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_train)
                .setContentTitle(if (near) "You’re near ${alarm.stationName}" else "Check your stop · ${alarm.stationName}")
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setTimeoutAfter(30_000L)
                .setAutoCancel(true)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setVibrate(longArrayOf(0, 450, 250, 450, 250, 600))
                .setContentIntent(openLiveIntent)
                .build()
            val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(ALARM_NOTIF_ID, notif)
        } catch (_: Throwable) {
        }
    }

    // ------------------------------------------------------------------ engine events

    private fun onGps(location: Location) {
        val gen = generation
        if (_active.value == null) return
        // Network-provider observations are not GPS. Cells/timetable remain the labeled fallback.
        if (location.provider != android.location.LocationManager.GPS_PROVIDER) return
        val now = System.currentTimeMillis()
        // Use monotonic sensor acquisition time. Do not promote cached or mock fixes to live.
        val ageMs = (SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos) / 1_000_000L
        @Suppress("DEPRECATION")
        val mock = if (Build.VERSION.SDK_INT >= 31) location.isMock else location.isFromMockProvider
        if (mock && !com.railtrace.app.BuildConfig.DEBUG) return
        if (ageMs !in 0L..45_000L || location.elapsedRealtimeNanos <= 0L || !location.hasAccuracy()) return
        val ts = now - ageMs
        val lat = location.latitude
        val lng = location.longitude
        val acc = location.accuracy
        if (!lat.isFinite() || !lng.isFinite() || !acc.isFinite() || acc <= 0f) return
        val speedMs = if (location.hasSpeed()) location.speed else null
        if (!mock && acc <= 60f && location.provider == android.location.LocationManager.GPS_PROVIDER) {
            val prior = lastGpsFix
            if (prior == null || ts > prior.ts) lastGpsFix = GpsFix(lat, lng, acc.toDouble(), ts)
        }
        scope.launch {
            val accepted = withContext(engineDispatcher) {
                if (gen != generation || System.currentTimeMillis() - ts !in 0L..45_000L) return@withContext null
                val eng = engine ?: return@withContext null
                eng.onGps(ts, lat, lng, acc, speedMs)
                publish(eng, gen)
                _snapshot.value
            }
            val ride = _active.value
            if (gen == generation && !mock && ride != null && accepted != null &&
                location.provider == android.location.LocationManager.GPS_PROVIDER) {
                if (accepted.arrived) CommunitySharing.stop(scope)
                else CommunitySharing.sample(scope, ride, accepted, lat, lng, ts)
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

    /** Anchors the train at the current next stop (triggered from ongoing notification quick action). */
    fun anchorNextStop() {
        val nextIdx = _snapshot.value?.nextStopIdx ?: return
        manualAnchor(nextIdx)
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
        val ride = _active.value
        if (ride != null) {
            checkWakeUpAlarm(gen, ride, eng, snap)
        }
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
        if (obs.ts - fix.ts !in 0L..SURVEY_MAX_FIX_AGE_MS) return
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
            if (gen != generation || !Settings(app).surveyEnabled) return@launch
            try {
                val db = UserDb(app)
                for ((k, ts) in picked) db.insertSurveySample(k, lat, lng, acc, ts)
            } catch (_: Throwable) {
            }
        }
    }

    private suspend fun maybeUpload(force: Boolean) {
        val s = Settings(app)
        if (!s.surveyEnabled) return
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

    // ------------------------------------------------------------------ notifications

    private fun ensureChannels(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val ch = NotificationChannel(CHANNEL_ID, "Live ride tracking", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Ongoing train position, ETA, and route progress while tracking"
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(ch)
        }
        if (nm.getNotificationChannel(ALARM_CHANNEL_ID) == null) {
            val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val ch = NotificationChannel(ALARM_CHANNEL_ID, "Station wake-up alarms", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Alerts when your train approaches a selected wake-up station"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 450, 250, 450, 250, 600)
                setSound(alarmUri, attrs)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(ch)
        }
    }

    private fun maybeNotify(gen: Long, snap: RideSnapshot, force: Boolean) {
        val ride = _active.value ?: return
        if (gen != generation) return
        val now = System.currentTimeMillis()
        val pctBucket = if (snap.totalKm > 0.0) ((snap.progressKm / snap.totalKm) * 100.0).roundToInt() else 0
        val key = listOf(
            snap.status, snap.source, snap.delayMin, snap.nextStopIdx, snap.estimated,
            snap.nextEtaAt?.div(60_000L), snap.currentStopIdx, snap.arrived, pctBucket,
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
        ensureChannels(app)
        val contentIntent = PendingIntent.getActivity(
            app,
            1,
            Intent(app, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_LIVE, true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getForegroundService(
            app,
            2,
            Intent(app, TrainTrackingService::class.java).setAction(TrainTrackingService.ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val nextStop = snap?.nextStopIdx?.let { ride.route.stops.getOrNull(it) }
        val progressMax = 1000
        val progressVal = if (ride.route.totalKm > 0.0 && snap != null) {
            ((snap.progressKm / ride.route.totalKm).coerceIn(0.0, 1.0) * progressMax).roundToInt()
        } else 0
        val indeterminate = snap == null || snap.status == TrackStatus.SEARCHING

        val title = "${ride.trainNo} · ${ride.trainName}"
        val line = RideText.statusLine(ride, snap)
        val builder = NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_train)
            .setContentTitle(title)
            .setContentText(line)
            .setStyle(NotificationCompat.BigTextStyle().bigText(line))
            .setProgress(progressMax, progressVal, indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(contentIntent)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

        if (nextStop != null && snap.status != TrackStatus.ARRIVED) {
            val reachedIntent = PendingIntent.getForegroundService(
                app,
                3,
                Intent(app, TrainTrackingService::class.java).setAction(TrainTrackingService.ACTION_REACHED_NEXT),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, "Reached ${nextStop.code}", reachedIntent)
        }
        builder.addAction(0, "End ride", stopIntent)
        return builder.build()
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
