package com.railtrace.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.unit.dp
import com.railtrace.app.data.ThemeMode

private val RailShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(22.dp),
)

object RailTheme {
    val colors: RailColors
        @Composable
        @ReadOnlyComposable
        get() = LocalRailColors.current
}

@Composable
fun RailTraceTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val railColors = when (themeMode) {
        ThemeMode.DARK -> ObsidianMonoColors
        ThemeMode.PAPER -> WhiteMonoColors
        ThemeMode.AMOLED -> OledMonoColors
        ThemeMode.SYSTEM -> if (systemDark) ObsidianMonoColors else WhiteMonoColors
    }
    CompositionLocalProvider(LocalRailColors provides railColors) {
        MaterialTheme(
            colorScheme = railColors.toMaterialColorScheme(),
            typography = RailTypography,
            shapes = RailShapes,
            content = content,
        )
    }
}
