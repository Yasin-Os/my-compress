package com.yasin.mycompress.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private val EmeraldCore = Color(0xFF0D8A7E)
private val TealGlow = Color(0xFF5EEAD4)
private val MintAccent = Color(0xFFA7F3D0)
private val DarkGlassBg = Color(0xCC062825)
private val DarkGlassBorder = Color(0x665EEAD4)
private val BadgeBg = Color(0x330D8A7E)
private val TrackBg = Color(0x335EEAD4)

private val ChipShape = RoundedCornerShape(14.dp)
private val BadgeShape = RoundedCornerShape(8.dp)
private val TrackShape = RoundedCornerShape(99.dp)

private val ProgressBrush = Brush.horizontalGradient(
    colors = listOf(EmeraldCore, TealGlow, MintAccent)
)

/**
 * Compact landing-page squeeze animation shown while a file compresses:
 * »| arrows press in from both sides, the chip squeezes, the size counts
 * down live and a −% badge shows the saving. (Design code via Gemini.)
 */
@Composable
fun SqueezeCompressAnimation(
    fileName: String,
    originalBytes: Long,
    currentBytes: Long,
    progress: Float,
    modifier: Modifier = Modifier
) {
    val clampedProgress = progress.coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = clampedProgress,
        animationSpec = tween(durationMillis = 220, easing = LinearOutSlowInEasing),
        label = "compressProgress"
    )
    val animatedBytes by animateFloatAsState(
        targetValue = max(0L, currentBytes).toFloat(),
        animationSpec = tween(durationMillis = 220, easing = LinearOutSlowInEasing),
        label = "liveBytes"
    )
    val infiniteTransition = rememberInfiniteTransition(label = "squeezeRhythm")
    // Keep as State and read only inside graphicsLayer lambdas (P1-66), so
    // the endless pulse invalidates the layer, not the whole composition.
    val squeezePulseState = infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 620, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "squeezePulse"
    )

    val displayBytes = animatedBytes.roundToLong()
    val savedPercent = if (originalBytes > 0L) {
        val saved = max(0L, originalBytes - displayBytes)
        ((saved.toDouble() / originalBytes.toDouble()) * 100.0).roundToInt().coerceIn(0, 99)
    } else {
        0
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(
            text = "»|",
            color = TealGlow,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier
                .padding(end = 6.dp)
                .graphicsLayer {
                    val pulse = squeezePulseState.value
                    translationX = pulse * 6.dp.toPx()
                    alpha = 0.65f + (pulse * 0.35f)
                }
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .graphicsLayer {
                    scaleX = 1f - (animatedProgress * 0.06f) -
                        (squeezePulseState.value * 0.03f)
                }
                .clip(ChipShape)
                .background(DarkGlassBg)
                .border(width = 1.dp, color = DarkGlassBorder, shape = ChipShape)
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = fileName,
                        color = MintAccent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${squeezeFormatBytes(originalBytes)} → ≈ ${squeezeFormatBytes(displayBytes)}",
                        color = TealGlow,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(BadgeShape)
                        .background(BadgeBg)
                        .border(width = 1.dp, color = EmeraldCore, shape = BadgeShape)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "≈ −${savedPercent}%",
                        color = MintAccent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(TrackShape)
                    .background(TrackBg)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .graphicsLayer {
                            scaleX = animatedProgress
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        }
                        .background(ProgressBrush)
                )
            }
        }
        Text(
            text = "|«",
            color = TealGlow,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier
                .padding(start = 6.dp)
                .graphicsLayer {
                    val pulse = squeezePulseState.value
                    translationX = -pulse * 6.dp.toPx()
                    alpha = 0.65f + (pulse * 0.35f)
                }
        )
    }
}

private fun squeezeFormatBytes(bytes: Long): String {
    val safe = max(0L, bytes)
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        safe >= gb -> "${squeezeOneDecimal(safe / gb)} GB"
        safe >= mb -> "${squeezeOneDecimal(safe / mb)} MB"
        safe >= kb -> "${squeezeOneDecimal(safe / kb)} KB"
        else -> "$safe B"
    }
}

private fun squeezeOneDecimal(value: Double): String {
    val tenths = (value * 10.0).roundToLong()
    return "${tenths / 10L}.${tenths % 10L}"
}
