package com.railtrace.app.sync

import java.net.URI
import java.util.Locale

/** Fail-closed URL and pack metadata checks shared by the network and install boundaries. */
object TransportPolicy {
    private val versionPattern = Regex("[0-9]{4}\\.(?:[1-9]|1[0-2])\\.[1-9][0-9]{0,7}")
    private val hashPattern = Regex("[0-9a-fA-F]{64}")
    private val githubReleasePackPath =
        Regex("^/Srimi1/Train-gps/releases/download/[A-Za-z0-9._-]+/[A-Za-z0-9._-]+\\.db$")
    const val MAX_PACK_BYTES = 400L * 1024 * 1024
    const val MAX_RESPONSE_BYTES = 256 * 1024

    private fun endpoint(value: String, allowLocalHttp: Boolean): URI? = try {
        val uri = URI(value)
        val host = uri.host?.lowercase(Locale.ROOT)
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        val local = host in setOf("localhost", "127.0.0.1", "10.0.2.2", "[::1]")
        if (host.isNullOrEmpty() || uri.isOpaque || uri.rawUserInfo != null || uri.rawFragment != null ||
            uri.port !in -1..65535 ||
            (scheme != "https" && !(allowLocalHttp && local && scheme == "http"))
        ) null else uri
    } catch (_: Exception) { null }

    fun normalizeBackend(value: String, allowLocalHttp: Boolean = false): String? {
        val trimmed = value.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ""
        val uri = endpoint(trimmed, allowLocalHttp) ?: return null
        if (uri.rawQuery != null) return null
        return uri.toASCIIString()
    }

    fun sameOrigin(a: URI, b: URI): Boolean {
        fun normalizedPort(uri: URI) = if (uri.port == -1) {
            if (uri.scheme.equals("https", true)) 443 else 80
        } else uri.port
        return a.scheme.equals(b.scheme, true) && a.host.equals(b.host, true) &&
            normalizedPort(a) == normalizedPort(b)
    }

    fun isTrustedPackSource(base: URI, candidate: URI): Boolean {
        if (sameOrigin(base, candidate)) return true
        val portOk = candidate.port == -1 || candidate.port == 443
        return candidate.scheme.equals("https", true) &&
            portOk &&
            candidate.host.equals("github.com", true) &&
            candidate.rawUserInfo == null &&
            candidate.rawQuery == null &&
            candidate.rawFragment == null &&
            githubReleasePackPath.matches(candidate.rawPath ?: "")
    }

    fun isTrustedPackRedirect(location: String): URI? {
        val uri = endpoint(location, allowLocalHttp = false) ?: return null
        val portOk = uri.port == -1 || uri.port == 443
        val host = uri.host ?: return null
        return if (portOk && (
                host.equals("objects.githubusercontent.com", true) ||
                    host.equals("release-assets.githubusercontent.com", true)
                )
        ) uri else null
    }

    /** Relative filenames stay on the configured backend. Absolute pack URLs must be HTTPS;
     * local HTTP is allowed only in debug builds and only for the explicitly configured host. */
    fun downloadUri(base: String, location: String, allowLocalHttp: Boolean = false): URI? {
        return try {
            val baseUri = endpoint(base, allowLocalHttp) ?: return null
            val requested = URI(location)
            val resolved = if (requested.isAbsolute) requested else {
                if (requested.rawAuthority != null) return null
                if (location.startsWith("/")) baseUri.resolve(requested)
                else URI(base.trimEnd('/') + "/").resolve(requested)
            }
            val result = endpoint(resolved.toASCIIString(), allowLocalHttp) ?: return null
            if (result.scheme.equals("http", true) && !sameOrigin(baseUri, result)) null else result
        } catch (_: Exception) { null }
    }

    fun validVersion(v: String): Boolean {
        if (!versionPattern.matches(v)) return false
        val parts = v.split('.').map { it.toInt() }
        return parts[0] in 2020..9999 && parts[1] in 1..12 && parts[2] > 0
    }

    /** The update channel uses YYYY.M.sequence. Never let an older pack replace bundled data. */
    fun newerThan(candidate: String, current: String): Boolean {
        if (!validVersion(candidate) || !validVersion(current)) return false
        val a = candidate.split('.').map { it.toInt() }
        val b = current.split('.').map { it.toInt() }
        for (i in a.indices) if (a[i] != b[i]) return a[i] > b[i]
        return false
    }

    fun validPack(version: String, hash: String, size: Long): Boolean =
        validVersion(version) && hashPattern.matches(hash) && size in 1..MAX_PACK_BYTES
}
