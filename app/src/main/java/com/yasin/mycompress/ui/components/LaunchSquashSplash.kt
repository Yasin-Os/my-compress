package com.yasin.mycompress.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun seg(t: Float, start: Float, end: Float): Float =
    ((t - start) / (end - start)).coerceIn(0f, 1f)

private fun easeOut(x: Float): Float = 1f - (1f - x) * (1f - x) * (1f - x)

/**
 * Launch splash from Yasin's zipper-file icon: file pops in, zipper teeth
 * appear, slider zips down, arrows squeeze with a ripple, wordmark fades.
 * Small copyright signature at the bottom.
 */
@Composable
fun LaunchSquashSplash(onFinished: () -> Unit) {
    var hasFinished by remember { mutableStateOf(false) }
    // Finish exactly once: timer, tap-to-skip, or back press (P2-94).
    // The clickable below also consumes taps so they cannot fall
    // through to the NavHost mounted behind the splash.
    fun finish() {
        if (!hasFinished) {
            hasFinished = true
            onFinished()
        }
    }
    BackHandler { finish() }
    val clock = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        clock.animateTo(3000f, tween(3000, easing = LinearEasing))
        finish()
    }
    val t = clock.value
    val bg = Color(0xFFF5F9FF)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .semantics { contentDescription = "My Compressor splash" }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClickLabel = "Skip splash"
            ) { finish() },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(modifier = Modifier.size(240.dp)) {
                val u = size.minDimension / 1024f
                val fileIn = easeOut(seg(t, 0f, 675f))
                val squeeze = seg(t, 2025f, 2400f)
                val squishX = 1f - 0.07f * squeeze * (1f - seg(t, 2400f, 2775f))
                scale(scaleX = fileIn * squishX, scaleY = fileIn, pivot = center) {
                    // file body
                    val body = Path().apply {
                        moveTo(376f * u, 212f * u); lineTo(602f * u, 212f * u)
                        lineTo(712f * u, 322f * u); lineTo(712f * u, 748f * u)
                        quadraticBezierTo(712f * u, 812f * u, 648f * u, 812f * u)
                        lineTo(376f * u, 812f * u)
                        quadraticBezierTo(312f * u, 812f * u, 312f * u, 748f * u)
                        lineTo(312f * u, 276f * u)
                        quadraticBezierTo(312f * u, 212f * u, 376f * u, 212f * u)
                        close()
                    }
                    drawPath(body, Brush.linearGradient(
                        listOf(Color(0xFF34A4FF), Color(0xFF1A4FFF)),
                        Offset(312f * u, 212f * u), Offset(712f * u, 812f * u)))
                    val fold = Path().apply {
                        moveTo(602f * u, 212f * u); lineTo(602f * u, 262f * u)
                        quadraticBezierTo(602f * u, 322f * u, 662f * u, 322f * u)
                        lineTo(712f * u, 322f * u); close()
                    }
                    drawPath(fold, Color(0xFF8FE3FF))
                    // zipper teeth appear one by one
                    val toothYs = listOf(
                        468f to 252f, 512f to 282f, 468f to 312f, 512f to 342f,
                        468f to 372f, 512f to 402f, 468f to 432f, 512f to 462f)
                    toothYs.forEachIndexed { i, (x, y) ->
                        val a = seg(t, 600f + i * 105f, 825f + i * 105f)
                        if (a > 0f) drawRoundRect(
                            Color.White.copy(alpha = a),
                            Offset(x * u, y * u), Size(44f * u, 30f * u),
                            CornerRadius(8f * u, 8f * u))
                    }
                    // slider zips down
                    val zip = easeOut(seg(t, 675f, 1875f))
                    val sliderY = (500f - 248f * (1f - zip)) * u
                    if (zip > 0f) {
                        drawRoundRect(Color.White, Offset(456f * u, sliderY),
                            Size(112f * u, 104f * u), CornerRadius(30f * u, 30f * u))
                        drawRoundRect(Color.White, Offset(484f * u, sliderY + 96f * u),
                            Size(56f * u, 120f * u), CornerRadius(28f * u, 28f * u))
                        drawCircle(Color(0xFF2A62FF), 14f * u,
                            Offset(512f * u, sliderY + 160f * u))
                    }
                }
                // arrows fly in and squeeze
                val arrowIn = easeOut(seg(t, 1725f, 2250f))
                if (arrowIn > 0f) {
                    val off = (1f - arrowIn) * 260f * u
                    val cyan = Brush.linearGradient(
                        listOf(Color(0xFF6CF2E2), Color(0xFF1CC6D8)),
                        Offset(0f, 428f * u), Offset(0f, 596f * u))
                    translate(left = -off) {
                        val left = Path().apply {
                            moveTo(140f * u, 476f * u); lineTo(262f * u, 476f * u)
                            lineTo(262f * u, 428f * u); lineTo(372f * u, 512f * u)
                            lineTo(262f * u, 596f * u); lineTo(262f * u, 548f * u)
                            lineTo(140f * u, 548f * u); close()
                        }
                        drawPath(left, cyan)
                        drawPath(left, cyan, style = Stroke(16f * u))
                    }
                    translate(left = off) {
                        val right = Path().apply {
                            moveTo(884f * u, 476f * u); lineTo(762f * u, 476f * u)
                            lineTo(762f * u, 428f * u); lineTo(652f * u, 512f * u)
                            lineTo(762f * u, 596f * u); lineTo(762f * u, 548f * u)
                            lineTo(884f * u, 548f * u); close()
                        }
                        drawPath(right, cyan)
                        drawPath(right, cyan, style = Stroke(16f * u))
                    }
                }
                // ripple
                val ripple = seg(t, 2250f, 2925f)
                if (ripple in 0.01f..0.99f) {
                    drawCircle(Color(0xFF1CC6D8).copy(alpha = (1f - ripple) * 0.5f),
                        radius = (180f + 300f * ripple) * u, center = center,
                        style = Stroke(6f * u))
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(
                "My Compressor",
                color = Color(0xFF12306E).copy(alpha = seg(t, 2100f, 2625f)),
                fontSize = 26.sp, fontWeight = FontWeight.Bold
            )
        }
        Text(
            "© Powered by: Yasin Adnan",
            color = Color(0xFF5B6B8C).copy(alpha = seg(t, 2325f, 2850f)),
            fontSize = 12.sp,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 36.dp)
        )
    }
}
