package com.evertrail.gymcoach.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ripple
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymTokens
import java.util.Locale

/**
 * Active-workout dock pinned above the bottom nav while a workout is in
 * progress and the user is on another tab. One tap returns to the
 * workout; elapsed time and the rest countdown stay glanceable so a
 * form check or library detour never loses the session context.
 *
 * Slide/fade in-out is handled by the call site (MainActivity wraps
 * this in AnimatedVisibility and retains the last snapshot so the
 * exit can render after the workout ends).
 */
@Composable
fun ActiveWorkoutDock(
    workoutName: String,
    elapsedSec: Long,
    restRunning: Boolean,
    restRemainingSec: Int,
    onResume: () -> Unit,
    modifier: Modifier = Modifier
) {
    val elapsedLabel = formatClock(elapsedSec)
    val restLabel = if (restRunning) {
        "Rest ${formatClock(restRemainingSec.toLong())}"
    } else {
        null
    }
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .fillMaxWidth()
            // Gentler than button press: the dock is wide, so 0.99
            // reads as a press without the edges visibly pulling in.
            .pressScale(interactionSource, pressedScale = 0.99f)
            .padding(
                horizontal = GymTokens.Spacing.ScreenPadding,
                vertical = 8.dp
            )
            .clip(RoundedCornerShape(16.dp))
            .background(GymColors.SurfaceContainerHigh)
            .border(1.dp, GymColors.OutlineVariant, RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                onClick = onResume
            )
            .semantics {
                role = Role.Button
                contentDescription =
                    "Workout in progress: $workoutName, $elapsedLabel elapsed" +
                        (restLabel?.let { ", $it remaining" } ?: "") +
                        ". Tap to resume."
            }
            .heightIn(min = GymTokens.Size.MinTouchTarget)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = GymIcons.Bolt,
                contentDescription = null,
                tint = GymColors.OnSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = workoutName.ifBlank { "Workout in progress" },
                style = MaterialTheme.typography.titleMedium,
                color = GymColors.OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (restLabel != null) {
                Text(
                    text = restLabel,
                    style = GymMono.Small,
                    color = GymTokens.Palette.Volt,
                    maxLines = 1
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = elapsedLabel,
                style = GymMono.Small,
                color = GymColors.OnSurface,
                maxLines = 1
            )
        }
    }
}

private fun formatClock(totalSec: Long): String {
    val s = totalSec.coerceAtLeast(0L)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
    } else {
        String.format(Locale.US, "%d:%02d", m, sec)
    }
}
