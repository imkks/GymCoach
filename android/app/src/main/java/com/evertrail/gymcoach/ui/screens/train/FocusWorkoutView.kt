package com.evertrail.gymcoach.ui.screens.train

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.gymcoach.core.modules.AppModule
import com.evertrail.gymcoach.core.modules.ModuleConfig
import com.evertrail.gymcoach.core.units.UnitConverter
import com.evertrail.gymcoach.core.units.WeightUnit
import com.evertrail.gymcoach.domain.workout.EquipmentLoadSnapper
import com.evertrail.gymcoach.tracker.*
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.screens.fmtWeight
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * 1-handed Focus / Card View for active workouts (openGym FocusView pattern).
 * Highlights the active exercise and next open set with large steppers, live plate math,
 * inline hold stopwatch (for TIME exercises), and 1-tap AI Form Check.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FocusWorkoutView(
    session: WorkoutSession,
    catalogMap: Map<String, ExerciseDef>,
    place: GymPlace,
    modules: ModuleConfig,
    globalUnit: WeightUnit,
    focusedIndex: Int,
    stickyNotes: Map<String, String>,
    onFocusedIndexChange: (Int) -> Unit,
    onUpdateSet: (exIdx: Int, setIdx: Int, WorkoutSet) -> Unit,
    onCompleteSet: (exIdx: Int, setIdx: Int) -> Unit,
    onLaunchFormCheck: (workoutExerciseId: String, setIdx: Int, posePresetKey: String, live: Boolean) -> Unit,
    onAddSet: (exIdx: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (session.exercises.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Add an exercise to start Focus View.", color = GymColors.OnSurfaceVariant)
        }
        return
    }

    val safeIdx = focusedIndex.coerceIn(0, session.exercises.lastIndex)
    val ex = session.exercises[safeIdx]
    val def = catalogMap[ex.exerciseId] ?: ExerciseDef(
        id = ex.exerciseId,
        name = ex.exerciseId,
        primaryMuscle = MuscleGroup.CHEST,
        equipment = EquipmentKind.BARBELL
    )
    val unit = ex.unitOverride?.let { WeightUnit.fromName(it) } ?: globalUnit
    val openIdx = ex.sets.indexOfFirst { !it.completed }.takeIf { it >= 0 } ?: ex.sets.lastIndex
    val activeSet = ex.sets.getOrNull(openIdx)
    val customStack = place.stackWeights[def.id]

    // Inline hold stopwatch for TIME exercises
    var holdRunning by remember(ex.id, openIdx) { mutableStateOf(false) }
    var holdSeconds by remember(ex.id, openIdx) { mutableIntStateOf(activeSet?.durationSec ?: 0) }
    LaunchedEffect(holdRunning) {
        while (holdRunning) {
            delay(1000L)
            holdSeconds++
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Horizontal Exercise Pager Pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            session.exercises.forEachIndexed { i, item ->
                val done = item.completedWorkingSets().size
                val total = item.workingSets().size
                val label = "${i + 1}. ${catalogMap[item.exerciseId]?.name?.take(14) ?: item.exerciseId} ($done/$total)"
                GymPillChip(
                    label = label,
                    selected = i == safeIdx,
                    onClick = { onFocusedIndexChange(i) }
                )
            }
        }

        // Prev / Next Header Card
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GymIconCircleButton(
                icon = GymIcons.ArrowBack,
                contentDescription = "Previous exercise",
                onClick = { if (safeIdx > 0) onFocusedIndexChange(safeIdx - 1) },
                size = 38.dp
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(
                    text = def.name,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = GymColors.OnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${def.primaryMuscle.label} • ${def.equipment.label}" +
                        (ex.supersetGroupId?.let { " • SS $it" } ?: ""),
                    style = GymMono.XSmall,
                    color = GymColors.OnSurfaceVariant
                )
            }
            GymIconCircleButton(
                icon = GymIcons.ChevronRight,
                contentDescription = "Next exercise",
                onClick = { if (safeIdx < session.exercises.lastIndex) onFocusedIndexChange(safeIdx + 1) },
                size = 38.dp
            )
        }

        val sticky = stickyNotes[ex.exerciseId]
        if (!sticky.isNullOrBlank()) {
            StatusBanner(text = sticky, tone = BannerTone.NEUTRAL, title = "Setup Note")
        }

        if (activeSet != null) {
            // Live inline plate math bar (when enabled & barbell/EZ-bar)
            if (modules.isOn(AppModule.PLATES_WARMUPS) &&
                (def.equipment == EquipmentKind.BARBELL || def.equipment == EquipmentKind.EZ_BAR) &&
                activeSet.weightKg > 0
            ) {
                val barW = EquipmentLoadSnapper.barWeightFor(def, place)
                val sol = remember(activeSet.weightKg, barW, place) {
                    PlateSolver.solve(activeSet.weightKg, barW, place.plateInventory)
                }
                val plateLine = if (sol.platesPerSide.isEmpty()) "Bare bar (${fmtWeight(barW)} kg)"
                else sol.platesPerSide.joinToString(" + ") { fmtWeight(it) } + " / side"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(GymColors.SurfaceContainerLow)
                        .border(1.dp, GymColors.OutlineVariant, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Plates (${fmtWeight(barW)} kg bar)", style = GymMono.XSmall, color = GymColors.OnSurfaceVariant)
                    Text(plateLine, style = GymMono.Small.copy(fontWeight = FontWeight.Bold), color = GymColors.Primary)
                }
            }

            // Big Focus Set Card
            GymCard(contentPadding = PaddingValues(18.dp), borderColor = GymColors.Primary.copy(alpha = 0.55f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Set ${openIdx + 1} of ${ex.sets.size} • ${activeSet.setType.label}",
                        style = MaterialTheme.typography.titleMedium,
                        color = GymColors.Primary
                    )
                    Text(
                        text = if (activeSet.completed) "DONE ✓" else "NEXT",
                        style = GymMono.XSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (activeSet.completed) GymColors.Success else GymColors.OnSurfaceVariant
                    )
                }

                // Weight Stepper
                val step = UnitConverter.defaultStep(unit)
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Text("WEIGHT (${unit.label.uppercase()})", style = GymMono.XSmall, color = GymColors.OnSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BigStepButton("−") {
                            val nextKg = if (!customStack.isNullOrEmpty()) {
                                EquipmentLoadSnapper.nextStackWeight(activeSet.weightKg, customStack, stepUp = false)
                            } else {
                                (activeSet.weightKg - UnitConverter.displayToKg(step, unit)).coerceAtLeast(0.0)
                            }
                            onUpdateSet(safeIdx, openIdx, activeSet.copy(weightKg = nextKg))
                        }
                        Text(
                            text = UnitConverter.formatWeight(activeSet.weightKg, unit, includeUnit = false),
                            style = MaterialTheme.typography.displayMedium.copy(fontSize = 40.sp, fontWeight = FontWeight.Black),
                            color = GymColors.OnSurface
                        )
                        BigStepButton("+") {
                            val nextKg = if (!customStack.isNullOrEmpty()) {
                                EquipmentLoadSnapper.nextStackWeight(activeSet.weightKg, customStack, stepUp = true)
                            } else {
                                activeSet.weightKg + UnitConverter.displayToKg(step, unit)
                            }
                            onUpdateSet(safeIdx, openIdx, activeSet.copy(weightKg = nextKg))
                        }
                    }
                    if (!customStack.isNullOrEmpty()) {
                        Text("Snaps to custom machine stack", style = GymMono.XSmall, color = GymColors.Primary)
                    }
                }

                HorizontalDivider(color = GymColors.OutlineVariant)

                // Reps or Hold Stopwatch
                if (ex.logMode == LogMode.TIME) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("HOLD TIMER", style = GymMono.XSmall, color = GymColors.OnSurfaceVariant)
                        Text(
                            text = String.format(Locale.US, "%d:%02d", holdSeconds / 60, holdSeconds % 60),
                            style = MaterialTheme.typography.displayMedium.copy(fontSize = 38.sp, fontWeight = FontWeight.Black),
                            color = GymColors.Primary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            GymSecondaryButton(
                                text = if (holdRunning) "Stop" else "Start Hold",
                                onClick = {
                                    holdRunning = !holdRunning
                                    if (!holdRunning) onUpdateSet(safeIdx, openIdx, activeSet.copy(durationSec = holdSeconds))
                                }
                            )
                            GymSecondaryButton(text = "Reset", onClick = {
                                holdRunning = false
                                holdSeconds = 0
                                onUpdateSet(safeIdx, openIdx, activeSet.copy(durationSec = 0))
                            })
                        }
                    }
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        Text("REPS", style = GymMono.XSmall, color = GymColors.OnSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BigStepButton("−") {
                                onUpdateSet(safeIdx, openIdx, activeSet.copy(reps = (activeSet.reps - 1).coerceAtLeast(0)))
                            }
                            Text(
                                text = activeSet.reps.toString(),
                                style = MaterialTheme.typography.displayMedium.copy(fontSize = 40.sp, fontWeight = FontWeight.Black),
                                color = GymColors.OnSurface
                            )
                            BigStepButton("+") {
                                onUpdateSet(safeIdx, openIdx, activeSet.copy(reps = activeSet.reps + 1))
                            }
                        }
                    }
                }

                // RIR Quick Picker (when EFFORT module enabled)
                if (modules.isOn(AppModule.EFFORT)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("RIR (Reps in Reserve)", style = GymMono.XSmall, color = GymColors.OnSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(0.0, 1.0, 2.0, 3.0, 4.0).forEach { rir ->
                                GymPillChip(
                                    label = if (rir == 0.0) "0 (Fail)" else "${rir.toInt()}",
                                    selected = activeSet.rir == rir,
                                    onClick = { onUpdateSet(safeIdx, openIdx, activeSet.copy(rir = rir, rpe = 10.0 - rir)) }
                                )
                            }
                        }
                    }
                }

                // Big Complete & AI Form Check CTAs
                GymPrimaryButton(
                    text = if (activeSet.completed) "Mark Incomplete" else "Complete Set",
                    icon = GymIcons.Check,
                    onClick = {
                        holdRunning = false
                        if (ex.logMode == LogMode.TIME) {
                            onUpdateSet(safeIdx, openIdx, activeSet.copy(durationSec = holdSeconds))
                        }
                        onCompleteSet(safeIdx, openIdx)
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (def.posePresetKey != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        GymSecondaryButton(
                            text = "Live Form Check",
                            icon = GymIcons.Videocam,
                            onClick = { onLaunchFormCheck(ex.id, openIdx, def.posePresetKey, true) },
                            modifier = Modifier.weight(1f)
                        )
                        GymSecondaryButton(
                            text = "Video Check",
                            icon = GymIcons.VideoLibrary,
                            onClick = { onLaunchFormCheck(ex.id, openIdx, def.posePresetKey, false) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Compact overview of sets in this exercise
        GymCard(containerColor = GymColors.SurfaceContainerLow, contentPadding = PaddingValues(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Sets (${ex.completedWorkingSets().size}/${ex.workingSets().size})", style = MaterialTheme.typography.labelLarge, color = GymColors.OnSurface)
                Text("+ Add Set", style = GymMono.XSmall.copy(fontWeight = FontWeight.Bold), color = GymColors.Primary, modifier = Modifier.clickable { onAddSet(safeIdx) })
            }
            ex.sets.forEachIndexed { sIdx, s ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (s.completed) GymColors.SuccessContainer.copy(alpha = 0.3f) else GymColors.SurfaceContainer)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${s.setType.badge}${sIdx + 1}", style = GymMono.Small.copy(fontWeight = FontWeight.Bold), color = GymColors.OnSurfaceVariant)
                    Text(
                        if (ex.logMode == LogMode.TIME) "${s.durationSec ?: 0}s hold"
                        else "${UnitConverter.formatWeight(s.weightKg, unit, includeUnit = true)} × ${s.reps}",
                        style = GymMono.Small,
                        color = GymColors.OnSurface
                    )
                    Text(
                        if (s.completed) "✓" else "○",
                        style = GymMono.Small,
                        color = if (s.completed) GymColors.Success else GymColors.OnSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun BigStepButton(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(GymColors.SurfaceContainerHigh)
            .border(1.dp, GymColors.OutlineVariant, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = MaterialTheme.typography.headlineLarge, color = GymColors.Primary)
    }
}
