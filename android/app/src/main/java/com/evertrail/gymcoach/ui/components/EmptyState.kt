package com.evertrail.gymcoach.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono

/**
 * Reusable empty state (Batch 6): optional icon medallion, title, body
 * copy explaining why the list is empty and what fills it, and an
 * optional single primary action (48dp+ target via [GymPrimaryButton]).
 *
 * Replaces the ad-hoc `GymCard { Text("No X yet…") }` blocks scattered
 * across screens; those screens can migrate by swapping the card for
 * this composable inside their existing `item {}` / layout slot.
 *
 * @param telemetryLabel optional monospace eyebrow, e.g. "NO DATA YET".
 * @param actionLabel when non-null (and [onAction] non-null) a primary
 *   button is shown under the body copy.
 */
@Composable
fun EmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    telemetryLabel: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    GymCard(
        modifier = modifier,
        containerColor = GymColors.SurfaceContainerLow,
        contentPadding = PaddingValues(
            horizontal = 20.dp,
            vertical = 24.dp
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (icon != null) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(GymColors.SurfaceContainerHigh)
                        .border(1.dp, GymColors.OutlineVariant, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = GymColors.Primary,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(Modifier.height(2.dp))
            }
            if (telemetryLabel != null) {
                Text(
                    text = telemetryLabel,
                    style = GymMono.XSmall,
                    color = GymColors.OnSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = GymColors.OnSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(6.dp))
                GymPrimaryButton(
                    text = actionLabel,
                    onClick = onAction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                )
            }
        }
    }
}
