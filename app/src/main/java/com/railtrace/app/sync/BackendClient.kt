package com.railtrace.app.sync

import com.railtrace.app.BuildConfig
import com.railtrace.app.data.SurveySample
import com.railtrace.app.journey.PlatformUpdate
import com.railtrace.app.journey.PositionSource
import com.railtrace.app.journey.PublicPosition
import com.railtrace.app.journey.TrainMotion
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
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
    private val base = TransportPolicy.normalizeBackend(baseUrl, BuildConfig.DEBUG).orEmpty()
    private val credential = when {
        base.isEmpty() -> ""
        base == TransportPolicy.normalizeBackend(BuildConfig.COMMUNITY_URL, BuildConfig.DEBUG) ->
            BuildConfig.COMMUNITY_KEY.ifEmpty {
                if (base == BuildConfig.DEFAULT_BACKEND_URL) anonKey else ""
            }
        base == TransportPolicy.normalizeBackend(BuildConfig.DEFAULT_BACKEND_URL, BuildConfig.DEBUG) -> anonKey
        else -> ""
    }

    val privatePilot: Boolean get() = base.isNotEmpty() && base.endsWith("/rest/v1/rpc")

    data class CommunitySample(val atMs: Long, val km: Double, val accuracyM: Double)
    data class CommunityFeed(
        val status: String,
        val positions: List<PublicPosition>,
        val platforms: List<PlatformUpdate> = emptyList(),
    )

    fun communityPositions(catalog: String, viewerCode: String? = null): CommunityFeed {
        if (!TransportPolicy.validVersion(catalog) || base.isBlank()) return CommunityFeed("disabled", emptyList())
        return try {
            val (code, text) = if (privatePilot) {
                if (viewerCode.isNullOrBlank()) return CommunityFeed("viewer_required", emptyList())
                pilotRequest("read", JSONObject().put("p_pass", viewerCode).put("p_catalog", catalog))
            } else request("GET", "/v1/community/positions?catalog=$catalog", null, 8_000)
            if (code !in 200..299) return CommunityFeed(if (code == 429) "limit" else "unavailable", emptyList())
            val response = JSONObject(text)
            val positions = response.optJSONArray("positions") ?: JSONArray()
            val updates = (0 until minOf(positions.length(), 1000)).mapNotNull { i ->
                val row = positions.optJSONObject(i) ?: return@mapNotNull null
                val source = PositionSource.entries.find { it.name == row.optString("source") }
                    ?.takeIf { it != PositionSource.ESTIMATED && (privatePilot || it != PositionSource.SIMULATED) }
                    ?: return@mapNotNull null
                val motion = TrainMotion.entries.find { it.name == row.optString("motion") } ?: return@mapNotNull null
                if (row.optString("catalog") != catalog ||
                    (source in listOf(PositionSource.COMMUNITY, PositionSource.SIMULATED) &&
                        motion !in listOf(TrainMotion.MOVING, TrainMotion.STOPPED_UNKNOWN))) {
                    return@mapNotNull null
                }
                val correction = motion == TrainMotion.CANCELLED || motion == TrainMotion.DIVERTED
                val km = row.optDouble("km").takeIf { it.isFinite() && it >= 0.0 }
                if (km == null && !correction) return@mapNotNull null
                PublicPosition(
                    row.getString("trip"), catalog, km, source, row.getLong("observed_ms"),
                    row.getLong("expires_ms"), motion, correction,
                )
            }
            val platforms = response.optJSONArray("platforms") ?: JSONArray()
            val assignments = (0 until minOf(platforms.length(), 500)).mapNotNull { i ->
                val row = platforms.optJSONObject(i) ?: return@mapNotNull null
                if (row.optString("catalog") != catalog || row.optString("source") != "RAILWAY") {
                    return@mapNotNull null
                }
                PlatformUpdate(
                    row.optString("trip"), row.optString("station"), row.optInt("stop_seq", -1),
                    row.optString("platform"), row.optLong("observed_ms"), row.optLong("expires_ms"),
                )
            }
            CommunityFeed(response.optString("status"), updates, assignments)
        } catch (_: Exception) {
            CommunityFeed("unavailable", emptyList())
        }
    }

    fun shareCommunity(
        code: String, ride: String, trip: String, catalog: String, samples: List<CommunitySample>,
    ): String = try {
        val batch = JSONArray()
        samples.forEach { batch.put(JSONObject().put("ts_ms", it.atMs).put("km", it.km).put("acc", it.accuracyM)) }
        val (_, response) = if (privatePilot) {
            pilotRequest("report", JSONObject().put("p_code", code).put("p_ride", ride)
                .put("p_trip", trip).put("p_catalog", catalog).put("p_samples", batch))
        } else {
            val body = JSONObject().put("code", code).put("ride", ride).put("trip", trip)
                .put("catalog", catalog).put("samples", batch).toString().toByteArray(Charsets.UTF_8)
            request("POST", "/v1/community/report", body, 8_000)
        }
        JSONObject(response).optString("status", "unavailable")
    } catch (_: Exception) {
        "unavailable"
    }

    fun stopCommunity(code: String, ride: String) {
        try {
            if (privatePilot) {
                pilotRequest("stop", JSONObject().put("p_code", code).put("p_ride", ride))
            } else {
                val body = JSONObject().put("code", code).put("ride", ride).toString().toByteArray(Charsets.UTF_8)
                request("POST", "/v1/community/stop", body, 8_000)
            }
        } catch (_: Exception) {
            // The server ages out all remaining samples, including when the network is unavailable.
        }
    }


    private fun pilotRequest(action: String, json: JSONObject): Pair<Int, String> =
        request("POST", "/railtrace_pilot_$action", json.toString().toByteArray(Charsets.UTF_8), 8_000)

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
        require(base.isNotBlank()) { "Backend must use HTTPS" }
        val conn = (URI(base + path).toURL().openConnection() as HttpURLConnection)
        try {
            conn.requestMethod = method
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 10_000
            conn.readTimeout = readTimeoutMs
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("User-Agent", "RailTrace/${BuildConfig.VERSION_NAME} (Android)")
            if (credential.isNotBlank()) {
                conn.setRequestProperty("apikey", credential)
                if (!credential.startsWith("sb_publishable_")) {
                    conn.setRequestProperty("Authorization", "Bearer $credential")
                }
            }
            if (body != null) {
                conn.doOutput = true
                conn.setFixedLengthStreamingMode(body.size)
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    require(output.size() + n <= TransportPolicy.MAX_RESPONSE_BYTES) { "Response too large" }
                    output.write(buf, 0, n)
                }
                output.toByteArray().toString(Charsets.UTF_8)
            } ?: ""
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
                UploadOutcome(0, error = "HTTP $code")
            }
        } catch (t: Throwable) {
            UploadOutcome(0, error = "Network or response error")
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
            false to "Network or response error"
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
        val full = TransportPolicy.downloadUri(base, url, BuildConfig.DEBUG) ?: return false
        var conn = (full.toURL().openConnection() as HttpURLConnection)
        return try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 15_000
            conn.readTimeout = 60_000
            conn.setRequestProperty("User-Agent", "RailTrace/${BuildConfig.VERSION_NAME} (Android)")
            // Public pack files require no credentials. Never forward authorization to a download URL.
            var code = conn.responseCode
            if (code in intArrayOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location") ?: return false
                val redirectUri = TransportPolicy.isTrustedPackRedirect(location) ?: return false
                conn.disconnect()
                conn = (redirectUri.toURL().openConnection() as HttpURLConnection)
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 15_000
                conn.readTimeout = 60_000
                conn.setRequestProperty("User-Agent", "RailTrace/${BuildConfig.VERSION_NAME} (Android)")
                code = conn.responseCode
            }
            if (code !in 200..299) return false
            val contentLength = conn.contentLengthLong.takeIf { it > 0L } ?: expectedBytes
            if (contentLength > maxBytes || (expectedBytes > 0 && contentLength > 0 && contentLength != expectedBytes)) return false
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
            expectedBytes <= 0L || total == expectedBytes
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
                        .put(round(s.lat * 1000) / 1000)
                        .put(round(s.lng * 1000) / 1000)
                        .put(maxOf(150.0, round(s.acc * 10.0) / 10.0))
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
            fun count(name: String): Int {
                val value = j.get(name) as? Number ?: error("Invalid count")
                val n = value.toDouble()
                require(n.isFinite() && n % 1.0 == 0.0 && n in 0.0..fallbackAccepted.toDouble())
                return n.toInt()
            }
            val accepted = count("accepted")
            val duplicates = count("duplicates")
            val rejected = count("rejected")
            require(accepted + duplicates + rejected == fallbackAccepted)
            UploadOutcome(accepted, duplicates, rejected)
        } catch (_: Exception) {
            UploadOutcome(0, error = "Invalid upload acknowledgement; kept queued samples")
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
            if (!TransportPolicy.validPack(version, j.optString("sha256"), j.optLong("size", 0L)) || url.isBlank()) {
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
