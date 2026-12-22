package com.evertrail.gymcoach.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.feature.readiness.ReadinessUiState
import com.evertrail.gymcoach.ui.theme.GymColors

/**
 * Daily readiness check-in for Today, decluttered to a one-line row:
 * "Readiness 72 · Good" (or a quiet "Check in" prompt before the first
 * check-in) that expands on tap to the three 1..5 scales. The session
 * hero owns the screen's one volt primary, so saving here is secondary.
 * [onSave] persists via ReadinessViewModel; all state/data is unchanged.
 */
@Composable
fun ReadinessCard(
    state: ReadinessUiState,
    onSave: (sleep: Int, soreness: Int, energy: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by rememberSaveable(state.today?.id) { mutableStateOf(false) }
    var sleep by remember(state.today?.id) { mutableIntStateOf(state.today?.sleep ?: 3) }
    var soreness by remember(state.today?.id) { mutableIntStateOf(state.today?.soreness ?: 3) }
    var energy by remember(state.today?.id) { mutableIntStateOf(state.today?.energy ?: 3) }

    val checkedIn = state.today != null
    val band = state.band?.name?.lowercase()?.replaceFirstChar { it.uppercase() }
    val summary = when {
        state.score != null && band != null -> "Readiness ${state.score} · $band"
        state.score != null -> "Readiness ${state.score}"
        checkedIn -> "Readiness checked in"
        else -> "Check in — how recovered are you?"
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button) { expanded = !expanded }
                .semantics {
                    contentDescription = if (checkedIn) {
                        "$summary. ${if (expanded) "Collapse" else "Edit"} readiness check-in"
                    } else {
                        "Daily readiness check-in. ${if (expanded) "Collapse" else "Expand"}"
                    }
                    stateDescription = if (expanded) "Expanded" else "Collapsed"
                }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium,
                color = if (checkedIn) GymColors.OnSurface else GymColors.OnSurfaceVariant,
                fontWeight = if (checkedIn) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (!expanded) {
                Text(
                    text = if (checkedIn) "Edit" else "Check in",
                    style = MaterialTheme.typography.labelLarge,
                    color = GymColors.Primary
                )
            }
            Icon(
                imageVector = if (expanded) GymIcons.ChevronUp else GymIcons.ChevronDown,
                contentDescription = null,
                tint = GymColors.OnSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }

        if (expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                state.suggestion?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = GymColors.OnSurfaceVariant
                    )
                } ?: Text(
                    "This tunes today's targets.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant
                )
                ScaleRow("Sleep", sleep) { sleep = it }
                ScaleRow("Soreness", soreness) { soreness = it }
                ScaleRow("Energy", energy) { energy = it }
                GymSecondaryButton(
                    text = "Save check-in",
                    onClick = {
                        onSave(sleep, soreness, energy)
                        expanded = false
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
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
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            for (v in 1..5) {
                val isSelected = v == value
                // 48dp touch target around the 36dp visual circle.
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.RadioButton) { onSelect(v) }
                        .semantics {
                            contentDescription = "$label $v of 5"
                            selected = isSelected
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) GymColors.Primary
                                else GymColors.SurfaceContainerHigh
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "$v",
                            color = if (isSelected) GymColors.OnPrimary
                            else GymColors.OnSurfaceVariant,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
