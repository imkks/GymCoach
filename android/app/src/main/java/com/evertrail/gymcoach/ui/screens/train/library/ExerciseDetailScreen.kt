package com.evertrail.gymcoach.ui.screens.train.library

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.core.units.UnitConverter
import com.evertrail.gymcoach.core.units.WeightUnit
import com.evertrail.gymcoach.domain.progression.RepRangePrMatrix
import com.evertrail.gymcoach.tracker.CloudflareMediaConfig
import com.evertrail.gymcoach.tracker.ExerciseDef
import com.evertrail.gymcoach.tracker.RpeE1rm
import com.evertrail.gymcoach.tracker.WorkoutSession
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExerciseDetailScreen(
    def: ExerciseDef,
    mediaConfig: CloudflareMediaConfig,
    stickyNote: String,
    history: List<WorkoutSession>,
    weightUnit: WeightUnit,
    onToggleFavorite: () -> Unit,
    onSaveStickyNote: (String) -> Unit,
    onOpenDtwStudio: () -> Unit,
    onOpenSession: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var noteDraft by remember(stickyNote) { mutableStateOf(stickyNote) }

    val prMatrix = remember(def.id, history) { RepRangePrMatrix.compute(def.id, history) }
    val matchingSessions = remember(def.id, history) {
        history.filter { s -> s.exercises.any { it.exerciseId == def.id } }.sortedByDescending { it.startedAtMs }
    }
    val trendPoints = remember(def.id, history) {
        history.sortedBy { it.startedAtMs }.mapNotNull { s ->
            val ex = s.exercises.firstOrNull { it.exerciseId == def.id } ?: return@mapNotNull null
            val work = ex.completedWorkingSets()
            val best = work.mapNotNull {
                RpeE1rm.estimate1Rm(it.weightKg, it.reps, it.rpe, it.rir, ex.isUnilateral, it.leftReps, it.rightReps)
            }.maxOrNull() ?: return@mapNotNull null
            val form = work.mapNotNull { it.linkedForm?.setScore }.takeIf { it.isNotEmpty() }?.average()?.toInt()
            best to form
        }
    }
    val dateFmt = remember { SimpleDateFormat("MMM d, yyyy", Locale.US) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(top = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                GymIconCircleButton(GymIcons.ArrowBack, "Back", onBack, size = 38.dp)
                Column {
                    Text(def.name, style = MaterialTheme.typography.titleLarge, color = GymColors.OnSurface)
                    Text("${def.primaryMuscle.label} • ${def.equipment.label} • ${def.level}", style = GymMono.XSmall, color = GymColors.OnSurfaceVariant)
                }
            }
            Text(
                text = if (def.isFavorite) "★" else "☆",
                style = MaterialTheme.typography.headlineSmall,
                color = if (def.isFavorite) GymColors.Warning else GymColors.OnSurfaceVariant,
                modifier = Modifier.clickable(onClick = onToggleFavorite).padding(8.dp)
            )
        }

        // Sub-tabs
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Overview", "History (${matchingSessions.size})", "PRs & Charts").forEachIndexed { idx, label ->
                GymPillChip(label, selected = selectedTab == idx, onClick = { selectedTab = idx })
            }
        }

        when (selectedTab) {
            0 -> {
                ExerciseMediaBanner(def = def, config = mediaConfig)

                GymCard(containerColor = GymColors.SurfaceContainerLow) {
                    Text("Muscles & Properties", style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        GymPillChip("Primary: ${def.primaryMuscle.label}", selected = true, onClick = {})
                        def.secondaryMuscles.forEach { m ->
                            GymPillChip(m.label, selected = false, onClick = {})
                        }
                        GymPillChip(if (def.isCompound) "Compound" else "Isolation", selected = false, onClick = {})
                        if (def.isUnilateral) GymPillChip("Unilateral", selected = false, onClick = {})
                        if (def.isAssisted) GymPillChip("Assisted BW", selected = false, onClick = {})
                    }
                    if (def.instructions.isNotEmpty()) {
                        HorizontalDivider(color = GymColors.OutlineVariant)
                        Text("Instructions", style = MaterialTheme.typography.labelLarge, color = GymColors.OnSurface)
                        def.instructions.forEachIndexed { idx, step ->
                            Text("${idx + 1}. $step", style = MaterialTheme.typography.bodySmall, color = GymColors.OnSurfaceVariant)
                        }
                    }
                }

                GymCard(containerColor = GymColors.SurfaceContainerLow) {
                    Text("Pinned Cue / Sticky Note", style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
                    OutlinedTextField(
                        value = noteDraft,
                        onValueChange = { noteDraft = it },
                        placeholder = { Text("e.g. Bench pin 4, pause 1s on chest") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    GymSecondaryButton(
                        text = "Save Note",
                        onClick = { onSaveStickyNote(noteDraft) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                GymPrimaryButton(
                    text = "Open DTW Reference Studio",
                    icon = GymIcons.CustomTune,
                    onClick = onOpenDtwStudio,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            1 -> {
                if (matchingSessions.isEmpty()) {
                    GymCard(containerColor = GymColors.SurfaceContainerLow) {
                        Text("No logged sessions for this exercise yet.", style = MaterialTheme.typography.bodyMedium, color = GymColors.OnSurfaceVariant)
                    }
                } else {
                    matchingSessions.forEach { s ->
                        val ex = s.exercises.firstOrNull { it.exerciseId == def.id } ?: return@forEach
                        GymCard(
                            containerColor = GymColors.SurfaceContainerLow,
                            onClick = { onOpenSession(s.id) }
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(s.name, style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
                                Text(dateFmt.format(Date(s.startedAtMs)), style = GymMono.XSmall, color = GymColors.OnSurfaceVariant)
                            }
                            ex.completedWorkingSets().forEach { set ->
                                val scoreTxt = set.linkedForm?.setScore?.let { " • Form $it" } ?: ""
                                val prTxt = if (set.prBadges.isNotEmpty()) " ★" else ""
                                Text(
                                    text = "${set.setType.badge}: ${UnitConverter.formatWeight(set.weightKg, weightUnit)} x ${set.effectiveReps(ex.isUnilateral)}$scoreTxt$prTxt",
                                    style = GymMono.Small,
                                    color = GymColors.OnSurface
                                )
                            }
                        }
                    }
                }
            }

            2 -> {
                GymCard(containerColor = GymColors.SurfaceContainerLow) {
                    Text("Rep-Range PR Matrix", style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
                    prMatrix.forEach { row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(GymColors.SurfaceContainer)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${row.repBucket}RM", style = GymMono.Small.copy(fontWeight = FontWeight.Bold), color = GymColors.Primary)
                            Text(
                                text = row.bestWeightKg?.let { "${UnitConverter.formatWeight(it, weightUnit)} (x${row.achievedReps})" } ?: "—",
                                style = GymMono.Small,
                                color = GymColors.OnSurface
                            )
                            Text(
                                text = row.bestFormScoreAtWeight?.let { "Form $it" } ?: "No cam",
                                style = GymMono.XSmall,
                                color = if ((row.bestFormScoreAtWeight ?: 0) >= 80) GymColors.Success else GymColors.OnSurfaceVariant
                            )
                        }
                    }
                }

                GymCard(containerColor = GymColors.SurfaceContainerLow) {
                    Text("e1RM vs Form Score", style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
                    if (trendPoints.size < 2) {
                        Text("Log at least 2 sessions to plot the dual-axis trend.", style = MaterialTheme.typography.bodySmall, color = GymColors.OnSurfaceVariant)
                    } else {
                        val e1rmColor = GymColors.Primary
                        val formColor = GymColors.Success
                        Canvas(modifier = Modifier.fillMaxWidth().height(160.dp)) {
                            val minE = trendPoints.minOf { it.first }
                            val maxE = (trendPoints.maxOf { it.first }).coerceAtLeast(minE + 1.0)
                            val w = size.width
                            val h = size.height
                            val stepX = w / (trendPoints.size - 1).coerceAtLeast(1)

                            val ePath = Path()
                            trendPoints.forEachIndexed { idx, (e, _) ->
                                val x = idx * stepX
                                val y = h - (((e - minE) / (maxE - minE)).toFloat() * (h - 20f) + 10f)
                                if (idx == 0) ePath.moveTo(x, y) else ePath.lineTo(x, y)
                                drawCircle(e1rmColor, radius = 4.dp.toPx(), center = Offset(x, y))
                            }
                            drawPath(ePath, color = e1rmColor, style = Stroke(width = 2.5.dp.toPx()))

                            var startedForm = false
                            val fPath = Path()
                            trendPoints.forEachIndexed { idx, (_, f) ->
                                if (f != null) {
                                    val x = idx * stepX
                                    val y = h - ((f.coerceIn(0, 100) / 100f) * (h - 20f) + 10f)
                                    if (!startedForm) { fPath.moveTo(x, y); startedForm = true } else fPath.lineTo(x, y)
                                    drawCircle(formColor, radius = 3.5.dp.toPx(), center = Offset(x, y))
                                }
                            }
                            if (startedForm) drawPath(fPath, color = formColor, style = Stroke(width = 2.dp.toPx()))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("● e1RM", style = GymMono.XSmall, color = GymColors.Primary)
                            Text("● Form Score", style = GymMono.XSmall, color = GymColors.Success)
                        }
                    }
                }
            }
        }
    }
}
