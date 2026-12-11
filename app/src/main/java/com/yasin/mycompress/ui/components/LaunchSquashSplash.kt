package com.yasin.mycompress.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yasin.mycompress.ui.icons.MyCompressIcons
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Lightweight Compose/vector app-start splash (<540 ms total, zero bitmap allocations,
 * GPU graphicsLayer transform only, skippable immediately on tap) where the launcher icon
 * performs a crisp horizontal "squash" (compress) & rebound into Home.
 */
@Composable
fun LaunchSquashSplash(
    onFinished: () -> Unit
) {
    val scaleX = remember { Animatable(1f) }
    val scaleY = remember { Animatable(1f) }
    val overlayAlpha = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        // Phase 1 (190 ms): Horizontal squeeze inward
        coroutineScope {
            launch {
                scaleX.animateTo(
                    targetValue = 0.66f,
                    animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing)
                )
            }
            launch {
                scaleY.animateTo(
                    targetValue = 1.16f,
                    animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing)
                )
            }
        }
        // Phase 2 (180 ms): Crisp elastic rebound
        coroutineScope {
            launch {
                scaleX.animateTo(
                    targetValue = 1.0f,
                    animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
                )
            }
            launch {
                scaleY.animateTo(
                    targetValue = 1.0f,
                    animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
                )
            }
        }
        // Phase 3 (140 ms): Fast dissolve into Home (total = 510 ms < 600 ms)
        overlayAlpha.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 140, easing = FastOutLinearInEasing)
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
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier
                    .size(92.dp)
                    .graphicsLayer {
                        this.scaleX = scaleX.value
                        this.scaleY = scaleY.value
                    }
            ) {
                Icon(
                    imageVector = MyCompressIcons.SqueezedFileLogo,
                    contentDescription = "My Compress",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(54.dp)
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "My Compress",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
    }
}
