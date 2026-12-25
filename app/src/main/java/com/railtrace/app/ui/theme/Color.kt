package com.railtrace.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * RailTrace v2 Color Gamut — directly modeled on MySkap (`--paper #F4F0E7`, `--cream #EBE5D8`,
 * `--sheet #FFFDF7`, `--ink #111316`, `--blue #145CFF`, `--navy #0D347F`, `--line #D9D2C4`,
 * `--muted #4E4F4C`, sky glow `#52B8FC`, warm highlight `#FFCC54`).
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
    /** Primary MySkap Cobalt Blue accent (`--blue`). */
    val amber: Color,
    val onAmber: Color,
    val amberContainer: Color,
    /** Deep MySkap Royal Navy band (`--navy`) & luminous gradient start (`#0B48D1`). */
    val navy: Color,
    val navyBright: Color,
    val skyGlow: Color,
    /** Warm MySkap highlight gold (`#FFCC54` / `#B87A00`) for favorites & headlamps. */
    val gold: Color,
    val green: Color,
    val red: Color,
    val blue: Color,
    val mapGrid: Color,
    val isDark: Boolean,
)

/** Default MySkap Paper & Electric Cobalt gamut. */
val MySkapPaperColors = RailColors(
    bg = Color(0xFFF4F0E7),             // --paper
    surface1 = Color(0xFFFFFDF7),       // --sheet
    surface2 = Color(0xFFEBE5D8),       // --cream
    surface3 = Color(0xFFDFD8C8),       // warm cream track
    outline = Color(0xFFD9D2C4),        // --line
    inkBorder = Color(0xFF111316),      // --ink (hard offset print shadows & badges)
    onBg = Color(0xFF111316),           // --ink
    muted = Color(0xFF4E4F4C),          // --muted
    amber = Color(0xFF145CFF),          // --blue (primary Cobalt brand accent!)
    onAmber = Color(0xFFFFFFFF),
    amberContainer = Color(0xFFE4EEFF), // soft sky-cobalt fill
    navy = Color(0xFF0D347F),           // --navy
    navyBright = Color(0xFF0B48D1),     // hero gradient start
    skyGlow = Color(0xFF52B8FC),        // radial sky glow
    gold = Color(0xFFC48200),           // readable warm gold on paper
    green = Color(0xFF006842),          // MySkap emerald
    red = Color(0xFFCC1717),            // MySkap crimson
    blue = Color(0xFF1045BC),           // --link deep cobalt
    mapGrid = Color(0xFFDCE4F2),
    isDark = false,
)

/** Night-cabin Midnight Navy dark adaptation of the MySkap gamut. */
val MidnightNavyColors = RailColors(
    bg = Color(0xFF090E1A),
    surface1 = Color(0xFF111829),
    surface2 = Color(0xFF18233A),
    surface3 = Color(0xFF22304D),
    outline = Color(0xFF2A3B5E),
    inkBorder = Color(0xFF3B82FF),
    onBg = Color(0xFFF4F0E7),           // warm paper ink on dark navy
    muted = Color(0xFF9CB0D1),
    amber = Color(0xFF3B82FF),          // luminous MySkap cobalt for dark mode
    onAmber = Color(0xFFFFFFFF),
    amberContainer = Color(0xFF132957),
    navy = Color(0xFF0D347F),
    navyBright = Color(0xFF145CFF),
    skyGlow = Color(0xFF52B8FC),
    gold = Color(0xFFFFCC54),           // MySkap warm amber highlight
    green = Color(0xFF34D399),
    red = Color(0xFFFF6B6B),
    blue = Color(0xFF52B8FC),
    mapGrid = Color(0xFF1B2945),
    isDark = true,
)

/** True AMOLED Ink black adaptation of the MySkap gamut. */
val AmoledInkColors = MidnightNavyColors.copy(
    bg = Color(0xFF000000),
    surface1 = Color(0xFF0A0F1A),
    surface2 = Color(0xFF131C2E),
    surface3 = Color(0xFF1D2A42),
    outline = Color(0xFF1E2C47),
    mapGrid = Color(0xFF132038),
)

fun RailColors.toMaterialColorScheme(): ColorScheme = if (isDark) {
    darkColorScheme(
        primary = amber,
        onPrimary = onAmber,
        primaryContainer = amberContainer,
        onPrimaryContainer = skyGlow,
        secondary = skyGlow,
        onSecondary = Color(0xFF041428),
        secondaryContainer = Color(0xFF102A54),
        onSecondaryContainer = skyGlow,
        tertiary = green,
        onTertiary = Color(0xFF002014),
        background = bg,
        onBackground = onBg,
        surface = surface1,
        onSurface = onBg,
        surfaceVariant = surface2,
        onSurfaceVariant = muted,
        outline = outline,
        outlineVariant = outline,
        error = red,
        onError = Color(0xFF2A0000),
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
        onPrimaryContainer = navy,
        secondary = navy,
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFD9EFFF),
        onSecondaryContainer = navy,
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

val LocalRailColors = staticCompositionLocalOf { MySkapPaperColors }
