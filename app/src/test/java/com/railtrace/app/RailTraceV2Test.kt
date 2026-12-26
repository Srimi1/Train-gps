package com.railtrace.app

import com.railtrace.app.data.RailRepository
import com.railtrace.app.data.SurveySample
import com.railtrace.app.data.TrainSummary
import com.railtrace.app.engine.RouteStop
import com.railtrace.app.engine.TrainRoute
import com.railtrace.app.sync.BackendClient
import com.railtrace.app.tracking.RideText
import com.railtrace.app.ui.Fmt
import com.railtrace.app.ui.TrainCategoryFilter
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM tests for RailTrace v2.0.0 additions:
 *  - Supabase BackendClient JSON payload encoding & response parsing
 *  - Nearest GPS stop finder & Haversine distance calculation
 *  - Train category filtering & railway timetable formatting
 */
class RailTraceV2Test {

    @Test
    fun backendClient_encodesSamplesPayload_withExpectedCompactSchema() {
        val samples = listOf(
            SurveySample(
                id = 1L,
                radio = 2,
                mnc = 45,
                area = 4001,
                cell = 123456L,
                lat = 19.0760904,
                lng = 72.8774261,
                acc = 12.34,
                ts = 1798200000000L,
            ),
        )
        val jsonStr = BackendClient.encodeSamplesPayload("device-abc-12345", "2.0.0", samples)
        val root = JSONObject(jsonStr)
        assertEquals("device-abc-12345", root.getString("device_id"))
        assertEquals("2.0.0", root.getString("app_version"))
        val arr = root.getJSONArray("samples")
        assertEquals(1, arr.length())
        val tuple = arr.getJSONArray(0)
        assertEquals(8, tuple.length())
        assertEquals(2, tuple.getInt(0))
        assertEquals(45, tuple.getInt(1))
        assertEquals(4001, tuple.getInt(2))
        assertEquals(123456L, tuple.getLong(3))
        assertEquals(19.076, tuple.getDouble(4), 1e-6)
        assertEquals(72.877, tuple.getDouble(5), 1e-6)
        assertEquals(150.0, tuple.getDouble(6), 1e-2)
        assertEquals(1798200000000L, tuple.getLong(7))
    }

    @Test
    fun backendClient_parsesUploadStatsPackAndHealthResponses() {
        val upload = BackendClient.parseUploadResponse(
            """{"accepted":12,"duplicates":3,"rejected":1}""",
            fallbackAccepted = 16,
        )
        assertEquals(12, upload.uploaded)
        assertEquals(3, upload.duplicates)
        assertEquals(1, upload.rejected)
        assertNull(upload.error)

        val stats = BackendClient.parseStatsResponse(
            """{"service":"railtrace-supabase","samples":420,"devices":14,"towers":289,"pack_version":"2026.12.3"}""",
        )
        assertNotNull(stats)
        assertEquals(420L, stats!!.samples)
        assertEquals(14L, stats.devices)
        assertEquals(289L, stats.towers)
        assertEquals("2026.12.3", stats.packVersion)

        val statsNullPack = BackendClient.parseStatsResponse(
            """{"service":"railtrace-supabase","samples":0,"devices":0,"towers":0,"pack_version":null}""",
        )
        assertNotNull(statsNullPack)
        assertNull(statsNullPack!!.packVersion)

        val pack = BackendClient.parsePackInfo(
            """{"version":"2026.12.3","url":"https://example.supabase.co/storage/v1/object/public/db-packs/rail.db","sha256":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","size":95000000,"notes":"Updated towers"}""",
        )
        assertNotNull(pack)
        assertEquals("2026.12.3", pack!!.version)
        assertEquals(95000000L, pack.size)

        assertNull(BackendClient.parsePackInfo("""{"error":"no_pack"}"""))

        assertEquals(
            "railtrace-supabase v2.0.0",
            BackendClient.parseHealthSummary("""{"ok":true,"service":"railtrace-supabase","version":"2.0.0"}"""),
        )
    }

    @Test
    fun nearestStopFinder_identifiesClosestGeocodedStation() {
        val route = TrainRoute(
            trainNo = "12951",
            name = "Mumbai Rajdhani",
            type = "Raj",
            stops = listOf(
                RouteStop(0, "MMCT", "Mumbai Central", 1, null, 0, 0.0, 18.9690, 72.8193),
                RouteStop(1, "ST", "Surat", 1, 180, 185, 263.0, 21.2049, 72.8407),
                RouteStop(2, "BRC", "Vadodara Jn", 1, 265, 275, 392.0, 22.3106, 73.1810),
                RouteStop(3, "NDLS", "New Delhi", 2, 940, 940, 1386.0, 28.6429, 77.2191),
            ),
            totalKm = 1386.0,
            originDepClockMin = 1020,
            durationMin = 940,
        )

        // Coordinates right near Vadodara Jn
        val found = RailRepository.findNearestStopIndex(route, 22.307, 73.180)
        assertNotNull(found)
        assertEquals(2, found!!.first)
        assertTrue("distance to BRC should be < 2 km", found.second < 2.0)

        // Mumbai to New Delhi haversine should be ~1140-1170 km
        val dist = RailRepository.haversineKm(18.9690, 72.8193, 28.6429, 77.2191)
        assertTrue("MMCT to NDLS great-circle km should be ~1150 km but was $dist", dist in 1120.0..1180.0)
    }

    @Test
    fun categoryFilters_andFormatHelpers_matchRailDbTypes() {
        val raj = TrainSummary("12951", "Mumbai Rajdhani", "Raj", "MMCT", "Mumbai", "NDLS", "New Delhi", 1386.0, 940, 1020, 520, 7)
        val sf = TrainSummary("12904", "Golden Temple Mail", "SF", "MMCT", "Mumbai", "ASR", "Amritsar", 1893.0, 1945, 1105, 1410, 35)
        val exp = TrainSummary("11057", "Dadar Amritsar Exp", "Exp", "DR", "Dadar", "ASR", "Amritsar", 1900.0, 2400, 1410, 990, 82)
        val pass = TrainSummary("59001", "Virar Passenger", "Pass", "VR", "Virar", "ST", "Surat", 200.0, 310, 300, 610, 28)

        val favs = setOf("12951")
        assertTrue(TrainCategoryFilter.PREMIUM.matches(raj, favs))
        assertFalse(TrainCategoryFilter.PREMIUM.matches(sf, favs))
        assertTrue(TrainCategoryFilter.SUPERFAST.matches(sf, favs))
        assertTrue(TrainCategoryFilter.EXPRESS.matches(exp, favs))
        assertTrue(TrainCategoryFilter.PASSENGER.matches(pass, favs))
        assertTrue(TrainCategoryFilter.FAVORITES.matches(raj, favs))
        assertFalse(TrainCategoryFilter.FAVORITES.matches(sf, favs))

        assertEquals("Rajdhani", Fmt.categoryLabel("Raj"))
        assertEquals("Vande Bharat", Fmt.categoryLabel("VB"))
        assertEquals("Amrit Bharat", Fmt.categoryLabel("AB"))
        assertEquals("Namo Bharat", Fmt.categoryLabel("NaMo"))
        assertEquals("Superfast", Fmt.categoryLabel("SF"))
        assertEquals("10m halt", Fmt.haltDuration(180, 190))
        assertNull(Fmt.haltDuration(180, 180))
        assertEquals("00:40", Fmt.scheduleClock(1020, 460))
        assertEquals(" +1d", Fmt.daySuffix(1020, 460))
        assertEquals("in ~18 min", RideText.countdownText(1_000_000L + 18 * 60_000L, 1_000_000L))
        assertEquals("+6m", RideText.shortDelayBadge(6))
        assertEquals("On time", RideText.shortDelayBadge(1))

        val vb = TrainSummary(
            trainNo = "22439",
            name = "NDLS SVDK Vande Bharat",
            type = "VB",
            fromCode = "NDLS",
            fromName = "New Delhi",
            toCode = "SVDK",
            toName = "Katra",
            distanceKm = 655.0,
            durationMin = 500,
            depClock = 360,
            arrClock = 860,
            nStops = 7,
            runDaysMask = 123, // Daily except Wednesday (4)
        )
        val ab = TrainSummary("15557", "Amrit Bharat Exp", "AB", "DBG", "Darbhanga", "ANVT", "Anand Vihar", 1137.0, 1240, 900, 700, 18, runDaysMask = 1 or 8)
        assertTrue(TrainCategoryFilter.PREMIUM.matches(vb, favs))
        assertTrue(TrainCategoryFilter.SUPERFAST.matches(ab, favs))
    }

    @Test
    fun runDaysDecoding_dayShift_andOverlayGating_behaveCorrectly() {
        // 22439: mask 123 = all days except Wednesday (bit 2 -> value 4, ISO day 3)
        val vb = TrainSummary(
            "22439", "Vande Bharat", "VB", "NDLS", "New Delhi", "SVDK", "Katra",
            655.0, 500, 360, 860, 7, runDaysMask = 123,
        )
        assertTrue(vb.runsOnIsoDay(1)) // Mon
        assertTrue(vb.runsOnIsoDay(2)) // Tue
        assertFalse(vb.runsOnIsoDay(3)) // Wed
        assertTrue(vb.runsOnIsoDay(7)) // Sun
        assertFalse(vb.isDaily)
        assertEquals("Ex Wed", Fmt.runDaysShort(123))
        assertEquals("Daily", Fmt.runDaysShort(127))
        assertEquals("Mon, Thu", Fmt.runDaysShort(1 or 8))
        assertEquals("", Fmt.runDaysShort(null))

        // Unknown run_days (legacy pack without column) defaults to running on any day
        val legacy = vb.copy(runDaysMask = null)
        assertTrue(legacy.isDaily)
        assertTrue(legacy.runsOn(java.time.LocalDate.of(2026, 12, 23))) // Wednesday

        // Boarding on Day 2 (+1 day offset): origin Mon(1) + Sun(64) -> Tue(2) + Mon(1) = 3
        assertEquals(3, RailRepository.shiftRunDaysMask(1 or 64, dayOffset = 1))
        assertEquals(127, RailRepository.shiftRunDaysMask(127, dayOffset = 2))
        assertNull(RailRepository.shiftRunDaysMask(null, dayOffset = 1))

        // Overlay runs strictly on base 2026.12.2 and skips rebuilt 2026.12.4+ catalogs
        assertTrue(com.railtrace.app.data.RailDb.requiresBundledOverlay("2026.12.2"))
        assertFalse(com.railtrace.app.data.RailDb.requiresBundledOverlay("2026.12.4"))
        assertFalse(com.railtrace.app.data.RailDb.requiresBundledOverlay(null))
    }
}
