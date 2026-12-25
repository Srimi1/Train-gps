package com.railtrace.app.data

import android.content.Context
import com.railtrace.app.BuildConfig
import java.util.UUID

/** App preferences (SharedPreferences). Cheap to construct; do not cache instances. */
class Settings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("railtrace", Context.MODE_PRIVATE)

    var backendUrl: String
        get() = (prefs.getString(KEY_BACKEND, null) ?: BuildConfig.DEFAULT_BACKEND_URL).trim().trimEnd('/')
        set(value) = prefs.edit().putString(KEY_BACKEND, value.trim().trimEnd('/')).apply()

    var surveyEnabled: Boolean
        get() = prefs.getBoolean(KEY_SURVEY, false)
        set(value) = prefs.edit().putBoolean(KEY_SURVEY, value).apply()

    val deviceId: String
        get() = prefs.getString(KEY_DEVICE, null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString(KEY_DEVICE, it).apply()
        }

    var uploadedTotal: Int
        get() = prefs.getInt(KEY_UPLOADED_TOTAL, 0)
        set(value) = prefs.edit().putInt(KEY_UPLOADED_TOTAL, value).apply()

    var lastUploadSummary: String
        get() = prefs.getString(KEY_LAST_UPLOAD, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LAST_UPLOAD, value).apply()

    var lastUploadAt: Long
        get() = prefs.getLong(KEY_LAST_UPLOAD_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_UPLOAD_AT, value).apply()

    /** Installed database pack: version + absolute file path ("" = bundled only). */
    var packVersion: String
        get() = prefs.getString(KEY_PACK_VERSION, "") ?: ""
        set(value) = prefs.edit().putString(KEY_PACK_VERSION, value).apply()

    var packFile: String
        get() = prefs.getString(KEY_PACK_FILE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_PACK_FILE, value).apply()

    private companion object {
        const val KEY_BACKEND = "backend_url"
        const val KEY_SURVEY = "survey_enabled"
        const val KEY_DEVICE = "device_id"
        const val KEY_UPLOADED_TOTAL = "uploaded_total"
        const val KEY_LAST_UPLOAD = "last_upload_summary"
        const val KEY_LAST_UPLOAD_AT = "last_upload_at"
        const val KEY_PACK_VERSION = "pack_version"
        const val KEY_PACK_FILE = "pack_file"
    }
}
