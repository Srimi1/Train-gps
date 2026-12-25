package com.railtrace.app.data

import android.content.Context
import android.database.Cursor
import com.railtrace.app.engine.CellKey
import com.railtrace.app.engine.Radio
import com.railtrace.app.engine.RouteStop
import com.railtrace.app.engine.TowerCandidate
import com.railtrace.app.engine.TrainRoute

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

    private fun db() = RailDb.get(app)

    fun meta(): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        db().rawQuery("SELECT key, value FROM meta", null).use { c ->
            while (c.moveToNext()) out[c.getString(0)] = c.getString(1) ?: ""
        }
        return out
    }

    fun searchTrains(query: String, limit: Int = 60): List<TrainSummary> {
        val q = query.trim().uppercase()
        if (q.isEmpty()) return emptyList()
        val esc = q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        val sql = "SELECT train_no,name,type,from_code,from_name,to_code,to_name,distance_km,duration_min," +
            "dep_clock,arr_clock,n_stops FROM trains " +
            "WHERE train_no LIKE ? ESCAPE '\\' OR name LIKE ? ESCAPE '\\' " +
            "ORDER BY CASE WHEN train_no = ? THEN 0 WHEN train_no LIKE ? ESCAPE '\\' THEN 1 ELSE 2 END, train_no " +
            "LIMIT ?"
        val args = arrayOf("$esc%", "%$esc%", q, "$esc%", limit.toString())
        val out = ArrayList<TrainSummary>()
        db().rawQuery(sql, args).use { c ->
            while (c.moveToNext()) out.add(readSummary(c))
        }
        return out
    }

    /** A starter list shown on the search screen before the user types anything. */
    fun browseTrains(limit: Int = 45): List<TrainSummary> {
        val out = ArrayList<TrainSummary>()
        db().rawQuery(
            "SELECT train_no,name,type,from_code,from_name,to_code,to_name,distance_km,duration_min," +
                "dep_clock,arr_clock,n_stops FROM trains ORDER BY name COLLATE NOCASE LIMIT ?",
            arrayOf(limit.toString()),
        ).use { c ->
            while (c.moveToNext()) out.add(readSummary(c))
        }
        return out
    }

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
    )

    fun trainDetail(trainNo: String): Pair<TrainSummary, TrainRoute>? {
        val d = db()
        var summary: TrainSummary? = null
        d.rawQuery(
            "SELECT train_no,name,type,from_code,from_name,to_code,to_name,distance_km,duration_min," +
                "dep_clock,arr_clock,n_stops FROM trains WHERE train_no = ?",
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
            while (c.moveToNext()) {
                val code = c.getString(1) ?: continue
                stops.add(
                    RouteStop(
                        seq = c.getInt(0),
                        code = code,
                        name = c.strOrNull(2) ?: code,
                        day = c.intOrNull(3),
                        arrMin = c.intOrNull(4),
                        depMin = c.intOrNull(5),
                        distanceKm = c.getDouble(6),
                        lat = c.dblOrNull(7),
                        lng = c.dblOrNull(8),
                    ),
                )
            }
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
}

/** Maps the database `radio` integer back to the enum used by the engine. */
fun radioFromDb(code: Int): Radio? = Radio.entries.firstOrNull { it.ordinal == code }
