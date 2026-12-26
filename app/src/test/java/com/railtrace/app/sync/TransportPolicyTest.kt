package com.railtrace.app.sync

import org.junit.Assert.*
import org.junit.Test
import java.net.URI

class TransportPolicyTest {
    @Test fun backendRequiresHttpsAndDebugLocalOnly() {
        assertEquals("https://api.example.org/v1", TransportPolicy.normalizeBackend(" https://api.example.org/v1/ "))
        assertEquals("", TransportPolicy.normalizeBackend(""))
        assertNull(TransportPolicy.normalizeBackend("http://example.org"))
        assertNull(TransportPolicy.normalizeBackend("http://example.org", true))
        assertNull(TransportPolicy.normalizeBackend("http://10.0.2.2", false))
        assertEquals("http://10.0.2.2:8787", TransportPolicy.normalizeBackend("http://10.0.2.2:8787", true))
        for (bad in listOf("file:///tmp/location", "https://real.example@evil.example", "https://real.example/#fragment", "https://real.example/?token=secret")) {
            assertNull(bad, TransportPolicy.normalizeBackend(bad))
        }
    }

    @Test fun packURLsAndVersionsFailClosed() {
        val base = "https://api.example.org/v1"
        assertNull(TransportPolicy.downloadUri(base, "http://api.example.org/file"))
        assertNull(TransportPolicy.downloadUri(base, "//other.example/file"))
        assertNull(TransportPolicy.downloadUri(base, "https://api.example.org@other.example/file"))
        assertNotNull(TransportPolicy.downloadUri(base, "rail.db"))
        assertTrue(TransportPolicy.sameOrigin(URI(base), URI("https://api.example.org:443/file")))
        assertFalse(TransportPolicy.sameOrigin(URI(base), URI("https://api.example.org.evil.test/file")))
        assertFalse(TransportPolicy.sameOrigin(URI(base), URI("https://other.example/file")))
        assertTrue(TransportPolicy.isTrustedPackSource(URI(base), URI("https://api.example.org/rail.db")))
        assertTrue(
            TransportPolicy.isTrustedPackSource(
                URI(base),
                URI("https://github.com/Srimi1/Train-gps/releases/download/db-2026.12.4/rail.db"),
            ),
        )
        for (bad in listOf(
            "https://github.com/other/Train-gps/releases/download/db-2026.12.4/rail.db",
            "https://github.com/Srimi1/Train-gps/releases/download/v2.2.0/app-release.apk",
            "https://github.com/Srimi1/Train-gps/releases/download/db-2026.12.4/rail.db?x=1",
            "http://github.com/Srimi1/Train-gps/releases/download/db-2026.12.4/rail.db",
            "https://github.com:8443/Srimi1/Train-gps/releases/download/db-2026.12.4/rail.db",
            "https://user@github.com/Srimi1/Train-gps/releases/download/db-2026.12.4/rail.db",
        )) {
            assertFalse(bad, TransportPolicy.isTrustedPackSource(URI(base), URI(bad)))
        }
        assertNotNull(
            TransportPolicy.isTrustedPackRedirect(
                "https://objects.githubusercontent.com/github-production-release-asset/12345/abc",
            ),
        )
        assertNotNull(
            TransportPolicy.isTrustedPackRedirect(
                "https://release-assets.githubusercontent.com/github-production-release-asset/12345/abc",
            ),
        )
        for (badRedirect in listOf(
            "http://objects.githubusercontent.com/github-production-release-asset/12345/abc",
            "https://evil.example/rail.db",
            "https://user@objects.githubusercontent.com/asset",
            "https://objects.githubusercontent.com:8443/asset",
        )) {
            assertNull(badRedirect, TransportPolicy.isTrustedPackRedirect(badRedirect))
        }
        assertFalse(TransportPolicy.validPack("../../foo", "a".repeat(64), 4096L))
        assertFalse(TransportPolicy.validPack("2026.12.3", "", 4096L))
        assertFalse(TransportPolicy.validPack("2026.12.3", "x".repeat(64), 4096L))
        assertFalse(TransportPolicy.validPack("2026.12.3", "a".repeat(64), Long.MAX_VALUE))
        assertFalse(TransportPolicy.validPack("2026.12.3", "a".repeat(64), 0L))
        assertTrue(TransportPolicy.validPack("2026.12.3", "a".repeat(64), 4096L))
        assertFalse(TransportPolicy.newerThan("2026.12.2", "2026.12.3"))
        assertFalse(TransportPolicy.newerThan("2026.12.3", "2026.12.3"))
        assertTrue(TransportPolicy.newerThan("2026.12.10", "2026.12.3"))
        assertTrue(TransportPolicy.newerThan("2027.1.1", "2026.12.3"))
    }

    @Test fun uploadAcknowledgementMustAccountForAllSamples() {
        for (bad in listOf("{}", "<html>OK</html>", """{"accepted":10,"duplicates":0,"rejected":0}""",
            """{"accepted":-1,"duplicates":2,"rejected":0}""", """{"accepted":1.5,"duplicates":0,"rejected":0}""",
            """{"accepted":"1","duplicates":0,"rejected":0}""")) {
            val result = BackendClient.parseUploadResponse(bad, 1)
            assertEquals(0, result.uploaded)
            assertNotNull(result.error)
        }
        val result = BackendClient.parseUploadResponse("""{"accepted":0,"duplicates":1,"rejected":0}""", 1)
        assertEquals(1, result.duplicates)
        assertNull(result.error)
        assertNull(BackendClient.parsePackInfo("""{"version":"2026.12.4","url":"https://api.example.org/rail.db","size":4096}"""))
    }
}
