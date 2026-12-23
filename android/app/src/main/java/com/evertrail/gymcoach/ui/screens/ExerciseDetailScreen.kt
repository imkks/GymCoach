package com.evertrail.gymcoach.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.data.ExerciseEntity
import com.evertrail.gymcoach.domain.FormHistorySummary
import com.evertrail.gymcoach.feature.form.CameraSetupGuide
import com.evertrail.gymcoach.feature.form.CameraSetupGuides
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymMotion
import com.evertrail.gymcoach.ui.theme.GymTokens
import com.evertrail.gymcoach.ui.theme.tabular
import java.util.Locale

/**
 * Exercise detail. Stateless: the caller resolves [alternatives]
 * from the exercise's slug list and handles navigation/favorites.
 *
 * Final design: fixed header (back, centered name, overflow with
 * the favorite toggle), scrolling content with capability stated
 * once in honest gate wording (never "Full" unless the real gate
 * is A / a live preset — e.g. squat reads as its limited check),
 * Form check as a secondary action beside that capability line,
 * personal records and recent sessions as flat tabular rows when
 * the caller supplies them (no placeholder numbers), secondary
 * sections collapsed behind expand rows, and "Start with this
 * exercise" as the sticky thumb-zone primary when the caller wires
 * [onStartWithExercise]. Until then the sticky bar keeps the
 * form-check primary so no action is lost.
 *
 * Capability is derived from evidence (trainer preset, or the audit
 * gate of the linked reference standard), not the stale catalog tier:
 * preset exercises start a live form check, standard-linked exercises
 * open the standards library pre-selected for a video comparison with
 * rep counting, and only exercises with neither are log-only.
 *
 * For preset exercises the caller should also pass [formSummary]
 * (even when its count is 0) and [onOpenFormHistory].
 */
/** One personal-record row, e.g. ("Best set", "Mon, 21 Dec", "110 kg × 5"). */
data class ExerciseRecordRow(
    val label: String,
    val detail: String? = null,
    val value: String
)

/** One recent-session row, e.g. ("Mon, 21 Dec", "105 kg × 5"). */
data class ExerciseSessionRow(
    val label: String,
    val value: String
)

@Composable
fun ExerciseDetailScreen(
    exercise: ExerciseEntity,
    alternatives: List<ExerciseEntity>,
    onToggleFavorite: () -> Unit,
    onOpenAlternative: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onStartFormCheck: ((String) -> Unit)? = null,
    onOpenStandardCheck: ((String) -> Unit)? = null,
    formSummary: FormHistorySummary? = null,
    onOpenFormHistory: (() -> Unit)? = null,
    onStartWithExercise: (() -> Unit)? = null,
    personalRecords: List<ExerciseRecordRow> = emptyList(),
    recentSessions: List<ExerciseSessionRow> = emptyList()
) {
    val cues = exercise.cues.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val mistakes = exercise.commonMistakes.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val secondaryMuscles = exercise.secondaryMuscles
        .split(',')
        .map { prettyExerciseValue(it) }
        .filter { it.isNotBlank() }
    val presetKey = exercise.formPresetKey?.takeIf { it.isNotBlank() }
    val capability = com.evertrail.gymcoach.reference.ExerciseCapabilities
        .forCatalogExercise(exercise.slug, presetKey)
    val standardBaseId = com.evertrail.gymcoach.reference.ExerciseCapabilities
        .standardBaseIdForSlug(exercise.slug)
    val isPreset = capability ==
        com.evertrail.gymcoach.reference.ExerciseCapability.FULL_FORM_AI

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
            .statusBarsPadding()
            .padding(horizontal = GymTokens.Spacing.ScreenPadding)
            .padding(top = 12.dp)
    ) {
        // Fixed header: back, centered name, overflow (favorite).
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GymIconCircleButton(
                icon = GymIcons.ArrowBack,
                contentDescription = "Back",
                onClick = onBack,
                size = 48.dp,
                containerColor = androidx.compose.ui.graphics.Color.Transparent
            )
            Text(
                text = exercise.name,
                style = MaterialTheme.typography.titleLarge,
                color = GymColors.OnSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            GymOverflowButton(
                contentDescription = "Exercise actions",
                containerColor = androidx.compose.ui.graphics.Color.Transparent,
                actions = listOf(
                    GymMenuAction(
                        label = if (exercise.isFavorite) {
                            "Remove from favorites"
                        } else {
                            "Add to favorites"
                        },
                        icon = if (exercise.isFavorite) {
                            TrackerIcons.Star
                        } else {
                            TrackerIcons.StarOutline
                        },
                        onClick = onToggleFavorite
                    )
                )
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(top = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // One meta line (muscles, equipment, difficulty).
            val meta = buildList {
                val primary = prettyExerciseValue(exercise.primaryMuscle)
                if (primary.isNotBlank()) {
                    add(
                        if (secondaryMuscles.isEmpty()) primary
                        else "$primary · with ${secondaryMuscles.joinToString(", ")}"
                    )
                } else if (secondaryMuscles.isNotEmpty()) {
                    add(secondaryMuscles.joinToString(", "))
                }
                prettyExerciseValue(exercise.equipment)
                    .takeIf { it.isNotBlank() }?.let { add(it) }
                prettyExerciseValue(exercise.difficulty)
                    .takeIf { it.isNotBlank() }?.let { add(it) }
                if (exercise.isCustom) add("Custom exercise")
            }.joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant
                )
            }

            key(exercise.id) {
                Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    // Capability stated once, in honest gate wording
                    // from evidence (capability.title/body): "Full"
                    // only for a live preset or A-gate standard.
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = capability.title,
                            style = MaterialTheme.typography.titleMedium
                                .copy(fontWeight = FontWeight.SemiBold),
                            color = GymColors.OnSurface
                        )
                        Text(
                            text = capability.body,
                            style = MaterialTheme.typography.bodyMedium,
                            color = GymColors.OnSurfaceVariant
                        )
                        // Form check secondary, beside the capability
                        // line, once Start owns the sticky primary.
                        if (onStartWithExercise != null) {
                            if (presetKey != null && onStartFormCheck != null) {
                                GymSecondaryButton(
                                    text = "Form check",
                                    icon = GymIcons.Videocam,
                                    onClick = { onStartFormCheck(presetKey) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp)
                                        .padding(top = 8.dp)
                                )
                            } else if (standardBaseId != null &&
                                onOpenStandardCheck != null
                            ) {
                                GymSecondaryButton(
                                    text = "Form check",
                                    icon = GymIcons.Videocam,
                                    onClick = {
                                        onOpenStandardCheck(standardBaseId)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp)
                                        .padding(top = 8.dp)
                                )
                            }
                        }
                    }

                    // Personal records: flat tabular rows, only when
                    // the caller supplies real records.
                    if (personalRecords.isNotEmpty()) {
                        Column {
                            Text(
                                text = "Personal records",
                                style = MaterialTheme.typography.titleMedium
                                    .copy(fontWeight = FontWeight.SemiBold),
                                color = GymColors.OnSurface,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                            personalRecords.forEachIndexed { index, record ->
                                if (index > 0) {
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = GymColors.OutlineVariant
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 56.dp)
                                        .padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = record.label,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = GymColors.OnSurface
                                        )
                                        record.detail?.takeIf { it.isNotBlank() }
                                            ?.let { detail ->
                                                Text(
                                                    text = detail,
                                                    style = MaterialTheme
                                                        .typography.bodySmall,
                                                    color = GymColors
                                                        .OnSurfaceVariant
                                                )
                                            }
                                    }
                                    Text(
                                        text = record.value,
                                        style = MaterialTheme.typography
                                            .titleMedium.tabular(),
                                        color = GymColors.OnSurface,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    // Recent sessions: flat tabular rows, real data only.
                    if (recentSessions.isNotEmpty()) {
                        Column {
                            Text(
                                text = "Recent sessions",
                                style = MaterialTheme.typography.titleMedium
                                    .copy(fontWeight = FontWeight.SemiBold),
                                color = GymColors.OnSurface,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                            recentSessions.forEachIndexed { index, session ->
                                if (index > 0) {
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = GymColors.OutlineVariant
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp)
                                        .padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = session.label,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = GymColors.OnSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = session.value,
                                        style = MaterialTheme.typography
                                            .bodyLarge.tabular(),
                                        color = GymColors.OnSurface,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    // Preset only: form history + camera setup.
                    if (isPreset && formSummary != null) {
                        HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)
                        FormHistorySection(
                            summary = formSummary,
                            onOpenFormHistory = onOpenFormHistory
                        )
                    }
                    if (isPreset) {
                        CameraSetupGuides.forPreset(presetKey)?.let { guide ->
                            HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)
                            DetailExpandSection(
                                title = "Camera setup",
                                subtitle = guide.angle
                            ) {
                                CameraSetupContent(guide = guide)
                            }
                        }
                    }

                    // Technique: cues + mistakes in one expand, plain lists.
                    if (cues.isNotEmpty() || mistakes.isNotEmpty()) {
                        HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)
                        DetailExpandSection(title = "Technique") {
                            if (cues.isNotEmpty()) {
                                Text(
                                    text = "Setup cues",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = GymColors.OnSurface
                                )
                                cues.forEachIndexed { index, cue ->
                                    Text(
                                        text = "${index + 1}.  $cue",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = GymColors.OnSurface
                                    )
                                }
                            }
                            if (mistakes.isNotEmpty()) {
                                Text(
                                    text = "Common mistakes",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = GymColors.OnSurface
                                )
                                mistakes.forEach { mistake ->
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Icon(
                                            imageVector = GymIcons.Warning,
                                            contentDescription = null,
                                            tint = GymColors.Warning,
                                            modifier = Modifier
                                                .size(18.dp)
                                                .padding(top = 1.dp)
                                        )
                                        Text(
                                            text = mistake,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = GymColors.OnSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Details: only facts not already in the meta line.
                    val detailRows = buildList {
                        prettyExerciseValue(exercise.movementPattern)
                            .takeIf { it.isNotBlank() }
                            ?.let { add("Movement pattern" to it) }
                        prettyLoggingType(exercise.loggingType)
                            .takeIf { it.isNotBlank() }
                            ?.let { add("Logging" to it) }
                        if (exercise.defaultRestSec > 0) {
                            add("Default rest" to formatRest(exercise.defaultRestSec))
                        }
                        if (exercise.incrementKg > 0.0) {
                            add("Weight increment" to "+${formatKg(exercise.incrementKg)} kg")
                        }
                    }
                    if (detailRows.isNotEmpty()) {
                        HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)
                        DetailExpandSection(title = "Details") {
                            detailRows.forEach { (label, value) ->
                                DetailInfoRow(label, value)
                            }
                        }
                    }

                    // Alternatives: collapsed, flat rows, badge only.
                    if (alternatives.isNotEmpty()) {
                        HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)
                        DetailExpandSection(
                            title = "Alternatives",
                            subtitle = "${alternatives.size} swaps for the same muscles"
                        ) {
                            alternatives.forEachIndexed { index, alternative ->
                                if (index > 0) {
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = GymColors.OutlineVariant
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clickable { onOpenAlternative(alternative.id) }
                                        .semantics { role = Role.Button }
                                        .padding(vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = alternative.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = GymColors.OnSurface,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = listOf(
                                                prettyExerciseValue(alternative.primaryMuscle),
                                                prettyExerciseValue(alternative.equipment)
                                            ).filter { it.isNotBlank() }.joinToString(" · "),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = GymColors.OnSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    ExerciseCapabilityBadgeIfFull(exercise = alternative)
                                    Icon(
                                        imageVector = GymIcons.ChevronRight,
                                        contentDescription = "Open ${alternative.name}",
                                        tint = GymColors.OnSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Sticky bottom bar only when a check can actually start:
        // live form check for preset exercises, video comparison for
        // standard-linked ones. Log-only exercises get no permanent
        // apology bar — capability was stated once above, and the
        // technique cues are the useful content.
        if (onStartWithExercise != null ||
            (presetKey != null && onStartFormCheck != null) ||
            (standardBaseId != null && onOpenStandardCheck != null)
        ) {
            HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GymColors.Background)
                    .navigationBarsPadding()
                    .padding(vertical = 12.dp)
            ) {
                if (onStartWithExercise != null) {
                    GymPrimaryButton(
                        text = "Start with this exercise",
                        onClick = onStartWithExercise,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 60.dp)
                    )
                } else if (presetKey != null && onStartFormCheck != null) {
                    GymPrimaryButton(
                        text = "Start form check",
                        icon = GymIcons.Videocam,
                        onClick = { onStartFormCheck(presetKey) },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else if (standardBaseId != null && onOpenStandardCheck != null) {
                    GymPrimaryButton(
                        text = "Check form from a video",
                        icon = GymIcons.Videocam,
                        onClick = { onOpenStandardCheck(standardBaseId) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

/**
 * One collapsed section: a 48dp header row (title, optional quiet
 * subtitle, chevron) that expands its content in place.
 */
@Composable
private fun DetailExpandSection(
    title: String,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by rememberSaveable(title) { mutableStateOf(false) }
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable { expanded = !expanded }
                .semantics {
                    role = Role.Button
                    stateDescription = if (expanded) "Expanded" else "Collapsed"
                }
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (leading != null) leading()
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = GymColors.OnSurface
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                imageVector = if (expanded) GymIcons.ChevronUp else GymIcons.ChevronDown,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                tint = GymColors.OnSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(GymMotion.SURFACE_ENTER_MS)) + expandVertically(),
            exit = fadeOut(tween(GymMotion.SURFACE_EXIT_MS)) + shrinkVertically()
        ) {
            Column(
                modifier = Modifier.padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content
            )
        }
    }
}

/** Camera placement guidance for a Tier A preset (inside its expand). */
@Composable
private fun CameraSetupContent(guide: CameraSetupGuide) {
    DetailInfoRow("Distance", guide.distance)
    DetailInfoRow("Phone height", guide.height)
    if (guide.framingChecklist.isNotEmpty()) {
        Text(
            text = "Before you start",
            style = MaterialTheme.typography.titleSmall,
            color = GymColors.OnSurface
        )
        guide.framingChecklist.forEach { item ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = GymIcons.CheckCircle,
                    contentDescription = null,
                    tint = GymColors.OnSurfaceVariant,
                    modifier = Modifier
                        .size(18.dp)
                        .padding(top = 1.dp)
                )
                Text(
                    text = item,
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurface,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
    if (guide.commonSetupMistakes.isNotEmpty()) {
        Text(
            text = "Setup mistakes to avoid",
            style = MaterialTheme.typography.titleSmall,
            color = GymColors.OnSurface
        )
        guide.commonSetupMistakes.forEach { mistake ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = GymIcons.Warning,
                    contentDescription = null,
                    tint = GymColors.Warning,
                    modifier = Modifier
                        .size(18.dp)
                        .padding(top = 1.dp)
                )
                Text(
                    text = mistake,
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurface,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/**
 * Form history for a Tier A exercise: one summary line collapsed
 * ("Latest 82 · Best 91 · +4 pts"), count / recurring fault / trend
 * link inside the expand. No checks yet is one quiet line.
 */
@Composable
private fun FormHistorySection(
    summary: FormHistorySummary,
    onOpenFormHistory: (() -> Unit)?
) {
    if (summary.count <= 0) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "Form history",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = GymColors.OnSurface
            )
            Text(
                text = "No form checks yet — run Start form check and your scores, " +
                    "trend and recurring faults will show up here.",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
        }
        return
    }
    val recurringFault = summary.recurringFault?.takeIf { it.isNotBlank() }
    val hasRecurring = recurringFault != null && summary.recurringFaultCount >= 2
    DetailExpandSection(
        title = "Form history",
        subtitle = "Latest ${formScoreText(summary.latestScore)} · " +
            "Best ${formScoreText(summary.bestScore)} · " +
            "${formTrendText(summary.trendDelta)} pts" +
            (if (hasRecurring) " · recurring fault" else "")
    ) {
        Text(
            text = if (summary.count == 1) "1 form check" else "${summary.count} form checks",
            style = GymMono.Small,
            color = GymColors.OnSurfaceVariant
        )
        if (recurringFault != null && summary.recurringFaultCount >= 2) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = GymIcons.Warning,
                    contentDescription = null,
                    tint = GymColors.Warning,
                    modifier = Modifier
                        .size(16.dp)
                        .padding(top = 1.dp)
                )
                Text(
                    text = "Recurring fault: ${prettyFormFault(recurringFault)} " +
                        "(${summary.recurringFaultCount} of ${summary.count} checks)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurface,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        if (onOpenFormHistory != null) {
            TextButton(
                onClick = onOpenFormHistory,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("View trend")
            }
        }
    }
}

@Composable
private fun DetailInfoRow(label: String, value: String) {
    if (value.isBlank()) return
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = GymColors.OnSurfaceVariant,
            modifier = Modifier.padding(end = 16.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = GymColors.OnSurface,
            modifier = Modifier.weight(1f, fill = false)
        )
    }
}

private fun prettyLoggingType(raw: String): String = when (raw.trim().lowercase()) {
    "weight_reps" -> "Weight × reps"
    "reps" -> "Reps only"
    "time" -> "Time"
    "distance" -> "Distance"
    else -> prettyExerciseValue(raw)
}

private fun formatRest(totalSec: Int): String = when {
    totalSec < 60 -> "$totalSec sec"
    totalSec % 60 == 0 -> "${totalSec / 60} min"
    else -> "${totalSec / 60} min ${totalSec % 60} sec"
}

private fun formatKg(kg: Double): String =
    if (kg % 1.0 == 0.0) {
        String.format(Locale.US, "%.0f", kg)
    } else {
        String.format(Locale.US, "%.2f", kg).trimEnd('0').trimEnd('.')
    }
