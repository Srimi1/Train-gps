package com.railtrace.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.railtrace.app.ui.theme.RailTheme

/** Signature MySkap easing curve (`--ease-out: cubic-bezier(.16, 1, .3, 1)`). */
val MySkapEaseOut = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/**
 * Tactile MySkap square Cobalt brand mark with hard-offset 3dp ink print shadow and animated
 * 3-bar rail telemetry wave (directly inspired by MySkap's `myskap-wave` mark).
 */
@Composable
fun MySkapBrandMark(modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val colors = RailTheme.colors
    val reducedMotion = rememberReducedMotion()
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val animate = !reducedMotion && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)

    val b1: Float
    val b2: Float
    val b3: Float
    if (animate) {
        val inf = rememberInfiniteTransition(label = "brandWave")
        b1 = inf.animateFloat(
            initialValue = 0.38f,
            targetValue = 0.72f,
            animationSpec = infiniteRepeatable(tween(900, easing = MySkapEaseOut), RepeatMode.Reverse),
            label = "b1",
        ).value
        b2 = inf.animateFloat(
            initialValue = 0.56f,
            targetValue = 0.92f,
            animationSpec = infiniteRepeatable(tween(900, delayMillis = 120, easing = MySkapEaseOut), RepeatMode.Reverse),
            label = "b2",
        ).value
        b3 = inf.animateFloat(
            initialValue = 0.70f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(tween(900, delayMillis = 240, easing = MySkapEaseOut), RepeatMode.Reverse),
            label = "b3",
        ).value
    } else {
        b1 = 0.48f
        b2 = 0.72f
        b3 = 0.96f
    }

    val shape = RoundedCornerShape(10.dp)
    Box(modifier = modifier.size(size + 3.dp)) {
        // Hard-offset ink print shadow
        Box(
            Modifier
                .size(size)
                .offset(x = 3.dp, y = 3.dp)
                .clip(shape)
                .background(if (colors.isDark) Color(0xFF52B8FC).copy(alpha = 0.5f) else Color(0xFF111316)),
        )
        Surface(
            modifier = Modifier.size(size),
            shape = shape,
            color = Color(0xFF145CFF),
            border = BorderStroke(1.6.dp, if (colors.isDark) Color(0xFF8ED3FF) else Color(0xFF111316)),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(3.5.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.Bottom,
            ) {
                listOf(b1, b2, b3).forEach { frac ->
                    Box(
                        Modifier
                            .width(5.dp)
                            .height(20.dp * frac)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color(0xFFFFFDF7)),
                    )
                }
            }
        }
    }
}

/**
 * MySkap editorial headline ("Know where your / train is live.") featuring upright near-black ink
 * paired with bold italic Electric Cobalt + animated hand-drawn cobalt brush underline (`ink-line`).
 */
@Composable
fun EditorialHeroHeadline(
    topLine: String,
    accentItalicLine: String,
    modifier: Modifier = Modifier,
) {
    val colors = RailTheme.colors
    val reducedMotion = rememberReducedMotion()
    val strokeProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }

    LaunchedEffect(reducedMotion) {
        if (!reducedMotion) {
            strokeProgress.animateTo(1f, tween(durationMillis = 680, delayMillis = 120, easing = MySkapEaseOut))
        }
    }

    Column(modifier = modifier) {
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = colors.onBg, fontWeight = FontWeight.ExtraBold)) {
                    append(topLine)
                }
                append("\n")
                withStyle(
                    SpanStyle(
                        color = colors.amber,
                        fontWeight = FontWeight.ExtraBold,
                        fontStyle = FontStyle.Italic,
                    ),
                ) {
                    append(accentItalicLine)
                }
            },
            style = MaterialTheme.typography.displaySmall,
        )
        // Animated hand-drawn curved cobalt underline
        Canvas(
            modifier = Modifier
                .width(196.dp)
                .height(10.dp),
        ) {
            val p = strokeProgress.value
            if (p > 0.01f) {
                val endX = size.width * p
                val path = Path().apply {
                    moveTo(2f, size.height * 0.72f)
                    quadraticTo(
                        size.width * 0.45f * p,
                        size.height * 0.12f,
                        endX,
                        size.height * 0.56f,
                    )
                }
                drawPath(
                    path = path,
                    color = colors.amber,
                    style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }
    }
}

/**
 * Tactile MySkap Editorial Card with crisp ink border and subtle 3dp hard-offset shadow on Paper
 * (or deep cobalt rim on Midnight Navy/AMOLED).
 */
@Composable
fun EditorialOffsetCard(
    modifier: Modifier = Modifier,
    containerColor: Color = RailTheme.colors.surface1,
    contentPadding: Dp = 16.dp,
    cornerRadius: Dp = 18.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = RailTheme.colors
    val shape = RoundedCornerShape(cornerRadius)
    Box(modifier = modifier.fillMaxWidth()) {
        if (!colors.isDark) {
            Box(
                Modifier
                    .matchParentSize()
                    .offset(x = 3.dp, y = 3.dp)
                    .clip(shape)
                    .background(Color(0xFF111316)),
            )
        }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier),
            shape = shape,
            color = containerColor,
            border = BorderStroke(if (colors.isDark) 1.2.dp else 1.6.dp, if (colors.isDark) colors.outline else colors.inkBorder),
        ) {
            Column(Modifier.padding(contentPadding), content = content)
        }
    }
}

/**
 * Signature MySkap Deep Royal Navy feature band (`#0B48D1 -> #0D347F` with `#52B8FC` radial glow
 * and subtle diagonal sheen) used for high-impact hero panels.
 */
@Composable
fun NavyGradientBand(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    contentPadding: Dp = 16.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = RailTheme.colors
    val shape = RoundedCornerShape(cornerRadius)
    Box(modifier = modifier.fillMaxWidth()) {
        if (!colors.isDark) {
            Box(
                Modifier
                    .matchParentSize()
                    .offset(x = 3.dp, y = 3.dp)
                    .clip(shape)
                    .background(Color(0xFF111316)),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF0B48D1), Color(0xFF0D347F)),
                    ),
                )
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        ) {
            // Subtle radial sky glow & diagonal sheen
            Canvas(Modifier.matchParentSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF52B8FC).copy(alpha = 0.34f), Color.Transparent),
                        center = Offset(size.width * 0.10f, 0f),
                        radius = size.width * 0.62f,
                    ),
                    radius = size.width * 0.62f,
                    center = Offset(size.width * 0.10f, 0f),
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(contentPadding),
                content = content,
            )
        }
    }
}
