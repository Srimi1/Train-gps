package com.railtrace.app.sync

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.railtrace.app.data.RailDb
import com.railtrace.app.data.RailRepository
import com.railtrace.app.data.Settings
import java.io.File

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

    fun install(context: Context, info: BackendClient.PackInfo): Result {
        val app = context.applicationContext
        val settings = Settings(app)
        val client = BackendClient(settings.backendUrl)
        val packsDir = File(app.filesDir, "packs").apply { mkdirs() }
        val tmp = File(packsDir, "download_${info.version}.part")
        val dest = File(packsDir, "rail_${info.version}.db")
        try {
            if (tmp.exists()) tmp.delete()
            if (!client.download(info.url, tmp)) return Result.Failed("Download failed")
            if (info.sha256.isNotBlank() && !BackendClient.sha256(tmp).equals(info.sha256, ignoreCase = true)) {
                tmp.delete()
                return Result.Failed("Checksum mismatch")
            }
            // Validate: SQLite header + meta table with db_version.
            val header = ByteArray(16)
            tmp.inputStream().use { it.read(header) }
            if (String(header, Charsets.US_ASCII) != "SQLite format 3\u0000") {
                tmp.delete()
                return Result.Failed("Not a valid database pack")
            }
            val versionInFile: String? = try {
                val db = SQLiteDatabase.openDatabase(tmp.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
                db.rawQuery("SELECT value FROM meta WHERE key = 'db_version'", null).use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }.also { db.close() }
            } catch (_: Throwable) {
                null
            }
            if (versionInFile.isNullOrBlank()) {
                tmp.delete()
                return Result.Failed("Pack is missing metadata")
            }
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
            // Remove older packs.
            packsDir.listFiles()?.forEach { f ->
                if (f.name.startsWith("rail_") && f.name.endsWith(".db") && f.name != dest.name) f.delete()
            }
            settings.packVersion = info.version
            settings.packFile = dest.absolutePath
            RailDb.invalidate()
            return Result.Installed(info.version)
        } catch (t: Throwable) {
            try {
                if (tmp.exists()) tmp.delete()
            } catch (_: Throwable) {
            }
            return Result.Failed(t.message ?: t.javaClass.simpleName)
        }
    }

    /** Current db_version of the active database (bundled or pack). */
    fun currentVersion(context: Context): String {
        val s = Settings(context)
        if (s.packFile.isNotEmpty() && File(s.packFile).exists()) return s.packVersion.ifEmpty { "pack" }
        return try {
            RailRepository(context).meta()["db_version"] ?: "bundled"
        } catch (_: Throwable) {
            "bundled"
        }
    }
}
