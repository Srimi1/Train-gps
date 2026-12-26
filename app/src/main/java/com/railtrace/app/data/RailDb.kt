package com.railtrace.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.railtrace.app.BuildConfig
import com.railtrace.app.sync.TransportPolicy
import java.io.File

/** Provides the read-only offline DB. The bundled asset is patched in a private temporary copy. */
object RailDb {
    private const val ASSET = "db/rail.db"
    private const val OVERLAY = "db/timetable-overlay-2026.12.3.sql"
    const val BUNDLED_VERSION = "2026.12.4"

    internal fun requiresBundledOverlay(baseVersion: String?): Boolean = baseVersion == "2026.12.2"
    @Volatile
    private var db: SQLiteDatabase? = null
    @Volatile
    private var openedPath: String? = null
    private var rejectedPackPath: String? = null

    @Synchronized
    fun get(context: Context): SQLiteDatabase {
        val app = context.applicationContext
        val target = resolvePackPath(app)?.takeUnless { it == rejectedPackPath } ?: bundledPath(app)
        val existing = db
        if (existing != null && existing.isOpen && openedPath == target) return existing
        try {
            existing?.close()
        } catch (_: Exception) {
        }
        db = null
        openedPath = null
        val opened = try {
            openValidated(target)
        } catch (e: Exception) {
            // A previously verified pack can subsequently become corrupted.
            // Never allow the optional pack to prevent offline tracking.
            val bundled = bundledPath(app)
            if (target == bundled) throw e
            rejectedPackPath = target
            openValidated(bundled)
        }
        db = opened
        openedPath = opened.path
        return opened
    }

    @Synchronized
    fun invalidate() {
        try {
            db?.close()
        } catch (_: Exception) {
        }
        db = null
        openedPath = null
        rejectedPackPath = null
    }

    private fun openValidated(path: String): SQLiteDatabase {
        val opened = SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READONLY)
        try {
            val version = opened.rawQuery("SELECT value FROM meta WHERE key='db_version'", null).use {
                if (it.moveToFirst()) it.getString(0) else null
            }
            require(version != null && TransportPolicy.validVersion(version) &&
                (version == BUNDLED_VERSION || TransportPolicy.newerThan(version, BUNDLED_VERSION))) {
                "Database version is missing or outdated"
            }
            // A digest-verified pack may still be a malformed SQLite file; ensure tracking tables are readable.
            listOf("stations", "trains", "train_stops", "cell_towers").forEach { table ->
                opened.rawQuery("SELECT * FROM $table LIMIT 1", null).use { require(it.moveToFirst()) }
            }
            return opened
        } catch (e: Exception) {
            opened.close()
            throw e
        }
    }

    private fun resolvePackPath(context: Context): String? {
        val settings = Settings(context)
        val version = settings.packVersion
        if (!TransportPolicy.validVersion(version) ||
            !TransportPolicy.newerThan(version, BUNDLED_VERSION)) return null
        val pack = settings.packFile
        if (pack.isBlank()) return null
        return try {
            val root = File(context.filesDir, "packs").canonicalFile
            val expected = File(root, "rail_${version}.db")
            val f = File(pack).canonicalFile
            // Reject traversal, symlinks out of the app's pack directory, and inconsistent metadata.
            if (f.parentFile == root && f == expected && f.isFile && f.length() > 4096) f.absolutePath else null
        } catch (_: Exception) {
            null
        }
    }

    private fun bundledPath(context: Context): String {
        val dir = File(context.filesDir, "db")
        if (!dir.exists()) dir.mkdirs()
        // Include correction version: a previously copied asset must not bypass a route update.
        val target = File(dir, "rail_bundled_v${BuildConfig.VERSION_CODE}_${BUNDLED_VERSION}.db")
        if (target.exists() && target.length() > 4096) return target.absolutePath
        val tmp = File(dir, "rail_bundled_tmp.db")
        if (tmp.exists()) tmp.delete()
        try {
            context.assets.open(ASSET).use { input ->
                tmp.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
            }
            val patched = SQLiteDatabase.openDatabase(tmp.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
            try {
                val baseVersion = patched.rawQuery("SELECT value FROM meta WHERE key='db_version'", null).use {
                    if (it.moveToFirst()) it.getString(0) else null
                }
                if (requiresBundledOverlay(baseVersion)) {
                    patched.beginTransaction()
                    try {
                        // SQL is packaged and signed with the APK, not network-provided. No untrusted values.
                        context.assets.open(OVERLAY).bufferedReader().useLines { lines ->
                            lines.map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("--") }
                                .forEach { patched.execSQL(it) }
                        }
                        patched.setTransactionSuccessful()
                    } finally {
                        patched.endTransaction()
                    }
                } else {
                    check(
                        baseVersion != null && TransportPolicy.validVersion(baseVersion) &&
                            (baseVersion == BUNDLED_VERSION || TransportPolicy.newerThan(baseVersion, BUNDLED_VERSION))
                    ) { "Unexpected bundled database version: $baseVersion" }
                }
            } finally {
                patched.close()
            }
            // Same-directory rename, no non-atomic copy fallback or partially visible target.
            if (target.exists() && !target.delete()) error("Cannot replace bundled DB")
            check(tmp.renameTo(target)) { "Cannot install bundled DB" }
        } finally {
            tmp.delete()
        }
        // Remove stale bundled copies from older app versions; independently verified packs live elsewhere.
        dir.listFiles()?.forEach { f ->
            if (f.name.startsWith("rail_bundled_v") && f.name != target.name) f.delete()
        }
        return target.absolutePath
    }
}
