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
import com.evertrail.gymcoach.core.modules.AppModule
import com.evertrail.gymcoach.core.modules.ModuleConfig
import com.evertrail.gymcoach.core.units.UnitConverter
import com.evertrail.gymcoach.core.units.WeightUnit
import com.evertrail.gymcoach.domain.workout.EquipmentLoadSnapper
import com.evertrail.gymcoach.domain.workout.ForgottenWorkoutGuard
import com.evertrail.gymcoach.domain.workout.RoutineTemplateDiffEngine
import com.evertrail.gymcoach.domain.workout.SupersetFlowEngine
import com.evertrail.gymcoach.domain.workout.TypoWarning
import com.evertrail.gymcoach.domain.workout.WeightTypoGuard
import com.evertrail.gymcoach.llm.AdaptProposal
import com.evertrail.gymcoach.llm.AdaptReason
import com.evertrail.gymcoach.llm.MidWorkoutAdaptEngine
import com.evertrail.gymcoach.platform.device.KeepScreenOnEffect
import com.evertrail.gymcoach.tracker.*
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.screens.train.FocusWorkoutView
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun TrainScreen(
    state: TrackerState,
    deepseekKey: String,
    modules: ModuleConfig = ModuleConfig(),
    weightUnit: WeightUnit = WeightUnit.KG,
    onOpenGymPlaces: () -> Unit = {},
    onTogglePause: () -> Unit = {},
    onSelectPlace: (String) -> Unit,
    onSavePlace: (GymPlace) -> Unit = {},
    onSaveRoutine: (RoutineTemplate) -> Unit = {},
    onDeleteRoutine: (String) -> Unit = {},
    onSaveStickyNote: (exerciseId: String, note: String) -> Unit = { _, _ -> },
    onStartRoutine: (RoutineTemplate?, Boolean) -> Unit,
    onUpdateActiveSession: (WorkoutSession) -> Unit,
    onFinishWorkout: (sleepScore: Int?, energyScore: Int?, finishAtMsOverride: Long?, updatedRoutine: RoutineTemplate?) -> Unit,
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
    var plateTargetBarKg by remember { mutableStateOf<Double?>(null) }
    var showAdaptSheet by remember { mutableStateOf(false) }
    var showFinishConfirm by remember { mutableStateOf(false) }
    var finishOverrideMs by remember { mutableStateOf<Long?>(null) }
    var applyRoutineUpdate by remember { mutableStateOf(true) }
    var editingRoutine by remember { mutableStateOf<RoutineTemplate?>(null) }
    var showRoutineEditor by remember { mutableStateOf(false) }
    var showPlaceEditor by remember { mutableStateOf(false) }
    var detailExerciseDef by remember { mutableStateOf<ExerciseDef?>(null) }
    var detailWorkoutExId by remember { mutableStateOf<String?>(null) }
    var finishSleep by remember { mutableStateOf<Int?>(null) }
    var finishEnergy by remember { mutableStateOf<Int?>(null) }

    // M1 gym-floor state
    var focusMode by remember { mutableStateOf(false) }
    var focusedExIdx by remember { mutableIntStateOf(0) }
    var keepAwake by remember { mutableStateOf(true) }
    var touchLocked by remember { mutableStateOf(false) }
    var showStartCountdown by remember { mutableStateOf(false) }
    var pendingTypo by remember { mutableStateOf<Triple<Int, Int, TypoWarning>?>(null) }
    var forgottenDismissed by remember(active?.id) { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()

    KeepScreenOnEffect(enabled = active != null && keepAwake)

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
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "Manage Gyms",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = GymColors.OnSurfaceVariant,
                            modifier = Modifier.clickable(onClick = onOpenGymPlaces)
                        )
                        Text(
                            text = "+ Quick Add",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = GymColors.Primary,
                            modifier = Modifier.clickable { showPlaceEditor = true }
                        )
                    }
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
    val doneWorking = active.totalCompletedWorkingSets()
    val totalWorking = active.totalWorkingSetsPlanned().coerceAtLeast(1)
    val sessionProgress = (doneWorking.toFloat() / totalWorking).coerceIn(0f, 1f)
    val forgottenAlert = remember(active.id, active.pausedAtMs, nowMs / 60_000L, forgottenDismissed) {
        if (forgottenDismissed) null else ForgottenWorkoutGuard.check(active, nowMs)
    }

    fun completeSetWithSupersetAndPr(exIdx: Int, sIdx: Int, skipTypoCheck: Boolean = false) {
        val curEx = active.exercises.getOrNull(exIdx) ?: return
        val curSet = curEx.sets.getOrNull(sIdx) ?: return
        val becomingDone = !curSet.completed
        if (becomingDone && !curSet.setType.isWarmup && !skipTypoCheck) {
            val warn = WeightTypoGuard.check(curEx.exerciseId, curSet.weightKg, state.history)
            if (warn != null) {
                pendingTypo = Triple(exIdx, sIdx, warn)
                return
            }
        }
        val updatedSetBase = curSet.copy(
            completed = becomingDone,
            completedAtMs = if (becomingDone) System.currentTimeMillis() else null
        )
        val prs = if (becomingDone) {
            PrDetector.detectPrs(
                curEx.exerciseId, updatedSetBase, curEx.isUnilateral, curEx.isPairedDumbbell,
                state.history, curEx.sets
            )
        } else emptyList()
        val updatedSet = updatedSetBase.copy(prBadges = prs)
        val updatedSets = curEx.sets.toMutableList().apply { set(sIdx, updatedSet) }
        val updatedEx = curEx.copy(sets = updatedSets)
        val updatedExs = active.exercises.toMutableList().apply { set(exIdx, updatedEx) }
        onUpdateActiveSession(active.copy(exercises = updatedExs))

        if (becomingDone) {
            val flow = SupersetFlowEngine.onSetCompleted(updatedExs, exIdx, updatedSet)
            if (flow.shouldFireRest && flow.restSeconds > 0) {
                val targetName = catMap[updatedExs.getOrNull(flow.nextExerciseIndex)?.exerciseId]?.name
                    ?: catMap[curEx.exerciseId]?.name.orEmpty()
                onUpdateRestTimer(
                    ActiveRestTimer(
                        endsAtEpochMs = System.currentTimeMillis() + flow.restSeconds * 1000L,
                        totalSeconds = flow.restSeconds,
                        exerciseName = targetName
                    )
                )
            }
            if (flow.nextExerciseIndex != exIdx) {
                focusedExIdx = flow.nextExerciseIndex
                if (flow.groupLabel != null && !flow.roundCompleted) {
                    val partnerName = catMap[updatedExs[flow.nextExerciseIndex].exerciseId]?.name ?: "partner"
                    uiScope.launch {
                        snackbarHostState.showSnackbar("Superset ${flow.groupLabel}: Next up → $partnerName (no rest)")
                    }
                }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize().background(GymColors.Background)) {
    Column(modifier = Modifier.fillMaxSize()) {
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
                        text = active.name + if (active.isPaused) " (Paused)" else "",
                        style = MaterialTheme.typography.titleLarge,
                        color = GymColors.OnSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${elapsedMin}m • $doneWorking/$totalWorking sets • ${UnitConverter.formatWeight(active.totalVolumeKg(), weightUnit)}" +
                            if (active.isDeload) " • DELOAD" else "",
                        style = GymMono.XSmall,
                        color = if (active.isDeload) GymColors.Warning else GymColors.OnSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (modules.isOn(AppModule.AI_COACH)) {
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
                    }
                    Button(
                        onClick = { finishOverrideMs = null; applyRoutineUpdate = true; showFinishConfirm = true },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = GymColors.Primary, contentColor = GymColors.OnPrimary),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text("Finish", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                    }
                }
            }

            // Live Session Progress Bar + Gym-Floor Mode Pills
            LinearProgressIndicator(
                progress = { sessionProgress },
                modifier = Modifier.fillMaxWidth().height(3.dp),
                color = GymColors.Primary,
                trackColor = GymColors.SurfaceContainerHighest
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TimerPill(if (focusMode) "List View" else "Focus View") { focusMode = !focusMode }
                TimerPill(if (active.isPaused) "Resume" else "Pause") { onTogglePause() }
                TimerPill(if (keepAwake) "Awake ON" else "Awake OFF") { keepAwake = !keepAwake }
                TimerPill("Lock") { touchLocked = true }
                TimerPill("3-2-1") { showStartCountdown = true }
            }

            // Forgotten-Workout Overnight Guard Banner
            forgottenAlert?.let { alert ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(GymColors.WarningContainer)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(alert.reason, style = MaterialTheme.typography.labelSmall, color = GymColors.OnWarningContainer)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TimerPill("Trim & Finish") {
                            finishOverrideMs = alert.suggestedFinishAtMs
                            showFinishConfirm = true
                        }
                        TimerPill("Keep Going") { forgottenDismissed = true }
                        TimerPill("Discard") { onDiscardWorkout() }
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

        // Body: Focus / Card View OR Full List View
        if (focusMode) {
            FocusWorkoutView(
                session = active,
                catalogMap = catMap,
                place = place,
                modules = modules,
                globalUnit = weightUnit,
                focusedIndex = focusedExIdx,
                stickyNotes = state.exerciseNotes,
                onFocusedIndexChange = { focusedExIdx = it },
                onUpdateSet = { exIdx, sIdx, updatedSet ->
                    val ex = active.exercises.getOrNull(exIdx) ?: return@FocusWorkoutView
                    val sets = ex.sets.toMutableList().apply { set(sIdx, updatedSet) }
                    val exs = active.exercises.toMutableList().apply { set(exIdx, ex.copy(sets = sets)) }
                    onUpdateActiveSession(active.copy(exercises = exs))
                },
                onCompleteSet = { exIdx, sIdx -> completeSetWithSupersetAndPr(exIdx, sIdx) },
                onLaunchFormCheck = onLaunchFormCheck,
                onAddSet = { exIdx ->
                    val ex = active.exercises.getOrNull(exIdx) ?: return@FocusWorkoutView
                    val last = ex.sets.lastOrNull()
                    val newSet = WorkoutSet(
                        id = "set_${ex.id}_${System.currentTimeMillis()}",
                        setIndex = ex.sets.size,
                        weightKg = last?.weightKg ?: 0.0,
                        reps = last?.reps ?: ex.targetRepMin,
                        rir = last?.rir ?: ex.targetRir
                    )
                    val exs = active.exercises.toMutableList().apply { set(exIdx, ex.copy(sets = ex.sets + newSet)) }
                    onUpdateActiveSession(active.copy(exercises = exs))
                },
                modifier = Modifier.weight(1f)
            )
        } else {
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
                    val exUnit = ex.unitOverride?.let { WeightUnit.fromName(it) } ?: weightUnit
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (modules.isOn(AppModule.PLATES_WARMUPS)) {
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
                            if (def.equipment == EquipmentKind.BARBELL || def.equipment == EquipmentKind.EZ_BAR) {
                                SmallActionChip("Plates", GymIcons.Ruler) {
                                    val w = ex.openWorkingSets().firstOrNull { it.weightKg > 0 }?.weightKg
                                        ?: ex.sets.firstOrNull { it.weightKg > 0 }?.weightKg
                                        ?: EquipmentLoadSnapper.barWeightFor(def, place)
                                    plateTargetBarKg = EquipmentLoadSnapper.barWeightFor(def, place)
                                    plateTargetWeight = w
                                }
                            }
                        }
                        SmallActionChip(exUnit.label.uppercase(), GymIcons.CustomTune) {
                            val nextUnit = if (exUnit == WeightUnit.KG) WeightUnit.LB.name else WeightUnit.KG.name
                            val updatedExs = active.exercises.toMutableList()
                            updatedExs[exIdx] = ex.copy(unitOverride = nextUnit)
                            onUpdateActiveSession(active.copy(exercises = updatedExs))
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
                                rir = last?.rir ?: ex.targetRir,
                                durationSec = last?.durationSec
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
                        Text(
                            if (ex.logMode == LogMode.CARDIO) "MIN" else exUnit.label.uppercase(),
                            style = GymMono.XSmall,
                            color = GymColors.OnSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            when {
                                ex.logMode == LogMode.TIME -> "SEC"
                                ex.logMode == LogMode.CARDIO -> "KM / %"
                                ex.isUnilateral -> "L / R"
                                else -> "REPS"
                            },
                            style = GymMono.XSmall,
                            color = GymColors.OnSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        if (modules.isOn(AppModule.EFFORT)) {
                            Text("RIR", style = GymMono.XSmall, color = GymColors.OnSurfaceVariant, modifier = Modifier.width(42.dp))
                        }
                        Text("AI", style = GymMono.XSmall, color = GymColors.OnSurfaceVariant, modifier = Modifier.width(36.dp))
                        Spacer(Modifier.width(36.dp))
                    }

                    // Set Rows (with swipe-to-delete + Undo and swipe-to-copy)
                    ex.sets.forEachIndexed { sIdx, set ->
                        val prevGhost = if (!set.setType.isWarmup) {
                            val wIdx = ex.workingSets().indexOfFirst { it.id == set.id }
                            prevSets.getOrNull(wIdx)
                        } else null

                        fun mutateSet(transform: (WorkoutSet) -> WorkoutSet) {
                            val updatedSets = ex.sets.toMutableList()
                            val next = transform(updatedSets[sIdx])
                            updatedSets[sIdx] = next
                            val finalSets = if (!next.setType.isWarmup && next.weightKg != set.weightKg && next.weightKg > 0) {
                                WarmupRampEngine.rerampWarmups(updatedSets, next.weightKg, def.equipment, place)
                            } else updatedSets
                            val updatedExs = active.exercises.toMutableList()
                            updatedExs[exIdx] = ex.copy(sets = finalSets)
                            onUpdateActiveSession(active.copy(exercises = updatedExs))
                        }

                        val dismissState = rememberSwipeToDismissBoxState(
                            confirmValueChange = { value ->
                                when (value) {
                                    SwipeToDismissBoxValue.EndToStart -> {
                                        if (ex.sets.size > 1) {
                                            val removed = set
                                            val updatedSets = ex.sets.filterIndexed { idx, _ -> idx != sIdx }
                                                .mapIndexed { i, item -> item.copy(setIndex = i) }
                                            val updatedExs = active.exercises.toMutableList()
                                            updatedExs[exIdx] = ex.copy(sets = updatedSets)
                                            onUpdateActiveSession(active.copy(exercises = updatedExs))
                                            uiScope.launch {
                                                val res = snackbarHostState.showSnackbar(
                                                    message = "Set removed",
                                                    actionLabel = "Undo",
                                                    duration = SnackbarDuration.Short
                                                )
                                                if (res == SnackbarResult.ActionPerformed) {
                                                    val curList = updatedSets.toMutableList()
                                                    curList.add(sIdx.coerceAtMost(curList.size), removed)
                                                    val reindexed = curList.mapIndexed { i, item -> item.copy(setIndex = i) }
                                                    val restoredExs = active.exercises.toMutableList()
                                                    if (exIdx in restoredExs.indices) {
                                                        restoredExs[exIdx] = ex.copy(sets = reindexed)
                                                        onUpdateActiveSession(active.copy(exercises = restoredExs))
                                                    }
                                                }
                                            }
                                            true
                                        } else false
                                    }
                                    SwipeToDismissBoxValue.StartToEnd -> {
                                        val copy = set.copy(
                                            id = "set_${ex.id}_${System.currentTimeMillis()}",
                                            setIndex = sIdx + 1,
                                            completed = false,
                                            completedAtMs = null,
                                            linkedForm = null,
                                            prBadges = emptyList()
                                        )
                                        val updatedSets = ex.sets.toMutableList().apply { add(sIdx + 1, copy) }
                                            .mapIndexed { i, item -> item.copy(setIndex = i) }
                                        val updatedExs = active.exercises.toMutableList()
                                        updatedExs[exIdx] = ex.copy(sets = updatedSets)
                                        onUpdateActiveSession(active.copy(exercises = updatedExs))
                                        uiScope.launch { snackbarHostState.showSnackbar("Copied set below") }
                                        false
                                    }
                                    else -> false
                                }
                            }
                        )

                        SwipeToDismissBox(
                            state = dismissState,
                            backgroundContent = {
                                val isCopy = dismissState.targetValue == SwipeToDismissBoxValue.StartToEnd
                                val isDel = dismissState.targetValue == SwipeToDismissBoxValue.EndToStart
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            when {
                                                isCopy -> GymColors.PrimaryContainer
                                                isDel -> GymColors.ErrorContainer
                                                else -> Color.Transparent
                                            }
                                        )
                                        .padding(horizontal = 14.dp),
                                    horizontalArrangement = if (isCopy) Arrangement.Start else Arrangement.End,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (isCopy) Text("Copy Set", style = GymMono.XSmall, color = GymColors.Primary)
                                    if (isDel) Text("Delete", style = GymMono.XSmall, color = GymColors.Error)
                                }
                            },
                            content = {
                                ActiveSetRow(
                                    set = set,
                                    logMode = ex.logMode,
                                    displayUnit = exUnit,
                                    showEffort = modules.isOn(AppModule.EFFORT),
                                    isUnilateral = ex.isUnilateral,
                                    ghostText = prevGhost?.let { "${UnitConverter.formatWeight(it.weightKg, exUnit, false)}×${it.effectiveReps(ex.isUnilateral)}" },
                                    hasPosePreset = def.posePresetKey != null,
                                    onCycleType = {
                                        val nextType = when (set.setType) {
                                            SetType.WORKING -> SetType.TOP
                                            SetType.TOP -> SetType.BACKOFF
                                            SetType.BACKOFF -> SetType.DROP
                                            SetType.DROP -> SetType.FAILURE
                                            SetType.FAILURE -> SetType.CLUSTER
                                            SetType.CLUSTER -> SetType.REST_PAUSE
                                            SetType.REST_PAUSE -> SetType.WARMUP
                                            SetType.WARMUP -> SetType.WORKING
                                        }
                                        mutateSet { it.copy(setType = nextType) }
                                    },
                                    onWeightChange = { wKg -> mutateSet { it.copy(weightKg = wKg) } },
                                    onRepsChange = { r -> mutateSet { it.copy(reps = r) } },
                                    onDurationChange = { sec -> mutateSet { it.copy(durationSec = sec) } },
                                    onCardioChange = { km, inc -> mutateSet { it.copy(distanceKm = km, inclinePct = inc) } },
                                    onNoteChange = { noteTxt -> mutateSet { it.copy(note = noteTxt) } },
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
                                    onToggleComplete = { completeSetWithSupersetAndPr(exIdx, sIdx) }
                                )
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
        } // end else (List View)
    }

    SnackbarHost(
        hostState = snackbarHostState,
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp)
    )

    // Accidental Touch Lock Overlay
    if (touchLocked) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable(enabled = true) {},
            contentAlignment = Alignment.Center
        ) {
            GymCard(
                containerColor = GymColors.SurfaceContainer,
                borderColor = GymColors.Primary,
                modifier = Modifier.fillMaxWidth(0.75f)
            ) {
                Text("Screen Locked", style = MaterialTheme.typography.titleLarge, color = GymColors.OnSurface)
                Text("Prevents accidental taps while lifting or filming.", style = MaterialTheme.typography.bodySmall, color = GymColors.OnSurfaceVariant)
                GymPrimaryButton(text = "Unlock", onClick = { touchLocked = false }, modifier = Modifier.fillMaxWidth())
            }
        }
    }

    StartCountdownOverlay(
        visible = showStartCountdown,
        onFinished = { showStartCountdown = false },
        onCancel = { showStartCountdown = false }
    )
    } // end outer Box

    // Weight Typo Guard Dialog
    pendingTypo?.let { (exIdx, sIdx, warning) ->
        AlertDialog(
            onDismissRequest = { pendingTypo = null },
            containerColor = GymColors.SurfaceContainer,
            title = { Text("Check Weight", color = GymColors.OnSurface) },
            text = { Text(warning.message, color = GymColors.OnSurfaceVariant) },
            confirmButton = {
                if (warning.suggestedKg != null) {
                    Button(
                        onClick = {
                            val ex = active.exercises.getOrNull(exIdx)
                            val s = ex?.sets?.getOrNull(sIdx)
                            if (ex != null && s != null) {
                                val updatedSets = ex.sets.toMutableList().apply { set(sIdx, s.copy(weightKg = warning.suggestedKg)) }
                                val updatedExs = active.exercises.toMutableList().apply { set(exIdx, ex.copy(sets = updatedSets)) }
                                onUpdateActiveSession(active.copy(exercises = updatedExs))
                            }
                            pendingTypo = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = GymColors.Primary, contentColor = GymColors.OnPrimary)
                    ) { Text("Use ${fmtWeight(warning.suggestedKg)} kg") }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingTypo = null
                    completeSetWithSupersetAndPr(exIdx, sIdx, skipTypoCheck = true)
                }) { Text("Keep ${fmtWeight(warning.enteredKg)} kg", color = GymColors.OnSurfaceVariant) }
            }
        )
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

    // === Slot-Safe Swap Modal (shows planned backups first!) ===
    swapTargetIdx?.let { targetIdx ->
        val origEx = active.exercises.getOrNull(targetIdx)
        if (origEx != null) {
            val backupDefs = origEx.backupExerciseIds.mapNotNull { catMap[it] }
            ExercisePickerDialog(
                catalog = if (backupDefs.isNotEmpty()) backupDefs + catalog.filter { d -> backupDefs.none { it.id == d.id } } else catalog,
                place = place,
                title = if (backupDefs.isNotEmpty()) "Swap (${backupDefs.size} Planned Backup${if (backupDefs.size == 1) "" else "s"} Top)" else "Swap Exercise (keeps slot)",
                onDismiss = { swapTargetIdx = null },
                onSelect = { newDef ->
                    val updated = active.exercises.toMutableList()
                    updated[targetIdx] = origEx.copy(
                        exerciseId = newDef.id,
                        swappedFromExerciseId = origEx.swappedFromExerciseId ?: origEx.exerciseId,
                        isUnilateral = newDef.isUnilateral,
                        isPairedDumbbell = newDef.isPairedDumbbell,
                        logMode = newDef.logMode,
                        unitOverride = newDef.unitOverride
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
            barWeightKg = plateTargetBarKg ?: (place.barDefaults["barbell"] ?: place.barWeightKg),
            place = place,
            onDismiss = { plateTargetWeight = null; plateTargetBarKg = null }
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
        val savedRoutine = state.routines.firstOrNull { it.id == active.routineId }
        val routineOffer = remember(active, savedRoutine) {
            RoutineTemplateDiffEngine.computeOffer(active, savedRoutine)
        }
        AlertDialog(
            onDismissRequest = { showFinishConfirm = false },
            containerColor = GymColors.SurfaceContainer,
            title = { Text("Finish Workout?", color = GymColors.OnSurface) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Save ${active.totalCompletedWorkingSets()} completed working sets (${UnitConverter.formatWeight(active.totalVolumeKg(), weightUnit)}) to your log?",
                        color = GymColors.OnSurfaceVariant
                    )
                    if (routineOffer != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(GymColors.SurfaceContainerHigh)
                                .clickable { applyRoutineUpdate = !applyRoutineUpdate }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Checkbox(checked = applyRoutineUpdate, onCheckedChange = { applyRoutineUpdate = it })
                            Text(routineOffer.summary, style = MaterialTheme.typography.bodySmall, color = GymColors.OnSurface)
                        }
                    }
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
                        onFinishWorkout(
                            finishSleep,
                            finishEnergy,
                            finishOverrideMs,
                            if (applyRoutineUpdate) routineOffer?.updatedRoutine else null
                        )
                        finishSleep = null
                        finishEnergy = null
                        finishOverrideMs = null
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
    var backupPickerSlotIdx by remember { mutableStateOf<Int?>(null) }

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
                            TimerPill(slot.setScheme.label) {
                                val all = SetScheme.entries
                                val next = all[(all.indexOf(slot.setScheme) + 1) % all.size]
                                slots[idx] = slot.copy(setScheme = next)
                            }
                            TimerPill(
                                if (slot.backupExerciseIds.isEmpty()) "+ Backup"
                                else "${slot.backupExerciseIds.size} Backup${if (slot.backupExerciseIds.size == 1) "" else "s"}"
                            ) {
                                backupPickerSlotIdx = idx
                            }
                        }
                        if (slot.backupExerciseIds.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                slot.backupExerciseIds.forEach { bkId ->
                                    val bkName = catMap[bkId]?.name ?: bkId
                                    Text(
                                        text = "$bkName ×",
                                        style = GymMono.XSmall,
                                        color = GymColors.Primary,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(GymColors.PrimaryContainer)
                                            .clickable {
                                                slots[idx] = slot.copy(backupExerciseIds = slot.backupExerciseIds - bkId)
                                            }
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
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

    backupPickerSlotIdx?.let { slotIdx ->
        val slot = slots.getOrNull(slotIdx)
        if (slot != null) {
            ExercisePickerDialog(
                catalog = catalog.filter { it.id != slot.exerciseId && it.id !in slot.backupExerciseIds },
                place = GymPlace.COMMERCIAL_DEFAULT,
                title = "Add Planned Backup",
                onDismiss = { backupPickerSlotIdx = null },
                onSelect = { def ->
                    slots[slotIdx] = slot.copy(backupExerciseIds = (slot.backupExerciseIds + def.id).distinct())
                    backupPickerSlotIdx = null
                }
            )
        }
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
    logMode: LogMode = LogMode.REPS,
    displayUnit: WeightUnit = WeightUnit.KG,
    showEffort: Boolean = true,
    isUnilateral: Boolean,
    ghostText: String?,
    hasPosePreset: Boolean,
    onCycleType: () -> Unit,
    onWeightChange: (Double) -> Unit,
    onRepsChange: (Int) -> Unit,
    onDurationChange: (Int) -> Unit = {},
    onCardioChange: (Double?, Double?) -> Unit = { _, _ -> },
    onNoteChange: (String) -> Unit = {},
    onUnilateralChange: (Int, Int) -> Unit,
    onCycleRir: () -> Unit,
    onTapFormCheck: () -> Unit,
    onLongPressLiveFormCheck: () -> Unit,
    onToggleComplete: () -> Unit
) {
    val dispWeight = UnitConverter.kgToDisplay(set.weightKg, displayUnit)
    var weightText by remember(set.id, set.weightKg, displayUnit) {
        mutableStateOf(if (set.weightKg == 0.0) "" else fmtWeight(dispWeight))
    }
    var repsText by remember(set.id, set.reps) {
        mutableStateOf(if (set.reps == 0) "" else set.reps.toString())
    }
    var durSecText by remember(set.id, set.durationSec) {
        mutableStateOf((set.durationSec ?: 0).takeIf { it > 0 }?.toString() ?: "")
    }
    var cardioMinText by remember(set.id, set.durationSec) {
        mutableStateOf((set.durationSec ?: 0).takeIf { it > 0 }?.let { fmtWeight(it / 60.0) } ?: "")
    }
    var cardioDistText by remember(set.id, set.distanceKm) {
        mutableStateOf(set.distanceKm?.takeIf { it > 0.0 }?.let { fmtWeight(it) } ?: "")
    }
    var cardioIncText by remember(set.id, set.inclinePct) {
        mutableStateOf(set.inclinePct?.let { fmtWeight(it) } ?: "")
    }
    var leftText by remember(set.id, set.leftReps) {
        mutableStateOf((set.leftReps ?: set.reps).takeIf { it > 0 }?.toString() ?: "")
    }
    var rightText by remember(set.id, set.rightReps) {
        mutableStateOf((set.rightReps ?: set.reps).takeIf { it > 0 }?.toString() ?: "")
    }
    var holdRunning by remember(set.id) { mutableStateOf(false) }
    var holdElapsedSec by remember(set.id) { mutableIntStateOf(set.durationSec ?: 0) }
    var showNoteEditor by remember(set.id) { mutableStateOf(false) }

    LaunchedEffect(holdRunning) {
        if (holdRunning) {
            while (holdRunning) {
                delay(1000L)
                holdElapsedSec += 1
                durSecText = holdElapsedSec.toString()
                onDurationChange(holdElapsedSec)
            }
        }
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

            // Primary input column (Weight in displayUnit, or Minutes for CARDIO)
            if (logMode == LogMode.CARDIO) {
                CompactNumField(
                    value = cardioMinText,
                    placeholder = "min",
                    modifier = Modifier.weight(1f),
                    decimal = true
                ) { txt ->
                    cardioMinText = txt
                    txt.toDoubleOrNull()?.let { mins -> onDurationChange((mins * 60.0).roundToInt().coerceAtLeast(0)) }
                }
            } else {
                CompactNumField(
                    value = weightText,
                    placeholder = ghostText?.substringBefore('×') ?: "0",
                    modifier = Modifier.weight(1f),
                    decimal = true
                ) { txt ->
                    weightText = txt
                    txt.toDoubleOrNull()?.let { v -> onWeightChange(UnitConverter.displayToKg(v, displayUnit)) }
                }
            }

            // Secondary input column (REPS / L-R / TIME SEC + hold toggle / CARDIO KM & %)
            when {
                logMode == LogMode.TIME -> {
                    Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                        CompactNumField(
                            value = durSecText,
                            placeholder = "sec",
                            modifier = Modifier.weight(1f),
                            decimal = false
                        ) { txt ->
                            durSecText = txt
                            val s = txt.toIntOrNull() ?: 0
                            holdElapsedSec = s
                            onDurationChange(s)
                        }
                        Box(
                            modifier = Modifier
                                .height(34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (holdRunning) GymColors.WarningContainer else GymColors.PrimaryContainer)
                                .clickable { holdRunning = !holdRunning }
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (holdRunning) "Stop" else "Go",
                                style = GymMono.XSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (holdRunning) GymColors.Warning else GymColors.Primary
                            )
                        }
                    }
                }
                logMode == LogMode.CARDIO -> {
                    Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        CompactNumField(
                            value = cardioDistText,
                            placeholder = "km",
                            modifier = Modifier.weight(1f),
                            decimal = true
                        ) { txt ->
                            cardioDistText = txt
                            onCardioChange(txt.toDoubleOrNull(), cardioIncText.toDoubleOrNull())
                        }
                        CompactNumField(
                            value = cardioIncText,
                            placeholder = "%",
                            modifier = Modifier.weight(0.8f),
                            decimal = true
                        ) { txt ->
                            cardioIncText = txt
                            onCardioChange(cardioDistText.toDoubleOrNull(), txt.toDoubleOrNull())
                        }
                    }
                }
                isUnilateral -> {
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
                }
                else -> {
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
            }

            // RIR Pill (module-gated by EFFORT)
            if (showEffort) {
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
                    .clickable(onClick = {
                        holdRunning = false
                        onToggleComplete()
                    }),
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

        // PR Badges + Linked Form VBT Note + Per-Set Note Toggle
        val linked = set.linkedForm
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
            Text(
                text = if (set.note.isNotBlank()) "Note: ${set.note.take(24)}" else "+ Note",
                style = GymMono.XSmall.copy(fontSize = 9.5.sp),
                color = if (set.note.isNotBlank()) GymColors.Primary else GymColors.OnSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.clickable { showNoteEditor = !showNoteEditor }
            )
        }

        if (showNoteEditor) {
            OutlinedTextField(
                value = set.note,
                onValueChange = onNoteChange,
                placeholder = { Text("Set note (e.g. paused bottom, belt on)", style = GymMono.XSmall) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 40.dp, end = 4.dp, top = 2.dp)
            )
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
    barWeightKg: Double = 20.0,
    place: GymPlace,
    onDismiss: () -> Unit
) {
    var targetText by remember { mutableStateOf(fmtWeight(initialWeightKg)) }
    val targetKg = targetText.toDoubleOrNull() ?: initialWeightKg
    val sol = remember(targetKg, barWeightKg, place) {
        PlateSolver.solve(targetKg, barWeightKg, place.plateInventory)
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
                text = "${place.name} • ${fmtWeight(barWeightKg)} kg bar • Quarter-unit exact solver",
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
