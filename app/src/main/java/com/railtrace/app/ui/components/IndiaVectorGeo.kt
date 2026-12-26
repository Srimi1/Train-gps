package com.railtrace.app.ui.components

/** Offline cartography for the onboard route map. */
internal object IndiaVectorGeo {

    data class GeoPoint(val lat: Double, val lng: Double)

    /** Clean high-detail 2D vector outline of India (closed polygon). */
    val indiaOutline: List<GeoPoint> = listOf(
        GeoPoint(8.08, 77.55), GeoPoint(9.20, 76.45), GeoPoint(10.80, 75.90),
        GeoPoint(12.90, 74.82), GeoPoint(15.40, 73.78), GeoPoint(17.70, 73.12),
        GeoPoint(19.08, 72.82), GeoPoint(20.70, 72.90), GeoPoint(21.65, 72.25),
        GeoPoint(21.10, 70.10), GeoPoint(22.45, 68.95), GeoPoint(23.70, 68.60),
        GeoPoint(24.30, 70.95), GeoPoint(25.70, 70.50), GeoPoint(26.95, 69.55),
        GeoPoint(28.10, 70.70), GeoPoint(29.95, 73.85), GeoPoint(31.65, 74.55),
        GeoPoint(32.75, 74.75), GeoPoint(34.50, 74.10), GeoPoint(35.80, 76.20),
        GeoPoint(35.40, 77.95), GeoPoint(34.15, 78.90), GeoPoint(32.55, 78.75),
        GeoPoint(31.20, 79.05), GeoPoint(30.25, 80.25), GeoPoint(28.85, 80.10),
        GeoPoint(27.55, 83.25), GeoPoint(26.55, 87.25), GeoPoint(27.90, 88.15),
        GeoPoint(27.95, 88.90), GeoPoint(26.95, 89.80), GeoPoint(27.75, 92.10),
        GeoPoint(29.10, 95.85), GeoPoint(28.10, 97.30), GeoPoint(26.80, 95.80),
        GeoPoint(25.10, 94.75), GeoPoint(23.70, 93.35), GeoPoint(22.05, 92.65),
        GeoPoint(23.60, 91.20), GeoPoint(25.15, 90.00), GeoPoint(25.20, 88.85),
        GeoPoint(22.05, 88.95), GeoPoint(21.55, 87.35), GeoPoint(20.30, 86.70),
        GeoPoint(19.35, 85.05), GeoPoint(17.70, 83.30), GeoPoint(16.15, 81.20),
        GeoPoint(14.45, 80.15), GeoPoint(13.08, 80.30), GeoPoint(11.10, 79.85),
        GeoPoint(10.28, 79.85), GeoPoint(9.28, 79.30), GeoPoint(8.75, 78.15),
        GeoPoint(8.08, 77.55),
    )

    /** Subtle interior regional reference lines (clean 2D cartography dividers). */
    val interiorContours: List<List<GeoPoint>> = listOf(
        // Deccan / Western Ghats ridge line
        listOf(GeoPoint(20.9, 73.7), GeoPoint(18.5, 73.9), GeoPoint(15.8, 74.5), GeoPoint(12.9, 75.7), GeoPoint(9.9, 77.1)),
        // Indo-Gangetic plain spine
        listOf(GeoPoint(30.4, 77.6), GeoPoint(28.6, 78.5), GeoPoint(26.8, 81.0), GeoPoint(25.4, 83.8), GeoPoint(24.9, 86.9), GeoPoint(22.6, 88.3)),
        // Central Vindhya / Narmada line
        listOf(GeoPoint(21.7, 72.9), GeoPoint(22.1, 75.6), GeoPoint(22.9, 78.8), GeoPoint(23.2, 81.8)),
        // Eastern plateau contour
        listOf(GeoPoint(22.6, 86.2), GeoPoint(20.5, 84.3), GeoPoint(18.5, 82.1), GeoPoint(16.5, 80.4)),
    )

    val sriLanka: List<GeoPoint> = listOf(
        GeoPoint(9.75, 80.02), GeoPoint(8.55, 81.25), GeoPoint(6.85, 81.82),
        GeoPoint(5.95, 80.55), GeoPoint(6.95, 79.82), GeoPoint(8.95, 79.85),
        GeoPoint(9.75, 80.02),
    )
}
