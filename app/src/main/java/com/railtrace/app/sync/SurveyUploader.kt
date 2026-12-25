package com.railtrace.app.sync

import android.content.Context
import com.railtrace.app.data.Settings
import com.railtrace.app.data.UserDb
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Uploads queued survey samples (cell key + GPS + time) to the backend in batches. */
object SurveyUploader {
    data class Outcome(val uploaded: Int, val message: String)

    fun uploadPending(context: Context): Outcome {
        val app = context.applicationContext
        val settings = Settings(app)
        if (settings.backendUrl.isBlank()) return Outcome(0, "No backend URL set")
        val db = UserDb(app)
        val client = BackendClient(settings.backendUrl)
        var total = 0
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
            total += batch.size
            if (batch.size < 300) break
        }
        val now = System.currentTimeMillis()
        val clock = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now))
        val remaining = db.surveyCount()
        val message = when {
            total > 0 && lastError != null -> "Uploaded $total at $clock, then: $lastError"
            total > 0 -> "Uploaded $total samples at $clock"
            lastError != null -> "Upload failed: $lastError"
            else -> "Nothing to upload"
        }
        if (total > 0) {
            settings.uploadedTotal = settings.uploadedTotal + total
            settings.lastUploadAt = now
        }
        settings.lastUploadSummary = message
        val suffix = if (remaining > 0) " · $remaining queued" else ""
        return Outcome(total, message + suffix)
    }
}
