package com.railtrace.app.ui.components

import android.provider.Settings
import androidx.annotation.RawRes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.LottieConstants
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieComposition

/** Returns true when Android's global animator duration scale is set to 0 (reduced motion). */
@Composable
fun rememberReducedMotion(): Boolean {
    val ctx = LocalContext.current
    return remember(ctx) {
        try {
            Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        } catch (_: Throwable) {
            false
        }
    }
}

/**
 * Lifecycle-safe, reduced-motion-aware Lottie wrapper.
 * Automatically pauses when the host screen is backgrounded (not RESUMED) and falls back to
 * a static icon when reduced motion is active or composition is loading.
 */
@Composable
fun RailLottieAnimation(
    @RawRes rawRes: Int,
    fallbackIcon: ImageVector,
    fallbackTint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iterations: Int = LottieConstants.IterateForever,
    playing: Boolean = true,
) {
    val reducedMotion = rememberReducedMotion()
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val isResumed = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val shouldPlay = playing && !reducedMotion && isResumed

    val composition by rememberLottieComposition(LottieCompositionSpec.RawRes(rawRes))

    if (reducedMotion || composition == null) {
        Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = fallbackIcon,
                contentDescription = null,
                tint = fallbackTint,
                modifier = Modifier.size(size * 0.62f),
            )
        }
    } else {
        val progress by animateLottieCompositionAsState(
            composition = composition,
            isPlaying = shouldPlay,
            iterations = iterations,
            restartOnPlay = false,
        )
        LottieAnimation(
            composition = composition,
            progress = { progress },
            modifier = modifier.size(size),
        )
    }
}

/** Pulsing telemetry status dot that respects reduced motion and lifecycle state. */
@Composable
fun PulsingDot(
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 8.dp,
    pulsing: Boolean = true,
) {
    val reducedMotion = rememberReducedMotion()
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val animate = pulsing && !reducedMotion && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)

    if (!animate) {
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(color),
        )
        return
    }

    val transition = rememberInfiniteTransition(label = "pulse")
    val ringScale by transition.animateFloat(
        initialValue = 1f,
        targetValue = 2.1f,
        animationSpec = infiniteRepeatable(tween(1300), RepeatMode.Restart),
        label = "ringScale",
    )
    val ringAlpha by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(1300), RepeatMode.Restart),
        label = "ringAlpha",
    )
    Box(modifier = modifier.size(size * 2f), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(size)
                .scale(ringScale)
                .alpha(ringAlpha)
                .clip(CircleShape)
                .background(color),
        )
        Box(
            Modifier
                .size(size)
                .clip(CircleShape)
                .background(color),
        )
    }
}
