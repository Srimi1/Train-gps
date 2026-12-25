package com.railtrace.app.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.railtrace.app.engine.RideSnapshot
import com.railtrace.app.engine.TrainRoute
import com.railtrace.app.ui.theme.RailTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

private data class Vec3(val x: Float, val y: Float, val z: Float)

private data class GeoHub(val code: String, val lat: Double, val lng: Double)

private object GlobeGeoData {
    // Detailed India coastline polygon (lat, lng) for crisp recognition at both 1x and zoomed-in views
    val indiaOutline: List<Pair<Double, Double>> = listOf(
        35.5 to 74.0, 34.5 to 77.8, 32.5 to 79.0, 30.2 to 80.5, 28.0 to 81.5,
        27.4 to 88.2, 28.1 to 92.0, 28.4 to 96.5, 26.8 to 95.5, 24.0 to 94.3,
        22.0 to 92.8, 22.3 to 89.0, 21.6 to 87.8, 19.8 to 85.8, 17.7 to 83.3,
        15.8 to 80.3, 13.1 to 80.3, 10.3 to 79.8, 8.1 to 77.5, 9.9 to 76.2,
        12.9 to 74.8, 15.4 to 73.8, 19.0 to 72.8, 21.6 to 72.5, 20.8 to 70.4,
        22.5 to 68.9, 23.6 to 68.4, 24.4 to 71.0, 27.0 to 70.5, 30.2 to 73.8,
        32.8 to 74.5, 35.5 to 74.0,
    )

    val sriLanka: List<Pair<Double, Double>> = listOf(
        9.8 to 80.1, 8.6 to 81.2, 6.1 to 81.2, 6.0 to 80.2, 7.2 to 79.8, 9.0 to 79.9, 9.8 to 80.1,
    )

    // Simplified surrounding continents so 360° globe spinning reveals the entire Earth!
    val eurasia: List<Pair<Double, Double>> = listOf(
        36.0 to -9.0, 43.0 to -9.0, 48.0 to -4.0, 51.0 to 2.0, 58.0 to 6.0,
        68.0 to 16.0, 70.0 to 28.0, 68.0 to 44.0, 72.0 to 72.0, 73.0 to 105.0,
        68.0 to 140.0, 65.0 to 172.0, 56.0 to 162.0, 44.0 to 136.0, 38.0 to 127.0,
        32.0 to 122.0, 22.0 to 114.0, 14.0 to 109.0, 10.0 to 105.0, 13.0 to 100.0,
        2.0 to 103.0, 7.0 to 99.0, 16.0 to 97.0, 22.0 to 92.0, 28.0 to 97.0,
        34.0 to 78.0, 36.0 to 70.0, 25.0 to 62.0, 27.0 to 56.0, 30.0 to 48.0,
        21.0 to 59.0, 13.0 to 45.0, 28.0 to 34.0, 36.0 to 36.0, 41.0 to 28.0,
        38.0 to 23.0, 44.0 to 13.0, 41.0 to 16.0, 38.0 to 12.0, 43.0 to 5.0, 36.0 to -5.0, 36.0 to -9.0,
    )

    val africa: List<Pair<Double, Double>> = listOf(
        35.8 to -5.8, 37.0 to 10.5, 31.2 to 32.3, 22.0 to 37.0, 11.8 to 51.3,
        2.0 to 45.3, -10.0 to 40.5, -25.0 to 33.0, -34.4 to 18.5, -22.0 to 14.0,
        -6.0 to 12.0, 4.5 to 9.5, 5.0 to -4.0, 10.0 to -15.0, 21.0 to -17.0,
        33.5 to -7.8, 35.8 to -5.8,
    )

    val northAmerica: List<Pair<Double, Double>> = listOf(
        70.0 to -160.0, 68.0 to -130.0, 62.0 to -92.0, 58.0 to -64.0, 46.0 to -60.0,
        40.0 to -74.0, 25.0 to -80.0, 29.0 to -90.0, 20.0 to -87.0, 15.0 to -84.0,
        9.0 to -79.0, 15.0 to -93.0, 23.0 to -106.0, 32.0 to -117.0, 48.0 to -125.0,
        60.0 to -148.0, 70.0 to -160.0,
    )

    val southAmerica: List<Pair<Double, Double>> = listOf(
        11.0 to -74.0, 10.0 to -62.0, 0.0 to -50.0, -6.0 to -35.0, -23.0 to -43.0,
        -35.0 to -57.0, -54.0 to -68.0, -45.0 to -75.0, -18.0 to -71.0, -5.0 to -81.0,
        5.0 to -77.0, 11.0 to -74.0,
    )

    val australia: List<Pair<Double, Double>> = listOf(
        -12.0 to 131.0, -11.0 to 142.0, -20.0 to 149.0, -34.0 to 151.0, -38.0 to 144.0,
        -35.0 to 136.0, -34.0 to 115.0, -22.0 to 114.0, -15.0 to 124.0, -12.0 to 131.0,
    )

    val majorIndiaHubs: List<GeoHub> = listOf(
        GeoHub("NDLS", 28.6429, 77.2191),
        GeoHub("MMCT", 18.9690, 72.8193),
        GeoHub("HWH", 22.5839, 88.3426),
        GeoHub("MAS", 13.0827, 80.2750),
        GeoHub("SBC", 12.9781, 77.5697),
        GeoHub("ADI", 23.0268, 72.6010),
        GeoHub("SC", 17.4344, 78.5013),
        GeoHub("PNBE", 25.6030, 85.1376),
    )

    // Iconic Indian Railways Golden Quadrilateral + Diagonal showcase corridors
    val showcaseArcs: List<Pair<GeoHub, GeoHub>> = listOf(
        majorIndiaHubs[0] to majorIndiaHubs[1], // NDLS - MMCT
        majorIndiaHubs[0] to majorIndiaHubs[2], // NDLS - HWH
        majorIndiaHubs[1] to majorIndiaHubs[3], // MMCT - MAS
        majorIndiaHubs[2] to majorIndiaHubs[3], // HWH - MAS
        majorIndiaHubs[0] to majorIndiaHubs[4], // NDLS - SBC
        majorIndiaHubs[1] to majorIndiaHubs[2], // MMCT - HWH
    )

    val continents: List<List<Pair<Double, Double>>> = listOf(
        eurasia, africa, northAmerica, southAmerica, australia,
    )
}

private fun latLngToUnit(latDeg: Double, lngDeg: Double, alt: Float = 1f): Vec3 {
    val lat = latDeg * PI / 180.0
    val lng = lngDeg * PI / 180.0
    val cl = cos(lat)
    return Vec3(
        x = (cl * sin(lng) * alt).toFloat(),
        y = (-sin(lat) * alt).toFloat(),
        z = (cl * cos(lng) * alt).toFloat(),
    )
}

private fun rotatePoint(v: Vec3, yawRad: Double, pitchRad: Double): Vec3 {
    // Rotate around Y axis by -yaw (brings target longitude to front +Z)
    val cy = cos(yawRad)
    val sy = sin(yawRad)
    val x1 = (v.x * cy - v.z * sy).toFloat()
    val z1 = (v.x * sy + v.z * cy).toFloat()
    // Rotate around X axis by pitch (brings target latitude to center)
    val cp = cos(pitchRad)
    val sp = sin(pitchRad)
    val y2 = (v.y * cp - z1 * sp).toFloat()
    val z2 = (v.y * sp + z1 * cp).toFloat()
    return Vec3(x1, y2, z2)
}

/**
 * 100% Native 60fps Interactive 360° 3D Spinning Globe styled in MySkap Deep Royal Navy (`#0D347F`),
 * Electric Cobalt (`#145CFF`), Luminous Sky Glow (`#52B8FC`), and Warm Amber (`#FFCC54`).
 *
 * - Drag freely in 360° (`yaw` + `pitch`) and pinch-to-zoom (`1.0x..4.2x`).
 * - When [route] is null (Home Showcase), renders India's golden railway corridors with animated
 *   luminous pulses orbiting above the 3D sphere.
 * - When [route] is provided (Live Ride 3D Globe), drapes the actual train's `(lat, lng)` track
 *   directly on the 3D Earth with live pulsing train beacon and next-stop callout!
 */
@Composable
fun Interactive360Globe(
    modifier: Modifier = Modifier,
    route: TrainRoute? = null,
    snapshot: RideSnapshot? = null,
    initialZoom: Float = 1.65f,
    autoRotateDefault: Boolean = true,
    showControls: Boolean = true,
) {
    val colors = RailTheme.colors
    val reducedMotion = rememberReducedMotion()
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val isResumed = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)

    // Default orientation centered on India (21.5°N, 78.9°E)
    val focusLatLng = remember(route?.trainNo, snapshot?.progressKm) {
        val r = route
        if (r != null) {
            val geocoded = r.stops.filter { it.lat != null && it.lng != null }
            val prog = snapshot?.progressKm ?: 0.0
            val near = geocoded.minByOrNull { kotlin.math.abs(it.distanceKm - prog) }
            if (near?.lat != null && near.lng != null) near.lat to near.lng else 21.5 to 78.9
        } else {
            21.5 to 78.9
        }
    }

    var yawDeg by remember(route?.trainNo) { mutableFloatStateOf(focusLatLng.second.toFloat()) }
    var pitchDeg by remember(route?.trainNo) { mutableFloatStateOf(focusLatLng.first.toFloat()) }
    var zoom by remember(route?.trainNo) { mutableFloatStateOf(initialZoom) }
    var autoSpin by remember(route?.trainNo) { mutableStateOf(autoRotateDefault && !reducedMotion) }
    var dragging by remember { mutableStateOf(false) }

    // Continuous 60fps smooth rotation loop (pauses cleanly when offscreen, dragging, or reduced motion)
    LaunchedEffect(autoSpin, dragging, isResumed, reducedMotion) {
        if (!autoSpin || dragging || !isResumed || reducedMotion) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dtSec = ((now - lastNanos) / 1_000_000_000.0).toFloat().coerceAtMost(0.05f)
                    yawDeg = (yawDeg + dtSec * 14f) % 360f
                }
                lastNanos = now
            }
        }
    }

    // Pulse phase for luminous orbital train arcs & live beacon
    val pulsePhase = if (!reducedMotion && isResumed) {
        val inf = rememberInfiniteTransition(label = "globePulse")
        inf.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
            label = "globePulseVal",
        ).value
    } else 0.4f

    // Precompute active route points if present
    val routeStopsGeo = remember(route?.trainNo, route?.stops?.size) {
        route?.stops?.mapIndexedNotNull { idx, st ->
            if (st.lat != null && st.lng != null) Triple(idx, st, latLngToUnit(st.lat, st.lng, 1.004f)) else null
        }.orEmpty()
    }

    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF0E3E99), Color(0xFF092259), Color(0xFF061333)),
                    center = Offset(180f, 120f),
                    radius = 900f,
                ),
            ),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(route?.trainNo) {
                    detectTransformGestures { _, pan, zoomChange, _ ->
                        dragging = true
                        autoSpin = false
                        val sensitivity = 0.28f / zoom.coerceAtLeast(1f)
                        yawDeg = (yawDeg - pan.x * sensitivity + 360f) % 360f
                        pitchDeg = (pitchDeg + pan.y * sensitivity).coerceIn(-68f, 68f)
                        zoom = (zoom * zoomChange).coerceIn(0.85f, 4.5f)
                    }
                },
        ) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val baseR = min(size.width, size.height) * 0.41f
            val r = baseR * zoom
            val yawRad = yawDeg * PI / 180.0
            val pitchRad = pitchDeg * PI / 180.0

            fun project(v: Vec3): Pair<Offset, Float> {
                val rot = rotatePoint(v, yawRad, pitchRad)
                return Offset(cx + rot.x * r, cy + rot.y * r) to rot.z
            }

            // 1. Subtle deep-space starfield dots in corners
            val starColor = Color(0xFFBCE4FF).copy(alpha = 0.22f)
            val stars = listOf(
                0.08f to 0.14f, 0.19f to 0.08f, 0.86f to 0.12f, 0.92f to 0.28f,
                0.11f to 0.82f, 0.88f to 0.84f, 0.77f to 0.18f, 0.24f to 0.89f,
            )
            for ((sx, sy) in stars) {
                drawCircle(starColor, radius = 1.6.dp.toPx(), center = Offset(size.width * sx, size.height * sy))
            }

            // 2. Outer atmospheric MySkap sky-blue glow ring
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF52B8FC).copy(alpha = 0.34f),
                        Color(0xFF145CFF).copy(alpha = 0.14f),
                        Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = r * 1.24f,
                ),
                radius = r * 1.24f,
                center = Offset(cx, cy),
            )

            // 3. 3D Shaded Globe Ocean Sphere (MySkap Deep Royal Navy gradient)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF1858D6),
                        Color(0xFF0D347F),
                        Color(0xFF071B47),
                    ),
                    center = Offset(cx - r * 0.28f, cy - r * 0.28f),
                    radius = r * 1.25f,
                ),
                radius = r,
                center = Offset(cx, cy),
            )

            // 4. 3D Graticule Latitude Parallels & Longitude Meridians
            val gridColor = Color(0xFF8ED3FF).copy(alpha = 0.18f)
            // Latitude lines (-60, -30, 0, 30, 60)
            for (latDeg in listOf(-60, -30, 0, 30, 60)) {
                val path = Path()
                var started = false
                for (lng in -180..180 step 8) {
                    val (pt, z) = project(latLngToUnit(latDeg.toDouble(), lng.toDouble()))
                    if (z > 0f) {
                        if (!started) {
                            path.moveTo(pt.x, pt.y)
                            started = true
                        } else {
                            path.lineTo(pt.x, pt.y)
                        }
                    } else {
                        started = false
                    }
                }
                drawPath(
                    path,
                    color = if (latDeg == 0) Color(0xFF8ED3FF).copy(alpha = 0.30f) else gridColor,
                    style = Stroke(width = if (latDeg == 0) 1.3.dp.toPx() else 0.9.dp.toPx()),
                )
            }
            // Longitude meridians every 30°
            for (lngDeg in -150..180 step 30) {
                val path = Path()
                var started = false
                for (lat in -84..84 step 6) {
                    val (pt, z) = project(latLngToUnit(lat.toDouble(), lngDeg.toDouble()))
                    if (z > 0f) {
                        if (!started) {
                            path.moveTo(pt.x, pt.y)
                            started = true
                        } else {
                            path.lineTo(pt.x, pt.y)
                        }
                    } else {
                        started = false
                    }
                }
                drawPath(path, color = gridColor, style = Stroke(width = 0.9.dp.toPx()))
            }

            // 5. Draw World Continents (subtle editorial cobalt-ivory wireframe)
            fun drawPoly(poly: List<Pair<Double, Double>>, fill: Color?, stroke: Color, strokeWidthPx: Float) {
                val path = Path()
                var started = false
                var visibleCount = 0
                for ((la, lo) in poly) {
                    val (pt, z) = project(latLngToUnit(la, lo))
                    if (z > -0.02f) {
                        visibleCount++
                        if (!started) {
                            path.moveTo(pt.x, pt.y)
                            started = true
                        } else {
                            path.lineTo(pt.x, pt.y)
                        }
                    } else {
                        started = false
                    }
                }
                if (visibleCount >= 3 && fill != null) {
                    drawPath(path, color = fill)
                }
                if (visibleCount >= 2) {
                    drawPath(
                        path,
                        color = stroke,
                        style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            }

            for (cont in GlobeGeoData.continents) {
                drawPoly(
                    poly = cont,
                    fill = Color(0xFF1C5CE0).copy(alpha = 0.28f),
                    stroke = Color(0xFF8ED3FF).copy(alpha = 0.42f),
                    strokeWidthPx = 1.2.dp.toPx(),
                )
            }

            // Highlight India + Sri Lanka with crisp warm ivory-sky luminance!
            drawPoly(
                poly = GlobeGeoData.indiaOutline,
                fill = Color(0xFF145CFF).copy(alpha = 0.52f),
                stroke = Color(0xFFF4F0E7).copy(alpha = 0.92f),
                strokeWidthPx = 2.0.dp.toPx(),
            )
            drawPoly(
                poly = GlobeGeoData.sriLanka,
                fill = Color(0xFF145CFF).copy(alpha = 0.45f),
                stroke = Color(0xFFBCE4FF).copy(alpha = 0.8f),
                strokeWidthPx = 1.4.dp.toPx(),
            )

            val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 10.dp.toPx()
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                color = Color(0xFFF4F0E7).toArgb()
            }

            // 6A. Home Showcase Mode: Animated Glowing Orbital Railway Corridors across India
            if (routeStopsGeo.size < 2) {
                for ((arcIdx, pair) in GlobeGeoData.showcaseArcs.withIndex()) {
                    val a = latLngToUnit(pair.first.lat, pair.first.lng)
                    val b = latLngToUnit(pair.second.lat, pair.second.lng)
                    val steps = 20
                    val arcPath = Path()
                    var started = false
                    var pulsePos: Offset? = null
                    var pulseZ = -1f
                    val targetT = (pulsePhase + arcIdx * 0.17f) % 1f

                    for (s in 0..steps) {
                        val t = s.toFloat() / steps
                        val lx = a.x + (b.x - a.x) * t
                        val ly = a.y + (b.y - a.y) * t
                        val lz = a.z + (b.z - a.z) * t
                        val len = max(0.001f, sqrt(lx * lx + ly * ly + lz * lz))
                        val arch = 1.0f + sin(t * PI).toFloat() * 0.055f
                        val pt3 = Vec3(lx / len * arch, ly / len * arch, lz / len * arch)
                        val (sc, z) = project(pt3)
                        if (z > 0f) {
                            if (!started) {
                                arcPath.moveTo(sc.x, sc.y)
                                started = true
                            } else {
                                arcPath.lineTo(sc.x, sc.y)
                            }
                        } else {
                            started = false
                        }
                        if (kotlin.math.abs(t - targetT) < 0.055f) {
                            pulsePos = sc
                            pulseZ = z
                        }
                    }

                    drawPath(
                        arcPath,
                        color = Color(0xFF52B8FC).copy(alpha = 0.58f),
                        style = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round),
                    )
                    val pp = pulsePos
                    if (pp != null && pulseZ > 0f) {
                        drawCircle(Color(0xFFFFCC54).copy(alpha = 0.35f), radius = 7.dp.toPx(), center = pp)
                        drawCircle(Color(0xFFFFCC54), radius = 3.2.dp.toPx(), center = pp)
                    }
                }

                // Major Indian Railways Hub Pins
                for (hub in GlobeGeoData.majorIndiaHubs) {
                    val (pt, z) = project(latLngToUnit(hub.lat, hub.lng, 1.005f))
                    if (z > 0.12f) {
                        drawCircle(Color(0xFF52B8FC).copy(alpha = 0.35f), radius = 6.dp.toPx(), center = pt)
                        drawCircle(Color(0xFFF4F0E7), radius = 3.dp.toPx(), center = pt)
                        if (zoom >= 1.35f) {
                            drawContext.canvas.nativeCanvas.drawText(
                                hub.code,
                                pt.x + 6.dp.toPx(),
                                pt.y + 3.dp.toPx(),
                                labelPaint,
                            )
                        }
                    }
                }
            } else {
                // 6B. Live Ride 3D Globe Mode: Plot the REAL train route & live beacon on the 3D sphere!
                val progressKm = snapshot?.progressKm ?: 0.0
                val nextIdx = snapshot?.nextStopIdx
                val completedPath = Path()
                val remainingPath = Path()
                var cStarted = false
                var rStarted = false
                var trainScreen: Offset? = null
                var trainZ = -1f

                for (i in routeStopsGeo.indices) {
                    val (idx, st, vec) = routeStopsGeo[i]
                    val (pt, z) = project(vec)
                    val passed = st.distanceKm <= progressKm + 0.05
                    if (z > 0f) {
                        if (passed) {
                            if (!cStarted) {
                                completedPath.moveTo(pt.x, pt.y)
                                cStarted = true
                            } else {
                                completedPath.lineTo(pt.x, pt.y)
                            }
                        } else {
                            if (!rStarted) {
                                remainingPath.moveTo(pt.x, pt.y)
                                rStarted = true
                            } else {
                                remainingPath.lineTo(pt.x, pt.y)
                            }
                        }
                    } else {
                        cStarted = false
                        rStarted = false
                    }

                    // Interpolate live train position between stops
                    if (i < routeStopsGeo.lastIndex) {
                        val dA = st.distanceKm
                        val dB = routeStopsGeo[i + 1].second.distanceKm
                        if (progressKm in dA..dB || (i == 0 && progressKm < dA) || (i == routeStopsGeo.lastIndex - 1 && progressKm > dB)) {
                            val span = max(0.001, dB - dA)
                            val f = ((progressKm - dA) / span).coerceIn(0.0, 1.0).toFloat()
                            val vB = routeStopsGeo[i + 1].third
                            val ix = vec.x + (vB.x - vec.x) * f
                            val iy = vec.y + (vB.y - vec.y) * f
                            val iz = vec.z + (vB.z - vec.z) * f
                            val len = max(0.001f, sqrt(ix * ix + iy * iy + iz * iz))
                            val (tp, tz) = project(Vec3(ix / len * 1.012f, iy / len * 1.012f, iz / len * 1.012f))
                            trainScreen = tp
                            trainZ = tz
                        }
                    }

                    // Key stop markers (origin, destination, next stop)
                    if (z > 0.05f && (idx == 0 || idx == route?.stops?.lastIndex || idx == nextIdx)) {
                        val dotCol = if (idx == nextIdx) Color(0xFFFFCC54) else Color(0xFFF4F0E7)
                        drawCircle(dotCol, radius = if (idx == nextIdx) 5.dp.toPx() else 3.5.dp.toPx(), center = pt)
                        drawContext.canvas.nativeCanvas.drawText(
                            st.code,
                            pt.x + 7.dp.toPx(),
                            pt.y + 3.dp.toPx(),
                            labelPaint,
                        )
                    }
                }

                drawPath(
                    remainingPath,
                    color = Color(0xFFBCE4FF).copy(alpha = 0.78f),
                    style = Stroke(
                        width = 2.6.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
                    ),
                )
                drawPath(
                    completedPath,
                    color = Color(0xFF34D399),
                    style = Stroke(width = 3.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )

                val tp = trainScreen
                if (tp != null && trainZ > 0f) {
                    val ringR = (9.dp.toPx() + 18.dp.toPx() * pulsePhase)
                    drawCircle(
                        Color(0xFFFFCC54).copy(alpha = (1f - pulsePhase) * 0.55f),
                        radius = ringR,
                        center = tp,
                    )
                    drawCircle(Color(0xFFFFCC54), radius = 7.dp.toPx(), center = tp)
                    drawCircle(Color(0xFF111316), radius = 2.8.dp.toPx(), center = tp)
                }
            }

            // 7. Crisp Spherical Specular Rim Border
            drawCircle(
                color = Color(0xFF52B8FC).copy(alpha = 0.55f),
                radius = r,
                center = Offset(cx, cy),
                style = Stroke(width = 1.6.dp.toPx()),
            )
        }

        // Top-left 360° Globe Pill Badge
        Surface(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp),
            shape = CircleShape,
            color = Color(0xFF0A1B42).copy(alpha = 0.85f),
            border = BorderStroke(1.dp, Color(0xFF52B8FC).copy(alpha = 0.45f)),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(Icons.Rounded.Public, contentDescription = null, tint = Color(0xFF52B8FC), modifier = Modifier.size(14.dp))
                Text(
                    if (route != null) "360° LIVE GLOBE · DRAG TO SPIN" else "360° INDIA RAIL GLOBE · DRAG",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFF4F0E7),
                )
            }
        }

        // Top-right Controls (Spin toggle + Snap to India/Train)
        if (showControls) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                GlobeMiniButton(
                    icon = if (autoSpin) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (autoSpin) "Pause spin" else "Auto spin",
                    onClick = {
                        dragging = false
                        autoSpin = !autoSpin
                    },
                )
                GlobeMiniButton(
                    icon = Icons.Rounded.CenterFocusStrong,
                    contentDescription = "Focus India / Train",
                    onClick = {
                        dragging = false
                        yawDeg = focusLatLng.second.toFloat()
                        pitchDeg = focusLatLng.first.toFloat()
                        zoom = initialZoom
                    },
                )
            }
        }

        // Subtle Bottom Coordinate Readout
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (route != null) "Offline 3D Projection · ${route.trainNo} ${route.name}"
                else "5,208 trains · 8,990 stations · 100% offline",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFBCE4FF).copy(alpha = 0.88f),
            )
            Spacer(Modifier.width(8.dp))
        }
    }
}

@Composable
private fun GlobeMiniButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = Color(0xFF0A1B42).copy(alpha = 0.86f),
        border = BorderStroke(1.dp, Color(0xFF52B8FC).copy(alpha = 0.45f)),
    ) {
        IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) {
            Icon(icon, contentDescription = contentDescription, tint = Color(0xFFF4F0E7), modifier = Modifier.size(18.dp))
        }
    }
}
