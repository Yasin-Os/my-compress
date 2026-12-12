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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yasin.mycompress.ui.icons.MyCompressIcons
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
private val HydraulicPressCurve = CubicBezierEasing(0.30f, 0.0f, 0.16f, 1.0f)

private val FreedByteAnglesRad = floatArrayOf(
    0.34f,
    0.92f,
    2.22f,
    2.80f,
    3.48f,
    4.06f,
    5.36f,
    5.94f
)

/**
 * ~0.98 s pure Compose/Canvas/GPU hydraulic-squeeze launch animation for My Compressor:
 * 1) Floating entrance + radial pressure aura & hydraulic press jaws glide inward (180 ms)
 * 2) Tactile vice-press squeeze + ghost original-size footprint + shockwaves & freed-byte sparks (280 ms)
 * 3) Under-damped spring lock into a sleeker compact gem + diagonal specular shimmer sweep (340 ms)
 * 4) Velvet zoom-dissolve revealing the already-mounted HomeScreen underneath (180 ms)
 *
 * All animated floats are read strictly inside DrawScope or GraphicsLayerScope —
 * zero per-frame recompositions, 60fps GPU transforms, idempotent tap-to-skip,
 * and displays "© Powered by: Yasin Adnan" clearly beneath the launch animation.
 */
@Composable
fun LaunchSquashSplash(
    onFinished: () -> Unit
) {
    var hasFinished by remember { mutableStateOf(false) }
    val finishOnce = remember(onFinished) {
        {
            if (!hasFinished) {
                hasFinished = true
                onFinished()
            }
        }
    }

    val scaleX = remember { Animatable(0.84f) }
    val scaleY = remember { Animatable(0.84f) }
    val cardLiftY = remember { Animatable(16f) }
    val cardTiltDeg = remember { Animatable(0f) }
    val cardAlpha = remember { Animatable(0f) }
    val jawGap = remember { Animatable(1f) }
    val squeezeFootprint = remember { Animatable(0f) }
    val pulseProgress = remember { Animatable(0f) }
    val shimmerSweep = remember { Animatable(-0.55f) }
    val textAlpha = remember { Animatable(0f) }
    val textSlideY = remember { Animatable(12f) }
    val creditAlpha = remember { Animatable(0f) }
    val creditSlideY = remember { Animatable(8f) }
    val overlayAlpha = remember { Animatable(1f) }
    val overlayScale = remember { Animatable(1f) }

    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val onPrimaryContainerColor = MaterialTheme.colorScheme.onPrimaryContainer
    val ghostDashEffect = remember {
        PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
    }

    LaunchedEffect(Unit) {
        // Stage 1 (180 ms): Bloated pre-compress card floats in while press jaws approach & credit appears
        coroutineScope {
            launch { cardAlpha.animateTo(1f, tween(160, easing = EmphasizedDecelerate)) }
            launch { cardLiftY.animateTo(0f, tween(180, easing = EmphasizedDecelerate)) }
            launch { scaleX.animateTo(1.08f, tween(180, easing = EmphasizedDecelerate)) }
            launch { scaleY.animateTo(1.05f, tween(180, easing = EmphasizedDecelerate)) }
            launch { jawGap.animateTo(0.28f, tween(180, easing = EmphasizedDecelerate)) }
            launch { textAlpha.animateTo(0.88f, tween(180, easing = EmphasizedDecelerate)) }
            launch { textSlideY.animateTo(2f, tween(180, easing = EmphasizedDecelerate)) }
            launch { creditAlpha.animateTo(1f, tween(180, easing = EmphasizedDecelerate)) }
            launch { creditSlideY.animateTo(0f, tween(180, easing = EmphasizedDecelerate)) }
        }

        // Stage 2 (280 ms): Hydraulic vice-press squeeze + original-footprint outline & freed-byte burst
        coroutineScope {
            launch { jawGap.animateTo(0f, tween(260, easing = HydraulicPressCurve)) }
            launch { scaleX.animateTo(0.56f, tween(280, easing = HydraulicPressCurve)) }
            launch { scaleY.animateTo(1.20f, tween(280, easing = HydraulicPressCurve)) }
            launch { cardTiltDeg.animateTo(-2.2f, tween(280, easing = HydraulicPressCurve)) }
            launch { squeezeFootprint.animateTo(1f, tween(240, easing = EmphasizedDecelerate)) }
            launch { pulseProgress.animateTo(1f, tween(300, easing = EmphasizedDecelerate)) }
        }

        // Stage 3 (340 ms): Spring rebound into a visibly tighter compact gem (0.94x) + specular sheen
        coroutineScope {
            launch {
                scaleX.animateTo(
                    targetValue = 0.94f,
                    animationSpec = spring(dampingRatio = 0.52f, stiffness = 460f)
                )
            }
            launch {
                scaleY.animateTo(
                    targetValue = 0.94f,
                    animationSpec = spring(dampingRatio = 0.52f, stiffness = 460f)
                )
            }
            launch {
                cardTiltDeg.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.60f, stiffness = 420f)
                )
            }
            launch { jawGap.animateTo(0.58f, tween(280, easing = EmphasizedDecelerate)) }
            launch { squeezeFootprint.animateTo(0f, tween(260, easing = EmphasizedDecelerate)) }
            launch { shimmerSweep.animateTo(1.55f, tween(320, easing = EmphasizedDecelerate)) }
            launch { textAlpha.animateTo(1f, tween(160)) }
            launch { textSlideY.animateTo(0f, tween(180, easing = EmphasizedDecelerate)) }
        }

        // Stage 4 (180 ms): Velvet zoom-dissolve into the live HomeScreen (~980 ms total)
        coroutineScope {
            launch {
                overlayAlpha.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 180, easing = FastOutLinearInEasing)
                )
            }
            launch {
                overlayScale.animateTo(
                    targetValue = 1.035f,
                    animationSpec = tween(durationMillis = 180, easing = FastOutLinearInEasing)
                )
            }
        }
        finishOnce()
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
                detectTapGestures(onTap = { finishOnce() })
            },
        contentAlignment = Alignment.Center
    ) {
        // Ambient radial pressure glow reactive to the user's accent color
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width * 0.5f, size.height * 0.45f)
            val auraRadius = size.minDimension * (0.42f + 0.11f * pulseProgress.value)
            val auraAlpha = (cardAlpha.value * 0.20f).coerceIn(0f, 0.26f)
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
            modifier = Modifier
                .systemBarsPadding()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier.size(228.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val p = pulseProgress.value
                    val ghostAlpha = (squeezeFootprint.value * 0.34f).coerceIn(0f, 0.4f)

                    // Pre-squeeze "original file size" ghost outline showing how much space was squeezed away
                    if (ghostAlpha > 0.01f) {
                        val ghostSize = 108.dp.toPx()
                        val ghostCorner = 30.dp.toPx()
                        drawRoundRect(
                            color = primaryColor.copy(alpha = ghostAlpha),
                            topLeft = Offset(center.x - ghostSize / 2f, center.y - ghostSize / 2f),
                            size = Size(ghostSize, ghostSize),
                            cornerRadius = CornerRadius(ghostCorner, ghostCorner),
                            style = Stroke(
                                width = 1.5.dp.toPx(),
                                pathEffect = ghostDashEffect
                            )
                        )
                    }

                    // Dual concentric compression shockwaves + 8 escaping freed-byte particles
                    if (p > 0.01f) {
                        val outerRadiusX = 46.dp.toPx() + (66.dp.toPx() * p)
                        val outerRadiusY = 46.dp.toPx() + (52.dp.toPx() * p)
                        val outerAlpha = ((1f - p) * 0.46f).coerceIn(0f, 1f)
                        drawOval(
                            color = primaryColor.copy(alpha = outerAlpha),
                            topLeft = Offset(center.x - outerRadiusX, center.y - outerRadiusY),
                            size = Size(outerRadiusX * 2f, outerRadiusY * 2f),
                            style = Stroke(width = 2.3.dp.toPx())
                        )

                        val innerP = ((p - 0.14f) / 0.86f).coerceIn(0f, 1f)
                        if (innerP > 0.01f) {
                            val innerRadius = 38.dp.toPx() + (46.dp.toPx() * innerP)
                            val innerAlpha = ((1f - innerP) * 0.32f).coerceIn(0f, 1f)
                            drawCircle(
                                color = tertiaryColor.copy(alpha = innerAlpha),
                                radius = innerRadius,
                                center = center,
                                style = Stroke(width = 1.6.dp.toPx())
                            )
                        }

                        val sparkAlpha = (sin(p * Math.PI).toFloat() * 0.82f).coerceIn(0f, 1f)
                        val baseDist = 44.dp.toPx() + (56.dp.toPx() * p)
                        val dotRadius = (3.1.dp.toPx() * (1f - p * 0.42f)).coerceAtLeast(1.1f)
                        FreedByteAnglesRad.forEachIndexed { idx, angle ->
                            val dist = if (idx % 2 == 0) baseDist else baseDist * 0.88f
                            val sx = center.x + cos(angle) * dist
                            val sy = center.y + sin(angle) * dist * 0.86f
                            val tint = if (idx % 2 == 0) primaryColor else tertiaryColor
                            drawCircle(
                                color = tint.copy(alpha = sparkAlpha),
                                radius = if (idx % 2 == 0) dotRadius else dotRadius * 0.82f,
                                center = Offset(sx, sy)
                            )
                        }
                    }

                    // Sculpted Hydraulic Vice-Press Plates + Double Inward Force Chevrons (»|  |«)
                    val plateEdgePx = (49.dp.toPx() * scaleX.value) + (24.dp.toPx() * jawGap.value) + 5.dp.toPx()
                    val plateHalfH = 21.dp.toPx()
                    val plateStroke = 3.6.dp.toPx()
                    val chevronHalfH = 12.5.dp.toPx()
                    val chevronDepth = 8.5.dp.toPx()
                    val chevronStroke = 3.0.dp.toPx()
                    val jawAlpha = (cardAlpha.value * (1f - jawGap.value * 0.46f)).coerceIn(0f, 1f)

                    // Left vertical hydraulic press jaw
                    val leftPlateX = center.x - plateEdgePx
                    drawLine(
                        color = primaryColor.copy(alpha = jawAlpha),
                        start = Offset(leftPlateX, center.y - plateHalfH),
                        end = Offset(leftPlateX, center.y + plateHalfH),
                        strokeWidth = plateStroke,
                        cap = StrokeCap.Round
                    )
                    // Left primary force chevron '>'
                    val leftTipX = leftPlateX - 5.5.dp.toPx()
                    drawLine(
                        color = primaryColor.copy(alpha = jawAlpha * 0.92f),
                        start = Offset(leftTipX - chevronDepth, center.y - chevronHalfH),
                        end = Offset(leftTipX, center.y),
                        strokeWidth = chevronStroke,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = primaryColor.copy(alpha = jawAlpha * 0.92f),
                        start = Offset(leftTipX - chevronDepth, center.y + chevronHalfH),
                        end = Offset(leftTipX, center.y),
                        strokeWidth = chevronStroke,
                        cap = StrokeCap.Round
                    )
                    // Left trailing echo chevron
                    val leftEchoX = leftTipX - 8.5.dp.toPx()
                    drawLine(
                        color = tertiaryColor.copy(alpha = jawAlpha * 0.48f),
                        start = Offset(leftEchoX - chevronDepth * 0.74f, center.y - chevronHalfH * 0.72f),
                        end = Offset(leftEchoX, center.y),
                        strokeWidth = chevronStroke * 0.76f,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = tertiaryColor.copy(alpha = jawAlpha * 0.48f),
                        start = Offset(leftEchoX - chevronDepth * 0.74f, center.y + chevronHalfH * 0.72f),
                        end = Offset(leftEchoX, center.y),
                        strokeWidth = chevronStroke * 0.76f,
                        cap = StrokeCap.Round
                    )

                    // Right vertical hydraulic press jaw
                    val rightPlateX = center.x + plateEdgePx
                    drawLine(
                        color = primaryColor.copy(alpha = jawAlpha),
                        start = Offset(rightPlateX, center.y - plateHalfH),
                        end = Offset(rightPlateX, center.y + plateHalfH),
                        strokeWidth = plateStroke,
                        cap = StrokeCap.Round
                    )
                    // Right primary force chevron '<'
                    val rightTipX = rightPlateX + 5.5.dp.toPx()
                    drawLine(
                        color = primaryColor.copy(alpha = jawAlpha * 0.92f),
                        start = Offset(rightTipX + chevronDepth, center.y - chevronHalfH),
                        end = Offset(rightTipX, center.y),
                        strokeWidth = chevronStroke,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = primaryColor.copy(alpha = jawAlpha * 0.92f),
                        start = Offset(rightTipX + chevronDepth, center.y + chevronHalfH),
                        end = Offset(rightTipX, center.y),
                        strokeWidth = chevronStroke,
                        cap = StrokeCap.Round
                    )
                    // Right trailing echo chevron
                    val rightEchoX = rightTipX + 8.5.dp.toPx()
                    drawLine(
                        color = tertiaryColor.copy(alpha = jawAlpha * 0.48f),
                        start = Offset(rightEchoX + chevronDepth * 0.74f, center.y - chevronHalfH * 0.72f),
                        end = Offset(rightEchoX, center.y),
                        strokeWidth = chevronStroke * 0.76f,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = tertiaryColor.copy(alpha = jawAlpha * 0.48f),
                        start = Offset(rightEchoX + chevronDepth * 0.74f, center.y + chevronHalfH * 0.72f),
                        end = Offset(rightEchoX, center.y),
                        strokeWidth = chevronStroke * 0.76f,
                        cap = StrokeCap.Round
                    )
                }

                // Centerpiece Squeezed-Gem Icon Card
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.5.dp, primaryColor.copy(alpha = 0.34f)),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .size(98.dp)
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
                                            Color.White.copy(alpha = 0.34f),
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
                                        primaryColor.copy(alpha = 0.18f),
                                        Color.Transparent,
                                        tertiaryColor.copy(alpha = 0.10f),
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
                            modifier = Modifier.size(56.dp)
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
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = "On-device · 60fps · Smart Squeeze",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "© Powered by: Yasin Adnan",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.25.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.graphicsLayer {
                    alpha = creditAlpha.value
                    translationY = creditSlideY.value.dp.toPx()
                }
            )
        }
    }
}
