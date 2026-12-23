package com.evertrail.gymcoach.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.ui.theme.GymTokens

/**
 * Motion helpers built on [GymTokens.Motion]. Small on purpose:
 * reduced-motion detection, press feedback, content entry, and
 * count-up. Route transitions live in MainActivity; everything else
 * should compose these rather than hand-rolling tweens.
 */

/**
 * True when the user has turned animations off at the platform level
 * (Settings > Accessibility / Developer options animator duration
 * scale == 0). Compose animations ignore that scale, so this is the
 * signal every helper here checks: movement becomes a fade or a snap.
 *
 * Read once per composition entry (remembered on the context); toggling
 * the system setting while the app is open takes effect on next entry
 * to the screen, which matches how the platform treats it.
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }
}

/**
 * Tiny press scale (default 0.98) driven by [interactionSource] — pass
 * the same source given to the clickable/Button so ripple and scale
 * stay in sync. Applied via [graphicsLayer], so it never triggers
 * layout and the animated value is read in the draw phase only.
 *
 * No-op under reduced motion. The caller keeps responsibility for the
 * ripple/indication; this only scales.
 */
@Composable
fun Modifier.pressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.98f
): Modifier {
    val reducedMotion = rememberReducedMotion()
    val pressed by interactionSource.collectIsPressedAsState()
    val scale = animateFloatAsState(
        targetValue = if (pressed && !reducedMotion) pressedScale else 1f,
        animationSpec = tween<Float>(
            durationMillis = GymTokens.Motion.PressMs,
            easing = GymTokens.Motion.EaseStandard
        ),
        label = "pressScale"
    )
    return this.graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/**
 * Content entry: fade in with an 8dp rise over
 * [GymTokens.Motion.EnterMs]. [staggerIndex] delays entry by 40ms per
 * step, capped at 6 steps (240ms) so long lists never crawl — pass the
 * item's position for the first screenful, not a global list index.
 *
 * Runs once on first composition. Under reduced motion the content is
 * simply present (no fade, no rise).
 */
@Composable
fun EnterFadeRise(
    modifier: Modifier = Modifier,
    staggerIndex: Int = 0,
    content: @Composable () -> Unit
) {
    val reducedMotion = rememberReducedMotion()
    val progress = remember { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            progress.snapTo(1f)
        } else if (progress.value < 1f) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween<Float>(
                    durationMillis = GymTokens.Motion.EnterMs,
                    delayMillis = staggerIndex.coerceIn(0, 6) * 40,
                    easing = GymTokens.Motion.EaseEnter
                )
            )
        }
    }
    Box(
        modifier = modifier.graphicsLayer {
            alpha = progress.value
            translationY = (1f - progress.value) * 8.dp.toPx()
        }
    ) {
        content()
    }
}

/**
 * Counts toward [target] over [durationMs] (default: the score
 * duration) with the enter easing, and returns the current value for
 * display. By default it starts at [target] on first composition and
 * only animates later changes; pass [animateFromZero] for a reveal
 * (e.g. a form score landing). Snaps instantly under reduced motion.
 *
 * Pair with tabular figures (`tabular()` / GymMono) so the number
 * does not jitter in width while counting.
 */
@Composable
fun rememberAnimatedInt(
    target: Int,
    durationMs: Int = GymTokens.Motion.ScoreMs,
    animateFromZero: Boolean = false
): Int {
    val reducedMotion = rememberReducedMotion()
    val animatable = remember {
        Animatable(initialValue = if (animateFromZero) 0f else target.toFloat())
    }
    LaunchedEffect(target, reducedMotion) {
        if (reducedMotion) {
            animatable.snapTo(target.toFloat())
        } else {
            animatable.animateTo(
                targetValue = target.toFloat(),
                animationSpec = tween<Float>(
                    durationMillis = durationMs,
                    easing = GymTokens.Motion.EaseEnter
                )
            )
        }
    }
    return animatable.value.toInt()
}
