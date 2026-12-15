package com.yasin.mycompress.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import kotlin.math.sin
import kotlin.random.Random

enum class BackgroundTheme(val label: String) {
    LANDING("Emerald"),
    AURORA("Aurora"),
    OCEAN("Ocean"),
    SUNSET("Sunset"),
    MINIMAL("Midnight")
}

// Background themes designed by Claude AI (2026-12-14):
// light contrast (dominant/support/accent glow + near-black between),
// layered depth (big faint slow orbs, small bright quick), varied hue.
private data class GlowSpec(
    val color: Color, val alpha: Float,
    val x: Float, val y: Float, val radiusFrac: Float,
    val driftX: Float, val driftY: Float, val periodSec: Float
)

private data class OrbSpec(
    val x: Float, val y: Float, val diameterDp: Float, val alpha: Float
)

private data class BgPalette(
    val base: List<Color>,
    val glows: List<GlowSpec>,
    val orbTint: Color,
    val orbs: List<OrbSpec>,
    val particle: Color,
    val particleAlpha: Float,
    val particleCount: Int
)

private fun paletteFor(theme: BackgroundTheme): BgPalette = when (theme) {
    BackgroundTheme.LANDING -> BgPalette( // Emerald Premium
        base = listOf(Color(0xFF0B3D2E), Color(0xFF06241B), Color(0xFF020C09)),
        glows = listOf(
            GlowSpec(Color(0xFF10D98A), 0.48f, 0.15f, 0.12f, 0.85f, 1f, 1f, 18f),
            GlowSpec(Color(0xFF00B8A0), 0.36f, 0.92f, 0.46f, 0.70f, -1f, 0f, 23f),
            GlowSpec(Color(0xFFC9F26B), 0.18f, 0.30f, 0.92f, 0.75f, 1f, -1f, 29f)
        ),
        orbTint = Color(0xFF7CFFC4),
        orbs = listOf(
            OrbSpec(0.86f, 0.11f, 132f, 0.24f), OrbSpec(0.07f, 0.33f, 60f, 0.32f),
            OrbSpec(0.94f, 0.67f, 96f, 0.20f), OrbSpec(0.14f, 0.82f, 168f, 0.13f),
            OrbSpec(0.64f, 0.94f, 36f, 0.38f)
        ),
        particle = Color(0xFFD6FFE9), particleAlpha = 0.45f, particleCount = 36
    )
    BackgroundTheme.AURORA -> BgPalette(
        base = listOf(Color(0xFF07142B), Color(0xFF081F2C), Color(0xFF030810)),
        glows = listOf(
            GlowSpec(Color(0xFF2BFFB0), 0.44f, 0.20f, 0.22f, 0.90f, 1f, 0f, 20f),
            GlowSpec(Color(0xFF7B5CFF), 0.42f, 0.85f, 0.30f, 0.80f, -1f, 1f, 26f),
            GlowSpec(Color(0xFF19C8FF), 0.30f, 0.45f, 0.62f, 0.85f, 0f, -1f, 31f)
        ),
        orbTint = Color(0xFFA9F5FF),
        orbs = listOf(
            OrbSpec(0.12f, 0.09f, 76f, 0.28f), OrbSpec(0.91f, 0.19f, 144f, 0.16f),
            OrbSpec(0.05f, 0.58f, 112f, 0.15f), OrbSpec(0.87f, 0.74f, 54f, 0.32f),
            OrbSpec(0.40f, 0.95f, 92f, 0.18f)
        ),
        particle = Color(0xFFE8FBFF), particleAlpha = 0.60f, particleCount = 55
    )
    BackgroundTheme.OCEAN -> BgPalette( // Ocean Deep
        base = listOf(Color(0xFF06385A), Color(0xFF041F3A), Color(0xFF010A17)),
        glows = listOf(
            GlowSpec(Color(0xFF00C2FF), 0.42f, 0.76f, 0.06f, 0.90f, -1f, 1f, 22f),
            GlowSpec(Color(0xFF0E7CFF), 0.38f, 0.04f, 0.52f, 0.80f, 1f, 0f, 27f),
            GlowSpec(Color(0xFF00E5C3), 0.24f, 0.72f, 0.90f, 0.75f, -1f, -1f, 33f)
        ),
        orbTint = Color(0xFF8FE3FF),
        orbs = listOf(
            OrbSpec(0.16f, 0.15f, 44f, 0.36f), OrbSpec(0.90f, 0.35f, 88f, 0.22f),
            OrbSpec(0.08f, 0.70f, 136f, 0.14f), OrbSpec(0.78f, 0.82f, 62f, 0.30f),
            OrbSpec(0.47f, 0.97f, 180f, 0.10f)
        ),
        particle = Color(0xFFBDEEFF), particleAlpha = 0.40f, particleCount = 40
    )
    BackgroundTheme.SUNSET -> BgPalette( // Sunset Glow
        base = listOf(Color(0xFF2A0F3D), Color(0xFF3E1232), Color(0xFF12060F)),
        glows = listOf(
            GlowSpec(Color(0xFFFF7A45), 0.48f, 0.82f, 0.13f, 0.80f, 0f, 1f, 19f),
            GlowSpec(Color(0xFFFF3D81), 0.34f, 0.06f, 0.48f, 0.85f, 1f, -1f, 25f),
            GlowSpec(Color(0xFFFFC25C), 0.22f, 0.55f, 0.97f, 0.90f, -1f, 0f, 30f)
        ),
        orbTint = Color(0xFFFFC3A0),
        orbs = listOf(
            OrbSpec(0.78f, 0.09f, 120f, 0.28f), OrbSpec(0.10f, 0.26f, 52f, 0.32f),
            OrbSpec(0.95f, 0.56f, 76f, 0.24f), OrbSpec(0.09f, 0.86f, 156f, 0.14f),
            OrbSpec(0.68f, 0.92f, 42f, 0.36f)
        ),
        particle = Color(0xFFFFE3C2), particleAlpha = 0.50f, particleCount = 32
    )
    BackgroundTheme.MINIMAL -> BgPalette( // Midnight Minimal
        base = listOf(Color(0xFF101826), Color(0xFF0A0F1A), Color(0xFF04060B)),
        glows = listOf(
            GlowSpec(Color(0xFF3D6BFF), 0.24f, 0.86f, 0.09f, 0.80f, -1f, 1f, 32f),
            GlowSpec(Color(0xFF22D3A6), 0.15f, 0.00f, 0.60f, 0.70f, 1f, 0f, 38f),
            GlowSpec(Color(0xFF8B7CFF), 0.14f, 0.76f, 0.96f, 0.75f, -1f, -1f, 44f)
        ),
        orbTint = Color(0xFFC5D4FF),
        orbs = listOf(
            OrbSpec(0.88f, 0.16f, 104f, 0.14f), OrbSpec(0.08f, 0.30f, 36f, 0.24f),
            OrbSpec(0.93f, 0.63f, 48f, 0.18f), OrbSpec(0.12f, 0.79f, 128f, 0.09f),
            OrbSpec(0.60f, 0.95f, 28f, 0.28f)
        ),
        particle = Color(0xFFFFFFFF), particleAlpha = 0.35f, particleCount = 24
    )
}

private val ORB_FLOAT_PERIODS = floatArrayOf(7f, 9f, 11f, 13f, 15f)

/** Live animated background, Claude-designed themes, draw-phase only. */
@Composable
fun LiveLandingBackground(
    modifier: Modifier = Modifier,
    theme: BackgroundTheme = BackgroundTheme.LANDING
) {
    val palette = remember(theme) { paletteFor(theme) }
    // Respect the system animator scale: 0 means the user turned animations off,
    // so draw one static frame instead of animating forever (P1-66).
    val context = LocalContext.current
    val animationsEnabled = remember(context) {
        runCatching {
            android.provider.Settings.Global.getFloat(
                context.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) > 0f
        }.getOrDefault(true)
    }
    // Pause when not foreground (P1-66): no infinite transition at all while
    // the lifecycle is below RESUMED (backgrounded, permission dialog, ...),
    // so no frame clock or draw work runs for an unseen background. The last
    // drawn phase is kept in a plain holder and shown frozen meanwhile.
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        )
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isResumed = lifecycleOwner.lifecycle.currentState
                .isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val lastPhase = remember { floatArrayOf(0f) }
    val transition = rememberInfiniteTransition(label = "liveBg")
    // Keep the animated value as State and read it only inside the draw
    // lambda, so each frame invalidates drawing only, never recomposition.
    val tState = if (animationsEnabled && isResumed) {
        transition.animateFloat(
            // Resume from the frozen phase instead of jumping to 0.
            initialValue = lastPhase[0],
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 60000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "liveBgT"
        )
    } else {
        null
    }
    val particles = remember(theme) {
        val rnd = Random(42)
        List(palette.particleCount) {
            Triple(rnd.nextFloat(), rnd.nextFloat(), 0.4f + rnd.nextFloat() * 0.6f)
        }
    }
    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                // Base gradient depends only on size/theme: build once per
                // size instead of allocating a brush every frame (P1-66).
                val baseBrush = Brush.linearGradient(
                    colors = palette.base,
                    start = Offset(0f, 0f),
                    end = Offset(size.width * 0.35f, size.height)
                )
                onDrawBehind {
        val t = tState?.value?.also { lastPhase[0] = it }
            ?: if (animationsEnabled) lastPhase[0] else 0.25f
        drawRect(brush = baseBrush)
        val seconds = t * 60f
        // Glow blobs: 4-stop falloff, drift 10% width, radius breathing
        palette.glows.forEach { glow ->
            val drift = sin(seconds / glow.periodSec * 3.14159f)
            val center = Offset(
                (glow.x + glow.driftX * 0.10f * drift) * size.width,
                (glow.y + glow.driftY * 0.05f * drift) * size.height
            )
            val radius = glow.radiusFrac * size.width *
                (1f + 0.06f * sin(seconds / glow.periodSec * 6.28318f))
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0f to glow.color.copy(alpha = glow.alpha),
                        0.4f to glow.color.copy(alpha = glow.alpha * 0.55f),
                        0.7f to glow.color.copy(alpha = glow.alpha * 0.18f),
                        1f to glow.color.copy(alpha = 0f)
                    ),
                    center = center,
                    radius = radius
                ),
                radius = radius,
                center = center
            )
        }
        // Glass orbs: lit body, rim, highlight, slow float
        palette.orbs.forEachIndexed { i, orb ->
            val floatY = sin(seconds / ORB_FLOAT_PERIODS[i % 5] * 6.28318f + i * 1.7f) *
                10f * density
            val center = Offset(orb.x * size.width, orb.y * size.height + floatY)
            val radius = orb.diameterDp * density / 2f
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0f to Color.White.copy(alpha = orb.alpha * 0.8f),
                        0.55f to palette.orbTint.copy(alpha = orb.alpha * 0.45f),
                        1f to palette.orbTint.copy(alpha = orb.alpha * 0.10f)
                    ),
                    center = Offset(
                        center.x - radius * 0.3f,
                        center.y - radius * 0.4f
                    ),
                    radius = radius * 1.4f
                ),
                radius = radius,
                center = center
            )
            drawCircle(
                color = Color.White.copy(alpha = orb.alpha * 0.55f),
                radius = radius,
                center = center,
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = 1f * density
                )
            )
            drawCircle(
                color = Color.White.copy(alpha = orb.alpha * 0.9f),
                radius = radius * 0.12f,
                center = Offset(
                    center.x - radius * 0.35f,
                    center.y - radius * 0.45f
                )
            )
        }
        // Particles drifting up with twinkle
        particles.forEach { (px, py, speed) ->
            val y = ((py - seconds * 0.008f * speed) % 1f + 1f) % 1f
            val x = px + sin(seconds * 0.4f * speed + px * 10f) * 0.012f
            val twinkle = 0.4f + 0.6f *
                (0.5f + 0.5f * sin(seconds * 1.5f * speed + px * 20f))
            drawCircle(
                color = palette.particle.copy(
                    alpha = palette.particleAlpha * twinkle
                ),
                radius = (0.8f + 1.2f * speed) * density,
                center = Offset(x * size.width, y * size.height)
            )
        }
                }
            }
    )
}

/** Full-screen confetti celebration shown after a batch finishes compressing. */
@Composable
fun ConfettiCelebration(modifier: Modifier = Modifier) {
    // One single run, never repeats
    val anim = remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        anim.animateTo(
            1f,
            animationSpec = tween(durationMillis = 4200, easing = LinearEasing)
        )
    }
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
        val t = anim.value
        pieces.forEach { piece ->
            val local = ((t - piece.delay) * piece.speed).coerceIn(0f, 1.2f)
            if (local <= 0f || local >= 1.15f) return@forEach
            // Spread out from the top box, then rain down
            val burst = (local / 0.22f).coerceIn(0f, 1f)
            val easeOut = 1f - (1f - burst) * (1f - burst)
            val fallY = 0.06f + local * 1.05f
            val y = if (burst < 1f) {
                0.06f + (fallY - 0.06f) * easeOut * 0.30f
            } else {
                fallY
            }
            val x = 0.5f + (piece.x - 0.5f) * (0.15f + 0.85f * easeOut) +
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
