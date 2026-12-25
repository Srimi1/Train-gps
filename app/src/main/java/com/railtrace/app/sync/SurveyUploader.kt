package com.railtrace.app.sync

import android.content.Context
import com.railtrace.app.data.Settings
import com.railtrace.app.data.UserDb
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Uploads queued survey samples (cell key + GPS + time) to the Supabase/backend API in batches. */
object SurveyUploader {
    data class Outcome(val uploaded: Int, val message: String)

    fun uploadPending(context: Context): Outcome {
        val app = context.applicationContext
        val settings = Settings(app)
        if (settings.backendUrl.isBlank()) return Outcome(0, "No backend URL set")
        val db = UserDb(app)
        val client = BackendClient(settings.backendUrl, settings.supabaseAnonKey)
        var totalAccepted = 0
        var totalSent = 0
        var lastError: String? = null
        for (round in 0 until 4) {
            val batch = db.pendingSurvey(300)
            if (batch.isEmpty()) break
            val res = client.uploadSamples(settings.deviceId, batch)
            if (res.error != null) {
                lastError = res.error
                break
            }
            db.deleteSurveySamples(batch.map { it.id })
            totalAccepted += res.uploaded
            totalSent += batch.size
            if (batch.size < 300) break
        }
        val now = System.currentTimeMillis()
        val clock = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now))
        val remaining = db.surveyCount()
        val message = when {
            totalSent > 0 && lastError != null -> "Synced $totalAccepted new ($totalSent sent) at $clock, then: $lastError"
            totalSent > 0 -> "Synced $totalAccepted new sample${if (totalAccepted == 1) "" else "s"} at $clock"
            lastError != null -> "Upload failed: $lastError"
            else -> "No queued samples to upload"
        }
        if (totalAccepted > 0) {
            settings.uploadedTotal = settings.uploadedTotal + totalAccepted
            settings.lastUploadAt = now
        } else if (totalSent > 0) {
            settings.lastUploadAt = now
        }
        settings.lastUploadSummary = message
        val suffix = if (remaining > 0) " · $remaining queued" else ""
        return Outcome(totalAccepted, message + suffix)
    }
}
