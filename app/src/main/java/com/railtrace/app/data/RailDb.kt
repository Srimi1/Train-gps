package com.railtrace.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.railtrace.app.BuildConfig
import java.io.File

/**
 * Provides the read-only offline database (`rail.db`): either the copy bundled in the APK assets
 * or a newer downloaded database pack. All accessors block; call from a background dispatcher.
 */
object RailDb {
    private const val ASSET = "db/rail.db"
    @Volatile
    private var db: SQLiteDatabase? = null
    @Volatile
    private var openedPath: String? = null

    @Synchronized
    fun get(context: Context): SQLiteDatabase {
        val app = context.applicationContext
        val target = resolvePath(app)
        val existing = db
        if (existing != null && existing.isOpen && openedPath == target) return existing
        try {
            existing?.close()
        } catch (_: Throwable) {
        }
        val opened = SQLiteDatabase.openDatabase(target, null, SQLiteDatabase.OPEN_READONLY)
        db = opened
        openedPath = target
        return opened
    }

    @Synchronized
    fun invalidate() {
        try {
            db?.close()
        } catch (_: Throwable) {
        }
        db = null
        openedPath = null
    }

    private fun resolvePath(context: Context): String {
        val pack = Settings(context).packFile
        if (pack.isNotEmpty()) {
            val f = File(pack)
            if (f.exists() && f.length() > 4096) return f.absolutePath
        }
        return bundledPath(context)
    }

    private fun bundledPath(context: Context): String {
        val dir = File(context.filesDir, "db")
        if (!dir.exists()) dir.mkdirs()
        val target = File(dir, "rail_bundled_v${BuildConfig.VERSION_CODE}.db")
        if (target.exists() && target.length() > 4096) return target.absolutePath
        val tmp = File(dir, "rail_bundled_tmp.db")
        context.assets.open(ASSET).use { input ->
            tmp.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
        }
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
        // Remove stale bundled copies from older app versions (packs live elsewhere).
        dir.listFiles()?.forEach { f ->
            if (f.name.startsWith("rail_bundled_v") && f.name != target.name) f.delete()
        }
        return target.absolutePath
    }
}
