package com.railtrace.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.railtrace.app.engine.CellKey

/** One station crossing recorded during a ride. */
data class RideMarkRecord(
    val id: Long,
    val rideId: Long,
    val stationCode: String,
    val stationName: String,
    val stopSeq: Int,
    val observedAt: Long,
    val delayMin: Int?,
    val source: String,
)

/**
 * Writable local database for rides, ride marks, survey upload queue, favorite trains, and
 * recent searches. Schema v1 -> v2 upgrade is strictly additive and preserves all v1 rows.
 */
class UserDb(context: Context) : SQLiteOpenHelper(context.applicationContext, "user.db", null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE rides(id INTEGER PRIMARY KEY AUTOINCREMENT, train_no TEXT, train_name TEXT, " +
                "board_code TEXT, board_name TEXT, board_seq INTEGER, started_at INTEGER, ended_at INTEGER, " +
                "delay_min INTEGER, end_reason TEXT)",
        )
        db.execSQL(
            "CREATE TABLE ride_marks(id INTEGER PRIMARY KEY AUTOINCREMENT, ride_id INTEGER, station_code TEXT, " +
                "station_name TEXT, stop_seq INTEGER, observed_at INTEGER, delay_min INTEGER, source TEXT)",
        )
        db.execSQL(
            "CREATE TABLE survey_samples(id INTEGER PRIMARY KEY AUTOINCREMENT, radio INTEGER, mnc INTEGER, " +
                "area INTEGER, cell INTEGER, lat REAL, lng REAL, acc REAL, ts INTEGER)",
        )
        db.execSQL("CREATE INDEX idx_survey_id ON survey_samples(id)")
        createV2Tables(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createV2Tables(db)
        }
    }

    private fun createV2Tables(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS favorites(" +
                "train_no TEXT PRIMARY KEY, " +
                "added_at INTEGER NOT NULL)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS recent_searches(" +
                "query TEXT PRIMARY KEY, " +
                "searched_at INTEGER NOT NULL)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_ride_marks_ride_id ON ride_marks(ride_id)")
    }

    // ---- rides & marks

    fun insertRide(trainNo: String, trainName: String, boardCode: String, boardName: String, boardSeq: Int, startedAt: Long): Long {
        val v = ContentValues().apply {
            put("train_no", trainNo)
            put("train_name", trainName)
            put("board_code", boardCode)
            put("board_name", boardName)
            put("board_seq", boardSeq)
            put("started_at", startedAt)
        }
        return writableDatabase.insert("rides", null, v)
    }

    fun finishRide(id: Long, endedAt: Long, delayMin: Int?, reason: String) {
        val v = ContentValues().apply {
            put("ended_at", endedAt)
            put("delay_min", delayMin)
            put("end_reason", reason)
        }
        writableDatabase.update("rides", v, "id = ?", arrayOf(id.toString()))
    }

    /** Close rides that were left open when the app/process died. */
    fun closeOpenRides() {
        writableDatabase.execSQL(
            "UPDATE rides SET ended_at = started_at, end_reason = 'interrupted' WHERE ended_at IS NULL",
        )
    }

    fun insertMark(rideId: Long, code: String, name: String, seq: Int, ts: Long, delayMin: Int?, source: String) {
        val v = ContentValues().apply {
            put("ride_id", rideId)
            put("station_code", code)
            put("station_name", name)
            put("stop_seq", seq)
            put("observed_at", ts)
            put("delay_min", delayMin)
            put("source", source)
        }
        writableDatabase.insert("ride_marks", null, v)
    }

    fun recentRides(limit: Int = 8): List<RideRecord> {
        val out = ArrayList<RideRecord>()
        readableDatabase.rawQuery(
            "SELECT r.id, r.train_no, r.train_name, r.board_code, r.board_name, r.started_at, r.ended_at, r.delay_min, " +
                "r.end_reason, (SELECT COUNT(*) FROM ride_marks m WHERE m.ride_id = r.id) " +
                "FROM rides r ORDER BY r.started_at DESC LIMIT ?",
            arrayOf(limit.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    RideRecord(
                        id = c.getLong(0),
                        trainNo = c.getString(1) ?: "",
                        trainName = c.getString(2) ?: "",
                        boardCode = c.getString(3) ?: "",
                        boardName = c.getString(4) ?: "",
                        startedAt = c.getLong(5),
                        endedAt = if (c.isNull(6)) null else c.getLong(6),
                        delayMin = if (c.isNull(7)) null else c.getInt(7),
                        endReason = if (c.isNull(8)) null else c.getString(8),
                        markCount = c.getInt(9),
                    ),
                )
            }
        }
        return out
    }

    fun rideById(rideId: Long): RideRecord? {
        readableDatabase.rawQuery(
            "SELECT r.id, r.train_no, r.train_name, r.board_code, r.board_name, r.started_at, r.ended_at, r.delay_min, " +
                "r.end_reason, (SELECT COUNT(*) FROM ride_marks m WHERE m.ride_id = r.id) " +
                "FROM rides r WHERE r.id = ?",
            arrayOf(rideId.toString()),
        ).use { c ->
            if (!c.moveToFirst()) return null
            return RideRecord(
                id = c.getLong(0),
                trainNo = c.getString(1) ?: "",
                trainName = c.getString(2) ?: "",
                boardCode = c.getString(3) ?: "",
                boardName = c.getString(4) ?: "",
                startedAt = c.getLong(5),
                endedAt = if (c.isNull(6)) null else c.getLong(6),
                delayMin = if (c.isNull(7)) null else c.getInt(7),
                endReason = if (c.isNull(8)) null else c.getString(8),
                markCount = c.getInt(9),
            )
        }
    }

    fun rideMarks(rideId: Long): List<RideMarkRecord> {
        val out = ArrayList<RideMarkRecord>()
        readableDatabase.rawQuery(
            "SELECT id, ride_id, station_code, station_name, stop_seq, observed_at, delay_min, source " +
                "FROM ride_marks WHERE ride_id = ? ORDER BY observed_at ASC, id ASC",
            arrayOf(rideId.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    RideMarkRecord(
                        id = c.getLong(0),
                        rideId = c.getLong(1),
                        stationCode = c.getString(2) ?: "",
                        stationName = c.getString(3) ?: "",
                        stopSeq = c.getInt(4),
                        observedAt = c.getLong(5),
                        delayMin = if (c.isNull(6)) null else c.getInt(6),
                        source = c.getString(7) ?: "",
                    ),
                )
            }
        }
        return out
    }

    fun deleteRide(rideId: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val args = arrayOf(rideId.toString())
            db.delete("ride_marks", "ride_id = ?", args)
            db.delete("rides", "id = ?", args)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // ---- favorites

    fun favoriteTrainNos(): List<String> {
        val out = ArrayList<String>()
        readableDatabase.rawQuery(
            "SELECT train_no FROM favorites ORDER BY added_at DESC",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                val no = c.getString(0)
                if (!no.isNullOrBlank()) out.add(no)
            }
        }
        return out
    }

    /** Toggles favorite status for [trainNo] and returns the new favorite state. */
    fun toggleFavorite(trainNo: String): Boolean {
        val clean = trainNo.trim()
        if (clean.isEmpty()) return false
        val exists = readableDatabase.rawQuery(
            "SELECT 1 FROM favorites WHERE train_no = ?",
            arrayOf(clean),
        ).use { it.moveToFirst() }
        return if (exists) {
            writableDatabase.delete("favorites", "train_no = ?", arrayOf(clean))
            false
        } else {
            val v = ContentValues().apply {
                put("train_no", clean)
                put("added_at", System.currentTimeMillis())
            }
            writableDatabase.insertWithOnConflict("favorites", null, v, SQLiteDatabase.CONFLICT_REPLACE)
            true
        }
    }

    // ---- recent searches

    fun recentSearches(limit: Int = 8): List<String> {
        val out = ArrayList<String>()
        readableDatabase.rawQuery(
            "SELECT query FROM recent_searches ORDER BY searched_at DESC LIMIT ?",
            arrayOf(limit.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                val q = c.getString(0)
                if (!q.isNullOrBlank()) out.add(q)
            }
        }
        return out
    }

    fun recordSearch(query: String) {
        val clean = query.trim()
        if (clean.length < 2) return
        val v = ContentValues().apply {
            put("query", clean)
            put("searched_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("recent_searches", null, v, SQLiteDatabase.CONFLICT_REPLACE)
        writableDatabase.execSQL(
            "DELETE FROM recent_searches WHERE query NOT IN (" +
                "SELECT query FROM recent_searches ORDER BY searched_at DESC LIMIT 12)",
        )
    }

    fun clearRecentSearches() {
        writableDatabase.delete("recent_searches", null, null)
    }

    // ---- survey queue

    fun insertSurveySample(key: CellKey, lat: Double, lng: Double, acc: Double, ts: Long) {
        val v = ContentValues().apply {
            put("radio", key.radio.ordinal)
            put("mnc", key.mnc)
            put("area", key.area)
            put("cell", key.cell)
            put("lat", lat)
            put("lng", lng)
            put("acc", acc)
            put("ts", ts)
        }
        writableDatabase.insert("survey_samples", null, v)
    }

    fun surveyCount(): Int {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM survey_samples", null).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    fun pendingSurvey(limit: Int): List<SurveySample> {
        val out = ArrayList<SurveySample>()
        readableDatabase.rawQuery(
            "SELECT id, radio, mnc, area, cell, lat, lng, acc, ts FROM survey_samples ORDER BY id LIMIT ?",
            arrayOf(limit.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    SurveySample(
                        id = c.getLong(0), radio = c.getInt(1), mnc = c.getInt(2), area = c.getInt(3),
                        cell = c.getLong(4), lat = c.getDouble(5), lng = c.getDouble(6),
                        acc = c.getDouble(7), ts = c.getLong(8),
                    ),
                )
            }
        }
        return out
    }

    fun deleteSurveySamples(ids: List<Long>) {
        if (ids.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            val st = db.compileStatement("DELETE FROM survey_samples WHERE id = ?")
            for (id in ids) {
                st.bindLong(1, id)
                st.executeUpdateDelete()
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private companion object {
        const val DB_VERSION = 2
    }
}
