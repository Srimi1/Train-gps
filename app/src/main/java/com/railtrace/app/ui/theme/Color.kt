package com.railtrace.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * RailTrace v2.1 Monochrome 2D Architectural Color System.
 *
 * Original high-contrast black-and-white railway instrument palette anchored on the 2D offline
 * vector map aesthetic: matte obsidian / pure white canvases, razor-sharp 1dp hairline borders,
 * pure monochrome primary chrome, and strictly restrained functional signal dots (green on-time,
 * red delayed/alarm) reserved exclusively for real railway telemetry.
 */
@Immutable
data class RailColors(
    val bg: Color,
    val surface1: Color,
    val surface2: Color,
    val surface3: Color,
    val outline: Color,
    val inkBorder: Color,
    val onBg: Color,
    val muted: Color,
    /** High-contrast monochrome primary action color (pure white in Dark, pitch black in White). */
    val amber: Color,
    val onAmber: Color,
    val amberContainer: Color,
    /** Deep cartography backdrop for vector map canvases. */
    val mapBg: Color,
    /** Subtle vector landmass fill for 2D India cartography. */
    val mapLand: Color,
    /** Crisp hairline outline for vector coastlines and borders. */
    val mapStroke: Color,
    /** Subtle accent tint for favorite stars and highlighted beacons. */
    val gold: Color,
    /** Functional signal: on-time / GPS live lock / completed track. */
    val green: Color,
    /** Functional signal: delayed / wake-up alarm / stop tracking. */
    val red: Color,
    /** Subtle cool monochrome silver-slate for GPS accuracy rings & early status. */
    val blue: Color,
    val mapGrid: Color,
    val isDark: Boolean,
)

/** Default Obsidian Black & White Monochrome 2D Instrument theme. */
val ObsidianMonoColors = RailColors(
    bg = Color(0xFF090B0E),             // Matte obsidian charcoal
    surface1 = Color(0xFF111419),       // Elevated architectural card
    surface2 = Color(0xFF171B22),       // Control pill & recessed surface
    surface3 = Color(0xFF212630),       // Track & skeleton surface
    outline = Color(0xFF262C36),        // 1dp hairline divider
    inkBorder = Color(0xFF3E4654),      // Focused crisp hairline
    onBg = Color(0xFFF5F6F8),           // Stark pure off-white ink
    muted = Color(0xFF8B94A2),          // Cool architectural graphite
    amber = Color(0xFFFFFFFF),          // Pure white monochrome primary
    onAmber = Color(0xFF090B0E),        // Pitch ink on white CTAs
    amberContainer = Color(0xFF1C212B), // Subtle graphite badge container
    mapBg = Color(0xFF080A0D),          // Deep dark 2D vector map canvas
    mapLand = Color(0xFF12161E),        // Crisp vector India landmass
    mapStroke = Color(0xFF323B49),      // Razor-thin vector coastline
    gold = Color(0xFFE5E7EB),           // Silver-white monochrome highlight
    green = Color(0xFF34D399),          // Restrained live/on-time signal
    red = Color(0xFFF87171),            // Restrained delay/alarm signal
    blue = Color(0xFF94A3B8),           // Neutral monochrome slate
    mapGrid = Color(0xFF171C25),        // Subtle topographic graticule
    isDark = true,
)

/** Stark Daylight Black & White Monochrome theme for bright train windows. */
val WhiteMonoColors = RailColors(
    bg = Color(0xFFF7F7F5),             // Matte architectural white
    surface1 = Color(0xFFFFFFFF),       // Pure white card
    surface2 = Color(0xFFEEEEEC),       // Light monochrome stone
    surface3 = Color(0xFFE2E2DF),       // Track & skeleton surface
    outline = Color(0xFFD8D8D4),        // Crisp 1dp hairline
    inkBorder = Color(0xFF111214),      // Strong monochrome keyline
    onBg = Color(0xFF0A0B0D),           // Pitch ink black
    muted = Color(0xFF5F636B),          // Neutral charcoal graphite
    amber = Color(0xFF0A0B0D),          // Pitch black monochrome primary
    onAmber = Color(0xFFFFFFFF),        // Pure white text on black CTAs
    amberContainer = Color(0xFFEAEAE6), // Subtle monochrome pill fill
    mapBg = Color(0xFFF3F3F0),          // Clean matte 2D vector canvas
    mapLand = Color(0xFFFFFFFF),        // Pure white landmass
    mapStroke = Color(0xFFB8B8B2),      // Crisp drafting coastline
    gold = Color(0xFF111214),           // Ink highlight
    green = Color(0xFF0E7C52),          // Restrained emerald signal
    red = Color(0xFFC62828),            // Restrained crimson signal
    blue = Color(0xFF475569),           // Neutral monochrome slate
    mapGrid = Color(0xFFE5E5E0),        // Subtle drafting grid
    isDark = false,
)

/** True OLED Pitch Black monochrome theme for overnight battery savings. */
val OledMonoColors = ObsidianMonoColors.copy(
    bg = Color(0xFF000000),
    surface1 = Color(0xFF0A0C0F),
    surface2 = Color(0xFF12151B),
    surface3 = Color(0xFF1B2028),
    outline = Color(0xFF1E232C),
    mapBg = Color(0xFF000000),
    mapLand = Color(0xFF0C0F14),
    mapGrid = Color(0xFF11151C),
)

fun RailColors.toMaterialColorScheme(): ColorScheme = if (isDark) {
    darkColorScheme(
        primary = amber,
        onPrimary = onAmber,
        primaryContainer = amberContainer,
        onPrimaryContainer = onBg,
        secondary = muted,
        onSecondary = bg,
        secondaryContainer = surface2,
        onSecondaryContainer = onBg,
        tertiary = green,
        onTertiary = Color(0xFF041D14),
        background = bg,
        onBackground = onBg,
        surface = surface1,
        onSurface = onBg,
        surfaceVariant = surface2,
        onSurfaceVariant = muted,
        outline = outline,
        outlineVariant = outline,
        error = red,
        onError = Color(0xFF2B0606),
        surfaceContainer = surface1,
        surfaceContainerLow = bg,
        surfaceContainerHigh = surface2,
        surfaceContainerHighest = surface3,
    )
} else {
    lightColorScheme(
        primary = amber,
        onPrimary = onAmber,
        primaryContainer = amberContainer,
        onPrimaryContainer = onBg,
        secondary = muted,
        onSecondary = Color.White,
        secondaryContainer = surface2,
        onSecondaryContainer = onBg,
        tertiary = green,
        onTertiary = Color.White,
        background = bg,
        onBackground = onBg,
        surface = surface1,
        onSurface = onBg,
        surfaceVariant = surface2,
        onSurfaceVariant = muted,
        outline = outline,
        outlineVariant = outline,
        error = red,
        onError = Color.White,
        surfaceContainer = surface1,
        surfaceContainerLow = bg,
        surfaceContainerHigh = surface2,
        surfaceContainerHighest = surface3,
    )
}

val LocalRailColors = staticCompositionLocalOf { ObsidianMonoColors }
