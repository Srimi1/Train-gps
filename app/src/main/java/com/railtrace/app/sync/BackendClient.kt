package com.railtrace.app.sync

import com.railtrace.app.BuildConfig
import com.railtrace.app.data.SurveySample
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Tiny client for the RailTrace Worker API (see backend/worker). Plain HttpURLConnection +
 * org.json so the app stays free of networking dependencies.
 */
class BackendClient(baseUrl: String) {
    private val base = baseUrl.trim().trimEnd('/')

    data class PackInfo(val version: String, val url: String, val sha256: String, val size: Long, val notes: String)
    data class UploadOutcome(val uploaded: Int, val error: String?)

    private fun request(method: String, path: String, body: ByteArray?, readTimeoutMs: Int = 20_000): Pair<Int, String> {
        val conn = (URL(base + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = readTimeoutMs
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "RailTrace/${BuildConfig.VERSION_NAME} (Android)")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                outputStream.use { it.write(body) }
            }
        }
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            return code to text
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Upload survey samples. Each sample is sent as the compact array
     * [radio, mnc, area, cell, lat, lng, accuracyMeters, timestampMs].
     */
    fun uploadSamples(deviceId: String, samples: List<SurveySample>): UploadOutcome {
        if (samples.isEmpty()) return UploadOutcome(0, null)
        if (base.isEmpty()) return UploadOutcome(0, "No backend URL configured")
        return try {
            val arr = JSONArray()
            for (s in samples) {
                arr.put(
                    JSONArray()
                        .put(s.radio).put(s.mnc).put(s.area).put(s.cell)
                        .put(Math.round(s.lat * 1e6) / 1e6).put(Math.round(s.lng * 1e6) / 1e6)
                        .put(Math.round(s.acc * 10) / 10.0).put(s.ts),
                )
            }
            val payload = JSONObject()
                .put("device_id", deviceId)
                .put("app_version", BuildConfig.VERSION_NAME)
                .put("samples", arr)
                .toString().toByteArray(Charsets.UTF_8)
            val (code, text) = request("POST", "/v1/samples", payload)
            if (code in 200..299) {
                val accepted = try {
                    JSONObject(text).optInt("accepted", samples.size)
                } catch (_: Throwable) {
                    samples.size
                }
                UploadOutcome(accepted, null)
            } else {
                UploadOutcome(0, "HTTP $code ${text.take(140)}".trim())
            }
        } catch (t: Throwable) {
            UploadOutcome(0, t.message ?: t.javaClass.simpleName)
        }
    }

    fun health(): Pair<Boolean, String> = try {
        val (code, text) = request("GET", "/health", null, 8_000)
        if (code in 200..299) true to "Connected: ${text.take(140)}" else false to "HTTP $code"
    } catch (t: Throwable) {
        false to (t.message ?: "unreachable")
    }

    /** Latest database pack advertised by the backend, or null when none is published. */
    fun latestPack(): PackInfo? {
        if (base.isEmpty()) return null
        val (code, text) = request("GET", "/v1/packs/latest", null, 10_000)
        if (code !in 200..299) return null
        val j = JSONObject(text)
        val version = j.optString("version")
        val url = j.optString("url")
        if (version.isBlank() || url.isBlank()) return null
        return PackInfo(version, url, j.optString("sha256"), j.optLong("size", 0), j.optString("notes"))
    }

    /** Streams [url] into [dest]. Returns false on HTTP/network failure. */
    fun download(url: String, dest: File, maxBytes: Long = 400L * 1024 * 1024): Boolean {
        val full = if (url.startsWith("http://") || url.startsWith("https://")) url else base + "/" + url.trimStart('/')
        val conn = (URL(full).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 60_000
            setRequestProperty("User-Agent", "RailTrace/${BuildConfig.VERSION_NAME} (Android)")
        }
        return try {
            if (conn.responseCode !in 200..299) return false
            dest.parentFile?.mkdirs()
            var total = 0L
            conn.inputStream.use { input ->
                dest.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > maxBytes) return false
                        output.write(buf, 0, n)
                    }
                }
            }
            true
        } catch (_: Throwable) {
            false
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        fun sha256(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
