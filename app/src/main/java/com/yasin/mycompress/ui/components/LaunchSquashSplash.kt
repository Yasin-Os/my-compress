package com.yasin.mycompress.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

// "Squeeze Core" splash designed by Claude AI (2026-12-14).
private val Decel = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
private val Std = CubicBezierEasing(0.2f, 0f, 0f, 1f)
private val Slam = CubicBezierEasing(0.7f, 0f, 0.84f, 0f)
private val Rebound = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)
private val Flow = CubicBezierEasing(0.55f, 0f, 0.1f, 1f)
private val Open = CubicBezierEasing(0.3f, 0f, 0f, 1f)

private fun p(t: Float, a: Float, b: Float, e: Easing): Float =
    e.transform(((t - a) / (b - a)).coerceIn(0f, 1f))

@Composable
fun LaunchSquashSplash(onFinished: () -> Unit) {
    var hasFinished by remember { mutableStateOf(false) }
    val clock = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        clock.animateTo(1200f, tween(1200, easing = LinearEasing))
        if (!hasFinished) {
            hasFinished = true
            onFinished()
        }
    }
    val t = clock.value
    val wordAlpha = p(t, 720f, 900f, Decel) * (1f - p(t, 1000f, 1080f, Std))

    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val unit = 2.4f * density
            fun ux(v: Float) = cx + (v - 54f) * unit
            fun uy(v: Float) = cy + (v - 54f) * unit
            val gap = p(t, 1000f, 1200f, Open) * (size.height / 2f + 60f * density)
            val panelBrush = Brush.linearGradient(
                colors = listOf(Color(0xFF12684D), Color(0xFF0B3D2E), Color(0xFF03160F)),
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height)
            )
            val bgAlpha = p(t, 0f, 150f, Std)
            drawRect(
                brush = panelBrush, alpha = bgAlpha,
                topLeft = Offset(0f, 0f),
                size = Size(size.width, (cy - gap).coerceAtLeast(0f))
            )
            drawRect(
                brush = panelBrush, alpha = bgAlpha,
                topLeft = Offset(0f, cy + gap),
                size = Size(size.width, (size.height - cy - gap).coerceAtLeast(0f))
            )
            if (gap > 1f) {
                val edgeAlpha = 1f - p(t, 1120f, 1200f, Std)
                listOf(cy - gap, cy + gap).forEach { y ->
                    drawLine(
                        Color(0xFF5EEAD4).copy(alpha = 0.9f * edgeAlpha),
                        Offset(0f, y), Offset(size.width, y),
                        strokeWidth = 1.5f * density
                    )
                }
            }
            val glowAlpha = when {
                t < 420f -> 0.5f * p(t, 0f, 420f, Std)
                t < 560f -> 0.5f - 0.15f * p(t, 420f, 560f, Std)
                t < 700f -> 0.35f + 0.65f * p(t, 560f, 700f, Slam)
                else -> 1f - 0.4f * p(t, 700f, 1000f, Decel)
            } * (1f - p(t, 1000f, 1080f, Std))
            val glowR = (80f + 60f * p(t, 0f, 700f, Decel)) * density
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF10D98A).copy(alpha = 0.55f * glowAlpha),
                        Color(0xFF10D98A).copy(alpha = 0f)
                    ),
                    center = Offset(cx, cy), radius = glowR
                ),
                radius = glowR, center = Offset(cx, cy)
            )
            for (i in 0 until 28) {
                val delay = 80f + (i * 53 % 180)
                val pp = p(t, delay, delay + 320f, Flow)
                if (pp <= 0f || pp >= 1f) continue
                val angle = Math.toRadians(i * 137.508)
                val startR = (120 + (i * 37 % 70)) * density
                val sx = cx + (cos(angle) * startR).toFloat()
                val sy = cy + (sin(angle) * startR).toFloat()
                val tx = ux(54f + (i * 29 % 24) - 12f)
                val ty = uy(54f + (i * 41 % 30) - 15f)
                val swirl = 18f * density * sin(Math.PI * pp).toFloat()
                val px = sx + (tx - sx) * pp - sin(angle).toFloat() * swirl
                val py = sy + (ty - sy) * pp + cos(angle).toFloat() * swirl
                val fade = min(pp / 0.2f, 1f) * min((1f - pp) / 0.15f, 1f)
                drawCircle(
                    color = (if (i % 4 == 0) Color.White else Color(0xFF5EEAD4))
                        .copy(alpha = 0.85f * fade.coerceIn(0f, 1f)),
                    radius = (3f - 2f * pp) * density,
                    center = Offset(px, py)
                )
            }
            val o = when {
                t < 150f -> 34f
                t < 420f -> 34f - 12f * p(t, 150f, 420f, Decel)
                t < 560f -> 22f + 3f * p(t, 420f, 560f, Std)
                t < 700f -> 25f - 28f * p(t, 560f, 700f, Slam)
                t < 860f -> -3f + 3f * p(t, 700f, 860f, Rebound)
                else -> 0f
            }
            val jawAlpha = p(t, 150f, 420f, Decel)
            val blockH = (2f * (7f + o)).coerceIn(8f, 36f)
            val blockW = if (t >= 700f) 50f else 30f + 20f * (36f - blockH) / 28f
            val slabAlpha = jawAlpha * (1f - p(t, 1000f, 1080f, Std))
            if (slabAlpha > 0f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xFF10D98A), Color(0xFF5EEAD4),
                            Color(0xFFF2FFFB), Color(0xFF5EEAD4), Color(0xFF10D98A)
                        ),
                        startX = ux(54f - blockW / 2f),
                        endX = ux(54f + blockW / 2f)
                    ),
                    topLeft = Offset(ux(54f - blockW / 2f), uy(54f - blockH / 2f)),
                    size = Size(blockW * unit, blockH * unit),
                    cornerRadius = CornerRadius(
                        min(7f, blockH / 2f) * unit, min(7f, blockH / 2f) * unit
                    ),
                    alpha = slabAlpha
                )
                if (t in 700f..820f) {
                    val flash = 1f - p(t, 700f, 820f, Std)
                    drawRoundRect(
                        color = Color.White.copy(alpha = flash * 0.8f),
                        topLeft = Offset(ux(54f - blockW / 2f), uy(54f - blockH / 2f)),
                        size = Size(blockW * unit, blockH * unit),
                        cornerRadius = CornerRadius(4f * unit, 4f * unit)
                    )
                }
            }
            val jawStroke = Stroke(
                width = 9f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round
            )
            fun jaw(points: List<Offset>, color: Color) {
                val path = Path().apply {
                    moveTo(points[0].x, points[0].y)
                    lineTo(points[1].x, points[1].y)
                    lineTo(points[2].x, points[2].y)
                }
                drawPath(path, color.copy(alpha = jawAlpha), style = jawStroke)
            }
            jaw(
                listOf(
                    Offset(ux(36f), uy(32.5f - o) - gap),
                    Offset(ux(54f), uy(42.5f - o) - gap),
                    Offset(ux(72f), uy(32.5f - o) - gap)
                ),
                Color.White
            )
            jaw(
                listOf(
                    Offset(ux(36f), uy(75.5f + o) + gap),
                    Offset(ux(54f), uy(65.5f + o) + gap),
                    Offset(ux(72f), uy(75.5f + o) + gap)
                ),
                Color(0xFFF4FFFB)
            )
            if (t in 700f..1000f) {
                val rp = p(t, 700f, 1000f, Decel)
                drawCircle(
                    color = Color(0xFF5EEAD4).copy(alpha = 0.6f * (1f - rp)),
                    radius = (30f + 160f * rp) * density,
                    center = Offset(cx, cy),
                    style = Stroke(width = (3f - 2.5f * rp) * density)
                )
            }
            if (t in 700f..960f) {
                val sp = p(t, 700f, 960f, Decel)
                for (side in listOf(-1f, 1f)) {
                    for (i in 0 until 8) {
                        val ang = Math.toRadians((i * 10 - 35).toDouble())
                        val travel = (30 + (i * 17 % 50)) * density * sp
                        val sx = ux(if (side < 0) 29f else 79f)
                        val ex = sx + side * (cos(ang) * travel).toFloat()
                        val ey = cy + (sin(ang) * travel).toFloat()
                        drawLine(
                            Color(0xFF5EEAD4).copy(alpha = 0.9f * (1f - sp)),
                            Offset(ex, ey),
                            Offset(ex + side * 10f * density * (1f - sp), ey),
                            strokeWidth = 2f * density, cap = StrokeCap.Round
                        )
                    }
                }
            }
        }
        if (wordAlpha > 0f) {
            Text(
                text = "My Compressor",
                color = Color(0xFFEFFFF9),
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .align(Alignment.Center)
                    .graphicsLayer {
                        alpha = wordAlpha
                        translationY = (110f + 8f * (1f - wordAlpha)) * density
                    }
            )
        }
    }
}
