package com.evertrail.gymcoach.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.evertrail.gymcoach.data.RoutineEntity
import com.evertrail.gymcoach.domain.AdaptationAction
import com.evertrail.gymcoach.domain.NextTarget
import com.evertrail.gymcoach.feature.today.TodayViewModel
import com.evertrail.gymcoach.ui.components.BannerTone
import com.evertrail.gymcoach.ui.components.GymCard
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.GymPrimaryButton
import com.evertrail.gymcoach.ui.components.NextTargetsCard
import com.evertrail.gymcoach.ui.components.StatusBanner
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Today tab, decluttered to one job: start (or resume) today's session.
 * The session hero is the first surface and the screen's sole volt
 * primary; readiness is a one-line expandable row under it, targets
 * collapse behind a quiet row, and deload state is a single quiet line.
 *
 * Duplicate renderings that used to live here now have one home each:
 * routines in Train, consistency/last workout in Progress/Train history,
 * coach memory in Coach, quick tools in Profile. Export/import had no
 * other home, so it is demoted to the collapsed "More" row at the
 * bottom rather than deleted. The navigation callbacks for the removed
 * sections stay in the signature so callers are unchanged.
 *
 * All actions are caller callbacks — starting a workout, navigation and
 * file transfer are wired by the coordinator, not here.
 */
@Composable
fun TodayScreen(
    viewModel: TodayViewModel,
    onStartEmpty: () -> Unit,
    onStartRoutine: (RoutineEntity) -> Unit,
    onResumeActive: () -> Unit,
    onOpenTrain: () -> Unit,
    onOpenProgress: () -> Unit,
    onOpenLiveCoach: () -> Unit,
    onOpenCalculators: () -> Unit,
    onOpenBodyMetrics: () -> Unit,
    onExportJson: () -> Unit,
    onExportCsv: () -> Unit,
    onImport: () -> Unit,
    transferStatus: String?,
    targets: List<NextTarget> = emptyList(),
    deloadActive: Boolean = false,
    onToggleDeload: () -> Unit = {},
    showNextTargets: Boolean = targets.isNotEmpty(),
    readinessContent: @Composable () -> Unit = {}
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Still up"
        }
    }
    val todayLabel = remember {
        SimpleDateFormat("EEEE, d MMMM", Locale.US).format(Date())
    }
    var targetsExpanded by rememberSaveable { mutableStateOf(false) }
    var moreExpanded by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(GymColors.Background)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(top = 20.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = greeting,
                style = MaterialTheme.typography.displayMedium,
                color = GymColors.OnSurface,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = todayLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = GymColors.OnSurfaceVariant
            )
        }

        if (state.isLoading) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(vertical = 12.dp)
            ) {
                CircularProgressIndicator(
                    color = GymColors.Primary,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = "Loading your training…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant
                )
            }
            return@Column
        }

        // Session hero first, sole primary. An active workout replaces
        // the suggested session entirely — resume is the one action.
        val active = state.activeWorkout
        val suggested = state.suggestedRoutine
        when {
            active != null -> {
                GymCard(
                    containerColor = GymColors.PrimaryContainer,
                    contentPadding = PaddingValues(20.dp)
                ) {
                    Text(
                        text = "Workout in progress",
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnPrimaryContainer
                    )
                    Text(
                        text = workoutDisplayName(active),
                        style = MaterialTheme.typography.displaySmall,
                        color = GymColors.OnPrimaryContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Started ${formatTodayDateTime(active.startedAt)}",
                        style = GymMono.Small,
                        color = GymColors.OnPrimaryContainer
                    )
                    GymPrimaryButton(
                        text = "Resume workout",
                        icon = GymIcons.PlayCircle,
                        onClick = onResumeActive,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 60.dp)
                    )
                }
            }

            suggested != null -> {
                GymCard(contentPadding = PaddingValues(20.dp)) {
                    Text(
                        text = "Today's session",
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant
                    )
                    Text(
                        text = suggested.name,
                        style = MaterialTheme.typography.displayMedium,
                        color = GymColors.OnSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = suggested.notes.trim().ifEmpty {
                            if (suggested.isTemplate) {
                                "Starter template — next up in your rotation."
                            } else {
                                "Next up in your rotation."
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant
                    )
                    GymPrimaryButton(
                        text = "Start workout",
                        icon = GymIcons.PlayCircle,
                        onClick = { onStartRoutine(suggested) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 60.dp)
                    )
                    QuietTextRow(
                        text = "Start empty workout",
                        onClick = onStartEmpty
                    )
                }
            }

            else -> {
                GymCard(contentPadding = PaddingValues(20.dp)) {
                    Text(
                        text = "Today's session",
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant
                    )
                    Text(
                        text = "Start a workout",
                        style = MaterialTheme.typography.displaySmall,
                        color = GymColors.OnSurface
                    )
                    Text(
                        text = "No routine to suggest yet. Start empty and " +
                            "add exercises as you go.",
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant
                    )
                    GymPrimaryButton(
                        text = "Start empty workout",
                        icon = GymIcons.PlayCircle,
                        onClick = onStartEmpty,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 60.dp)
                    )
                }
            }
        }

        // Readiness: one-line expandable row (see ReadinessCard), below
        // the hero so it never gates the primary action.
        readinessContent()

        // Deload state as one quiet line with a text action, whether the
        // week is running or the engine is calling for one. VARIATION
        // targets are not offered a deload — their rationale already
        // says to swap exercise.
        when {
            deloadActive -> QuietActionLine(
                text = "Deload week — loads and sets are cut back; " +
                    "it ends on its own after 7 days.",
                actionLabel = "End",
                actionDescription = "End deload week",
                onAction = onToggleDeload
            )

            targets.any { it.action == AdaptationAction.DELOAD } ->
                QuietActionLine(
                    text = "Progress has stalled — a deload week may help.",
                    actionLabel = "Start deload",
                    actionDescription = "Start deload week",
                    onAction = onToggleDeload
                )
        }

        // Prescribed targets for the suggested routine, collapsed behind
        // a quiet row; rationale stays one tap away.
        if (showNextTargets) {
            ExpandableRow(
                title = "Targets for today",
                expanded = targetsExpanded,
                onToggle = { targetsExpanded = !targetsExpanded }
            )
            if (targetsExpanded) {
                NextTargetsCard(
                    targets = targets,
                    routineName = state.suggestedRoutine?.name
                )
            }
        }

        HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)

        // More: export/import lives only here, so it demotes to this
        // collapsed row instead of being deleted.
        ExpandableRow(
            title = "More",
            expanded = moreExpanded,
            onToggle = { moreExpanded = !moreExpanded }
        )
        if (moreExpanded) {
            Column {
                QuietTextRow(text = "Export JSON", onClick = onExportJson)
                QuietTextRow(text = "Export CSV", onClick = onExportCsv)
                QuietTextRow(text = "Import backup", onClick = onImport)
            }
        }
        // Transfer feedback stays visible even with More collapsed.
        if (transferStatus != null) {
            StatusBanner(
                text = transferStatus,
                tone = BannerTone.NEUTRAL
            )
        }

        Spacer(Modifier.height(4.dp))
    }
}

/** Quiet full-width text action, 48dp target, no surface or border. */
@Composable
private fun QuietTextRow(text: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = GymColors.Primary
        )
    }
}

/** One quiet line of context with a trailing text action. */
@Composable
private fun QuietActionLine(
    text: String,
    actionLabel: String,
    actionDescription: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = GymColors.OnSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClick = onAction)
                .semantics { contentDescription = actionDescription }
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                color = GymColors.Primary,
                maxLines = 1
            )
        }
    }
}

/** Collapsed-section row: title + chevron, heading/button semantics. */
@Composable
private fun ExpandableRow(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onToggle)
            .semantics {
                contentDescription = title
                stateDescription = if (expanded) "Expanded" else "Collapsed"
            }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = GymColors.OnSurface,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = if (expanded) GymIcons.ChevronUp else GymIcons.ChevronDown,
            contentDescription = null,
            tint = GymColors.OnSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

private fun formatTodayDateTime(epochMillis: Long): String =
    SimpleDateFormat("EEE, d MMM • HH:mm", Locale.US).format(Date(epochMillis))
