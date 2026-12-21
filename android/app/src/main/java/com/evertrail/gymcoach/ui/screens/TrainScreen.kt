package com.evertrail.gymcoach.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.evertrail.gymcoach.llm.AdaptProposal
import com.evertrail.gymcoach.llm.AdaptReason
import com.evertrail.gymcoach.llm.MidWorkoutAdaptEngine
import com.evertrail.gymcoach.tracker.*
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TrainScreen(
    state: TrackerState,
    deepseekKey: String,
    onSelectPlace: (String) -> Unit,
    onSavePlace: (GymPlace) -> Unit = {},
    onSaveRoutine: (RoutineTemplate) -> Unit = {},
    onDeleteRoutine: (String) -> Unit = {},
    onSaveStickyNote: (exerciseId: String, note: String) -> Unit = { _, _ -> },
    onStartRoutine: (RoutineTemplate?, Boolean) -> Unit,
    onUpdateActiveSession: (WorkoutSession) -> Unit,
    onFinishWorkout: (sleepScore: Int?, energyScore: Int?) -> Unit,
    onDiscardWorkout: () -> Unit,
    onUpdateRestTimer: (ActiveRestTimer?) -> Unit,
    onLaunchFormCheck: (workoutExerciseId: String, setIndex: Int, posePresetKey: String, live: Boolean) -> Unit,
    onOpenLinkedAnalysis: (Long) -> Unit,
    onOpenOfflinePlanBridge: () -> Unit,
    modifier: Modifier = Modifier
) {
    val active = state.activeSession
    val place = state.activePlace()
    val catalog = remember(state.customExercises, state.remoteCatalog) { state.fullCatalog() }
    val catMap = remember(catalog) { catalog.associateBy { it.id } }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(active != null, state.activeRestTimer != null) {
        while (active != null || state.activeRestTimer != null) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    var showExercisePicker by remember { mutableStateOf(false) }
    var swapTargetIdx by remember { mutableStateOf<Int?>(null) }
    var plateTargetWeight by remember { mutableStateOf<Double?>(null) }
    var showAdaptSheet by remember { mutableStateOf(false) }
    var showFinishConfirm by remember { mutableStateOf(false) }
    var editingRoutine by remember { mutableStateOf<RoutineTemplate?>(null) }
    var showRoutineEditor by remember { mutableStateOf(false) }
    var showPlaceEditor by remember { mutableStateOf(false) }
    var detailExerciseDef by remember { mutableStateOf<ExerciseDef?>(null) }
    var detailWorkoutExId by remember { mutableStateOf<String?>(null) }
    var finishSleep by remember { mutableStateOf<Int?>(null) }
    var finishEnergy by remember { mutableStateOf<Int?>(null) }

    if (active == null) {
        // === IDLE: Routines, Gym Place Switcher & Recent Sessions ===
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(GymColors.Background)
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(top = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Train",
                    style = MaterialTheme.typography.headlineLarge,
                    color = GymColors.OnSurface
                )
                GymPillChip(
                    label = "AI Plan Bridge",
                    selected = false,
                    leadingIcon = GymIcons.AiSparkle,
                    onClick = onOpenOfflinePlanBridge
                )
            }

            // Multi-Gym Equipment Profile Switcher (GymPlace)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Training Location",
                        style = MaterialTheme.typography.labelLarge,
                        color = GymColors.OnSurfaceVariant
                    )
                    Text(
                        text = "+ Add Gym",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = GymColors.Primary,
                        modifier = Modifier.clickable { showPlaceEditor = true }
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    state.places.forEach { p ->
                        GymPillChip(
                            label = "${p.name} • ${fmtWeight(p.barWeightKg)}kg bar",
                            selected = p.id == place.id,
                            onClick = { onSelectPlace(p.id) }
                        )
                    }
                }
            }

            // Quick Start Freestyle
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GymPrimaryButton(
                    text = "Start Empty Workout",
                    icon = GymIcons.Add,
                    onClick = { onStartRoutine(null, false) },
                    modifier = Modifier.weight(1f)
                )
                GymSecondaryButton(
                    text = "Deload",
                    onClick = { onStartRoutine(null, true) }
                )
            }

            // Starter / Saved Routines
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Routines",
                        style = MaterialTheme.typography.titleMedium,
                        color = GymColors.OnSurface
                    )
                    Text(
                        text = "+ New Routine",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = GymColors.Primary,
                        modifier = Modifier.clickable {
                            editingRoutine = null
                            showRoutineEditor = true
                        }
                    )
                }
                state.routines.forEach { routine ->
                    GymCard(onClick = { onStartRoutine(routine, false) }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = routine.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = GymColors.OnSurface
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(GymColors.PrimaryContainer)
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = routine.splitTag,
                                            style = GymMono.XSmall,
                                            color = GymColors.Primary
                                        )
                                    }
                                    Text(
                                        text = "Edit",
                                        style = GymMono.XSmall,
                                        color = GymColors.OnSurfaceVariant,
                                        modifier = Modifier.clickable {
                                            editingRoutine = routine
                                            showRoutineEditor = true
                                        }
                                    )
                                }
                                val preview = routine.slots.take(4).mapNotNull { catMap[it.exerciseId]?.name }.joinToString(" · ")
                                Text(
                                    text = preview,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = GymColors.OnSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Icon(
                                imageVector = GymIcons.PlayCircle,
                                contentDescription = "Start ${routine.name}",
                                tint = GymColors.Primary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "${routine.slots.size} exercises",
                                style = GymMono.XSmall,
                                color = GymColors.OnSurfaceVariant
                            )
                            val poseCount = routine.slots.count { catMap[it.exerciseId]?.posePresetKey != null }
                            if (poseCount > 0) {
                                Text(
                                    text = "• $poseCount AI Form Check ready",
                                    style = GymMono.XSmall,
                                    color = GymColors.Primary
                                )
                            }
                        }
                    }
                }
            }

            // Recent Completed Workouts
            if (state.history.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Recent Sessions",
                        style = MaterialTheme.typography.titleMedium,
                        color = GymColors.OnSurface
                    )
                    state.history.sortedByDescending { it.startedAtMs }.take(8).forEach { sess ->
                        GymCard(containerColor = GymColors.SurfaceContainerLow, contentPadding = PaddingValues(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = sess.name + if (sess.isDeload) " (Deload)" else "",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = GymColors.OnSurface
                                    )
                                    Text(
                                        text = "${sess.durationMinutes()}m • ${sess.totalCompletedWorkingSets()} sets • ${fmtWeight(sess.totalVolumeKg())} kg",
                                        style = GymMono.XSmall,
                                        color = GymColors.OnSurfaceVariant
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    val prs = sess.totalPrCount()
                                    if (prs > 0) {
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(GymColors.PrimaryContainer)
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                        ) {
                                            Text("$prs PR", style = GymMono.XSmall, color = GymColors.Primary)
                                        }
                                    }
                                    sess.avgFormScore()?.let { fs ->
                                        ScoreRing(score = fs, size = 40.dp, strokeWidth = 4.dp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        return
    }

    // === ACTIVE WORKOUT LOGGER ===
    val elapsedMin = active.durationMinutes(nowMs)
    val restTimer = state.activeRestTimer
    val restRemaining = restTimer?.remainingSeconds(nowMs)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
    ) {
        // Sticky Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(GymColors.Surface)
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = active.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = GymColors.OnSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${elapsedMin}m • ${active.totalCompletedWorkingSets()} sets • ${fmtWeight(active.totalVolumeKg())} kg" +
                            if (active.isDeload) " • DELOAD" else "",
                        style = GymMono.XSmall,
                        color = if (active.isDeload) GymColors.Warning else GymColors.OnSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(GymColors.PrimaryContainer)
                            .border(1.dp, GymColors.Primary.copy(alpha = 0.7f), CircleShape)
                            .clickable { showAdaptSheet = true }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(GymIcons.AiSparkle, contentDescription = null, tint = GymColors.Primary, modifier = Modifier.size(14.dp))
                            Text("Adapt", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = GymColors.Primary)
                        }
                    }
                    Button(
                        onClick = { showFinishConfirm = true },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = GymColors.Primary, contentColor = GymColors.OnPrimary),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text("Finish", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                    }
                }
            }

            // Live Rest Timer Banner (persisted across app kill)
            if (restTimer != null && restRemaining != null && restRemaining > 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(GymColors.SurfaceContainerHigh)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(GymIcons.Timer, contentDescription = null, tint = GymColors.Primary, modifier = Modifier.size(16.dp))
                        val mm = restRemaining / 60
                        val ss = restRemaining % 60
                        Text(
                            text = String.format(Locale.US, "%d:%02d", mm, ss),
                            style = GymMono.Medium.copy(fontWeight = FontWeight.Bold),
                            color = GymColors.Primary
                        )
                        Text(
                            text = restTimer.exerciseName.ifBlank { "Rest" },
                            style = MaterialTheme.typography.labelSmall,
                            color = GymColors.OnSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TimerPill("-15s") {
                            val next = (restRemaining - 15).coerceAtLeast(1)
                            onUpdateRestTimer(
                                if (restTimer.isPaused) restTimer.copy(frozenRemainingSec = next)
                                else restTimer.copy(endsAtEpochMs = nowMs + next * 1000L)
                            )
                        }
                        TimerPill("+15s") {
                            val next = restRemaining + 15
                            onUpdateRestTimer(
                                if (restTimer.isPaused) restTimer.copy(frozenRemainingSec = next)
                                else restTimer.copy(endsAtEpochMs = nowMs + next * 1000L)
                            )
                        }
                        TimerPill(if (restTimer.isPaused) "Resume" else "Pause") {
                            onUpdateRestTimer(
                                if (restTimer.isPaused) restTimer.copy(endsAtEpochMs = nowMs + restRemaining * 1000L, frozenRemainingSec = null)
                                else restTimer.copy(frozenRemainingSec = restRemaining)
                            )
                        }
                        TimerPill("Skip") { onUpdateRestTimer(null) }
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)
        }

        // Scrollable Exercise List
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            itemsIndexed(active.exercises, key = { _, e -> e.id }) { exIdx, ex ->
                val def = catMap[ex.exerciseId] ?: ExerciseDef(
                    id = ex.exerciseId,
                    name = ex.exerciseId,
                    primaryMuscle = MuscleGroup.CHEST,
                    equipment = EquipmentKind.BARBELL
                )
                val rec = remember(state.history.size, ex.exerciseId, ex.progressionPolicy, place.id) {
                    FormGatedProgressionEngine.recommendNext(def, ex, state.history, place)
                }
                val prevSets = remember(state.history.size, ex.exerciseId) {
                    state.history.sortedByDescending { it.startedAtMs }
                        .firstNotNullOfOrNull { s -> s.exercises.firstOrNull { it.exerciseId == ex.exerciseId } }
                        ?.workingSets().orEmpty()
                }

                GymCard(contentPadding = PaddingValues(14.dp)) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    detailExerciseDef = def
                                    detailWorkoutExId = ex.id
                                },
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = def.name,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = GymColors.OnSurface
                            )
                            Text(
                                text = buildString {
                                    append(def.primaryMuscle.label)
                                    append(" • ")
                                    append(def.equipment.label)
                                    if (ex.supersetGroupId != null) append(" • Superset ${ex.supersetGroupId}")
                                    if (ex.isUnilateral) append(" • L/R")
                                    if (ex.isPairedDumbbell) append(" • 2× DB")
                                    if (ex.swappedFromExerciseId != null) append(" • Swapped")
                                    append(" • Demo/Notes")
                                },
                                style = GymMono.XSmall,
                                color = GymColors.OnSurfaceVariant
                            )
                            val sticky = state.exerciseNotes[ex.exerciseId]
                            if (!sticky.isNullOrBlank()) {
                                Text(
                                    text = "Note: $sticky",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = GymColors.Primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (def.posePresetKey != null) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(GymColors.PrimaryContainer)
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text("AI Form Ready", style = GymMono.XSmall, color = GymColors.Primary)
                            }
                        }
                    }

                    // Form-Gated Prescription Banner (auditable `why`)
                    val recTone = when (rec.action) {
                        ProgressionAction.ADD_WEIGHT -> GymColors.SuccessContainer
                        ProgressionAction.REDUCE_FORM, ProgressionAction.DELOAD_STALL -> GymColors.ErrorContainer
                        ProgressionAction.HOLD_FORM -> GymColors.WarningContainer
                        else -> GymColors.SurfaceContainerHigh
                    }
                    val recFg = when (rec.action) {
                        ProgressionAction.ADD_WEIGHT -> GymColors.OnSuccessContainer
                        ProgressionAction.REDUCE_FORM, ProgressionAction.DELOAD_STALL -> GymColors.OnErrorContainer
                        ProgressionAction.HOLD_FORM -> GymColors.OnWarningContainer
                        else -> GymColors.OnSurfaceVariant
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(recTone)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(GymIcons.Bolt, contentDescription = null, tint = recFg, modifier = Modifier.size(14.dp))
                        Text(
                            text = rec.why,
                            style = MaterialTheme.typography.labelSmall,
                            color = recFg,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Quick Action Chips
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SmallActionChip("+ Warmups", GymIcons.Bolt) {
                            val refW = ex.openWorkingSets().firstOrNull { it.weightKg > 0 }?.weightKg
                                ?: ex.sets.firstOrNull { it.weightKg > 0 }?.weightKg
                                ?: rec.nextWeightKg
                                ?: if (def.equipment == EquipmentKind.BARBELL) 60.0 else 20.0
                            val rungs = WarmupRampEngine.buildRamp(refW, def.isCompound, def.equipment, place)
                            if (rungs.isNotEmpty()) {
                                val warmSets = rungs.mapIndexed { k, r ->
                                    WorkoutSet(
                                        id = "wu_${ex.id}_${System.currentTimeMillis()}_$k",
                                        setIndex = k,
                                        setType = SetType.WARMUP,
                                        weightKg = r.weightKg,
                                        reps = r.reps,
                                        warmupPct = r.pct,
                                        isBareBar = r.isBareBar
                                    )
                                }
                                val existingWork = ex.workingSets()
                                val merged = (warmSets + existingWork).mapIndexed { i, s -> s.copy(setIndex = i) }
                                val updatedExs = active.exercises.toMutableList()
                                updatedExs[exIdx] = ex.copy(sets = merged)
                                onUpdateActiveSession(active.copy(exercises = updatedExs))
                            }
                        }
                        if (def.equipment == EquipmentKind.BARBELL) {
                            SmallActionChip("Plates", GymIcons.Ruler) {
                                val w = ex.openWorkingSets().firstOrNull { it.weightKg > 0 }?.weightKg
                                    ?: ex.sets.firstOrNull { it.weightKg > 0 }?.weightKg
                                    ?: place.barWeightKg
                                plateTargetWeight = w
                            }
                        }
                        SmallActionChip("Swap", GymIcons.Swap) { swapTargetIdx = exIdx }
                        SmallActionChip("+ Set", GymIcons.Add) {
                            val last = ex.sets.lastOrNull()
                            val newSet = WorkoutSet(
                                id = "set_${ex.id}_${System.currentTimeMillis()}",
                                setIndex = ex.sets.size,
                                setType = SetType.WORKING,
                                weightKg = last?.weightKg ?: (rec.nextWeightKg ?: 0.0),
                                reps = last?.reps ?: ex.targetRepMin,
                                rir = last?.rir ?: ex.targetRir
                            )
                            val updatedExs = active.exercises.toMutableList()
                            updatedExs[exIdx] = ex.copy(sets = ex.sets + newSet)
                            onUpdateActiveSession(active.copy(exercises = updatedExs))
                        }
                    }

                    // Set Rows Header
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("SET", style = GymMono.XSmall, color = GymColors.OnSurfaceVariant, modifier = Modifier.width(34.dp))
                        Text("KG", style = GymMono.XSmall, color = GymColors.OnSurfaceVariant, modifier = Modifier.weight(1f))
                        Text(
                            if (ex.isUnilateral) "L / R" else "REPS",
                            style = GymMono.XSmall,
                            color = GymColors.OnSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        Text("RIR", style = GymMono.XSmall, color = GymColors.OnSurfaceVariant, modifier = Modifier.width(42.dp))
                        Text("AI", style = GymMono.XSmall, color = GymColors.OnSurfaceVariant, modifier = Modifier.width(36.dp))
                        Spacer(Modifier.width(36.dp))
                    }

                    // Set Rows
                    ex.sets.forEachIndexed { sIdx, set ->
                        val prevGhost = if (!set.setType.isWarmup) {
                            val wIdx = ex.workingSets().indexOfFirst { it.id == set.id }
                            prevSets.getOrNull(wIdx)
                        } else null

                        fun mutateSet(transform: (WorkoutSet) -> WorkoutSet) {
                            val updatedSets = ex.sets.toMutableList()
                            val next = transform(updatedSets[sIdx])
                            updatedSets[sIdx] = next
                            // Auto-reramp warmups when first working weight changes
                            val finalSets = if (!next.setType.isWarmup && next.weightKg != set.weightKg && next.weightKg > 0) {
                                WarmupRampEngine.rerampWarmups(updatedSets, next.weightKg, def.equipment, place)
                            } else updatedSets
                            val updatedExs = active.exercises.toMutableList()
                            updatedExs[exIdx] = ex.copy(sets = finalSets)
                            onUpdateActiveSession(active.copy(exercises = updatedExs))
                        }

                        ActiveSetRow(
                            set = set,
                            isUnilateral = ex.isUnilateral,
                            ghostText = prevGhost?.let { "${fmtWeight(it.weightKg)}×${it.effectiveReps(ex.isUnilateral)}" },
                            hasPosePreset = def.posePresetKey != null,
                            onCycleType = {
                                val nextType = when (set.setType) {
                                    SetType.WORKING -> SetType.TOP
                                    SetType.TOP -> SetType.BACKOFF
                                    SetType.BACKOFF -> SetType.DROP
                                    SetType.DROP -> SetType.FAILURE
                                    SetType.FAILURE -> SetType.WARMUP
                                    SetType.WARMUP -> SetType.WORKING
                                    SetType.REST_PAUSE -> SetType.WORKING
                                }
                                mutateSet { it.copy(setType = nextType) }
                            },
                            onWeightChange = { w -> mutateSet { it.copy(weightKg = w) } },
                            onRepsChange = { r -> mutateSet { it.copy(reps = r) } },
                            onUnilateralChange = { l, r -> mutateSet { it.copy(leftReps = l, rightReps = r, reps = minOf(l, r)) } },
                            onCycleRir = {
                                val nextRir = when (set.rir) {
                                    null -> 2.0
                                    2.0 -> 1.0
                                    1.0 -> 0.0
                                    0.0 -> 4.0
                                    4.0 -> 3.0
                                    else -> 2.0
                                }
                                mutateSet { it.copy(rir = nextRir, rpe = 10.0 - nextRir) }
                            },
                            onTapFormCheck = {
                                val linkedRec = set.linkedForm?.recordId
                                if (linkedRec != null) {
                                    onOpenLinkedAnalysis(linkedRec)
                                } else if (def.posePresetKey != null) {
                                    onLaunchFormCheck(ex.id, sIdx, def.posePresetKey, false)
                                }
                            },
                            onLongPressLiveFormCheck = {
                                if (def.posePresetKey != null) {
                                    onLaunchFormCheck(ex.id, sIdx, def.posePresetKey, true)
                                }
                            },
                            onToggleComplete = {
                                val becomingDone = !set.completed
                                mutateSet { cur ->
                                    val updated = cur.copy(
                                        completed = becomingDone,
                                        completedAtMs = if (becomingDone) System.currentTimeMillis() else null
                                    )
                                    val prs = if (becomingDone) {
                                        PrDetector.detectPrs(
                                            ex.exerciseId, updated, ex.isUnilateral, ex.isPairedDumbbell,
                                            state.history, ex.sets
                                        )
                                    } else emptyList()
                                    updated.copy(prBadges = prs)
                                }
                                if (becomingDone && !set.setType.isWarmup) {
                                    onUpdateRestTimer(
                                        ActiveRestTimer(
                                            endsAtEpochMs = System.currentTimeMillis() + ex.restSeconds * 1000L,
                                            totalSeconds = ex.restSeconds,
                                            exerciseName = def.name
                                        )
                                    )
                                }
                            }
                        )
                    }
                }
            }

            // Bottom Actions: Add Exercise & Discard
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    GymSecondaryButton(
                        text = "Add Exercise",
                        icon = GymIcons.Add,
                        onClick = { showExercisePicker = true },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        GymPillChip(
                            label = if (active.isDeload) "Deload Mode ON (60%)" else "Deload Mode OFF",
                            selected = active.isDeload,
                            onClick = {
                                onUpdateActiveSession(
                                    active.copy(isDeload = !active.isDeload, noProg = !active.isDeload)
                                )
                            }
                        )
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = onDiscardWorkout) {
                            Text("Discard", color = GymColors.Error)
                        }
                    }
                }
            }
        }
    }

    // === Add Exercise Modal ===
    if (showExercisePicker) {
        ExercisePickerDialog(
            catalog = catalog,
            place = place,
            title = "Add Exercise",
            onDismiss = { showExercisePicker = false },
            onSelect = { def ->
                val newEx = WorkoutExercise(
                    id = "wex_${System.currentTimeMillis()}",
                    exerciseId = def.id,
                    orderIndex = active.exercises.size,
                    isUnilateral = def.isUnilateral,
                    isPairedDumbbell = def.isPairedDumbbell,
                    targetSets = 3,
                    targetRepMin = if (def.isCompound) 6 else 10,
                    targetRepMax = if (def.isCompound) 10 else 15,
                    restSeconds = if (def.isCompound) 120 else 75,
                    sets = (0 until 3).map { k ->
                        WorkoutSet(
                            id = "ws_${System.currentTimeMillis()}_$k",
                            setIndex = k,
                            reps = if (def.isCompound) 8 else 12
                        )
                    }
                )
                onUpdateActiveSession(active.copy(exercises = active.exercises + newEx))
                showExercisePicker = false
            }
        )
    }

    // === Slot-Safe Swap Modal ===
    swapTargetIdx?.let { targetIdx ->
        val origEx = active.exercises.getOrNull(targetIdx)
        if (origEx != null) {
            ExercisePickerDialog(
                catalog = catalog,
                place = place,
                title = "Swap Exercise (keeps slot)",
                onDismiss = { swapTargetIdx = null },
                onSelect = { newDef ->
                    val updated = active.exercises.toMutableList()
                    updated[targetIdx] = origEx.copy(
                        exerciseId = newDef.id,
                        swappedFromExerciseId = origEx.swappedFromExerciseId ?: origEx.exerciseId,
                        isUnilateral = newDef.isUnilateral,
                        isPairedDumbbell = newDef.isPairedDumbbell
                    )
                    onUpdateActiveSession(active.copy(exercises = updated))
                    swapTargetIdx = null
                }
            )
        }
    }

    // === Quarter-Unit DP Plate Calculator Dialog ===
    plateTargetWeight?.let { initW ->
        PlateCalculatorDialog(
            initialWeightKg = initW,
            place = place,
            onDismiss = { plateTargetWeight = null }
        )
    }

    // === Live Mid-Workout Adapt Sheet ===
    if (showAdaptSheet) {
        MidWorkoutAdaptDialog(
            session = active,
            place = place,
            catalog = catalog,
            deepseekKey = deepseekKey,
            llmConfig = state.llmConfig,
            onDismiss = { showAdaptSheet = false },
            onApply = { proposal, accepted ->
                val adapted = MidWorkoutAdaptEngine.applyAdapt(active, proposal, accepted, place, catalog)
                onUpdateActiveSession(adapted)
                showAdaptSheet = false
            }
        )
    }

    if (showFinishConfirm) {
        AlertDialog(
            onDismissRequest = { showFinishConfirm = false },
            containerColor = GymColors.SurfaceContainer,
            title = { Text("Finish Workout?", color = GymColors.OnSurface) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Save ${active.totalCompletedWorkingSets()} completed working sets (${fmtWeight(active.totalVolumeKg())} kg) to your log?",
                        color = GymColors.OnSurfaceVariant
                    )
                    Text("Sleep (1–5)", style = MaterialTheme.typography.labelSmall, color = GymColors.OnSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (1..5).forEach { n ->
                            GymPillChip("$n", selected = finishSleep == n, onClick = { finishSleep = n })
                        }
                    }
                    Text("Energy (1–5)", style = MaterialTheme.typography.labelSmall, color = GymColors.OnSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (1..5).forEach { n ->
                            GymPillChip("$n", selected = finishEnergy == n, onClick = { finishEnergy = n })
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showFinishConfirm = false
                        onFinishWorkout(finishSleep, finishEnergy)
                        finishSleep = null
                        finishEnergy = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = GymColors.Primary, contentColor = GymColors.OnPrimary)
                ) { Text("Save & Debrief") }
            },
            dismissButton = {
                TextButton(onClick = { showFinishConfirm = false }) { Text("Keep Training", color = GymColors.OnSurfaceVariant) }
            }
        )
    }

    if (showRoutineEditor) {
        RoutineEditorDialog(
            existing = editingRoutine,
            catalog = catalog,
            onDismiss = { showRoutineEditor = false },
            onSave = { r ->
                onSaveRoutine(r)
                showRoutineEditor = false
            },
            onDelete = editingRoutine?.let { existing ->
                {
                    onDeleteRoutine(existing.id)
                    showRoutineEditor = false
                }
            }
        )
    }

    if (showPlaceEditor) {
        GymPlaceEditorDialog(
            onDismiss = { showPlaceEditor = false },
            onSave = { p ->
                onSavePlace(p)
                showPlaceEditor = false
            }
        )
    }

    detailExerciseDef?.let { def ->
        val bestE1rm = remember(state.history, def.id) {
            state.history.flatMap { s ->
                s.exercises.filter { it.exerciseId == def.id }.flatMap { ex ->
                    ex.completedWorkingSets().mapNotNull {
                        RpeE1rm.estimate1Rm(it.weightKg, it.reps, it.rpe, it.rir, ex.isUnilateral, it.leftReps, it.rightReps)
                    }
                }
            }.maxOrNull()
        }
        val latestForm = remember(state.history, def.id) {
            state.history.sortedByDescending { it.startedAtMs }
                .flatMap { it.exercises }
                .filter { it.exerciseId == def.id }
                .flatMap { it.sets }
                .mapNotNull { it.linkedForm?.setScore }
                .firstOrNull()
        }
        ExerciseDetailDialog(
            def = def,
            mediaConfig = state.mediaConfig,
            stickyNote = state.exerciseNotes[def.id].orEmpty(),
            bestE1rm = bestE1rm,
            latestFormScore = latestForm,
            onSaveStickyNote = { note -> onSaveStickyNote(def.id, note) },
            onStartFormCheck = detailWorkoutExId?.let { wId ->
                def.posePresetKey?.let { preset ->
                    { live ->
                        detailExerciseDef = null
                        onLaunchFormCheck(wId, 0, preset, live)
                    }
                }
            },
            onDismiss = { detailExerciseDef = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoutineEditorDialog(
    existing: RoutineTemplate?,
    catalog: List<ExerciseDef>,
    onDismiss: () -> Unit,
    onSave: (RoutineTemplate) -> Unit,
    onDelete: (() -> Unit)?
) {
    val catMap = remember(catalog) { catalog.associateBy { it.id } }
    var name by remember { mutableStateOf(existing?.name ?: "Custom Routine") }
    var splitTag by remember { mutableStateOf(existing?.splitTag ?: "Custom") }
    val slots = remember { mutableStateListOf<RoutineExerciseSlot>().apply { addAll(existing?.slots ?: emptyList()) } }
    var pickOpen by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        GymCard(
            containerColor = GymColors.SurfaceContainer,
            modifier = Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.84f)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(if (existing == null) "New Routine" else "Edit Routine", style = MaterialTheme.typography.titleLarge, color = GymColors.OnSurface)
                GymIconCircleButton(GymIcons.Close, "Close", onDismiss, size = 32.dp)
            }
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Routine Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = splitTag, onValueChange = { splitTag = it }, label = { Text("Split Tag (e.g. PPL, Upper)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(slots) { idx, slot ->
                    val def = catMap[slot.exerciseId]
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(GymColors.SurfaceContainerLow)
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(def?.name ?: slot.exerciseId, style = MaterialTheme.typography.labelLarge, color = GymColors.OnSurface, modifier = Modifier.weight(1f))
                            Text("Remove", style = GymMono.XSmall, color = GymColors.Error, modifier = Modifier.clickable { slots.removeAt(idx) })
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            TimerPill("${slot.targetSets} sets") {
                                val next = if (slot.targetSets >= 6) 2 else slot.targetSets + 1
                                slots[idx] = slot.copy(targetSets = next)
                            }
                            TimerPill("${slot.targetRepMin}-${slot.targetRepMax} reps") {
                                val next = when (slot.targetRepMax) {
                                    6 -> 5 to 8; 8 -> 8 to 12; 12 -> 12 to 15; else -> 4 to 6
                                }
                                slots[idx] = slot.copy(targetRepMin = next.first, targetRepMax = next.second)
                            }
                            TimerPill(slot.progressionPolicy.label) {
                                val all = ProgressionPolicy.entries
                                val next = all[(all.indexOf(slot.progressionPolicy) + 1) % all.size]
                                slots[idx] = slot.copy(progressionPolicy = next)
                            }
                            TimerPill(slot.supersetGroupId?.let { "SS $it" } ?: "No SS") {
                                val next = when (slot.supersetGroupId) { null -> "A"; "A" -> "B"; else -> null }
                                slots[idx] = slot.copy(supersetGroupId = next)
                            }
                        }
                    }
                }
            }
            GymSecondaryButton(text = "+ Add Exercise to Routine", icon = GymIcons.Add, onClick = { pickOpen = true }, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text("Delete", color = GymColors.Error) }
                }
                GymPrimaryButton(
                    text = "Save Routine",
                    enabled = name.isNotBlank() && slots.isNotEmpty(),
                    onClick = {
                        onSave(
                            RoutineTemplate(
                                id = existing?.id ?: "rt_${System.currentTimeMillis()}",
                                name = name.trim(),
                                splitTag = splitTag.trim().ifBlank { "Custom" },
                                slots = slots.toList()
                            )
                        )
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (pickOpen) {
        ExercisePickerDialog(
            catalog = catalog,
            place = GymPlace.COMMERCIAL_DEFAULT,
            title = "Add to Routine",
            onDismiss = { pickOpen = false },
            onSelect = { def ->
                slots.add(RoutineExerciseSlot(def.id, targetSets = 3, targetRepMin = if (def.isCompound) 6 else 10, targetRepMax = if (def.isCompound) 10 else 15))
                pickOpen = false
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GymPlaceEditorDialog(
    onDismiss: () -> Unit,
    onSave: (GymPlace) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var barText by remember { mutableStateOf("20") }
    var selectedEq by remember { mutableStateOf(setOf(EquipmentKind.BARBELL, EquipmentKind.DUMBBELL, EquipmentKind.BODYWEIGHT)) }

    Dialog(onDismissRequest = onDismiss) {
        GymCard(containerColor = GymColors.SurfaceContainer) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Add Training Location", style = MaterialTheme.typography.titleLarge, color = GymColors.OnSurface)
                GymIconCircleButton(GymIcons.Close, "Close", onDismiss, size = 32.dp)
            }
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Gym Name (e.g. Hotel Gym)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = barText, onValueChange = { barText = it.filter { ch -> ch.isDigit() || ch == '.' } }, label = { Text("Barbell Weight (kg)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("Available Equipment", style = MaterialTheme.typography.labelLarge, color = GymColors.OnSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                EquipmentKind.entries.forEach { eq ->
                    val on = eq in selectedEq
                    GymPillChip(eq.label, selected = on, onClick = {
                        selectedEq = if (on && selectedEq.size > 1) selectedEq - eq else selectedEq + eq
                    })
                }
            }
            GymPrimaryButton(
                text = "Save Location",
                enabled = name.isNotBlank(),
                onClick = {
                    val safeId = "gym_${name.lowercase().replace(Regex("[^a-z0-9]"), "_")}_${System.currentTimeMillis() % 1000}"
                    onSave(
                        GymPlace(
                            id = safeId,
                            name = name.trim(),
                            barWeightKg = barText.toDoubleOrNull()?.coerceIn(5.0, 30.0) ?: 20.0,
                            equipment = selectedEq
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun TimerPill(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(GymColors.SurfaceContainer)
            .border(1.dp, GymColors.OutlineVariant, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(label, style = GymMono.XSmall, color = GymColors.OnSurface)
    }
}

@Composable
private fun SmallActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(GymColors.SurfaceContainerHigh)
            .border(1.dp, GymColors.OutlineVariant, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, contentDescription = null, tint = GymColors.Primary, modifier = Modifier.size(13.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = GymColors.OnSurface)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveSetRow(
    set: WorkoutSet,
    isUnilateral: Boolean,
    ghostText: String?,
    hasPosePreset: Boolean,
    onCycleType: () -> Unit,
    onWeightChange: (Double) -> Unit,
    onRepsChange: (Int) -> Unit,
    onUnilateralChange: (Int, Int) -> Unit,
    onCycleRir: () -> Unit,
    onTapFormCheck: () -> Unit,
    onLongPressLiveFormCheck: () -> Unit,
    onToggleComplete: () -> Unit
) {
    var weightText by remember(set.id, set.weightKg) {
        mutableStateOf(if (set.weightKg == 0.0) "" else fmtWeight(set.weightKg))
    }
    var repsText by remember(set.id, set.reps) {
        mutableStateOf(if (set.reps == 0) "" else set.reps.toString())
    }
    var leftText by remember(set.id, set.leftReps) {
        mutableStateOf((set.leftReps ?: set.reps).takeIf { it > 0 }?.toString() ?: "")
    }
    var rightText by remember(set.id, set.rightReps) {
        mutableStateOf((set.rightReps ?: set.reps).takeIf { it > 0 }?.toString() ?: "")
    }

    val rowBg = if (set.completed) GymColors.SuccessContainer.copy(alpha = 0.35f) else Color.Transparent

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(rowBg)
            .padding(vertical = 3.dp, horizontal = 2.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Set Type Badge
            Box(
                modifier = Modifier
                    .width(34.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (set.setType.isWarmup) GymColors.WarningContainer else GymColors.SurfaceContainerHigh)
                    .clickable(onClick = onCycleType),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = set.setType.badge,
                    style = GymMono.Small.copy(fontWeight = FontWeight.Bold),
                    color = if (set.setType.isWarmup) GymColors.Warning else GymColors.OnSurface
                )
            }

            // Weight Input
            CompactNumField(
                value = weightText,
                placeholder = ghostText?.substringBefore('×') ?: "0",
                modifier = Modifier.weight(1f),
                decimal = true
            ) { txt ->
                weightText = txt
                txt.toDoubleOrNull()?.let { onWeightChange(it) }
            }

            // Reps Input (or split L/R for unilateral)
            if (isUnilateral) {
                Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    CompactNumField(
                        value = leftText,
                        placeholder = "L",
                        modifier = Modifier.weight(1f),
                        decimal = false
                    ) { txt ->
                        leftText = txt
                        onUnilateralChange(txt.toIntOrNull() ?: 0, rightText.toIntOrNull() ?: 0)
                    }
                    CompactNumField(
                        value = rightText,
                        placeholder = "R",
                        modifier = Modifier.weight(1f),
                        decimal = false
                    ) { txt ->
                        rightText = txt
                        onUnilateralChange(leftText.toIntOrNull() ?: 0, txt.toIntOrNull() ?: 0)
                    }
                }
            } else {
                CompactNumField(
                    value = repsText,
                    placeholder = ghostText?.substringAfter('×') ?: "0",
                    modifier = Modifier.weight(1f),
                    decimal = false
                ) { txt ->
                    repsText = txt
                    txt.toIntOrNull()?.let { onRepsChange(it) }
                }
            }

            // RIR Pill
            Box(
                modifier = Modifier
                    .width(42.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(GymColors.SurfaceContainerHigh)
                    .clickable(onClick = onCycleRir),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = set.rir?.let { if (it == 0.0) "0" else it.toInt().toString() } ?: "-",
                    style = GymMono.Small,
                    color = if ((set.rir ?: 5.0) <= 1.0) GymColors.Warning else GymColors.OnSurface
                )
            }

            // 1-Tap AI Form Check (shows score badge if analyzed)
            val fScore = set.linkedForm?.setScore
            Box(
                modifier = Modifier
                    .width(36.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        when {
                            fScore != null -> GymColors.PrimaryContainer
                            hasPosePreset -> GymColors.SurfaceContainerHigh
                            else -> GymColors.SurfaceContainerLow
                        }
                    )
                    .border(
                        1.dp,
                        if (fScore != null) scoreAccentColor(fScore) else Color.Transparent,
                        RoundedCornerShape(8.dp)
                    )
                    .clickable(enabled = hasPosePreset || fScore != null, onClick = onTapFormCheck),
                contentAlignment = Alignment.Center
            ) {
                if (fScore != null) {
                    Text("$fScore", style = GymMono.XSmall.copy(fontWeight = FontWeight.Bold), color = scoreAccentColor(fScore))
                } else {
                    Icon(
                        imageVector = GymIcons.Videocam,
                        contentDescription = "Check form on set",
                        tint = if (hasPosePreset) GymColors.Primary else GymColors.OnSurfaceVariant.copy(alpha = 0.25f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Complete Checkbox
            Box(
                modifier = Modifier
                    .width(36.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (set.completed) GymColors.Success else GymColors.SurfaceContainerHigh)
                    .clickable(onClick = onToggleComplete),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = GymIcons.Check,
                    contentDescription = "Complete set",
                    tint = if (set.completed) GymColors.OnSuccess else GymColors.OnSurfaceVariant,
                    modifier = Modifier.size(17.dp)
                )
            }
        }

        // PR Badges + Linked Form VBT Note
        val linked = set.linkedForm
        if (set.prBadges.isNotEmpty() || linked != null || hasPosePreset) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.padding(start = 40.dp)
            ) {
                set.prBadges.forEach { pr ->
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(GymColors.PrimaryContainer)
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    ) {
                        Text(pr.label, style = GymMono.XSmall.copy(fontSize = 9.sp), color = GymColors.Primary)
                    }
                }
                if (linked != null) {
                    val vTxt = linked.velocityLossPct?.let { "Vel -${it.roundToInt()}%" } ?: ""
                    val rTxt = linked.estimatedRir?.let { "≈${it.toInt()} RIR" } ?: ""
                    val meta = listOf(vTxt, rTxt).filter { it.isNotBlank() }.joinToString(" • ")
                    if (meta.isNotBlank()) {
                        Text(meta, style = GymMono.XSmall.copy(fontSize = 9.5.sp), color = GymColors.Primary)
                    }
                } else if (hasPosePreset && !set.completed) {
                    Text(
                        text = "Live cam",
                        style = GymMono.XSmall.copy(fontSize = 9.5.sp),
                        color = GymColors.OnSurfaceVariant,
                        modifier = Modifier.clickable(onClick = onLongPressLiveFormCheck)
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactNumField(
    value: String,
    placeholder: String,
    modifier: Modifier = Modifier,
    decimal: Boolean,
    onValueChange: (String) -> Unit
) {
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(GymColors.SurfaceContainerHighest)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.foundation.text.BasicTextField(
            value = value,
            onValueChange = { raw ->
                val filtered = if (decimal) raw.filter { it.isDigit() || it == '.' } else raw.filter { it.isDigit() }
                if (filtered.length <= 6) onValueChange(filtered)
            },
            singleLine = true,
            textStyle = GymMono.Small.copy(color = GymColors.OnSurface),
            keyboardOptions = KeyboardOptions(
                keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number
            ),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(GymColors.Primary),
            decorationBox = { inner ->
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (value.isEmpty()) {
                        Text(placeholder, style = GymMono.Small, color = GymColors.OnSurfaceVariant.copy(alpha = 0.5f))
                    }
                    inner()
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlateCalculatorDialog(
    initialWeightKg: Double,
    place: GymPlace,
    onDismiss: () -> Unit
) {
    var targetText by remember { mutableStateOf(fmtWeight(initialWeightKg)) }
    val targetKg = targetText.toDoubleOrNull() ?: initialWeightKg
    val sol = remember(targetKg, place) {
        PlateSolver.solve(targetKg, place.barWeightKg, place.plateInventory)
    }

    Dialog(onDismissRequest = onDismiss) {
        GymCard(containerColor = GymColors.SurfaceContainer) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Plate Calculator", style = MaterialTheme.typography.titleLarge, color = GymColors.OnSurface)
                GymIconCircleButton(icon = GymIcons.Close, contentDescription = "Close", onClick = onDismiss, size = 32.dp)
            }
            Text(
                text = "${place.name} • ${fmtWeight(place.barWeightKg)} kg bar • Quarter-unit exact solver",
                style = GymMono.XSmall,
                color = GymColors.OnSurfaceVariant
            )
            OutlinedTextField(
                value = targetText,
                onValueChange = { targetText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                label = { Text("Target Total Weight (kg)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(-5.0, -2.5, 2.5, 5.0).forEach { d ->
                    TimerPill(if (d > 0) "+${fmtWeight(d)}" else fmtWeight(d)) {
                        targetText = fmtWeight(PlateSolver.addStep(targetKg, d, 2.5))
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)
            Text(
                text = if (sol.platesPerSide.isEmpty()) "Bare bar (${fmtWeight(sol.barWeightKg)} kg)"
                else "Each side (${fmtWeight(sol.platesPerSide.sum())} kg/side):",
                style = MaterialTheme.typography.labelLarge,
                color = GymColors.OnSurface
            )
            if (sol.platesPerSide.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    sol.platesPerSide.forEach { p ->
                        val color = when {
                            p >= 25.0 -> GymColors.Error
                            p >= 20.0 -> Color(0xFF3B82F6)
                            p >= 15.0 -> GymColors.Warning
                            p >= 10.0 -> GymColors.Success
                            else -> GymColors.Primary
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(color.copy(alpha = 0.22f))
                                .border(1.dp, color, RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text("${fmtWeight(p)} kg", style = GymMono.Small.copy(fontWeight = FontWeight.Bold), color = color)
                        }
                    }
                }
            }
            Text(
                text = "Achieved: ${fmtWeight(sol.achievedTotalKg)} kg" +
                    (if (!sol.exact) " (diff ${fmtWeight(sol.remainderKg)} kg)" else " (exact)") +
                    (if (sol.usedDp) " • DP optimal" else ""),
                style = GymMono.XSmall,
                color = if (sol.exact) GymColors.Success else GymColors.Warning
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExercisePickerDialog(
    catalog: List<ExerciseDef>,
    place: GymPlace,
    title: String,
    onDismiss: () -> Unit,
    onSelect: (ExerciseDef) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var onlyAvailable by remember { mutableStateOf(false) }

    val filtered = remember(query, onlyAvailable, catalog, place) {
        val base = if (onlyAvailable) catalog.filter { it.equipment in place.equipment } else catalog
        if (query.isBlank()) base
        else {
            val qToks = ExerciseFuzzyMatcher.normalizeTokens(query)
            base.filter { def ->
                def.name.contains(query, ignoreCase = true) ||
                    def.primaryMuscle.label.contains(query, ignoreCase = true) ||
                    def.aliases.any { it.contains(query, ignoreCase = true) } ||
                    qToks.isNotEmpty() && qToks.all { qt ->
                        ExerciseFuzzyMatcher.normalizeTokens(def.name + " " + def.aliases.joinToString(" ")).contains(qt)
                    }
            }
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        GymCard(
            containerColor = GymColors.SurfaceContainer,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.82f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = GymColors.OnSurface)
                GymIconCircleButton(icon = GymIcons.Close, contentDescription = "Close", onClick = onDismiss, size = 32.dp)
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search (e.g. ohp, rdl, squat, curl)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            GymPillChip(
                label = "Only ${place.name} equipment",
                selected = onlyAvailable,
                onClick = { onlyAvailable = !onlyAvailable }
            )
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(filtered, key = { _, d -> d.id }) { _, def ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(GymColors.SurfaceContainerLow)
                            .clickable { onSelect(def) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(def.name, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = GymColors.OnSurface)
                            Text("${def.primaryMuscle.label} • ${def.equipment.label}", style = GymMono.XSmall, color = GymColors.OnSurfaceVariant)
                        }
                        if (def.posePresetKey != null) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(GymColors.PrimaryContainer)
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text("AI", style = GymMono.XSmall, color = GymColors.Primary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MidWorkoutAdaptDialog(
    session: WorkoutSession,
    place: GymPlace,
    catalog: List<ExerciseDef>,
    deepseekKey: String,
    llmConfig: LlmProviderConfig = LlmProviderConfig.DEEPSEEK,
    onDismiss: () -> Unit,
    onApply: (AdaptProposal, Set<String>) -> Unit
) {
    val scope = rememberCoroutineScope()
    var reason by remember { mutableStateOf(AdaptReason.FORM_DROP) }
    var note by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var proposal by remember { mutableStateOf<AdaptProposal?>(null) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        GymCard(
            containerColor = GymColors.SurfaceContainer,
            modifier = Modifier.fillMaxWidth(0.94f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(GymIcons.AiSparkle, contentDescription = null, tint = GymColors.Primary, modifier = Modifier.size(18.dp))
                    Text("Mid-Workout Adapt", style = MaterialTheme.typography.titleLarge, color = GymColors.OnSurface)
                }
                GymIconCircleButton(icon = GymIcons.Close, contentDescription = "Close", onClick = onDismiss, size = 32.dp)
            }
            Text(
                text = "Safely adjusts only unfinished sets — completed sets and your saved routine are never modified.",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AdaptReason.entries.forEach { r ->
                    GymPillChip(label = r.label, selected = reason == r, onClick = { reason = r })
                }
            }
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Optional context (e.g., shoulder feels tight)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            GymPrimaryButton(
                text = if (loading) "Computing Safe Plan..." else if (deepseekKey.isNotBlank()) "Generate AI Adapt" else "Instant Offline Adapt",
                icon = GymIcons.AiSparkle,
                enabled = !loading,
                onClick = {
                    loading = true
                    scope.launch {
                        try {
                            val res = MidWorkoutAdaptEngine.askAdapt(
                                apiKey = deepseekKey,
                                session = session,
                                place = place,
                                catalog = catalog,
                                reason = reason,
                                note = note,
                                model = llmConfig.model,
                                baseUrl = llmConfig.baseUrl
                            )
                            val checked = MidWorkoutAdaptEngine.markAdaptStale(res, session)
                            proposal = checked
                            selected = checked.changes.filter { !it.stale }.map { it.id }.toSet()
                        } finally {
                            loading = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            proposal?.let { p ->
                StatusBanner(
                    text = p.summary,
                    title = if (p.usedOfflineEngine) "Offline Coach" else "Verified AI Adapt",
                    tone = BannerTone.NEUTRAL
                )
                p.changes.forEach { ch ->
                    val isChecked = ch.id in selected && !ch.stale
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (ch.stale) GymColors.WarningContainer else GymColors.SurfaceContainerLow)
                            .clickable(enabled = !ch.stale) {
                                selected = if (ch.id in selected) selected - ch.id else selected + ch.id
                            }
                            .padding(10.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Checkbox(
                            checked = isChecked,
                            onCheckedChange = {
                                if (!ch.stale) selected = if (it) selected + ch.id else selected - ch.id
                            },
                            enabled = !ch.stale
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            val label = buildString {
                                append(ch.type.uppercase())
                                ch.exName?.let { append(" • $it") }
                                ch.weightPct?.let { append(" (${if (it > 0) "+" else ""}$it%)") }
                                ch.sets?.let { append(" → $it sets") }
                                ch.restSec?.let { append(" → ${it}s rest") }
                                ch.toExName?.let { append(" → $it") }
                                ch.place?.let { append(" → move $it") }
                            }
                            Text(label, style = MaterialTheme.typography.labelMedium, color = GymColors.OnSurface)
                            Text(
                                text = if (ch.stale) "Stale: you logged another set while waiting." else ch.why,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (ch.stale) GymColors.Warning else GymColors.OnSurfaceVariant
                            )
                        }
                    }
                }
                if (p.changes.isNotEmpty()) {
                    GymPrimaryButton(
                        text = "Apply ${selected.size} Change${if (selected.size == 1) "" else "s"}",
                        enabled = selected.isNotEmpty(),
                        onClick = { onApply(p, selected) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

internal fun fmtWeight(v: Double): String =
    if (abs(v - v.roundToInt()) < 0.05) v.roundToInt().toString()
    else String.format(Locale.US, "%.1f", v)
