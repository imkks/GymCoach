package com.evertrail.gymcoach.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.ui.theme.GymColors

/**
 * Quiet empty state: plain icon, title, body copy explaining why the list
 * is empty and what fills it, and an optional single action (48dp+ target
 * via [GymPrimaryButton]). No card, medallion, or telemetry eyebrow — a
 * minor absence should cost a few lines, not a full surface, so it can sit
 * alongside real content without competing with it.
 *
 * [telemetryLabel] is accepted for call-site compatibility but no longer
 * rendered; the title already says what is missing.
 *
 * @param actionLabel when non-null (and [onAction] non-null) a primary
 *   button is shown under the body copy.
 */
@Suppress("UNUSED_PARAMETER")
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
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = GymColors.OnSurfaceVariant,
                modifier = Modifier.size(28.dp)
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
                onClick = onAction
            )
        }
    }
}
