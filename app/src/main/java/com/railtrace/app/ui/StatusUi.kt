package com.railtrace.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.railtrace.app.engine.RideSnapshot
import com.railtrace.app.engine.TrackStatus
import com.railtrace.app.tracking.RideText

fun delayColor(delayMin: Int?): Color = when {
    delayMin == null -> Palette.Muted
    delayMin >= 3 -> Palette.Red
    delayMin <= -3 -> Palette.Blue
    else -> Palette.Green
}

fun statusColor(status: TrackStatus?): Color = when (status) {
    TrackStatus.TRACKING -> Palette.Green
    TrackStatus.STALE -> Palette.Amber
    TrackStatus.ARRIVED -> Palette.Blue
    else -> Palette.Muted
}

@Composable
fun StatusPill(snap: RideSnapshot?, modifier: Modifier = Modifier) {
    Pill(RideText.statusLabel(snap), statusColor(snap?.status), modifier)
}
