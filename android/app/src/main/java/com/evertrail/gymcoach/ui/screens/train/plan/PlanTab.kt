package com.evertrail.gymcoach.ui.screens.train.plan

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.evertrail.gymcoach.domain.planning.ProgrammeEngine
import com.evertrail.gymcoach.domain.planning.ScheduleEngine
import com.evertrail.gymcoach.domain.planning.ScheduleMode
import com.evertrail.gymcoach.domain.planning.StarterProgram
import com.evertrail.gymcoach.domain.planning.StarterProgramGallery
import com.evertrail.gymcoach.domain.planning.TrainingProgramme
import com.evertrail.gymcoach.domain.planning.TrainingSchedule
import com.evertrail.gymcoach.tracker.ExerciseDef
import com.evertrail.gymcoach.tracker.GymPlace
import com.evertrail.gymcoach.tracker.MuscleGroup
import com.evertrail.gymcoach.tracker.RoutineFolder
import com.evertrail.gymcoach.tracker.RoutineTemplate
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.screens.fmtWeight
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono

private val WEEKDAY_LABELS = listOf(
    1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu", 5 to "Fri", 6 to "Sat", 7 to "Sun"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlanTab(
    places: List<GymPlace>,
    activePlace: GymPlace,
    routines: List<RoutineTemplate>,
    folders: List<RoutineFolder>,
    catalog: List<ExerciseDef>,
    schedule: TrainingSchedule,
    programmes: List<TrainingProgramme>,
    onSelectPlace: (String) -> Unit,
    onOpenGymPlaces: () -> Unit,
    onQuickAddPlace: () -> Unit,
    onStartRoutine: (RoutineTemplate?, Boolean) -> Unit,
    onNewRoutine: () -> Unit,
    onEditRoutine: (RoutineTemplate) -> Unit,
    onDuplicateRoutine: (RoutineTemplate) -> Unit,
    onReorderRoutines: (List<String>) -> Unit,
    onSaveFolder: (String) -> Unit,
    onDeleteFolder: (String) -> Unit,
    onUpdateSchedule: (TrainingSchedule) -> Unit,
    onMoveScheduleDay: (fromDateKey: String, toDateKey: String, routineId: String) -> Unit,
    onShiftDeload: (Int) -> Unit,
    onSkipDeloadWeek: (Int) -> Unit,
    onInstallStarterProgram: (StarterProgram) -> Unit,
    onSaveProgramme: (TrainingProgramme) -> Unit,
    onActivateProgramme: (String) -> Unit,
    onAdvanceProgrammeWeek: (TrainingProgramme) -> Unit,
    onToggleProgrammePause: (TrainingProgramme) -> Unit,
    onDeleteProgramme: (String) -> Unit,
    onOpenOfflinePlanBridge: () -> Unit
) {
    val catMap = remember(catalog) { catalog.associateBy { it.id } }
    val todayEpoch = remember { ScheduleEngine.currentEpochDay() }
    val todayDow = remember { ScheduleEngine.isoDayOfWeek() }
    val todayPlan = remember(schedule, routines, todayEpoch, todayDow) {
        ScheduleEngine.resolveDay(schedule, routines, todayEpoch, todayDow)
    }
    val activeProg = remember(programmes) { programmes.firstOrNull { it.isActive } }
    val activeProgWeek = remember(activeProg) { activeProg?.let(ProgrammeEngine::resolveCurrentWeek) }

    var selectedFolderId by remember { mutableStateOf<String?>(null) }
    var showFolderDialog by remember { mutableStateOf(false) }
    var showScheduleDialog by remember { mutableStateOf(false) }
    var showStarterGallery by remember { mutableStateOf(false) }
    var showProgPicker by remember { mutableStateOf(false) }

    val filteredRoutines = remember(routines, selectedFolderId) {
        if (selectedFolderId == null) routines
        else routines.filter { it.folderId == selectedFolderId }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Multi-Gym Equipment Switcher
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Training Location", style = MaterialTheme.typography.labelLarge, color = GymColors.OnSurfaceVariant)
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
                        modifier = Modifier.clickable(onClick = onQuickAddPlace)
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                places.forEach { p ->
                    GymPillChip(
                        label = "${p.name} • ${fmtWeight(p.barWeightKg)}kg bar",
                        selected = p.id == activePlace.id,
                        onClick = { onSelectPlace(p.id) }
                    )
                }
            }
        }

        // Today's Scheduled Workout Card
        GymCard(
            borderColor = if (todayPlan.isDeloadWeek || activeProgWeek?.isDeload == true) GymColors.Warning else GymColors.Primary,
            containerColor = GymColors.SurfaceContainerLow
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "TODAY • ${schedule.mode.label.uppercase()}",
                        style = GymMono.XSmall,
                        color = GymColors.Primary
                    )
                    Text(
                        text = todayPlan.label,
                        style = MaterialTheme.typography.titleLarge,
                        color = GymColors.OnSurface
                    )
                    if (activeProg != null) {
                        val wLabel = activeProgWeek?.let {
                            "W${it.weekNumber}/${activeProg.durationWeeks} • ${ProgrammeEngine.fmtPct(it.pct1Rm)} • RPE ${fmtWeight(it.targetRpe)}"
                        } ?: "Paused (W${activeProg.currentWeek}/${activeProg.durationWeeks})"
                        Text("${activeProg.name}: $wLabel", style = GymMono.XSmall, color = GymColors.OnSurfaceVariant)
                    }
                }
                Text(
                    text = "Schedule",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = GymColors.Primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(GymColors.PrimaryContainer)
                        .clickable { showScheduleDialog = true }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            if (todayPlan.isDeloadWeek) {
                StatusBanner(
                    title = "Scheduled Deload Week (W${todayPlan.weekNumber})",
                    text = "Volume is reduced to 60% for recovery. Shift or skip if you feel fresh.",
                    tone = BannerTone.WARNING
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GymPillChip("Shift +1 wk", selected = false, onClick = { onShiftDeload(1) })
                    GymPillChip("Skip Deload", selected = false, onClick = { onSkipDeloadWeek(todayPlan.weekNumber) })
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val todayRt = todayPlan.routine
                if (todayRt != null) {
                    GymPrimaryButton(
                        text = if (todayPlan.isDeloadWeek) "Start Deload" else "Start Today",
                        icon = GymIcons.PlayCircle,
                        onClick = { onStartRoutine(todayRt, todayPlan.isDeloadWeek) },
                        modifier = Modifier.weight(1f)
                    )
                    GymSecondaryButton(
                        text = "Empty",
                        onClick = { onStartRoutine(null, false) }
                    )
                } else {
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
            }
        }

        // Programmes / Mesocycle Card
        GymCard(containerColor = GymColors.SurfaceContainerLow) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Mesocycle Programme", style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Starters",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = GymColors.Primary,
                        modifier = Modifier.clickable { showStarterGallery = true }
                    )
                    Text(
                        text = "+ Block",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = GymColors.Primary,
                        modifier = Modifier.clickable { showProgPicker = true }
                    )
                }
            }

            if (activeProg == null && programmes.isEmpty()) {
                Text(
                    "Activate a 4–12 week block to guide weekly %1RM, RPE targets, and deloads.",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
            } else {
                programmes.forEach { prog ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (prog.isActive) GymColors.SurfaceContainerHigh else GymColors.SurfaceContainer)
                            .border(
                                1.dp,
                                if (prog.isActive) GymColors.Primary else GymColors.OutlineVariant,
                                RoundedCornerShape(10.dp)
                            )
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(prog.name, style = MaterialTheme.typography.labelLarge, color = GymColors.OnSurface)
                                val statusTxt = "Week ${prog.currentWeek}/${prog.durationWeeks}" +
                                    (if (prog.completedCycles > 0) " • Cycle ${prog.completedCycles + 1}" else "") +
                                    (if (prog.isPaused) " • PAUSED" else "")
                                Text(statusTxt, style = GymMono.XSmall, color = GymColors.OnSurfaceVariant)
                            }
                            if (!prog.isActive) {
                                GymPillChip("Activate", selected = true, onClick = { onActivateProgramme(prog.id) })
                            }
                        }
                        if (prog.isActive) {
                            LinearProgressIndicator(
                                progress = { (prog.currentWeek.toFloat() / prog.durationWeeks.coerceAtLeast(1)).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                                color = GymColors.Primary,
                                trackColor = GymColors.SurfaceContainerHighest
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                GymPillChip(
                                    label = if (prog.isPaused) "Resume" else "Pause",
                                    selected = false,
                                    onClick = { onToggleProgrammePause(prog) }
                                )
                                GymPillChip("Next Week →", selected = true, onClick = { onAdvanceProgrammeWeek(prog) })
                                Text(
                                    text = "Delete",
                                    style = GymMono.XSmall,
                                    color = GymColors.Error,
                                    modifier = Modifier
                                        .clickable { onDeleteProgramme(prog.id) }
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Folders + Routines Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Routines", style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "AI Bridge",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = GymColors.OnSurfaceVariant,
                    modifier = Modifier.clickable(onClick = onOpenOfflinePlanBridge)
                )
                Text(
                    text = "+ Folder",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = GymColors.OnSurfaceVariant,
                    modifier = Modifier.clickable { showFolderDialog = true }
                )
                Text(
                    text = "+ New Routine",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = GymColors.Primary,
                    modifier = Modifier.clickable(onClick = onNewRoutine)
                )
            }
        }

        if (folders.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                GymPillChip("All (${routines.size})", selected = selectedFolderId == null, onClick = { selectedFolderId = null })
                folders.forEach { f ->
                    val count = routines.count { it.folderId == f.id }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        GymPillChip(
                            label = "${f.name} ($count)",
                            selected = selectedFolderId == f.id,
                            onClick = { selectedFolderId = if (selectedFolderId == f.id) null else f.id }
                        )
                        if (selectedFolderId == f.id) {
                            Text(
                                text = "×",
                                style = GymMono.Small.copy(fontWeight = FontWeight.Bold),
                                color = GymColors.Error,
                                modifier = Modifier
                                    .clickable {
                                        onDeleteFolder(f.id)
                                        selectedFolderId = null
                                    }
                                    .padding(horizontal = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        // Routine Cards with Mini Muscle-Map Preview, Reorder & Duplicate
        filteredRoutines.forEach { routine ->
            val fullIdx = routines.indexOfFirst { it.id == routine.id }
            val primaryMuscles = remember(routine.slots, catMap) {
                routine.slots.mapNotNull { catMap[it.exerciseId]?.primaryMuscle }.distinct()
            }
            GymCard(onClick = { onStartRoutine(routine, todayPlan.isDeloadWeek) }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(routine.name, style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(GymColors.PrimaryContainer)
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(routine.splitTag, style = GymMono.XSmall, color = GymColors.Primary)
                            }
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
                    Icon(
                        imageVector = GymIcons.PlayCircle,
                        contentDescription = "Start ${routine.name}",
                        tint = GymColors.Primary,
                        modifier = Modifier.size(28.dp)
                    )
                }

                // Mini Muscle-Map Preview Strip
                if (primaryMuscles.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        primaryMuscles.take(6).forEach { m ->
                            MiniMuscleBadge(m)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${routine.slots.size} exercises", style = GymMono.XSmall, color = GymColors.OnSurfaceVariant)
                        val poseCount = routine.slots.count { catMap[it.exerciseId]?.posePresetKey != null }
                        if (poseCount > 0) {
                            Text("• $poseCount AI ready", style = GymMono.XSmall, color = GymColors.Primary)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (selectedFolderId == null && routines.size > 1) {
                            Text(
                                text = "↑",
                                style = GymMono.Small.copy(fontWeight = FontWeight.Bold),
                                color = if (fullIdx > 0) GymColors.OnSurface else GymColors.OnSurfaceVariant.copy(alpha = 0.3f),
                                modifier = Modifier.clickable(enabled = fullIdx > 0) {
                                    val ids = routines.map { it.id }.toMutableList()
                                    val moved = ids.removeAt(fullIdx)
                                    ids.add(fullIdx - 1, moved)
                                    onReorderRoutines(ids)
                                }.padding(horizontal = 4.dp)
                            )
                            Text(
                                text = "↓",
                                style = GymMono.Small.copy(fontWeight = FontWeight.Bold),
                                color = if (fullIdx < routines.lastIndex) GymColors.OnSurface else GymColors.OnSurfaceVariant.copy(alpha = 0.3f),
                                modifier = Modifier.clickable(enabled = fullIdx < routines.lastIndex) {
                                    val ids = routines.map { it.id }.toMutableList()
                                    val moved = ids.removeAt(fullIdx)
                                    ids.add(fullIdx + 1, moved)
                                    onReorderRoutines(ids)
                                }.padding(horizontal = 4.dp)
                            )
                        }
                        Text(
                            text = "Copy",
                            style = GymMono.XSmall,
                            color = GymColors.OnSurfaceVariant,
                            modifier = Modifier.clickable { onDuplicateRoutine(routine) }
                        )
                        Text(
                            text = "Edit",
                            style = GymMono.XSmall.copy(fontWeight = FontWeight.Bold),
                            color = GymColors.Primary,
                            modifier = Modifier.clickable { onEditRoutine(routine) }
                        )
                    }
                }
            }
        }
    }

    if (showFolderDialog) {
        var folderName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showFolderDialog = false },
            containerColor = GymColors.SurfaceContainer,
            title = { Text("New Routine Folder", color = GymColors.OnSurface) },
            text = {
                OutlinedTextField(
                    value = folderName,
                    onValueChange = { folderName = it },
                    label = { Text("Folder name (e.g. Hypertrophy Block)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = folderName.isNotBlank(),
                    onClick = {
                        onSaveFolder(folderName.trim())
                        showFolderDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = GymColors.Primary, contentColor = GymColors.OnPrimary)
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showFolderDialog = false }) { Text("Cancel", color = GymColors.OnSurfaceVariant) }
            }
        )
    }

    if (showScheduleDialog) {
        ScheduleConfigDialog(
            schedule = schedule,
            routines = routines,
            todayEpochDay = todayEpoch,
            todayDow = todayDow,
            onDismiss = { showScheduleDialog = false },
            onSave = { updated ->
                onUpdateSchedule(updated)
                showScheduleDialog = false
            },
            onMoveSingleDay = { fromKey, toKey, rtId ->
                onMoveScheduleDay(fromKey, toKey, rtId)
                showScheduleDialog = false
            }
        )
    }

    if (showStarterGallery) {
        StarterProgramGalleryDialog(
            onDismiss = { showStarterGallery = false },
            onInstall = { prog ->
                onInstallStarterProgram(prog)
                showStarterGallery = false
            }
        )
    }

    if (showProgPicker) {
        ProgrammeTemplatePickerDialog(
            routines = routines,
            onDismiss = { showProgPicker = false },
            onSelect = { template ->
                val created = template.copy(
                    id = "${template.id}_${System.currentTimeMillis() % 100000}",
                    routineIds = routines.map { it.id },
                    isActive = true,
                    startedAtMs = System.currentTimeMillis()
                )
                onSaveProgramme(created)
                onActivateProgramme(created.id)
                showProgPicker = false
            }
        )
    }
}

@Composable
private fun MiniMuscleBadge(muscle: MuscleGroup) {
    val accent = if (muscle.isFront) GymColors.Primary else GymColors.Secondary
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.45f), CircleShape)
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(muscle.label, style = GymMono.XSmall, color = accent)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleConfigDialog(
    schedule: TrainingSchedule,
    routines: List<RoutineTemplate>,
    todayEpochDay: Long,
    todayDow: Int,
    onDismiss: () -> Unit,
    onSave: (TrainingSchedule) -> Unit,
    onMoveSingleDay: (fromDateKey: String, toDateKey: String, routineId: String) -> Unit
) {
    var mode by remember { mutableStateOf(schedule.mode) }
    val weekdayMap = remember { mutableStateMapOf<Int, String?>().apply { putAll(schedule.weekdayMap) } }
    val rotationList = remember { mutableStateListOf<String>().apply { addAll(schedule.rotationIds) } }
    var deloadEvery by remember { mutableIntStateOf(schedule.deloadEveryWeeks) }
    val routineNameMap = remember(routines) { routines.associate { it.id to it.name } }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        GymCard(
            containerColor = GymColors.SurfaceContainer,
            modifier = Modifier.fillMaxWidth(0.95f).fillMaxHeight(0.86f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Training Schedule", style = MaterialTheme.typography.titleLarge, color = GymColors.OnSurface)
                GymIconCircleButton(GymIcons.Close, "Close", onDismiss, size = 32.dp)
            }

            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ScheduleMode.entries.forEach { m ->
                        GymPillChip(m.label, selected = mode == m, onClick = { mode = m })
                    }
                }

                if (mode == ScheduleMode.WEEKDAY_GRID) {
                    val cycleOptions = remember(routines) { listOf(null) + routines.map { it.id } }
                    WEEKDAY_LABELS.forEach { (dow, lbl) ->
                        val assigned = weekdayMap[dow]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(GymColors.SurfaceContainerLow)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(lbl, style = MaterialTheme.typography.labelLarge, color = GymColors.OnSurface, modifier = Modifier.width(44.dp))
                            Text(
                                text = assigned?.let { routineNameMap[it] } ?: "Rest Day",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (assigned != null) GymColors.Primary else GymColors.OnSurfaceVariant,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        val curIdx = cycleOptions.indexOf(assigned).coerceAtLeast(0)
                                        weekdayMap[dow] = cycleOptions[(curIdx + 1) % cycleOptions.size]
                                    }
                                    .padding(horizontal = 8.dp)
                            )
                            Text("Tap to cycle", style = GymMono.XSmall, color = GymColors.OnSurfaceVariant)
                        }
                    }

                    // Single-day move shortcut (move today's workout to tomorrow)
                    val todayRtId = weekdayMap[todayDow]
                    if (todayRtId != null && routines.any { it.id == todayRtId }) {
                        val todayKey = ScheduleEngine.epochDayToDateKey(todayEpochDay)
                        val tomorrowKey = ScheduleEngine.epochDayToDateKey(todayEpochDay + 1L)
                        GymSecondaryButton(
                            text = "Move Today -> Tomorrow",
                            onClick = { onMoveSingleDay(todayKey, tomorrowKey, todayRtId) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    Text(
                        "Rolling queue advances automatically each time you finish a workout. Repeats & Rest days supported.",
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant
                    )
                    rotationList.forEachIndexed { idx, token ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(GymColors.SurfaceContainerLow)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${idx + 1}. " + if (token == TrainingSchedule.REST_TOKEN) "Rest Day" else (routineNameMap[token] ?: token),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (token == TrainingSchedule.REST_TOKEN) GymColors.OnSurfaceVariant else GymColors.OnSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "Remove",
                                style = GymMono.XSmall,
                                color = GymColors.Error,
                                modifier = Modifier.clickable { rotationList.removeAt(idx) }
                            )
                        }
                    }
                    Text("Append to Queue:", style = MaterialTheme.typography.labelSmall, color = GymColors.OnSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        routines.forEach { r ->
                            GymPillChip("+ ${r.name}", selected = false, onClick = { rotationList.add(r.id) })
                        }
                        GymPillChip("+ Rest", selected = false, onClick = { rotationList.add(TrainingSchedule.REST_TOKEN) })
                    }
                }

                HorizontalDivider(color = GymColors.OutlineVariant)
                Text("Scheduled Deload Cadence", style = MaterialTheme.typography.labelLarge, color = GymColors.OnSurface)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0, 4, 5, 6, 8, 10, 12).forEach { w ->
                        GymPillChip(if (w == 0) "Off" else "Every ${w}w", selected = deloadEvery == w, onClick = { deloadEvery = w })
                    }
                }
            }

            GymPrimaryButton(
                text = "Save Schedule",
                onClick = {
                    onSave(
                        schedule.copy(
                            mode = mode,
                            weekdayMap = weekdayMap.toMap(),
                            rotationIds = rotationList.toList(),
                            rotationIndex = if (rotationList.isEmpty()) 0 else schedule.rotationIndex.mod(rotationList.size),
                            deloadEveryWeeks = deloadEvery,
                            deloadAnchorEpochDay = if (deloadEvery in 4..12 && schedule.deloadAnchorEpochDay <= 0L) todayEpochDay else schedule.deloadAnchorEpochDay
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StarterProgramGalleryDialog(
    onDismiss: () -> Unit,
    onInstall: (StarterProgram) -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        GymCard(
            containerColor = GymColors.SurfaceContainer,
            modifier = Modifier.fillMaxWidth(0.95f).fillMaxHeight(0.86f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Starter Programs", style = MaterialTheme.typography.titleLarge, color = GymColors.OnSurface)
                GymIconCircleButton(GymIcons.Close, "Close", onDismiss, size = 32.dp)
            }
            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StarterProgramGallery.ALL.forEach { prog ->
                    GymCard(containerColor = GymColors.SurfaceContainerLow, contentPadding = PaddingValues(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(prog.name, style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
                                Text("${prog.level} • ${prog.daysPerWeek} days/wk • ${prog.routines.size} routines", style = GymMono.XSmall, color = GymColors.Primary)
                            }
                            GymPillChip("Install", selected = true, onClick = { onInstall(prog) })
                        }
                        Text(prog.summary, style = MaterialTheme.typography.bodySmall, color = GymColors.OnSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgrammeTemplatePickerDialog(
    routines: List<RoutineTemplate>,
    onDismiss: () -> Unit,
    onSelect: (TrainingProgramme) -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        GymCard(
            containerColor = GymColors.SurfaceContainer,
            modifier = Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.75f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("New Mesocycle Block", style = MaterialTheme.typography.titleLarge, color = GymColors.OnSurface)
                GymIconCircleButton(GymIcons.Close, "Close", onDismiss, size = 32.dp)
            }
            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ProgrammeEngine.BUILT_IN_TEMPLATES.forEach { tmpl ->
                    GymCard(
                        containerColor = GymColors.SurfaceContainerLow,
                        contentPadding = PaddingValues(12.dp),
                        onClick = { onSelect(tmpl) }
                    ) {
                        Text(tmpl.name, style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
                        Text("${tmpl.durationWeeks} weeks • ${routines.size} linked routines", style = GymMono.XSmall, color = GymColors.Primary)
                        Text(tmpl.description, style = MaterialTheme.typography.bodySmall, color = GymColors.OnSurfaceVariant)
                    }
                }
            }
        }
    }
}
