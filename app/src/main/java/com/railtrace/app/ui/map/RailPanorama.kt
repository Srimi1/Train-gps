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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import com.railtrace.app.ui.theme.RailTheme
import kotlin.random.Random

/** Print artwork in a 360 × 144 frame. Only the express moves. */
@Composable
internal fun RailPanorama(reduced: Boolean) {
    val dark = RailTheme.colors.isDark
    val phase = if (reduced) null else rememberInfiniteTransition(label = "Express").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(17_000, easing = LinearEasing)), label = "Viaduct crossing",
    )
    val print = remember { ViaductPrint() }
    val sky = remember(dark) {
        Brush.verticalGradient(
            listOf(if (dark) Color(0xFF181818) else Color(0xFFBCBCBC), Color(0xFFE8E8E8)), endY = 97f,
        )
    }
    Canvas(Modifier.fillMaxWidth().heightIn(max = 184.dp).aspectRatio(2.5f).clip(RoundedCornerShape(10.dp))) {
        scale(size.width / 360f, size.height / 144f, Offset.Zero) {
            val ink = Color(0xFF101010)
            val paper = Color(0xFFFAFAFA)
            drawRect(sky, size = Size(360f, 144f))
            drawCircle(paper, 26f, Offset(257f, 40f))
            drawPoints(print.grain, PointMode.Points, Color.White.copy(.28f), .63f)
            drawPath(print.distant, Color(0xFFA4A4A4))
            drawPath(print.ridge, if (dark) Color(0xFF515151) else Color(0xFF737373))
            drawPath(print.snow, Color(0xFFEDEDED))
            drawPath(print.scree, Color(0xFFC1C1C1))
            drawPath(print.valley, Color(0xFFCFCFCF))
            drawPath(print.forest, Color(0xFF686868))
            drawPath(print.bridge, ink)
            drawLine(ink, Offset(0f, 89f), Offset(360f, 89f), 2f)
            drawLine(Color(0xFF888888), Offset(0f, 90.5f), Offset(360f, 90.5f), .6f)
            // Wrap only once the tail has left the frame.
            val nose = (307f + (phase?.value ?: 0f) * 590f) % 590f - 30f
            translate(nose, 72f) {
                repeat(4) { car ->
                    val x = -40f - car * 44f
                    drawRoundRect(ink, Offset(x - 1f, 0f), Size(44f, 16f), CornerRadius(2f))
                    drawRoundRect(paper, Offset(x, 1f), Size(42f, 13f), CornerRadius(1.5f))
                    drawRect(ink, Offset(x, 4f), Size(42f, 6f))
                    repeat(7) { window ->
                        drawRect(paper, Offset(x + 3f + window * 5.2f, 5.25f), Size(3.6f, 3.4f))
                    }
                    drawRect(ink, Offset(x, 11.5f), Size(42f, .7f))
                }
                drawPath(print.cab, ink)
                drawPath(print.body, paper)
                drawPath(print.windshield, ink)
                drawCircle(paper, 1.1f, Offset(26f, 12f))
            }
            drawPath(print.pines, Color(0xFF050505))
        }
    }
}

private fun polygon(vararg xy: Int) = Path().apply {
    moveTo(xy[0].toFloat(), xy[1].toFloat())
    for (i in 2 until xy.size step 2) lineTo(xy[i].toFloat(), xy[i + 1].toFloat())
    close()
}

private class ViaductPrint {
    private val random = Random(15126)
    val grain = List(1400) { Offset(random.nextFloat() * 360, random.nextFloat() * 86) }
    val distant = polygon(
        0, 57, 29, 33, 55, 47, 103, 42, 146, 55, 171, 34, 182, 43, 190, 39, 218, 60,
        231, 55, 237, 57, 270, 34, 285, 46, 309, 31, 360, 59, 360, 144, 0, 144,
    )
    val ridge = polygon(
        0, 54, 17, 44, 27, 47, 44, 36, 51, 38, 77, 14, 92, 30, 99, 27, 119, 48,
        126, 45, 156, 68, 171, 61, 200, 79, 216, 68, 238, 73, 265, 57, 277, 62,
        294, 49, 301, 51, 322, 25, 337, 38, 343, 35, 360, 52, 360, 144, 0, 144,
    )
    val snow = polygon(32, 56, 77, 14, 72, 31, 82, 27, 102, 54, 79, 36, 62, 55, 68, 39, 55, 49, 58, 41).apply {
        addPath(polygon(95, 31, 99, 27, 119, 48, 108, 42, 111, 49))
        addPath(polygon(301, 51, 322, 25, 337, 38, 324, 33, 328, 50, 319, 39, 307, 54, 311, 44))
    }
    val scree = polygon(76, 45, 80, 39, 91, 56, 81, 48, 73, 61).apply {
        addPath(polygon(58, 51, 65, 46, 46, 70))
        addPath(polygon(316, 47, 319, 44, 311, 62))
    }
    val valley = polygon(0, 50, 88, 71, 118, 62, 197, 81, 236, 67, 265, 69, 360, 50, 360, 144, 0, 144)
    val forest = Path().apply {
        moveTo(0f, 144f)
        for (x in 0..360 step 2) {
            val y = 128f - kotlin.math.abs(x - 176) * .26f
            lineTo(x.toFloat(), y - random.nextFloat() * 9)
            lineTo(x + 1f, y)
        }
        lineTo(360f, 144f)
        close()
    }
    val bridge = Path().apply {
        for (index in -1..7) {
            val x = index * 49f + 9f
            moveTo(x, 89f)
            lineTo(x, 144f)
            lineTo(x + 5f, 144f)
            lineTo(x + 5f, 116f)
            cubicTo(x + 5f, 89f, x + 44f, 89f, x + 44f, 116f)
            lineTo(x + 44f, 144f)
            lineTo(x + 49f, 144f)
            lineTo(x + 49f, 89f)
            close()
        }
    }
    val pines = Path().apply {
        for (index in 0..32) {
            val x = if (index < 16) index * 5f else 360f - (index - 16) * 4f
            val h = (80f - minOf(x, 360f - x)) * (.6f + random.nextFloat() * .6f)
            for (tier in 0..3) {
                val y = 144f - h + h * tier * .21f
                val width = h * (.07f + tier * .025f)
                moveTo(x, y)
                lineTo(x - width, y + h * .44f)
                lineTo(x + width, y + h * .44f)
                close()
            }
        }
    }
    val cab = polygon(0, 0, 7, 0, 28, 10, 30, 14, 27, 16, 0, 16)
    val body = polygon(0, 1, 7, 1, 26, 10, 27, 14, 0, 14)
    val windshield = polygon(0, 4, 14, 4, 27, 10, 0, 10)
}
