package com.railtrace.app.ui.map

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp

@Composable
internal fun RailPanorama(reduced: Boolean) {
    val drift = if (reduced) null else rememberInfiniteTransition(label = "Landscape").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(14_000, easing = LinearEasing)), label = "Passing pylons",
    )
    Canvas(Modifier.fillMaxWidth().heightIn(max = 178.dp).aspectRatio(2.4f).clip(RoundedCornerShape(22.dp))) {
        scale(size.width / 360f, size.height / 150f, Offset.Zero) {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF15364D), Color(0xFF78BDAD)), endY = 127f),
                size = Size(360f, 150f))
            val moon = Offset(271f, 49f)
            drawCircle(Color(0x25FFE2AA), 41f, moon)
            drawCircle(Color(0xFFFFE4AF), 29f, moon)
            listOf(28f, 60f, 98f, 150f, 172f, 239f, 317f).forEachIndexed { i, x ->
                drawCircle(Color(0xFFB9E6DA), .8f, Offset(x, 11f + i * 11f % 33f))
            }
            drawPath(Path().apply {
                moveTo(0f, 74f)
                lineTo(61f, 40f)
                lineTo(93f, 63f)
                lineTo(117f, 53f)
                lineTo(213f, 90f)
                lineTo(312f, 45f)
                lineTo(360f, 67f)
                lineTo(360f, 150f)
                lineTo(0f, 150f)
                close()
            }, Color(0xFF346679))
            drawPath(Path().apply {
                moveTo(0f, 55f)
                cubicTo(94f, 69f, 96f, 109f, 204f, 87f)
                lineTo(360f, 57f)
                lineTo(360f, 150f)
                lineTo(0f, 150f)
                close()
            }, Color(0xFF204656))
            val shadow = Color(0xFF0F2636)
            val shift = (drift?.value ?: 0f) * 160f
            for (index in 0..3) {
                val x = 33f + index * 160f - shift
                drawLine(shadow, Offset(x, 57f), Offset(x, 118f), 2f)
                drawLine(shadow, Offset(x - 15f, 60f), Offset(x + 15f, 60f), 2f)
                drawLine(shadow, Offset(x, 70f), Offset(x + 12f, 60f), 1f)
                drawRect(shadow, Offset(x, 119f), Size(12f, 33f))
            }
            drawLine(shadow, Offset.Zero.copy(y = 62f), Offset(360f, 62f), .9f)
            drawRect(shadow, Offset(0f, 113f), Size(360f, 8f))
            drawLine(JourneyMint, Offset(0f, 113f), Offset(360f, 113f), 1.4f)
            for (i in 0..2) {
                translate(3f + i * 103f, 80f) {
                    drawRoundRect(shadow, Offset(5f, 22f), Size(96f, 10f), CornerRadius(4f))
                    drawRoundRect(Color(0xFFE5F5EE), Offset.Zero, Size(100f, 28f), CornerRadius(4f))
                    drawRect(JourneyMint, Offset(0f, 20f), Size(100f, 5f))
                    drawRect(Color(0xFF16465C), Offset(0f, 6f), Size(100f, 13f))
                    repeat(6) { j ->
                        drawRoundRect(Color(0xFFFFDEA2), Offset(5f + 13f * j, 8f), Size(9f, 8f), CornerRadius(2f))
                    }
                    drawRoundRect(Color(0xFF348684), Offset(86f, 4f), Size(10f, 23f), CornerRadius(2f))
                }
            }
            drawPath(Path().apply {
                moveTo(297f, 80f)
                cubicTo(316f, 80f, 342f, 96f, 342f, 103f)
                lineTo(337f, 108f)
                lineTo(297f, 108f)
                close()
            }, Color(0xFFE5F5EE))
            drawPath(Path().apply {
                moveTo(303f, 85f)
                lineTo(314f, 85f)
                lineTo(331f, 95f)
                lineTo(315f, 95f)
                close()
            }, shadow)
            drawCircle(Color(0xFFFFCE6A), 2.6f, Offset(336f, 101f))
        }
    }
}
