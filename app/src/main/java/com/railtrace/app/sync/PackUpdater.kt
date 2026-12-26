package com.railtrace.app.sync

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.railtrace.app.data.RailDb
import com.railtrace.app.data.RailRepository
import com.railtrace.app.data.Settings
import java.io.File
import kotlin.math.roundToInt

/**
 * Downloads a newer offline database pack advertised by the backend and installs it.
 * Packs are full rail.db files (same schema, newer version). The bundled database stays intact
 * as a fallback: if the pack is later deleted or corrupt, [RailDb] falls back to the bundled copy.
 */
object PackUpdater {
    sealed interface Result {
        data class UpToDate(val version: String) : Result
        data class Installed(val version: String) : Result
        data class Failed(val message: String) : Result
    }

    @Synchronized
    fun install(
        context: Context,
        info: BackendClient.PackInfo,
        onProgress: (percent: Int, stage: String) -> Unit = { _, _ -> },
    ): Result {
        val app = context.applicationContext
        val settings = Settings(app)
        if (!settings.isUsingDefaultBackend) return Result.Failed("Database updates require the trusted default backend")
        if (!TransportPolicy.validPack(info.version, info.sha256, info.size)) {
            return Result.Failed("Invalid database update metadata")
        }
        val base = java.net.URI(settings.backendUrl)
        val download = TransportPolicy.downloadUri(settings.backendUrl, info.url, false)
        if (download == null || !TransportPolicy.isTrustedPackSource(base, download)) {
            return Result.Failed("Invalid database update URL")
        }
        val current = currentVersion(app)
        if (info.version == current) return Result.UpToDate(current)
        if (!TransportPolicy.newerThan(info.version, current)) {
            return Result.Failed("Refusing older or invalid database version")
        }
        val client = BackendClient(settings.backendUrl, settings.supabaseAnonKey)
        val packsDir = File(app.filesDir, "packs").apply { mkdirs() }
        val tmp = try { File.createTempFile("rail_download_", ".part", packsDir) } catch (_: Exception) {
            return Result.Failed("Could not prepare database storage")
        }
        val dest = File(packsDir, "rail_${info.version}.db")
        try {
            onProgress(0, "Downloading ${info.version}…")
            val downloaded = client.download(
                url = info.url,
                dest = tmp,
                expectedBytes = info.size,
                onProgress = { got, total ->
                    val pct = if (total > 0L) ((got.toDouble() / total.toDouble()) * 90.0).roundToInt().coerceIn(0, 90) else 50
                    val mbGot = got / (1024.0 * 1024.0)
                    val label = if (total > 0L) {
                        "Downloading ${"%.1f".format(mbGot)} / ${"%.1f".format(total / (1024.0 * 1024.0))} MB"
                    } else {
                        "Downloading ${"%.1f".format(mbGot)} MB…"
                    }
                    onProgress(pct, label)
                },
            )
            if (!downloaded || tmp.length() != info.size) return Result.Failed("Download failed or size mismatch")

            onProgress(93, "Verifying SHA-256 checksum…")
            if (!BackendClient.sha256(tmp).equals(info.sha256, ignoreCase = true)) {
                tmp.delete()
                return Result.Failed("Checksum mismatch")
            }

            onProgress(96, "Validating SQLite database…")
            val header = ByteArray(16)
            tmp.inputStream().use { it.read(header) }
            if (String(header, Charsets.US_ASCII) != "SQLite format 3\u0000") {
                tmp.delete()
                return Result.Failed("Not a valid database pack")
            }
            val versionInFile: String? = try {
                SQLiteDatabase.openDatabase(tmp.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                    // Do not activate a malformed or incompatible pack even when the bytes match.
                    db.rawQuery("PRAGMA quick_check(1)", null).use { check ->
                        require(check.moveToFirst() && check.getString(0) == "ok") { "Corrupt database" }
                    }
                    val requiredColumns = mapOf(
                        "meta" to setOf("key", "value"),
                        "stations" to setOf("station_code", "name", "lat", "lng", "state", "zone"),
                        "trains" to setOf("train_no", "name", "type", "from_code", "from_name",
                            "to_code", "to_name", "zone", "distance_km", "duration_min", "dep_clock", "arr_clock", "n_stops"),
                        "train_stops" to setOf("train_no", "stop_seq", "station_code", "day", "arr_min", "dep_min", "distance_km"),
                        "cell_towers" to setOf("radio", "mnc", "area", "cell", "station_code", "dist_m", "samples"),
                    )
                    for ((table, expected) in requiredColumns) {
                        val actual = mutableSetOf<String>()
                        db.rawQuery("PRAGMA table_info($table)", null).use { cols ->
                            while (cols.moveToNext()) actual.add(cols.getString(1))
                        }
                        require(actual.containsAll(expected)) { "Incompatible database schema" }
                    }
                    db.rawQuery("SELECT value FROM meta WHERE key = 'db_version'", null).use { c ->
                        if (c.moveToFirst()) c.getString(0) else null
                    }
                }
            } catch (_: Exception) { null }
            if (versionInFile != info.version) {
                return Result.Failed("Pack metadata version or schema does not match")
            }

            onProgress(99, "Installing database pack…")
            // Same-directory atomic rename; never delete or overwrite the active pack.
            if (dest.exists() || !tmp.renameTo(dest)) return Result.Failed("Could not safely install pack")
            if (!settings.activateVerifiedPack(info.version, dest.absolutePath)) {
                dest.delete()
                return Result.Failed("Could not activate database pack")
            }
            RailDb.invalidate()
            onProgress(100, "Installed ${info.version}")
            return Result.Installed(info.version)
        } catch (_: Exception) {
            return Result.Failed("Could not install database pack")
        } finally {
            tmp.delete()
        }
    }

    /** Current db_version of the active database (bundled or pack). */
    fun currentVersion(context: Context): String {
        return try {
            RailRepository(context).meta()["db_version"] ?: "bundled"
        } catch (_: Throwable) {
            "bundled"
        }
    }
}
