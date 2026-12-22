package com.evertrail.gymcoach.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.feature.readiness.ReadinessUiState
import com.evertrail.gymcoach.ui.theme.GymColors

/**
 * Batch 7 daily readiness check-in card for Today. Self-contained 1..5
 * selectors; [onSave] persists via ReadinessViewModel.
 */
@Composable
fun ReadinessCard(
    state: ReadinessUiState,
    onSave: (sleep: Int, soreness: Int, energy: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var editing by remember(state.today?.id) { mutableStateOf(state.today == null) }
    var sleep by remember(state.today?.id) { mutableIntStateOf(state.today?.sleep ?: 3) }
    var soreness by remember(state.today?.id) { mutableIntStateOf(state.today?.soreness ?: 3) }
    var energy by remember(state.today?.id) { mutableIntStateOf(state.today?.energy ?: 3) }

    GymCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Readiness",
                style = MaterialTheme.typography.titleMedium,
                color = GymColors.OnSurface,
                fontWeight = FontWeight.Bold
            )
            state.score?.let { score ->
                Text(
                    "$score · ${state.band?.name?.lowercase()?.replaceFirstChar { it.uppercase() }}",
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.Primary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        if (!editing && state.today != null) {
            state.suggestion?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = GymColors.OnSurfaceVariant)
            }
            Text(
                "Sleep ${state.today.sleep}/5 · Soreness ${state.today.soreness}/5 · Energy ${state.today.energy}/5",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
            GymPrimaryButton(text = "Edit check-in", onClick = { editing = true })
        } else {
            Text(
                "How recovered are you today? This tunes today's targets.",
                style = MaterialTheme.typography.bodyMedium,
                color = GymColors.OnSurfaceVariant
            )
            ScaleRow("Sleep", sleep) { sleep = it }
            ScaleRow("Soreness", soreness) { soreness = it }
            ScaleRow("Energy", energy) { energy = it }
            GymPrimaryButton(
                text = "Save check-in",
                onClick = {
                    onSave(sleep, soreness, energy)
                    editing = false
                }
            )
        }
    }
}

@Composable
private fun ScaleRow(label: String, value: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = GymColors.OnSurface)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (v in 1..5) {
                val selected = v == value
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (selected) GymColors.Primary else GymColors.SurfaceContainerHigh)
                        .border(1.dp, GymColors.OutlineVariant, CircleShape)
                        .clickable { onSelect(v) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "$v",
                        color = if (selected) GymColors.OnPrimary else GymColors.OnSurfaceVariant,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
