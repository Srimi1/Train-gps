package com.railtrace.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.railtrace.app.engine.FixSource
import com.railtrace.app.engine.TrackStatus
import com.railtrace.app.ui.theme.RailTheme

@Composable
fun delayColor(delayMin: Int?): Color {
    val c = RailTheme.colors
    return when {
        delayMin == null -> c.muted
        delayMin >= 3 -> c.red
        delayMin <= -3 -> c.blue
        else -> c.green
    }
}

@Composable
fun statusColor(status: TrackStatus?): Color {
    val c = RailTheme.colors
    return when (status) {
        TrackStatus.TRACKING -> c.green
        TrackStatus.STALE -> c.amber
        TrackStatus.ARRIVED -> c.blue
        else -> c.amber
    }
}

@Composable
fun sourceColor(source: FixSource?): Color {
    val c = RailTheme.colors
    return when (source) {
        FixSource.GPS -> c.green
        FixSource.CELL -> c.blue
        FixSource.MANUAL -> c.amber
        null -> c.muted
    }
}

@Composable
fun sourceStringColor(source: String): Color {
    val c = RailTheme.colors
    return when (source.uppercase()) {
        "GPS" -> c.green
        "CELL" -> c.blue
        "MANUAL" -> c.amber
        else -> c.muted
    }
}
