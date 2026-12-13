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

enum class BackgroundTheme(val label: String) {
    LANDING("Landing"),
    AURORA("Aurora"),
    OCEAN("Ocean"),
    SUNSET("Sunset"),
    MINIMAL("Minimal")
}

private data class BgPalette(
    val base: List<Color>,
    val blobs: List<Color>,
    val orb: Color,
    val particle: Color
)

private fun paletteFor(theme: BackgroundTheme): BgPalette = when (theme) {
    // Exact landing-page background: linear-gradient(160deg,#042B29,#021817 55%,#011110)
    // blobs rgba(13,138,126,.55) / rgba(11,94,86,.6) / rgba(45,212,191,.24)
    BackgroundTheme.LANDING -> BgPalette(
        base = listOf(Color(0xFF042B29), Color(0xFF021817), Color(0xFF011110)),
        blobs = listOf(Color(0xFF0D8A7E), Color(0xFF0B5E56), Color(0xFF2DD4BF)),
        orb = Color(0xFFA7F3D0),
        particle = Color(0xFFA7F3D0)
    )
    BackgroundTheme.AURORA -> BgPalette(
        base = listOf(Color(0xFF12082E), Color(0xFF0A0620), Color(0xFF05030F)),
        blobs = listOf(Color(0xFF7C3AED), Color(0xFF2563EB), Color(0xFF06B6D4)),
        orb = Color(0xFFC4B5FD),
        particle = Color(0xFFDDD6FE)
    )
    BackgroundTheme.OCEAN -> BgPalette(
        base = listOf(Color(0xFF04263B), Color(0xFF021826), Color(0xFF010E16)),
        blobs = listOf(Color(0xFF0284C7), Color(0xFF0891B2), Color(0xFF22D3EE)),
        orb = Color(0xFFBAE6FD),
        particle = Color(0xFFBAE6FD)
    )
    BackgroundTheme.SUNSET -> BgPalette(
        base = listOf(Color(0xFF2B1207), Color(0xFF1C0B12), Color(0xFF12060A)),
        blobs = listOf(Color(0xFFEA580C), Color(0xFFDB2777), Color(0xFFF59E0B)),
        orb = Color(0xFFFDE68A),
        particle = Color(0xFFFED7AA)
    )
    BackgroundTheme.MINIMAL -> BgPalette(
        base = listOf(Color(0xFF0B1210), Color(0xFF0B1210), Color(0xFF0B1210)),
        blobs = emptyList(),
        orb = Color.Transparent,
        particle = Color.Transparent
    )
}

/** Live animated background in the landing-page style, with selectable themes. */
@Composable
fun LiveLandingBackground(
    modifier: Modifier = Modifier,
    theme: BackgroundTheme = BackgroundTheme.LANDING
) {
    val palette = paletteFor(theme)
    val transition = rememberInfiniteTransition(label = "liveBg")
    val t by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 26000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "liveBgT"
    )
    val particles = remember {
        val rnd = Random(42)
        List(36) { Triple(rnd.nextFloat(), rnd.nextFloat(), 0.4f + rnd.nextFloat() * 0.6f) }
    }
    // Landing orbs: 70px@8%/22%, 34px@84%/16%, 110px@76%/68%, 22px@22%/78%, 14px@55%/40%
    val orbs = remember {
        listOf(
            Triple(0.08f, 0.22f, 70f),
            Triple(0.84f, 0.16f, 34f),
            Triple(0.76f, 0.68f, 110f),
            Triple(0.22f, 0.78f, 22f),
            Triple(0.55f, 0.40f, 14f)
        )
    }
    Canvas(modifier = modifier.fillMaxSize()) {
        // 160deg base gradient (diagonal)
        drawRect(
            brush = Brush.linearGradient(
                colors = palette.base,
                start = Offset(0f, 0f),
                end = Offset(size.width * 0.35f, size.height)
            )
        )
        if (palette.blobs.isEmpty()) return@Canvas
        val phase = t * (2f * Math.PI.toFloat())
        // Three huge drifting blobs, like the landing page (19s/23s/27s alternate)
        val blobCenters = listOf(
            Offset(
                size.width * 0.05f + sin(phase * 1.37f) * size.width * 0.10f,
                size.height * 0.02f + sin(phase * 1.37f + 1.2f) * size.height * 0.06f
            ),
            Offset(
                size.width * 0.98f + sin(phase * 1.13f + 2.0f) * size.width * 0.09f,
                size.height * 0.30f + sin(phase * 1.13f) * size.height * 0.07f
            ),
            Offset(
                size.width * 0.30f + sin(phase * 0.96f + 4.0f) * size.width * 0.11f,
                size.height * 1.02f + sin(phase * 0.96f + 0.8f) * size.height * 0.05f
            )
        )
        val blobAlphas = listOf(0.55f, 0.60f, 0.24f)
        blobCenters.forEachIndexed { i, center ->
            val radius = size.maxDimension * 0.75f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        palette.blobs[i].copy(alpha = blobAlphas[i]),
                        Color.Transparent
                    ),
                    center = center,
                    radius = radius
                ),
                radius = radius,
                center = center
            )
        }
        // Floating glass orbs
        orbs.forEachIndexed { i, (ox, oy, diameter) ->
            val floatY = sin(phase * (1.6f + i * 0.35f) + i * 1.7f) * 14f
            val center = Offset(ox * size.width, oy * size.height + floatY)
            val radius = diameter * 1.6f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        palette.orb.copy(alpha = 0.38f),
                        palette.blobs[0].copy(alpha = 0.13f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = radius
                ),
                radius = radius,
                center = center
            )
        }
        // Gentle drifting particles
        particles.forEach { (px, py, speed) ->
            val y = ((py - t * 0.10f * speed) % 1f + 1f) % 1f
            val x = px + sin(phase * speed + px * 10f) * 0.012f
            drawCircle(
                color = palette.particle.copy(alpha = 0.16f + 0.22f * speed),
                radius = 1.6f + 2.2f * speed,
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
            // Burst from screen center first, then rain down
            val burst = (local / 0.22f).coerceIn(0f, 1f)
            val easeOut = 1f - (1f - burst) * (1f - burst)
            val fallY = -0.05f + local * 1.15f
            val y = if (burst < 1f) {
                0.42f + (fallY - 0.42f) * easeOut * 0.35f
            } else {
                fallY
            }
            val x = 0.5f + (piece.x - 0.5f) * (0.25f + 0.75f * easeOut) +
                sin(local * 9f + piece.swayPhase) * 0.02f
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
