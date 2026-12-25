package com.railtrace.app.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.railtrace.app.ui.theme.RailTheme

/** Precision architectural easing curve for smooth, non-bouncy telemetry motion. */
val RailEaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * Original RailTrace monochrome geometric emblem: two converging 2D railway tracks
 * with precision sleepers meeting at a subtly breathing live telemetry node.
 */
@Composable
fun RailTraceMark(
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    livePulse: Boolean = true,
) {
    val colors = RailTheme.colors
    val reducedMotion = rememberReducedMotion()
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val animate = livePulse && !reducedMotion && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)

    val ringPhase = if (animate) {
        val inf = rememberInfiniteTransition(label = "rtMarkPulse")
        inf.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = RailEaseOut),
                repeatMode = RepeatMode.Restart,
            ),
            label = "rtMarkRing",
        ).value
    } else {
        0.25f
    }

    Surface(
        modifier = modifier.size(size),
        shape = RoundedCornerShape(10.dp),
        color = colors.surface1,
        border = BorderStroke(1.dp, colors.outline),
    ) {
        Canvas(Modifier.padding(6.dp)) {
            val w = this.size.width
            val h = this.size.height
            val cx = w / 2f

            // Precision sleepers
            val sleeperRows = listOf(0.84f, 0.66f, 0.48f)
            sleeperRows.forEachIndexed { idx, fracY ->
                val halfSpan = w * (0.34f - idx * 0.065f)
                val y = h * fracY
                drawLine(
                    color = colors.muted.copy(alpha = 0.65f),
                    start = Offset(cx - halfSpan, y),
                    end = Offset(cx + halfSpan, y),
                    strokeWidth = 1.4.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            // Converging twin rails
            drawLine(
                color = colors.onBg,
                start = Offset(w * 0.16f, h * 0.92f),
                end = Offset(cx - w * 0.08f, h * 0.24f),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawLine(
                color = colors.onBg,
                start = Offset(w * 0.84f, h * 0.92f),
                end = Offset(cx + w * 0.08f, h * 0.24f),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
            )

            // Breathing live telemetry apex node
            val nodeCenter = Offset(cx, h * 0.20f)
            val baseR = w * 0.10f
            drawCircle(
                color = colors.onBg.copy(alpha = (1f - ringPhase) * 0.48f),
                radius = baseR + w * 0.16f * ringPhase,
                center = nodeCenter,
                style = Stroke(width = 1.dp.toPx()),
            )
            drawCircle(
                color = colors.onBg,
                radius = baseR,
                center = nodeCenter,
            )
        }
    }
}

/**
 * Clean flat monochrome architectural instrument card with crisp 1dp hairline border.
 */
@Composable
fun InstrumentCard(
    modifier: Modifier = Modifier,
    containerColor: Color = RailTheme.colors.surface1,
    borderColor: Color = RailTheme.colors.outline,
    contentPadding: Dp = 16.dp,
    cornerRadius: Dp = 16.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(Modifier.padding(contentPadding), content = content)
    }
}
