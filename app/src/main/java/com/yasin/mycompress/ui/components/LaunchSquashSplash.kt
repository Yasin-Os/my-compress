package com.yasin.mycompress.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yasin.mycompress.ui.icons.MyCompressIcons
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
private val SmoothPressCurve = CubicBezierEasing(0.32f, 0.0f, 0.18f, 1.0f)

/**
 * Expressive ~1.06 s (within 900 ms–1.2 s) pure Compose/vector launch animation:
 * 1) Rise & inward press-brackets glide (220 ms)
 * 2) Deep precision horizontal squeeze + radiating vector pulse ring (340 ms)
 * 3) Elastic physics spring rebound & wordmark lock (330 ms)
 * 4) Velvet dissolve into Home (170 ms)
 * Zero bitmaps, 60fps GPU transforms, skippable immediately on tap without delaying Home mount.
 */
@Composable
fun LaunchSquashSplash(
    onFinished: () -> Unit
) {
    val scaleX = remember { Animatable(0.86f) }
    val scaleY = remember { Animatable(0.86f) }
    val cardAlpha = remember { Animatable(0f) }
    val bracketGap = remember { Animatable(1f) }
    val pulseProgress = remember { Animatable(0f) }
    val textAlpha = remember { Animatable(0f) }
    val overlayAlpha = remember { Animatable(1f) }

    val primaryColor = MaterialTheme.colorScheme.primary

    LaunchedEffect(Unit) {
        // Stage 1 (220 ms): Soft entrance & press brackets glide inward
        coroutineScope {
            launch {
                cardAlpha.animateTo(1f, tween(180, easing = EmphasizedDecelerate))
            }
            launch {
                scaleX.animateTo(1.03f, tween(220, easing = EmphasizedDecelerate))
            }
            launch {
                scaleY.animateTo(1.03f, tween(220, easing = EmphasizedDecelerate))
            }
            launch {
                bracketGap.animateTo(0.35f, tween(220, easing = EmphasizedDecelerate))
            }
            launch {
                textAlpha.animateTo(0.85f, tween(220, easing = EmphasizedDecelerate))
            }
        }

        // Stage 2 (340 ms): Deep horizontal compression press + radial pulse ripple
        coroutineScope {
            launch {
                bracketGap.animateTo(0f, tween(320, easing = SmoothPressCurve))
            }
            launch {
                scaleX.animateTo(0.60f, tween(340, easing = SmoothPressCurve))
            }
            launch {
                scaleY.animateTo(1.20f, tween(340, easing = SmoothPressCurve))
            }
            launch {
                pulseProgress.animateTo(1f, tween(340, easing = EmphasizedDecelerate))
            }
        }

        // Stage 3 (330 ms): Crisp physics spring release & lock
        coroutineScope {
            launch {
                scaleX.animateTo(
                    targetValue = 1.0f,
                    animationSpec = spring(dampingRatio = 0.56f, stiffness = 380f)
                )
            }
            launch {
                scaleY.animateTo(
                    targetValue = 1.0f,
                    animationSpec = spring(dampingRatio = 0.56f, stiffness = 380f)
                )
            }
            launch {
                bracketGap.animateTo(0.55f, tween(280, easing = EmphasizedDecelerate))
            }
            launch {
                textAlpha.animateTo(1f, tween(200))
            }
        }

        // Stage 4 (170 ms): Velvet dissolve into ready Home screen (~1,060 ms total)
        overlayAlpha.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 170, easing = FastOutLinearInEasing)
        )
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = overlayAlpha.value }
            .background(MaterialTheme.colorScheme.background)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onFinished() })
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier.size(210.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    // Radiating compression halo ring
                    val p = pulseProgress.value
                    if (p > 0.01f) {
                        val ringRadius = (46.dp.toPx()) + (54.dp.toPx() * p)
                        val ringAlpha = ((1f - p) * 0.42f).coerceIn(0f, 1f)
                        drawCircle(
                            color = primaryColor.copy(alpha = ringAlpha),
                            radius = ringRadius,
                            center = center,
                            style = Stroke(width = 2.5.dp.toPx())
                        )
                    }

                    // Left & right inward vector press chevrons (»  «)
                    val gapPx = (34.dp.toPx() * scaleX.value) + (24.dp.toPx() * bracketGap.value)
                    val chevronHalfH = 14.dp.toPx()
                    val chevronDepth = 9.dp.toPx()
                    val strokePx = 3.dp.toPx()
                    val chevronAlpha = (cardAlpha.value * (1f - bracketGap.value * 0.45f)).coerceIn(0f, 1f)

                    // Left press chevron '>'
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

                    // Right press chevron '<'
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
                }

                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    tonalElevation = 4.dp,
                    modifier = Modifier
                        .size(96.dp)
                        .graphicsLayer {
                            this.alpha = cardAlpha.value
                            this.scaleX = scaleX.value
                            this.scaleY = scaleY.value
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = MyCompressIcons.SqueezedFileLogo,
                            contentDescription = "My Compress",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(52.dp)
                        )
                    }
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer { alpha = textAlpha.value }
            ) {
                Text(
                    text = "My Compress",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                ) {
                    Text(
                        text = "On-device · Fast · Free",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}
