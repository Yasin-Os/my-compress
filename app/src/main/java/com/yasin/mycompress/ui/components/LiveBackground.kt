package com.yasin.mycompress.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import kotlin.math.sin
import kotlin.random.Random

/** Landing-page background: deep emerald gradient + floating glow orbs + drifting particles. */
@Composable
fun LiveLandingBackground(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "liveBg")
    val t by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 24000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "liveBgT"
    )
    val particles = remember {
        val rnd = Random(42)
        List(42) {
            Triple(rnd.nextFloat(), rnd.nextFloat(), 0.4f + rnd.nextFloat() * 0.6f)
        }
    }
    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF042B29),
                    Color(0xFF07332F),
                    Color(0xFF0B5E56),
                    Color(0xFF042B29)
                )
            )
        )
        // Floating glow orbs (slow sine drift)
        val phase = t * (2f * Math.PI.toFloat())
        val orb1 = Offset(
            x = size.width * 0.12f + sin(phase) * size.width * 0.08f,
            y = size.height * 0.16f + sin(phase * 0.7f + 1.3f) * size.height * 0.05f
        )
        val orb2 = Offset(
            x = size.width * 0.88f + sin(phase * 0.8f + 2.1f) * size.width * 0.07f,
            y = size.height * 0.72f + sin(phase * 0.6f) * size.height * 0.06f
        )
        val orb3 = Offset(
            x = size.width * 0.55f + sin(phase * 0.5f + 4.0f) * size.width * 0.10f,
            y = size.height * 0.45f + sin(phase * 0.9f + 0.6f) * size.height * 0.04f
        )
        listOf(
            Triple(orb1, size.minDimension * 0.55f, Color(0xFF0D8A7E)),
            Triple(orb2, size.minDimension * 0.62f, Color(0xFF2DD4BF)),
            Triple(orb3, size.minDimension * 0.45f, Color(0xFF5EEAD4))
        ).forEach { (center, radius, color) ->
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color.copy(alpha = 0.30f), Color.Transparent),
                    center = center,
                    radius = radius
                ),
                radius = radius,
                center = center
            )
        }
        // Drifting particles rising slowly, wrapping around
        particles.forEach { (px, py, speed) ->
            val y = ((py - t * 0.12f * speed) % 1f + 1f) % 1f
            val x = px + sin(phase * speed + px * 10f) * 0.012f
            drawCircle(
                color = Color(0xFFA7F3D0).copy(alpha = 0.20f + 0.25f * speed),
                radius = 1.6f + 2.4f * speed,
                center = Offset(x * size.width, y * size.height)
            )
        }
    }
}

/** Full-screen confetti celebration shown after a batch finishes compressing. */
@Composable
fun ConfettiCelebration(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "confetti")
    val t by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "confettiT"
    )
    val pieces = remember {
        val rnd = Random(7)
        val colors = listOf(
            Color(0xFF2DD4BF), Color(0xFF5EEAD4), Color(0xFFA7F3D0),
            Color(0xFFF59E0B), Color(0xFF38BDF8), Color(0xFFF472B6),
            Color(0xFFA78BFA), Color(0xFFFACC15)
        )
        List(140) {
            ConfettiPiece(
                x = rnd.nextFloat(),
                delay = rnd.nextFloat() * 0.55f,
                speed = 0.75f + rnd.nextFloat() * 0.6f,
                size = 5f + rnd.nextFloat() * 8f,
                color = colors[rnd.nextInt(colors.size)],
                swayPhase = rnd.nextFloat() * 6.28f,
                round = rnd.nextBoolean()
            )
        }
    }
    Canvas(modifier = modifier.fillMaxSize()) {
        pieces.forEach { piece ->
            val local = ((t - piece.delay) * piece.speed).coerceIn(0f, 1.2f)
            if (local <= 0f || local >= 1.15f) return@forEach
            val y = -0.05f + local * 1.15f
            val x = piece.x + sin(local * 9f + piece.swayPhase) * 0.02f
            val alpha = if (local > 0.9f) (1.15f - local) / 0.25f else 1f
            val center = Offset(x * size.width, y * size.height)
            if (piece.round) {
                drawCircle(
                    color = piece.color.copy(alpha = alpha.coerceIn(0f, 1f)),
                    radius = piece.size * 0.45f,
                    center = center
                )
            } else {
                val w = piece.size
                val h = piece.size * (0.35f + 0.65f * kotlin.math.abs(sin(local * 12f + piece.swayPhase)))
                drawRect(
                    color = piece.color.copy(alpha = alpha.coerceIn(0f, 1f)),
                    topLeft = Offset(center.x - w / 2f, center.y - h / 2f),
                    size = androidx.compose.ui.geometry.Size(w, h)
                )
            }
        }
    }
}

private data class ConfettiPiece(
    val x: Float,
    val delay: Float,
    val speed: Float,
    val size: Float,
    val color: Color,
    val swayPhase: Float,
    val round: Boolean
)
