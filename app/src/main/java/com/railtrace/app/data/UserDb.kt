package com.railtrace.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.railtrace.app.engine.CellKey

/** Writable local database for rides, ride marks and the survey upload queue. */
class UserDb(context: Context) : SQLiteOpenHelper(context.applicationContext, "user.db", null, 1) {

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
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // v1 only so far.
    }

    // ---- rides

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
            "SELECT id, train_no, train_name, board_code, board_name, started_at, ended_at, delay_min " +
                "FROM rides ORDER BY started_at DESC LIMIT ?",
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
                    ),
                )
            }
        }
        return out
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
}
