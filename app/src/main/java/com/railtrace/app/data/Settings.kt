package com.railtrace.app.data

import android.content.Context
import com.railtrace.app.BuildConfig
import java.util.UUID
import com.railtrace.app.sync.TransportPolicy

/** User-selectable Material 3 monochrome themes (Obsidian Dark default, White Daylight, True OLED, System). */
enum class ThemeMode(val label: String) {
    DARK("Obsidian"),
    PAPER("White"),
    AMOLED("OLED"),
    SYSTEM("System"),
    ;

    companion object {
        fun fromStored(value: String?): ThemeMode =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: DARK
    }
}

/** App preferences (SharedPreferences). Cheap to construct; do not cache instances. */
class Settings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("railtrace", Context.MODE_PRIVATE)

    var backendUrl: String
        get() {
            val stored = prefs.getString(KEY_BACKEND, null)
            return TransportPolicy.normalizeBackend(stored ?: BuildConfig.DEFAULT_BACKEND_URL, BuildConfig.DEBUG).orEmpty()
        }
        set(value) {
            val normalized = TransportPolicy.normalizeBackend(value, BuildConfig.DEBUG) ?: return
            if (normalized == backendUrl) return
            prefs.edit().putString(KEY_BACKEND, normalized)
                .remove(KEY_ANON_KEY)
                .remove(KEY_SURVEY_ENDPOINT)
                .putBoolean(KEY_SURVEY, false).apply()
        }

    val supabaseAnonKey: String
        get() {
            return if (isUsingDefaultBackend) BuildConfig.DEFAULT_SUPABASE_ANON_KEY.trim() else ""
        }


    fun resetBackendToDefault() {
        prefs.edit()
            .remove(KEY_BACKEND)
            .remove(KEY_ANON_KEY)
            .remove(KEY_SURVEY_ENDPOINT)
            .putBoolean(KEY_SURVEY, false)
            .apply()
    }

    val isUsingDefaultBackend: Boolean
        get() = backendUrl == BuildConfig.DEFAULT_BACKEND_URL.trim().trimEnd('/')

    var surveyEnabled: Boolean
        get() {
            val endpoint = backendUrl
            return isUsingDefaultBackend && endpoint.isNotBlank() && prefs.getBoolean(KEY_SURVEY, false) &&
                prefs.getString(KEY_SURVEY_ENDPOINT, null) == endpoint
        }
        set(value) {
            val endpoint = backendUrl
            prefs.edit().putBoolean(KEY_SURVEY, value && isUsingDefaultBackend && endpoint.isNotBlank())
                .putString(KEY_SURVEY_ENDPOINT, if (value) endpoint else null).apply()
        }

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
        set(value) = prefs.edit().putString(KEY_PACK_VERSION, value).putBoolean(KEY_PACK_VERIFIED_V2, false).apply()

    var packFile: String
        get() = if (prefs.getBoolean(KEY_PACK_VERIFIED_V2, false)) prefs.getString(KEY_PACK_FILE, "") ?: "" else ""
        set(value) = prefs.edit().putString(KEY_PACK_FILE, value).putBoolean(KEY_PACK_VERIFIED_V2, false).apply()

    /** Commit metadata and validation marker together, never activate partially written metadata. */
    fun activateVerifiedPack(version: String, path: String): Boolean =
        prefs.edit().putString(KEY_PACK_VERSION, version).putString(KEY_PACK_FILE, path)
            .putBoolean(KEY_PACK_VERIFIED_V2, true).commit()

    var themeMode: ThemeMode
        get() = ThemeMode.fromStored(prefs.getString(KEY_THEME_MODE, null))
        set(value) = prefs.edit().putString(KEY_THEME_MODE, value.name).apply()

    var keepScreenOnLive: Boolean
        get() = prefs.getBoolean(KEY_KEEP_SCREEN_ON, true)
        set(value) = prefs.edit().putBoolean(KEY_KEEP_SCREEN_ON, value).apply()

    var onboardingDone: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING_DONE, false)
        set(value) = prefs.edit().putBoolean(KEY_ONBOARDING_DONE, value).apply()

    /** Default wake-up alarm lead distance in km (0 disables distance lead). */
    var defaultAlarmLeadKm: Int
        get() = prefs.getInt(KEY_ALARM_LEAD_KM, 10)
        set(value) = prefs.edit().putInt(KEY_ALARM_LEAD_KM, value.coerceIn(0, 100)).apply()

    /** Default wake-up alarm lead time in minutes (0 disables time lead). */
    var defaultAlarmLeadMin: Int
        get() = prefs.getInt(KEY_ALARM_LEAD_MIN, 15)
        set(value) = prefs.edit().putInt(KEY_ALARM_LEAD_MIN, value.coerceIn(0, 120)).apply()

    private companion object {
        const val KEY_BACKEND = "backend_url"
        const val KEY_ANON_KEY = "supabase_anon_key"
        const val KEY_SURVEY = "survey_enabled"
        const val KEY_SURVEY_ENDPOINT = "survey_endpoint_v2"
        const val KEY_DEVICE = "device_id"
        const val KEY_UPLOADED_TOTAL = "uploaded_total"
        const val KEY_LAST_UPLOAD = "last_upload_summary"
        const val KEY_LAST_UPLOAD_AT = "last_upload_at"
        const val KEY_PACK_VERSION = "pack_version"
        const val KEY_PACK_FILE = "pack_file"
        const val KEY_PACK_VERIFIED_V2 = "pack_verified_v2"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_KEEP_SCREEN_ON = "keep_screen_on_live"
        const val KEY_ONBOARDING_DONE = "onboarding_done"
        const val KEY_ALARM_LEAD_KM = "alarm_lead_km"
        const val KEY_ALARM_LEAD_MIN = "alarm_lead_min"
    }
}
