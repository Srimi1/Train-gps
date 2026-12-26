package com.railtrace.app.data

import android.content.Context
import android.database.Cursor
import com.railtrace.app.engine.CellKey
import com.railtrace.app.engine.Radio
import com.railtrace.app.engine.RouteStop
import com.railtrace.app.engine.TowerCandidate
import com.railtrace.app.engine.TrainRoute
import com.railtrace.app.journey.JourneyPath
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class TrainSummary(
    val trainNo: String,
    val name: String,
    val type: String,
    val fromCode: String,
    val fromName: String,
    val toCode: String,
    val toName: String,
    val distanceKm: Double,
    val durationMin: Int,
    val depClock: Int,
    val arrClock: Int,
    val nStops: Int,
    /** When populated from a station-to-station search, indicates the stop index to pre-select. */
    val boardStationCode: String? = null,
    /** 7-bit running-days mask (Mon=1 .. Sun=64, 127=Daily), or null if unknown / older DB pack. */
    val runDaysMask: Int? = null,
) {
    val isDaily: Boolean
        get() = runDaysMask == null || (runDaysMask and 0x7F) == 0x7F

    /** Checks whether the train operates on [isoDayOfWeek] (1 = Monday .. 7 = Sunday). */
    fun runsOnIsoDay(isoDayOfWeek: Int): Boolean {
        val m = runDaysMask ?: return true
        val masked = m and 0x7F
        if (masked == 0 || isoDayOfWeek !in 1..7) return true
        return (masked and (1 shl (isoDayOfWeek - 1))) != 0
    }

    fun runsOn(date: java.time.LocalDate): Boolean = runsOnIsoDay(date.dayOfWeek.value)
}

data class StationSummary(
    val code: String,
    val name: String,
    val state: String,
    val zone: String,
    val lat: Double?,
    val lng: Double?,
)

data class RideRecord(
    val id: Long,
    val trainNo: String,
    val trainName: String,
    val boardCode: String,
    val boardName: String,
    val startedAt: Long,
    val endedAt: Long?,
    val delayMin: Int?,
    val endReason: String? = null,
    val markCount: Int = 0,
)

data class SurveySample(
    val id: Long,
    val radio: Int,
    val mnc: Int,
    val area: Int,
    val cell: Long,
    val lat: Double,
    val lng: Double,
    val acc: Double,
    val ts: Long,
)

private fun Cursor.strOrNull(i: Int): String? = if (isNull(i)) null else getString(i)
private fun Cursor.intOrNull(i: Int): Int? = if (isNull(i)) null else getInt(i)
private fun Cursor.dblOrNull(i: Int): Double? = if (isNull(i)) null else getDouble(i)

/** Queries against the bundled read-only database. All functions block; call off the main thread. */
class RailRepository(context: Context) {
    private val app = context.applicationContext
    @Volatile
    private var cachedSchemaPath: String? = null
    @Volatile
    private var cachedHasRunDays: Boolean = false

    private fun db() = RailDb.get(app)

    private fun hasRunDays(d: android.database.sqlite.SQLiteDatabase): Boolean {
        val p = d.path
        if (p != null && p == cachedSchemaPath) return cachedHasRunDays
        var found = false
        d.rawQuery("PRAGMA table_info(trains)", null).use { c ->
            while (c.moveToNext()) {
                if (c.getString(1).equals("run_days", ignoreCase = true)) {
                    found = true
                    break
                }
            }
        }
        cachedSchemaPath = p
        cachedHasRunDays = found
        return found
    }

    private fun summaryColumns(d: android.database.sqlite.SQLiteDatabase): String =
        "train_no,name,type,from_code,from_name,to_code,to_name,distance_km,duration_min," +
            "dep_clock,arr_clock,n_stops," + if (hasRunDays(d)) "run_days" else "NULL"

    fun meta(): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        db().rawQuery("SELECT key, value FROM meta", null).use { c ->
            while (c.moveToNext()) out[c.getString(0)] = c.getString(1) ?: ""
        }
        return out
    }

    fun searchTrains(query: String, limit: Int = 80): List<TrainSummary> {
        val q = canonicalStationCode(query.trim().uppercase())
        if (q.isEmpty()) return emptyList()
        val d = db()
        val esc = escapeLike(q)
        val sql = "SELECT ${summaryColumns(d)} FROM trains " +
            "WHERE train_no LIKE ? ESCAPE '\\' OR UPPER(name) LIKE ? ESCAPE '\\' " +
            "OR UPPER(from_code) = ? OR UPPER(to_code) = ? " +
            "ORDER BY CASE WHEN train_no = ? THEN 0 WHEN train_no LIKE ? ESCAPE '\\' THEN 1 " +
            "WHEN UPPER(from_code) = ? OR UPPER(to_code) = ? THEN 2 ELSE 3 END, train_no " +
            "LIMIT ?"
        val args = arrayOf("$esc%", "%$esc%", q, q, q, "$esc%", q, q, limit.toString())
        val out = ArrayList<TrainSummary>()
        d.rawQuery(sql, args).use { c ->
            while (c.moveToNext()) out.add(readSummary(c))
        }
        return out
    }

    /** Used by the national map to select the dated journeys in service now. */
    fun scheduledServices(): List<TrainSummary> {
        val d = db()
        return d.rawQuery("SELECT ${summaryColumns(d)} FROM trains ORDER BY train_no", null).use { cursor ->
            buildList { while (cursor.moveToNext()) add(readSummary(cursor)) }
        }
    }

    fun journeyPaths(trainNumbers: List<String>): Map<String, JourneyPath> {
        val paths = HashMap<String, JourneyPath>()
        for (batch in trainNumbers.distinct().chunked(400)) {
            val sql = "SELECT ts.stop_seq, ts.station_code, st.name, ts.day, ts.arr_min, ts.dep_min, " +
                "ts.distance_km, st.lat, st.lng, ts.train_no FROM train_stops ts " +
                "LEFT JOIN stations st ON st.station_code = ts.station_code " +
                "WHERE ts.train_no IN (${batch.joinToString(",") { "?" }}) ORDER BY ts.train_no, ts.stop_seq"
            db().rawQuery(sql, batch.toTypedArray()).use { cursor ->
                val nodes = ArrayList<RouteStop>()
                var number: String? = null
                fun savePath() {
                    val id = number ?: return
                    JourneyPath.from(nodes)?.let { paths[id] = it }
                    nodes.clear()
                }
                while (cursor.moveToNext()) {
                    val id = cursor.getString(9)
                    if (number != id) {
                        savePath()
                        number = id
                    }
                    nodes.add(readRouteStop(cursor))
                }
                savePath()
            }
        }
        return paths
    }

    private fun readRouteStop(c: Cursor): RouteStop {
        val code = c.getString(1)
        return RouteStop(
            seq = c.getInt(0),
            code = code,
            name = c.strOrNull(2) ?: code,
            day = c.intOrNull(3),
            arrMin = c.intOrNull(4),
            depMin = c.intOrNull(5),
            distanceKm = c.getDouble(6),
            lat = c.dblOrNull(7),
            lng = c.dblOrNull(8),
        )
    }

    /** A curated starter list shown on the search screen before the user types anything. */
    fun browseTrains(limit: Int = 60): List<TrainSummary> {
        val d = db()
        val out = ArrayList<TrainSummary>()
        d.rawQuery(
            "SELECT ${summaryColumns(d)} FROM trains " +
                "ORDER BY CASE type WHEN 'VB' THEN 0 WHEN 'Raj' THEN 1 WHEN 'Shtb' THEN 2 WHEN 'Drnt' THEN 3 WHEN 'SF' THEN 4 WHEN 'Exp' THEN 5 ELSE 6 END, " +
                "name COLLATE NOCASE LIMIT ?",
            arrayOf(limit.toString()),
        ).use { c ->
            while (c.moveToNext()) out.add(readSummary(c))
        }
        return out
    }

    /** Fetches TrainSummary entries for a list of train numbers preserving input order. */
    fun trainsByNumbers(trainNos: List<String>): List<TrainSummary> {
        if (trainNos.isEmpty()) return emptyList()
        val d = db()
        val placeholders = trainNos.joinToString(",") { "?" }
        val byNo = HashMap<String, TrainSummary>(trainNos.size)
        d.rawQuery(
            "SELECT ${summaryColumns(d)} FROM trains WHERE train_no IN ($placeholders)",
            trainNos.toTypedArray(),
        ).use { c ->
            while (c.moveToNext()) {
                val item = readSummary(c)
                byNo[item.trainNo] = item
            }
        }
        return trainNos.mapNotNull { byNo[it] }
    }

    /** Autocomplete station lookup by station code or station name. */
    fun searchStations(query: String, limit: Int = 25): List<StationSummary> {
        val q = canonicalStationCode(query.trim().uppercase())
        if (q.isEmpty()) return popularStations()
        val esc = escapeLike(q)
        val sql = "SELECT station_code, name, state, zone, lat, lng FROM stations " +
            "WHERE UPPER(station_code) LIKE ? ESCAPE '\\' OR UPPER(name) LIKE ? ESCAPE '\\' " +
            "ORDER BY CASE WHEN UPPER(station_code) = ? THEN 0 WHEN UPPER(station_code) LIKE ? ESCAPE '\\' THEN 1 " +
            "WHEN UPPER(name) LIKE ? ESCAPE '\\' THEN 2 ELSE 3 END, LENGTH(station_code), name COLLATE NOCASE " +
            "LIMIT ?"
        val args = arrayOf("$esc%", "%$esc%", q, "$esc%", "$esc%", limit.toString())
        val out = ArrayList<StationSummary>()
        db().rawQuery(sql, args).use { c ->
            while (c.moveToNext()) {
                out.add(
                    StationSummary(
                        code = c.getString(0),
                        name = c.strOrNull(1) ?: c.getString(0),
                        state = c.strOrNull(2) ?: "",
                        zone = c.strOrNull(3) ?: "",
                        lat = c.dblOrNull(4),
                        lng = c.dblOrNull(5),
                    ),
                )
            }
        }
        return out
    }

    private fun popularStations(): List<StationSummary> {
        val majors = arrayOf("NDLS", "MMCT", "CSMT", "HWH", "MAS", "SBC", "PUNE", "ADI", "BRC", "SC", "JP", "LKO", "CNB", "PNBE", "BPL")
            .distinct()
        val placeholders = majors.joinToString(",") { "?" }
        val byCode = HashMap<String, StationSummary>()
        db().rawQuery(
            "SELECT station_code, name, state, zone, lat, lng FROM stations WHERE station_code IN ($placeholders)",
            majors.toTypedArray(),
        ).use { c ->
            while (c.moveToNext()) {
                val st = StationSummary(
                    code = c.getString(0),
                    name = c.strOrNull(1) ?: c.getString(0),
                    state = c.strOrNull(2) ?: "",
                    zone = c.strOrNull(3) ?: "",
                    lat = c.dblOrNull(4),
                    lng = c.dblOrNull(5),
                )
                byCode[st.code] = st
            }
        }
        return majors.mapNotNull { byCode[it] }
    }

    /**
     * Indexed station-to-station train lookup using `idx_stops_station` on `train_stops`.
     * Computes segment-accurate departure/arrival clocks, segment distance, duration, stop count,
     * and running-days bitmask shifted to the boarding station's journey day.
     */
    fun trainsBetweenStations(fromCode: String, toCode: String, limit: Int = 120): List<TrainSummary> {
        val from = canonicalStationCode(fromCode.trim().uppercase())
        val to = canonicalStationCode(toCode.trim().uppercase())
        if (from.isEmpty() || to.isEmpty() || from == to) return emptyList()
        val d = db()
        val runDaysExpr = if (hasRunDays(d)) "t.run_days" else "NULL"

        val sql = "SELECT t.train_no, t.name, t.type, " +
            "a.station_code, COALESCE(sa.name, a.station_code), " +
            "b.station_code, COALESCE(sb.name, b.station_code), " +
            "t.dep_clock, a.dep_min, a.arr_min, b.arr_min, b.dep_min, " +
            "a.distance_km, b.distance_km, a.stop_seq, b.stop_seq, " +
            "(SELECT COUNT(*) FROM train_stops t2 WHERE t2.train_no=t.train_no " +
            "AND t2.stop_seq BETWEEN a.stop_seq AND b.stop_seq " +
            "AND (t2.arr_min IS NOT NULL OR t2.dep_min IS NOT NULL)), " +
            "$runDaysExpr " +
            "FROM train_stops a " +
            "JOIN train_stops b ON a.train_no = b.train_no AND a.stop_seq < b.stop_seq " +
            "JOIN trains t ON t.train_no = a.train_no " +
            "LEFT JOIN stations sa ON sa.station_code = a.station_code " +
            "LEFT JOIN stations sb ON sb.station_code = b.station_code " +
            "WHERE a.station_code = ? AND b.station_code = ? " +
            "AND (a.arr_min IS NOT NULL OR a.dep_min IS NOT NULL) " +
            "AND (b.arr_min IS NOT NULL OR b.dep_min IS NOT NULL) " +
            "ORDER BY (t.dep_clock + COALESCE(a.dep_min, a.arr_min, 0)) % 1440 ASC, t.train_no ASC " +
            "LIMIT ?"

        val out = ArrayList<TrainSummary>()
        d.rawQuery(sql, arrayOf(from, to, limit.toString())).use { c ->
            while (c.moveToNext()) {
                val originDep = c.getInt(7)
                val segDepRel = c.intOrNull(8) ?: c.intOrNull(9) ?: 0
                val segArrRel = c.intOrNull(10) ?: c.intOrNull(11) ?: segDepRel
                val segDepClock = Math.floorMod(originDep + segDepRel, 1440)
                val segArrClock = Math.floorMod(originDep + segArrRel, 1440)
                val segDuration = (segArrRel - segDepRel).coerceAtLeast(0)
                val segDist = (c.getDouble(13) - c.getDouble(12)).coerceAtLeast(0.0)
                val segStops = c.getInt(16).coerceAtLeast(2)
                val boardDayOffset = (originDep.coerceAtLeast(0) + segDepRel) / 1440
                val boardRunDays = shiftRunDaysMask(c.intOrNull(17), boardDayOffset)

                out.add(
                    TrainSummary(
                        trainNo = c.getString(0),
                        name = c.strOrNull(1) ?: "",
                        type = c.strOrNull(2) ?: "",
                        fromCode = c.getString(3),
                        fromName = c.strOrNull(4) ?: c.getString(3),
                        toCode = c.getString(5),
                        toName = c.strOrNull(6) ?: c.getString(5),
                        distanceKm = segDist,
                        durationMin = segDuration,
                        depClock = segDepClock,
                        arrClock = segArrClock,
                        nStops = segStops,
                        boardStationCode = from,
                        runDaysMask = boardRunDays,
                    ),
                )
            }
        }
        return out
    }

    // Historic ticket/station codes still resolve to current canonical stations.
    private fun canonicalStationCode(code: String): String = when (code) {
        "MUV", "BSBS" -> "BNRS"
        "MGS" -> "DDU"
        "ALD" -> "PRYJ"
        "ALY" -> "PRRB"
        else -> code
    }

    private fun escapeLike(q: String): String =
        q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

    private fun readSummary(c: Cursor) = TrainSummary(
        trainNo = c.getString(0),
        name = c.getString(1) ?: "",
        type = c.getString(2) ?: "",
        fromCode = c.getString(3) ?: "",
        fromName = c.getString(4) ?: "",
        toCode = c.getString(5) ?: "",
        toName = c.getString(6) ?: "",
        distanceKm = c.getDouble(7),
        durationMin = c.getInt(8),
        depClock = c.getInt(9),
        arrClock = c.getInt(10),
        nStops = c.getInt(11),
        runDaysMask = if (c.columnCount > 12) c.intOrNull(12) else null,
    )

    fun trainDetail(trainNo: String): Pair<TrainSummary, TrainRoute>? {
        val d = db()
        var summary: TrainSummary? = null
        d.rawQuery(
            "SELECT ${summaryColumns(d)} FROM trains WHERE train_no = ?",
            arrayOf(trainNo),
        ).use { c -> if (c.moveToFirst()) summary = readSummary(c) }
        val s = summary ?: return null

        val stops = ArrayList<RouteStop>()
        d.rawQuery(
            "SELECT ts.stop_seq, ts.station_code, st.name, ts.day, ts.arr_min, ts.dep_min, ts.distance_km, st.lat, st.lng " +
                "FROM train_stops ts LEFT JOIN stations st ON st.station_code = ts.station_code " +
                "WHERE ts.train_no = ? ORDER BY ts.stop_seq",
            arrayOf(trainNo),
        ).use { c ->
            while (c.moveToNext()) stops.add(readRouteStop(c))
        }
        if (stops.isEmpty()) return null
        val route = TrainRoute(
            trainNo = s.trainNo,
            name = s.name,
            type = s.type,
            stops = stops,
            totalKm = stops.last().distanceKm,
            originDepClockMin = Math.floorMod(s.depClock, 1440),
            durationMin = s.durationMin,
        )
        return s to route
    }

    /** Stations linked to a cell tower key. Empty when the tower is unknown or mcc != 404. */
    fun lookupTower(key: CellKey): List<TowerCandidate> {
        if (key.mcc != 404) return emptyList()
        val out = ArrayList<TowerCandidate>(2)
        db().rawQuery(
            "SELECT station_code, dist_m, samples FROM cell_towers WHERE radio = ? AND mnc = ? AND area = ? AND cell = ?",
            arrayOf(key.radio.ordinal.toString(), key.mnc.toString(), key.area.toString(), key.cell.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                out.add(TowerCandidate(stationCode = c.getString(0), distM = c.getDouble(1), samples = c.getInt(2)))
            }
        }
        return out
    }

    fun towerCount(): Int = scalar("SELECT COUNT(*) FROM cell_towers")

    fun stationCount(): Int = scalar("SELECT COUNT(*) FROM stations")

    fun trainCount(): Int = scalar("SELECT COUNT(*) FROM trains")

    private fun scalar(sql: String): Int {
        db().rawQuery(sql, null).use { c -> return if (c.moveToFirst()) c.getInt(0) else 0 }
    }

    companion object {
        /** Returns (stopIndex, distanceKm) of the geographically closest stop with coordinates. */
        fun findNearestStopIndex(route: TrainRoute, lat: Double, lng: Double): Pair<Int, Double>? {
            var bestIdx = -1
            var bestKm = Double.MAX_VALUE
            for (i in route.stops.indices) {
                val st = route.stops[i]
                if (!st.hasTime) continue
                val sLat = st.lat ?: continue
                val sLng = st.lng ?: continue
                val d = haversineKm(lat, lng, sLat, sLng)
                if (d < bestKm) {
                    bestKm = d
                    bestIdx = i
                }
            }
            return if (bestIdx >= 0) bestIdx to bestKm else null
        }

        /** Shifts an origin Mon=1..Sun=64 running-days bitmask by [dayOffset] journey days. */
        fun shiftRunDaysMask(mask: Int?, dayOffset: Int): Int? {
            if (mask == null) return null
            val m = mask and 0x7F
            if (m == 0 || m == 0x7F) return m
            val shift = Math.floorMod(dayOffset, 7)
            if (shift == 0) return m
            return ((m shl shift) or (m ushr (7 - shift))) and 0x7F
        }

        fun haversineKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
            val r = 6371.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLng = Math.toRadians(lng2 - lng1)
            val a = sin(dLat / 2).pow(2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
            return 2.0 * r * atan2(sqrt(a), sqrt(1.0 - a))
        }
    }
}

/** Maps the database `radio` integer back to the enum used by the engine. */
fun radioFromDb(code: Int): Radio? = Radio.entries.firstOrNull { it.ordinal == code }
