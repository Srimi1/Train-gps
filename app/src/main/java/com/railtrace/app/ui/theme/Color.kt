package com.railtrace.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Neutral tones throughout. Text, icons and line weight distinguish train states. */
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

private fun gray(value: Int) = Color(value, value, value)

val ObsidianMonoColors = RailColors(
    bg = gray(10), surface1 = gray(19), surface2 = gray(28), surface3 = gray(44),
    outline = gray(55), inkBorder = gray(122), onBg = gray(247), muted = gray(177),
    amber = gray(246), onAmber = gray(10), amberContainer = gray(36),
    mapBg = gray(13), mapLand = gray(28), mapStroke = gray(100), mapGrid = gray(34),
    gold = gray(232), green = gray(242), red = Color.White, blue = gray(199),
    isDark = true,
)

val WhiteMonoColors = RailColors(
    bg = gray(249), surface1 = Color.White, surface2 = gray(239), surface3 = gray(225),
    outline = gray(210), inkBorder = gray(106), onBg = gray(12), muted = gray(88),
    amber = gray(14), onAmber = Color.White, amberContainer = gray(232),
    mapBg = gray(246), mapLand = Color.White, mapStroke = gray(121), mapGrid = gray(228),
    gold = gray(30), green = gray(25), red = Color.Black, blue = gray(65),
    isDark = false,
)

val OledMonoColors = ObsidianMonoColors.copy(
    bg = Color.Black, surface1 = gray(10), surface2 = gray(22), surface3 = gray(35),
    outline = gray(50), mapBg = Color.Black, mapLand = gray(18), mapGrid = gray(32),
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
        onTertiary = onAmber,
        tertiaryContainer = surface2, onTertiaryContainer = onBg,
        errorContainer = amberContainer, onErrorContainer = onBg,
        inverseSurface = onBg, inverseOnSurface = bg, inversePrimary = bg,
        surfaceTint = Color.Transparent, surfaceBright = surface3, surfaceDim = bg,
        surfaceContainerLowest = bg,
        background = bg,
        onBackground = onBg,
        surface = surface1,
        onSurface = onBg,
        surfaceVariant = surface2,
        onSurfaceVariant = muted,
        outline = inkBorder,
        outlineVariant = outline,
        error = red,
        onError = onAmber,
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
        tertiaryContainer = surface2, onTertiaryContainer = onBg,
        errorContainer = amberContainer, onErrorContainer = onBg,
        inverseSurface = onBg, inverseOnSurface = bg, inversePrimary = bg,
        surfaceTint = Color.Transparent, surfaceBright = surface3, surfaceDim = bg,
        surfaceContainerLowest = bg,
        background = bg,
        onBackground = onBg,
        surface = surface1,
        onSurface = onBg,
        surfaceVariant = surface2,
        onSurfaceVariant = muted,
        outline = inkBorder,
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
