package com.evertrail.gymcoach.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.gymcoach.ui.theme.GymColors
import kotlinx.coroutines.delay

/**
 * Full-screen luminous border flash when the rest timer finishes (ideal for loud gyms).
 * Triggers whenever [triggerTick] increments above 0.
 */
@Composable
fun RestGlowOverlay(
    triggerTick: Long,
    modifier: Modifier = Modifier
) {
    val alpha = remember { Animatable(0f) }

    LaunchedEffect(triggerTick) {
        if (triggerTick <= 0L) return@LaunchedEffect
        alpha.snapTo(0.95f)
        alpha.animateTo(0f, animationSpec = tween(durationMillis = 950))
    }

    if (alpha.value > 0.01f) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .border(
                    width = 10.dp,
                    color = GymColors.Primary.copy(alpha = alpha.value)
                )
                .background(GymColors.Primary.copy(alpha = alpha.value * 0.08f))
        )
    }
}

/**
 * Optional 3-2-1 visual start countdown overlay before live capture or a heavy working set.
 */
@Composable
fun StartCountdownOverlay(
    visible: Boolean,
    onFinished: () -> Unit,
    onCancel: () -> Unit = {}
) {
    if (!visible) return
    var count by remember { mutableIntStateOf(3) }

    LaunchedEffect(visible) {
        count = 3
        while (count > 0) {
            delay(850L)
            count--
        }
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .clickable(onClick = onCancel),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(160.dp)
                .clip(CircleShape)
                .background(GymColors.PrimaryContainer)
                .border(4.dp, GymColors.Primary, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (count > 0) count.toString() else "GO!",
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = if (count > 0) 64.sp else 42.sp,
                    fontWeight = FontWeight.Black
                ),
                color = GymColors.Primary
            )
        }
    }
}
