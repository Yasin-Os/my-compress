package com.yasin.mycompress.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yasin.mycompress.ui.icons.MyCompressIcons
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
private val SmoothPressCurve = CubicBezierEasing(0.32f, 0.0f, 0.18f, 1.0f)
private val SparkleAnglesRad = floatArrayOf(
    0.42f,
    1.15f,
    2.02f,
    3.56f,
    4.28f,
    5.12f
)

/**
 * Delightful ~1.02 s pure Compose/Canvas/GPU launch animation for My Compressor:
 * 1) Soft rise + ambient radial aura bloom & inward dual press-brackets glide (200 ms)
 * 2) Tactile compression squeeze + subtle tilt + concentric shockwaves & freed-byte sparkles (300 ms)
 * 3) Under-damped physics spring rebound + diagonal specular shimmer sweep & wordmark slide (340 ms)
 * 4) Velvet zoom-dissolve into the already-mounted HomeScreen underneath (180 ms)
 *
 * Every animated float is read strictly inside DrawScope or GraphicsLayerScope —
 * ZERO recompositions per frame, zero bitmaps, 60fps GPU transforms, and skippable on first tap.
 */
@Composable
fun LaunchSquashSplash(
    onFinished: () -> Unit
) {
    val scaleX = remember { Animatable(0.82f) }
    val scaleY = remember { Animatable(0.82f) }
    val cardLiftY = remember { Animatable(18f) }
    val cardTiltDeg = remember { Animatable(0f) }
    val cardAlpha = remember { Animatable(0f) }
    val bracketGap = remember { Animatable(1f) }
    val pulseProgress = remember { Animatable(0f) }
    val shimmerSweep = remember { Animatable(-0.6f) }
    val textAlpha = remember { Animatable(0f) }
    val textSlideY = remember { Animatable(14f) }
    val overlayAlpha = remember { Animatable(1f) }
    val overlayScale = remember { Animatable(1f) }

    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val onPrimaryContainerColor = MaterialTheme.colorScheme.onPrimaryContainer

    LaunchedEffect(Unit) {
        // Stage 1 (200 ms): Soft floating entrance, ambient glow bloom & press brackets glide inward
        coroutineScope {
            launch { cardAlpha.animateTo(1f, tween(170, easing = EmphasizedDecelerate)) }
            launch { cardLiftY.animateTo(0f, tween(200, easing = EmphasizedDecelerate)) }
            launch { scaleX.animateTo(1.05f, tween(200, easing = EmphasizedDecelerate)) }
            launch { scaleY.animateTo(1.05f, tween(200, easing = EmphasizedDecelerate)) }
            launch { bracketGap.animateTo(0.32f, tween(200, easing = EmphasizedDecelerate)) }
            launch { textAlpha.animateTo(0.82f, tween(200, easing = EmphasizedDecelerate)) }
            launch { textSlideY.animateTo(3f, tween(200, easing = EmphasizedDecelerate)) }
        }

        // Stage 2 (300 ms): Tactile horizontal compression squeeze + radial shockwaves & sparkles
        coroutineScope {
            launch { bracketGap.animateTo(0f, tween(280, easing = SmoothPressCurve)) }
            launch { scaleX.animateTo(0.58f, tween(300, easing = SmoothPressCurve)) }
            launch { scaleY.animateTo(1.22f, tween(300, easing = SmoothPressCurve)) }
            launch { cardTiltDeg.animateTo(-2.6f, tween(300, easing = SmoothPressCurve)) }
            launch { pulseProgress.animateTo(1f, tween(320, easing = EmphasizedDecelerate)) }
        }

        // Stage 3 (340 ms): Expressive spring rebound + specular shimmer sweep & wordmark lock
        coroutineScope {
            launch {
                scaleX.animateTo(
                    targetValue = 1.0f,
                    animationSpec = spring(dampingRatio = 0.50f, stiffness = 430f)
                )
            }
            launch {
                scaleY.animateTo(
                    targetValue = 1.0f,
                    animationSpec = spring(dampingRatio = 0.50f, stiffness = 430f)
                )
            }
            launch {
                cardTiltDeg.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.58f, stiffness = 400f)
                )
            }
            launch { bracketGap.animateTo(0.65f, tween(290, easing = EmphasizedDecelerate)) }
            launch { shimmerSweep.animateTo(1.6f, tween(330, easing = EmphasizedDecelerate)) }
            launch { textAlpha.animateTo(1f, tween(180)) }
            launch { textSlideY.animateTo(0f, tween(200, easing = EmphasizedDecelerate)) }
        }

        // Stage 4 (180 ms): Velvet zoom-dissolve into the ready HomeScreen (~1,020 ms total)
        coroutineScope {
            launch {
                overlayAlpha.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 180, easing = FastOutLinearInEasing)
                )
            }
            launch {
                overlayScale.animateTo(
                    targetValue = 1.04f,
                    animationSpec = tween(durationMillis = 180, easing = FastOutLinearInEasing)
                )
            }
        }
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                this.alpha = overlayAlpha.value
                this.scaleX = overlayScale.value
                this.scaleY = overlayScale.value
            }
            .background(MaterialTheme.colorScheme.background)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onFinished() })
            },
        contentAlignment = Alignment.Center
    ) {
        // Subtle ambient radial gradient aura reactive to the user's custom theme colors
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width * 0.5f, size.height * 0.46f)
            val auraRadius = size.minDimension * (0.44f + 0.10f * pulseProgress.value)
            val auraAlpha = (cardAlpha.value * 0.18f).coerceIn(0f, 0.25f)
            if (auraAlpha > 0.005f && auraRadius > 1f) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primaryColor.copy(alpha = auraAlpha),
                            tertiaryColor.copy(alpha = auraAlpha * 0.45f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = auraRadius
                    ),
                    radius = auraRadius,
                    center = center
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier.size(230.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val p = pulseProgress.value

                    // Dual concentric compression shockwave rings + 6 freed-byte geometric sparkles
                    if (p > 0.01f) {
                        val outerRadius = 46.dp.toPx() + (62.dp.toPx() * p)
                        val outerAlpha = ((1f - p) * 0.45f).coerceIn(0f, 1f)
                        drawCircle(
                            color = primaryColor.copy(alpha = outerAlpha),
                            radius = outerRadius,
                            center = center,
                            style = Stroke(width = 2.4.dp.toPx())
                        )

                        val innerP = ((p - 0.15f) / 0.85f).coerceIn(0f, 1f)
                        if (innerP > 0.01f) {
                            val innerRadius = 38.dp.toPx() + (46.dp.toPx() * innerP)
                            val innerAlpha = ((1f - innerP) * 0.30f).coerceIn(0f, 1f)
                            drawCircle(
                                color = tertiaryColor.copy(alpha = innerAlpha),
                                radius = innerRadius,
                                center = center,
                                style = Stroke(width = 1.6.dp.toPx())
                            )
                        }

                        val sparkleAlpha = (sin(p * Math.PI).toFloat() * 0.72f).coerceIn(0f, 1f)
                        val sparkleDist = 48.dp.toPx() + (52.dp.toPx() * p)
                        val dotRadius = (3.0.dp.toPx() * (1f - p * 0.45f)).coerceAtLeast(1f)
                        for (angle in SparkleAnglesRad) {
                            val sx = center.x + cos(angle) * sparkleDist
                            val sy = center.y + sin(angle) * sparkleDist
                            drawCircle(
                                color = primaryColor.copy(alpha = sparkleAlpha),
                                radius = dotRadius,
                                center = Offset(sx, sy)
                            )
                        }
                    }

                    // Dual inward vector press chevrons (»  «)
                    val gapPx = (35.dp.toPx() * scaleX.value) + (24.dp.toPx() * bracketGap.value)
                    val chevronHalfH = 14.dp.toPx()
                    val chevronDepth = 9.dp.toPx()
                    val strokePx = 3.dp.toPx()
                    val chevronAlpha = (cardAlpha.value * (1f - bracketGap.value * 0.50f)).coerceIn(0f, 1f)

                    // Left primary chevron '>' & outer echo chevron
                    val leftTipX = center.x - gapPx - 8.dp.toPx()
                    drawLine(
                        color = primaryColor.copy(alpha = chevronAlpha),
                        start = Offset(leftTipX - chevronDepth, center.y - chevronHalfH),
                        end = Offset(leftTipX, center.y),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = primaryColor.copy(alpha = chevronAlpha),
                        start = Offset(leftTipX - chevronDepth, center.y + chevronHalfH),
                        end = Offset(leftTipX, center.y),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round
                    )
                    val leftEchoX = leftTipX - 9.dp.toPx()
                    drawLine(
                        color = primaryColor.copy(alpha = chevronAlpha * 0.45f),
                        start = Offset(leftEchoX - chevronDepth * 0.75f, center.y - chevronHalfH * 0.72f),
                        end = Offset(leftEchoX, center.y),
                        strokeWidth = strokePx * 0.75f,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = primaryColor.copy(alpha = chevronAlpha * 0.45f),
                        start = Offset(leftEchoX - chevronDepth * 0.75f, center.y + chevronHalfH * 0.72f),
                        end = Offset(leftEchoX, center.y),
                        strokeWidth = strokePx * 0.75f,
                        cap = StrokeCap.Round
                    )

                    // Right primary chevron '<' & outer echo chevron
                    val rightTipX = center.x + gapPx + 8.dp.toPx()
                    drawLine(
                        color = primaryColor.copy(alpha = chevronAlpha),
                        start = Offset(rightTipX + chevronDepth, center.y - chevronHalfH),
                        end = Offset(rightTipX, center.y),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = primaryColor.copy(alpha = chevronAlpha),
                        start = Offset(rightTipX + chevronDepth, center.y + chevronHalfH),
                        end = Offset(rightTipX, center.y),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round
                    )
                    val rightEchoX = rightTipX + 9.dp.toPx()
                    drawLine(
                        color = primaryColor.copy(alpha = chevronAlpha * 0.45f),
                        start = Offset(rightEchoX + chevronDepth * 0.75f, center.y - chevronHalfH * 0.72f),
                        end = Offset(rightEchoX, center.y),
                        strokeWidth = strokePx * 0.75f,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = primaryColor.copy(alpha = chevronAlpha * 0.45f),
                        start = Offset(rightEchoX + chevronDepth * 0.75f, center.y + chevronHalfH * 0.72f),
                        end = Offset(rightEchoX, center.y),
                        strokeWidth = strokePx * 0.75f,
                        cap = StrokeCap.Round
                    )
                }

                Surface(
                    shape = RoundedCornerShape(30.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.5.dp, primaryColor.copy(alpha = 0.28f)),
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .size(100.dp)
                        .graphicsLayer {
                            this.alpha = cardAlpha.value
                            this.scaleX = scaleX.value
                            this.scaleY = scaleY.value
                            this.translationY = cardLiftY.value.dp.toPx()
                            this.rotationZ = cardTiltDeg.value
                        }
                        .drawWithContent {
                            drawContent()
                            val sweep = shimmerSweep.value
                            if (sweep in -0.4f..1.4f) {
                                val bandCenter = size.width * sweep
                                val bandHalf = size.width * 0.38f
                                drawRect(
                                    brush = Brush.linearGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            Color.White.copy(alpha = 0.30f),
                                            Color.Transparent
                                        ),
                                        start = Offset(bandCenter - bandHalf, 0f),
                                        end = Offset(bandCenter + bandHalf, size.height)
                                    )
                                )
                            }
                        }
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        primaryColor.copy(alpha = 0.14f),
                                        Color.Transparent,
                                        onPrimaryContainerColor.copy(alpha = 0.05f)
                                    )
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = MyCompressIcons.SqueezedFileLogo,
                            contentDescription = "My Compressor",
                            tint = primaryColor,
                            modifier = Modifier.size(54.dp)
                        )
                    }
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    alpha = textAlpha.value
                    translationY = textSlideY.value.dp.toPx()
                }
            ) {
                Text(
                    text = "My Compressor",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = "On-device · 60fps · Custom Themes",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}
