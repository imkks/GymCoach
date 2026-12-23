package com.evertrail.gymcoach.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.data.ExerciseEntity
import com.evertrail.gymcoach.data.ProgressData
import com.evertrail.gymcoach.data.ProgressRepository
import com.evertrail.gymcoach.data.SettingsRepository
import com.evertrail.gymcoach.data.UnitSystem
import com.evertrail.gymcoach.domain.FormHistorySummary
import com.evertrail.gymcoach.domain.LoggingMath
import com.evertrail.gymcoach.domain.ProgressMath
import com.evertrail.gymcoach.feature.progress.ProgressMetric
import com.evertrail.gymcoach.feature.form.CameraSetupGuide
import com.evertrail.gymcoach.feature.form.CameraSetupGuides
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymMotion
import com.evertrail.gymcoach.ui.theme.GymTokens
import com.evertrail.gymcoach.ui.theme.tabular
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Exercise detail. Stateless: the caller resolves [alternatives]
 * from the exercise's slug list and handles navigation/favorites.
 *
 * Final design: fixed header (back, centered name, overflow with
 * the favorite toggle), scrolling content with capability stated
 * once in honest gate wording (never "Full" unless the real gate
 * is A / a live preset — e.g. squat reads as its limited check),
 * Form check as a secondary action beside that capability line,
 * personal records and recent sessions as tabular rows in grouped
 * hairline cards when the caller supplies them (no placeholder
 * numbers), the logged-set history chart (e1RM / top set / volume /
 * best reps, unit-aware, honest empty state) behind a "Your
 * progress" expand row, secondary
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
    // Keyed by exercise: opening an alternative starts at the top,
    // not at the previous exercise's scroll position.
    val scrollState = remember(exercise.id) {
        androidx.compose.foundation.ScrollState(0)
    }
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
                .verticalScroll(scrollState)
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

            key(exercise.id) {
                Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    // Header + capability in one grouped card: meta
                    // line, then capability stated once, in honest
                    // gate wording from evidence (capability.title/
                    // body): "Full" only for a live preset or A-gate
                    // standard.
                    GymGroupedCard {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (meta.isNotBlank()) {
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = GymColors.OnSurfaceVariant
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                GymIconChip(
                                    icon = if (
                                        capability ==
                                        com.evertrail.gymcoach.reference
                                            .ExerciseCapability.LOG_ONLY
                                    ) {
                                        GymIcons.Dumbbell
                                    } else {
                                        GymIcons.Videocam
                                    }
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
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
                                }
                            }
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
                                    )
                                }
                            }
                        }
                    }

                    // Personal records: tabular rows in a grouped
                    // card, only when
                    // the caller supplies real records.
                    if (personalRecords.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                GymIconChip(icon = GymIcons.Trophy)
                                Text(
                                    text = "Personal records",
                                    style = MaterialTheme.typography.titleMedium
                                        .copy(fontWeight = FontWeight.SemiBold),
                                    color = GymColors.OnSurface
                                )
                            }
                            GymGroupedCard {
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
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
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
                    }

                    // Recent sessions: tabular rows in a grouped
                    // card, real data only.
                    if (recentSessions.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                GymIconChip(icon = GymIcons.History)
                                Text(
                                    text = "Recent sessions",
                                    style = MaterialTheme.typography.titleMedium
                                        .copy(fontWeight = FontWeight.SemiBold),
                                    color = GymColors.OnSurface
                                )
                            }
                            GymGroupedCard {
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
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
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
                    }

                    // Logged-set history for this exercise (real sets only).
                    HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)
                    ExerciseProgressSection(
                        exercise = exercise,
                        showRecords = personalRecords.isEmpty()
                    )

                    // Preset only: form history + camera setup.
                    if (isPreset && formSummary != null) {
                        FormHistorySection(
                            summary = formSummary,
                            onOpenFormHistory = onOpenFormHistory
                        )
                    }
                    if (isPreset) {
                        CameraSetupGuides.forPreset(presetKey)?.let { guide ->
                            DetailExpandSection(
                                title = "Camera setup",
                                subtitle = guide.angle,
                                leading = { GymIconChip(icon = GymIcons.Videocam) }
                            ) {
                                CameraSetupContent(guide = guide)
                            }
                        }
                    }

                    // Technique: cues + mistakes in one expand, plain lists.
                    if (cues.isNotEmpty() || mistakes.isNotEmpty()) {
                        DetailExpandSection(
                            title = "Technique",
                            leading = { GymIconChip(icon = GymIcons.List) }
                        ) {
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
                        DetailExpandSection(
                            title = "Details",
                            leading = { GymIconChip(icon = GymIcons.CustomTune) }
                        ) {
                            detailRows.forEach { (label, value) ->
                                DetailInfoRow(label, value)
                            }
                        }
                    }

                    // Alternatives: collapsed, grouped rows, badge only.
                    if (alternatives.isNotEmpty()) {
                        DetailExpandSection(
                            title = "Alternatives",
                            subtitle = "${alternatives.size} swaps for the same muscles",
                            leading = { GymIconChip(icon = GymIcons.Dumbbell) }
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
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    GymIconChip(icon = GymIcons.Dumbbell)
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
                        icon = GymIcons.Play,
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
 * "Your progress" for this exercise, derived on the spot from finished
 * workouts' logged sets via [ProgressRepository] / [ProgressMath] —
 * the same aggregation as the Progress tab, so the two never disagree.
 * Warmups never count. No logged sets is an honest empty state, never
 * sample data. Display units follow settings; values are stored kg.
 */
@Composable
private fun ExerciseProgressSection(
    exercise: ExerciseEntity,
    showRecords: Boolean = true
) {
    val context = LocalContext.current
    var data by remember(exercise.id) { mutableStateOf<ProgressData?>(null) }
    var loadFailed by remember(exercise.id) { mutableStateOf(false) }
    var units by remember(exercise.id) { mutableStateOf(UnitSystem.KG) }
    var metric by rememberSaveable(exercise.id) {
        mutableStateOf(ProgressMetric.E1RM)
    }
    var metricExplicit by remember(exercise.id) { mutableStateOf(false) }

    LaunchedEffect(exercise.id) {
        try {
            ProgressRepository.create(context.applicationContext)
                .data.collect { data = it }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            loadFailed = true
        }
    }
    LaunchedEffect(exercise.id) {
        try {
            SettingsRepository(context.applicationContext)
                .settings.collect { units = it.units }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep kg; the chart itself still loads.
        }
    }

    val timedSets = data?.timedSets
        ?.filter { it.exercise.id == exercise.id }
        .orEmpty()
    val countedSets = timedSets.filter {
        it.set.completedAt != null && it.set.deletedAt == null &&
            !LoggingMath.isWarmup(it.set)
    }
    val sessionCount = countedSets
        .map { it.workoutId.ifBlank { "t:${it.workoutStartedAt}" } }
        .toSet().size
    val records = LoggingMath.computePrs(countedSets.map { it.set })

    fun seriesFor(m: ProgressMetric): List<ProgressMath.SeriesPoint> =
        when (m) {
            ProgressMetric.E1RM -> ProgressMath.exerciseSeries(
                timedSets, exercise.id, ProgressMath.ExerciseMetric.E1RM
            )
            ProgressMetric.TOP_SET -> ProgressMath.exerciseSeries(
                timedSets, exercise.id, ProgressMath.ExerciseMetric.TOP_SET
            )
            ProgressMetric.VOLUME -> ProgressMath.exerciseSeries(
                timedSets, exercise.id, ProgressMath.ExerciseMetric.VOLUME
            )
            ProgressMetric.BEST_REPS ->
                ProgressMath.bestRepsSeries(timedSets, exercise.id)
        }

    var effectiveMetric = metric
    var series = seriesFor(metric)
    if (series.isEmpty() && !metricExplicit &&
        metric != ProgressMetric.BEST_REPS
    ) {
        val repsSeries = seriesFor(ProgressMetric.BEST_REPS)
        if (repsSeries.isNotEmpty()) {
            effectiveMetric = ProgressMetric.BEST_REPS
            series = repsSeries
        }
    }

    val subtitle = when {
        loadFailed -> "Couldn't load your logged sets"
        data == null -> "Loading your logged sets…"
        countedSets.isEmpty() -> "No logged sets yet"
        records.bestE1rmKg != null ->
            "Best e1RM " +
                detailFormatWeight(records.bestE1rmKg ?: 0.0, units) +
                " · " + sessionLabel(sessionCount)
        records.bestReps != null ->
            "Best reps ${records.bestReps} · ${sessionLabel(sessionCount)}"
        else -> sessionLabel(sessionCount)
    }

    DetailExpandSection(title = "Your progress", subtitle = subtitle) {
        when {
            loadFailed -> Text(
                text = "Couldn't load your logged sets. Your workouts " +
                    "are still saved — try reopening this exercise.",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
            data == null -> Text(
                text = "Loading your logged sets…",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
            countedSets.isEmpty() -> Text(
                text = "No finished-workout sets logged for this exercise " +
                    "yet. Log and finish a workout with it and your top " +
                    "set, estimated 1RM, volume and best reps will chart " +
                    "here.",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
            else -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ProgressMetric.entries.forEach { option ->
                        GymPillChip(
                            label = detailMetricLabel(option),
                            selected = option == effectiveMetric,
                            onClick = {
                                metric = option
                                metricExplicit = true
                            }
                        )
                    }
                }

                val latest = series.lastOrNull()
                if (latest != null) {
                    val first = series.first()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        StatBlock(
                            label = detailMetricLabel(effectiveMetric),
                            value = detailFormatMetric(
                                latest.value, effectiveMetric, units
                            ),
                            unit = detailMetricUnit(effectiveMetric, units),
                            modifier = Modifier.weight(1f)
                        )
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = detailFormatDate(latest.timestamp),
                                style = MaterialTheme.typography.bodySmall,
                                color = GymColors.OnSurfaceVariant
                            )
                            if (series.size > 1) {
                                val delta = latest.value - first.value
                                Text(
                                    text = detailFormatSignedMetric(
                                        delta, effectiveMetric, units
                                    ) + " " +
                                        detailMetricUnit(effectiveMetric, units) +
                                        " since " +
                                        detailFormatDate(first.timestamp),
                                    style = MaterialTheme.typography.bodySmall
                                        .tabular(),
                                    color = GymColors.OnSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                LineChart(
                    points = if (effectiveMetric == ProgressMetric.BEST_REPS ||
                        units == UnitSystem.KG
                    ) {
                        series
                    } else {
                        series.map {
                            it.copy(value = detailDisplayWeight(it.value, units))
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(170.dp),
                    emptyText = "No ${detailMetricLabel(effectiveMetric)} " +
                        "data yet — log a completed set" +
                        if (effectiveMetric == ProgressMetric.BEST_REPS) {
                            " with reps."
                        } else {
                            " with weight and reps."
                        },
                    valueLabel = {
                        detailFormatAxis(it) + " " +
                            detailMetricUnit(effectiveMetric, units)
                    },
                    zeroBaseline = effectiveMetric == ProgressMetric.VOLUME ||
                        effectiveMetric == ProgressMetric.BEST_REPS
                )

                Text(
                    text = buildString {
                        append(
                            if (series.size == 1) "1 session"
                            else "${series.size} sessions"
                        )
                        append(
                            " · finished workouts, working sets only " +
                                "(warmups excluded)"
                        )
                        if (effectiveMetric == ProgressMetric.E1RM) {
                            append(
                                " · Epley estimate, reps capped at " +
                                    LoggingMath.E1RM_MAX_REPS
                            )
                        }
                        if (effectiveMetric == ProgressMetric.VOLUME) {
                            append(" · per session")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )

                // Personal records, only the ones that exist.
                val prLines = buildList {
                    records.heaviestKg?.let {
                        add("Heaviest" to detailFormatWeight(it, units))
                    }
                    records.bestE1rmKg?.let {
                        add("Best e1RM" to detailFormatWeight(it, units))
                    }
                    records.mostRepsAtWeight?.let { (weightKg, reps) ->
                        add(
                            "Most reps" to
                                "$reps × ${detailFormatWeight(weightKg, units)}"
                        )
                    } ?: records.bestReps?.let {
                        add("Best reps" to "$it reps")
                    }
                    records.bestVolumeSetKg?.let {
                        add("Best set volume" to detailFormatWeight(it, units))
                    }
                }
                if (showRecords && prLines.isNotEmpty()) {
                    Text(
                        text = "Personal records",
                        style = MaterialTheme.typography.titleSmall,
                        color = GymColors.OnSurface
                    )
                    prLines.forEach { (label, value) ->
                        DetailInfoRow(label, value)
                    }
                }

                val repsByWeight = ProgressMath.bestRepsByWeight(
                    timedSets, exercise.id, limit = 3
                )
                if (repsByWeight.isNotEmpty()) {
                    Text(
                        text = "Best reps by weight",
                        style = MaterialTheme.typography.titleSmall,
                        color = GymColors.OnSurface
                    )
                    repsByWeight.forEach { entry ->
                        DetailInfoRow(
                            detailFormatWeight(entry.weightKg, units),
                            if (entry.bestReps == 1) "1 rep"
                            else "${entry.bestReps} reps"
                        )
                    }
                }
            }
        }
    }
}

private fun sessionLabel(count: Int): String =
    if (count == 1) "1 session" else "$count sessions"

private fun detailMetricLabel(metric: ProgressMetric): String = when (metric) {
    ProgressMetric.E1RM -> "e1RM"
    ProgressMetric.TOP_SET -> "Top set"
    ProgressMetric.VOLUME -> "Volume"
    ProgressMetric.BEST_REPS -> "Best reps"
}

private fun detailUnitLabel(units: UnitSystem): String =
    if (units == UnitSystem.LB) "lb" else "kg"

private fun detailMetricUnit(metric: ProgressMetric, units: UnitSystem): String =
    if (metric == ProgressMetric.BEST_REPS) "reps" else detailUnitLabel(units)

private fun detailDisplayWeight(kg: Double, units: UnitSystem): Double =
    if (units == UnitSystem.LB) kg / 0.45359237 else kg

private fun detailFormatWeight(kg: Double, units: UnitSystem): String =
    "${formatKg(detailDisplayWeight(kg, units))} ${detailUnitLabel(units)}"

private fun detailFormatMetric(
    valueKgOrReps: Double,
    metric: ProgressMetric,
    units: UnitSystem
): String {
    val display = if (metric == ProgressMetric.BEST_REPS) {
        valueKgOrReps
    } else {
        detailDisplayWeight(valueKgOrReps, units)
    }
    // An estimate gets one decimal; a lifted weight stays exact.
    return if (metric == ProgressMetric.E1RM) {
        detailFormatAxis(display)
    } else {
        formatKg(display)
    }
}

/** One decimal, trimmed: 116.67 -> "116.7", 80.0 -> "80". */
private fun detailFormatAxis(value: Double): String =
    if (value == value.toLong().toDouble()) {
        value.toLong().toString()
    } else {
        String.format(Locale.US, "%.1f", value)
    }

private fun detailFormatSignedMetric(
    deltaKgOrReps: Double,
    metric: ProgressMetric,
    units: UnitSystem
): String {
    val display = if (metric == ProgressMetric.BEST_REPS) {
        deltaKgOrReps
    } else {
        detailDisplayWeight(deltaKgOrReps, units)
    }
    return when {
        display > 0.0 -> "+${formatKg(display)}"
        display < 0.0 -> "−${formatKg(abs(display))}"
        else -> "±0"
    }
}

private fun detailFormatDate(epochMillis: Long): String =
    SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(epochMillis))

/**
 * One collapsed section in a grouped card: header row (icon chip,
 * title, optional quiet subtitle, chevron) that expands its
 * content in place inside the same card.
 */
@Composable
private fun DetailExpandSection(
    title: String,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by rememberSaveable(title) { mutableStateOf(false) }
    GymGroupedCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable { expanded = !expanded }
                .semantics {
                    role = Role.Button
                    stateDescription = if (expanded) "Expanded" else "Collapsed"
                }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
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
                modifier = Modifier.padding(
                    start = 16.dp, end = 16.dp, bottom = 16.dp
                ),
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
        GymGroupedCard {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GymIconChip(icon = GymIcons.History)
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
            (if (hasRecurring) " · recurring fault" else ""),
        leading = { GymIconChip(icon = GymIcons.History) }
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
