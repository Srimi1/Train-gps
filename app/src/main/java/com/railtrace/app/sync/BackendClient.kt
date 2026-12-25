package com.railtrace.app.sync

import com.railtrace.app.BuildConfig
import com.railtrace.app.data.SurveySample
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.math.round

/**
 * Lean HTTP client for the RailTrace Supabase Edge Function API (`backend/supabase`) or
 * compatible legacy Worker API. Uses plain `HttpURLConnection` + `org.json` with zero heavy SDKs.
 */
class BackendClient(
    baseUrl: String,
    private val anonKey: String = BuildConfig.DEFAULT_SUPABASE_ANON_KEY,
) {
    private val base = baseUrl.trim().trimEnd('/')

    data class PackInfo(
        val version: String,
        val url: String,
        val sha256: String,
        val size: Long,
        val notes: String,
    )

    data class UploadOutcome(
        val uploaded: Int,
        val duplicates: Int = 0,
        val rejected: Int = 0,
        val error: String? = null,
    )

    data class BackendStats(
        val service: String,
        val samples: Long,
        val devices: Long,
        val towers: Long,
        val packVersion: String?,
    )

    private fun request(
        method: String,
        path: String,
        body: ByteArray?,
        readTimeoutMs: Int = 20_000,
    ): Pair<Int, String> {
        val conn = (URL(base + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = readTimeoutMs
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "RailTrace/${BuildConfig.VERSION_NAME} (Android)")
            if (anonKey.isNotBlank()) {
                setRequestProperty("apikey", anonKey)
                setRequestProperty("Authorization", "Bearer $anonKey")
            }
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
        if (samples.isEmpty()) return UploadOutcome(0)
        if (base.isEmpty()) return UploadOutcome(0, error = "No backend URL configured")
        return try {
            val payload = encodeSamplesPayload(deviceId, BuildConfig.VERSION_NAME, samples)
                .toByteArray(Charsets.UTF_8)
            val (code, text) = request("POST", "/v1/samples", payload)
            if (code in 200..299) {
                parseUploadResponse(text, samples.size)
            } else {
                UploadOutcome(0, error = "HTTP $code ${text.take(140)}".trim())
            }
        } catch (t: Throwable) {
            UploadOutcome(0, error = t.message ?: t.javaClass.simpleName)
        }
    }

    fun health(): Pair<Boolean, String> {
        if (base.isEmpty()) return false to "No backend URL configured"
        return try {
            val (code, text) = request("GET", "/health", null, 8_000)
            if (code in 200..299) {
                val parsed = parseHealthSummary(text)
                true to parsed
            } else {
                false to "HTTP $code"
            }
        } catch (t: Throwable) {
            false to (t.message ?: "unreachable")
        }
    }

    fun stats(): BackendStats? {
        if (base.isEmpty()) return null
        return try {
            val (code, text) = request("GET", "/v1/stats", null, 10_000)
            if (code !in 200..299) return null
            parseStatsResponse(text)
        } catch (_: Throwable) {
            null
        }
    }

    /** Latest database pack advertised by the backend, or null when none is published. */
    fun latestPack(): PackInfo? {
        if (base.isEmpty()) return null
        val (code, text) = request("GET", "/v1/packs/latest", null, 10_000)
        if (code !in 200..299) return null
        return parsePackInfo(text)
    }

    /**
     * Streams [url] into [dest] while reporting download progress via [onProgress].
     * Returns false on HTTP/network failure or size limit violation.
     */
    fun download(
        url: String,
        dest: File,
        expectedBytes: Long = 0L,
        maxBytes: Long = 400L * 1024 * 1024,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): Boolean {
        val full = if (url.startsWith("http://") || url.startsWith("https://")) url else base + "/" + url.trimStart('/')
        val conn = (URL(full).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 60_000
            setRequestProperty("User-Agent", "RailTrace/${BuildConfig.VERSION_NAME} (Android)")
            if (anonKey.isNotBlank() && full.contains(".supabase.co")) {
                setRequestProperty("apikey", anonKey)
            }
        }
        return try {
            if (conn.responseCode !in 200..299) return false
            val contentLength = conn.contentLengthLong.takeIf { it > 0L } ?: expectedBytes
            dest.parentFile?.mkdirs()
            var total = 0L
            var lastReported = 0L
            conn.inputStream.use { input ->
                dest.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > maxBytes) return false
                        output.write(buf, 0, n)
                        if (total - lastReported >= 128 * 1024 || (contentLength > 0 && total >= contentLength)) {
                            lastReported = total
                            onProgress(total, contentLength)
                        }
                    }
                }
            }
            onProgress(total, if (contentLength > 0) contentLength else total)
            true
        } catch (_: Throwable) {
            false
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        fun encodeSamplesPayload(deviceId: String, appVersion: String, samples: List<SurveySample>): String {
            val arr = JSONArray()
            for (s in samples) {
                arr.put(
                    JSONArray()
                        .put(s.radio)
                        .put(s.mnc)
                        .put(s.area)
                        .put(s.cell)
                        .put(round(s.lat * 1e6) / 1e6)
                        .put(round(s.lng * 1e6) / 1e6)
                        .put(round(s.acc * 10.0) / 10.0)
                        .put(s.ts),
                )
            }
            return JSONObject()
                .put("device_id", deviceId)
                .put("app_version", appVersion)
                .put("samples", arr)
                .toString()
        }

        fun parseUploadResponse(text: String, fallbackAccepted: Int): UploadOutcome = try {
            val j = JSONObject(text)
            UploadOutcome(
                uploaded = j.optInt("accepted", fallbackAccepted),
                duplicates = j.optInt("duplicates", 0),
                rejected = j.optInt("rejected", 0),
                error = null,
            )
        } catch (_: Throwable) {
            UploadOutcome(uploaded = fallbackAccepted, error = null)
        }

        fun parseHealthSummary(text: String): String = try {
            val j = JSONObject(text)
            val svc = j.optString("service").ifBlank { "backend" }
            val ver = j.optString("version")
            if (ver.isNotBlank()) "$svc v$ver" else svc
        } catch (_: Throwable) {
            text.take(120).ifBlank { "OK" }
        }

        fun parseStatsResponse(text: String): BackendStats? = try {
            val j = JSONObject(text)
            val pack = if (j.isNull("pack_version")) null else j.optString("pack_version").takeIf { it.isNotBlank() }
            BackendStats(
                service = j.optString("service", "railtrace-supabase"),
                samples = j.optLong("samples", 0L),
                devices = j.optLong("devices", 0L),
                towers = j.optLong("towers", 0L),
                packVersion = pack,
            )
        } catch (_: Throwable) {
            null
        }

        fun parsePackInfo(text: String): PackInfo? = try {
            val j = JSONObject(text)
            val version = j.optString("version")
            val url = j.optString("url")
            if (version.isBlank() || url.isBlank()) {
                null
            } else {
                PackInfo(
                    version = version,
                    url = url,
                    sha256 = j.optString("sha256"),
                    size = j.optLong("size", 0L),
                    notes = j.optString("notes"),
                )
            }
        } catch (_: Throwable) {
            null
        }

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
