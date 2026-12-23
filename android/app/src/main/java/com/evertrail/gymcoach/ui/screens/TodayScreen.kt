package com.evertrail.gymcoach.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.evertrail.gymcoach.domain.AdaptationAction
import com.evertrail.gymcoach.domain.NextTarget
import com.evertrail.gymcoach.feature.today.TodayViewModel
import com.evertrail.gymcoach.ui.components.BannerTone
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.NextTargetsCard
import com.evertrail.gymcoach.ui.components.StatusBanner
import com.evertrail.gymcoach.ui.theme.GymColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Readiness / deload / targets, folded into the Train tab under the
 * neutral "Start a workout" options (final design). There is
 * deliberately NO assumed-routine hero here: Train offers equal-weight
 * start options and never nudges toward a guessed session. Starting a
 * workout is Train's own wiring; this section only carries the
 * check-in and the prescribed targets, collapsed behind quiet rows.
 *
 * Export/import lives in Profile now ([TodayMoreSection] is rendered
 * there); all options/settings sit in one place.
 */
@Composable
fun TodaySection(
    viewModel: TodayViewModel,
    targets: List<NextTarget> = emptyList(),
    deloadActive: Boolean = false,
    onToggleDeload: () -> Unit = {},
    showNextTargets: Boolean = targets.isNotEmpty(),
    readinessContent: @Composable () -> Unit = {}
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var targetsExpanded by rememberSaveable { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.isLoading) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(vertical = 12.dp)
            ) {
                CircularProgressIndicator(
                    color = GymColors.Primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Loading your training\u2026",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant
                )
            }
            return@Column
        }

        // Readiness: one-line expandable row (see ReadinessCard). It
        // never gates starting a workout.
        readinessContent()

        // Deload state as one quiet line with a text action, whether the
        // week is running or the engine is calling for one. VARIATION
        // targets are not offered a deload \u2014 their rationale already
        // says to swap exercise.
        when {
            deloadActive -> QuietActionLine(
                text = "Deload week \u2014 loads and sets are cut back; " +
                    "it ends on its own after 7 days.",
                actionLabel = "End",
                actionDescription = "End deload week",
                onAction = onToggleDeload
            )

            targets.any { it.action == AdaptationAction.DELOAD } ->
                QuietActionLine(
                    text = "Progress has stalled \u2014 a deload week may help.",
                    actionLabel = "Start deload",
                    actionDescription = "Start deload week",
                    onAction = onToggleDeload
                )
        }

        // Prescribed targets, collapsed behind a quiet row; rationale
        // stays one tap away. No routine is assumed \u2014 these are the
        // per-exercise targets for whenever you train.
        if (showNextTargets) {
            ExpandableRow(
                title = "Targets for today",
                expanded = targetsExpanded,
                onToggle = { targetsExpanded = !targetsExpanded }
            )
            if (targetsExpanded) {
                NextTargetsCard(
                    targets = targets,
                    routineName = null
                )
            }
        }
    }
}

/**
 * Export/import as a collapsed "Export data" row. Rendered in Profile
 * (all options/settings live there); transfer feedback stays visible
 * even while collapsed.
 */
@Composable
fun TodayMoreSection(
    onExportJson: () -> Unit,
    onExportCsv: () -> Unit,
    onImport: () -> Unit,
    transferStatus: String?
) {
    var moreExpanded by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)
        ExpandableRow(
            title = "Export data",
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
        if (transferStatus != null) {
            StatusBanner(
                text = transferStatus,
                tone = BannerTone.NEUTRAL
            )
        }
    }
}

/**
 * Standalone wrapper kept compiling for any caller that still wants
 * the full-screen form; the app itself routes Train (which embeds
 * [TodaySection]) instead of a Today tab; export lives in Profile.
 */
@Composable
fun TodayScreen(
    viewModel: TodayViewModel,
    onExportJson: () -> Unit = {},
    onExportCsv: () -> Unit = {},
    onImport: () -> Unit = {},
    transferStatus: String? = null,
    targets: List<NextTarget> = emptyList(),
    deloadActive: Boolean = false,
    onToggleDeload: () -> Unit = {},
    showNextTargets: Boolean = targets.isNotEmpty(),
    readinessContent: @Composable () -> Unit = {}
) {
    val todayLabel = remember {
        SimpleDateFormat("EEEE, d MMMM", Locale.US).format(Date())
    }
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
        Text(
            text = todayLabel,
            style = MaterialTheme.typography.headlineLarge,
            color = GymColors.OnSurface,
            modifier = Modifier.semantics { heading() }
        )
        TodaySection(
            viewModel = viewModel,
            targets = targets,
            deloadActive = deloadActive,
            onToggleDeload = onToggleDeload,
            showNextTargets = showNextTargets,
            readinessContent = readinessContent
        )
        TodayMoreSection(
            onExportJson = onExportJson,
            onExportCsv = onExportCsv,
            onImport = onImport,
            transferStatus = transferStatus
        )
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
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = GymColors.OnSurface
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
            style = MaterialTheme.typography.bodyMedium,
            color = GymColors.OnSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClick = onAction)
                .semantics { contentDescription = actionDescription }
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                color = GymColors.OnSurface,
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
            .padding(vertical = 8.dp),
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
