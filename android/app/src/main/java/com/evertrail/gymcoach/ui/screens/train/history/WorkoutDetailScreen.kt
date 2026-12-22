package com.evertrail.gymcoach.ui.screens.train.history

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.evertrail.gymcoach.core.units.UnitConverter
import com.evertrail.gymcoach.core.units.WeightUnit
import com.evertrail.gymcoach.tracker.ExerciseDef
import com.evertrail.gymcoach.tracker.SetType
import com.evertrail.gymcoach.tracker.WorkoutExercise
import com.evertrail.gymcoach.tracker.WorkoutSession
import com.evertrail.gymcoach.tracker.WorkoutSet
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.screens.fmtWeight
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkoutDetailScreen(
    initialSession: WorkoutSession,
    allHistory: List<WorkoutSession>,
    catalog: List<ExerciseDef>,
    weightUnit: WeightUnit,
    onSave: (WorkoutSession) -> Unit,
    onDelete: (String) -> Unit,
    onRepeat: (WorkoutSession) -> Unit,
    onMergeWith: (primaryId: String, secondaryId: String) -> Unit,
    onOpenLinkedAnalysis: (Long) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val catMap = remember(catalog) { catalog.associateBy { it.id } }
    var draft by remember(initialSession.id) { mutableStateOf(initialSession) }
    var showAddEx by remember { mutableStateOf(false) }
    var showMergePicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val dateFmt = remember { SimpleDateFormat("EEE, MMM d, yyyy • HH:mm", Locale.US) }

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
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GymIconCircleButton(GymIcons.ArrowBack, "Back", onBack, size = 38.dp)
                Column {
                    Text("Workout Detail", style = MaterialTheme.typography.titleLarge, color = GymColors.OnSurface)
                    Text(dateFmt.format(Date(draft.startedAtMs)), style = GymMono.XSmall, color = GymColors.OnSurfaceVariant)
                }
            }
            Text(
                text = "Save",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = GymColors.OnPrimary,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(GymColors.Primary)
                    .clickable {
                        onSave(draft)
                        onBack()
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }

        // Metadata Card (Name, Date shift, Deload/NoProg, Notes)
        GymCard(containerColor = GymColors.SurfaceContainerLow) {
            OutlinedTextField(
                value = draft.name,
                onValueChange = { draft = draft.copy(name = it) },
                label = { Text("Session Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                GymPillChip("-1 Day", selected = false, onClick = {
                    val shift = 86_400_000L
                    draft = draft.copy(startedAtMs = draft.startedAtMs - shift, finishedAtMs = draft.finishedAtMs?.minus(shift))
                })
                GymPillChip("+1 Day", selected = false, onClick = {
                    val shift = 86_400_000L
                    draft = draft.copy(startedAtMs = draft.startedAtMs + shift, finishedAtMs = draft.finishedAtMs?.plus(shift))
                })
                GymPillChip("Deload / NoProg", selected = draft.isDeload || draft.noProg, onClick = {
                    val next = !(draft.isDeload || draft.noProg)
                    draft = draft.copy(isDeload = next, noProg = next)
                })
            }
            OutlinedTextField(
                value = draft.notes,
                onValueChange = { draft = draft.copy(notes = it) },
                label = { Text("Notes") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Quick Actions
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GymSecondaryButton(text = "Repeat", icon = GymIcons.PlayCircle, onClick = { onRepeat(draft) }, modifier = Modifier.weight(1f))
            GymSecondaryButton(text = "Merge", icon = GymIcons.Swap, onClick = { showMergePicker = true }, modifier = Modifier.weight(1f))
            GymSecondaryButton(text = "Delete", icon = GymIcons.Delete, onClick = { showDeleteConfirm = true })
        }

        // Editable Exercises & Sets
        draft.exercises.forEachIndexed { exIdx, ex ->
            val def = catMap[ex.exerciseId]
            GymCard(containerColor = GymColors.SurfaceContainerLow) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(def?.name ?: ex.exerciseId, style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface, modifier = Modifier.weight(1f))
                    Text(
                        text = "Remove",
                        style = GymMono.XSmall,
                        color = GymColors.Error,
                        modifier = Modifier.clickable {
                            draft = draft.copy(exercises = draft.exercises.filterIndexed { i, _ -> i != exIdx })
                        }
                    )
                }

                ex.sets.forEachIndexed { sIdx, s ->
                    var wTxt by remember(s.id, weightUnit) {
                        mutableStateOf(if (s.weightKg == 0.0) "" else fmtWeight(UnitConverter.kgToDisplay(s.weightKg, weightUnit)))
                    }
                    var rTxt by remember(s.id) { mutableStateOf(if (s.reps == 0) "" else s.reps.toString()) }
                    var rirTxt by remember(s.id) { mutableStateOf(s.rir?.let { fmtWeight(it) }.orEmpty()) }

                    fun updateSet(transform: (WorkoutSet) -> WorkoutSet) {
                        val updatedSets = ex.sets.toMutableList().apply { set(sIdx, transform(s)) }
                        val updatedExs = draft.exercises.toMutableList().apply { set(exIdx, ex.copy(sets = updatedSets)) }
                        draft = draft.copy(exercises = updatedExs)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(GymColors.SurfaceContainerHigh)
                                .clickable {
                                    val all = SetType.entries
                                    updateSet { it.copy(setType = all[(all.indexOf(s.setType) + 1) % all.size]) }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(s.setType.badge, style = GymMono.Small.copy(fontWeight = FontWeight.Bold), color = GymColors.OnSurface)
                        }
                        OutlinedTextField(
                            value = wTxt,
                            onValueChange = { raw ->
                                wTxt = raw.filter { it.isDigit() || it == '.' }
                                wTxt.toDoubleOrNull()?.let { v -> updateSet { it.copy(weightKg = UnitConverter.displayToKg(v, weightUnit)) } }
                            },
                            placeholder = { Text(weightUnit.label, style = GymMono.XSmall) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = rTxt,
                            onValueChange = { raw ->
                                rTxt = raw.filter { it.isDigit() }
                                rTxt.toIntOrNull()?.let { r -> updateSet { it.copy(reps = r) } }
                            },
                            placeholder = { Text("reps", style = GymMono.XSmall) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(0.9f)
                        )
                        OutlinedTextField(
                            value = rirTxt,
                            onValueChange = { raw ->
                                rirTxt = raw.filter { it.isDigit() || it == '.' }
                                updateSet { it.copy(rir = rirTxt.toDoubleOrNull()) }
                            },
                            placeholder = { Text("RIR", style = GymMono.XSmall) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(0.8f)
                        )
                        val recId = s.linkedForm?.recordId
                        if (recId != null) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(GymColors.PrimaryContainer)
                                    .border(1.dp, GymColors.Primary, RoundedCornerShape(8.dp))
                                    .clickable { onOpenLinkedAnalysis(recId) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("${s.linkedForm.setScore ?: "AI"}", style = GymMono.XSmall, color = GymColors.Primary)
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (s.completed) GymColors.Success else GymColors.SurfaceContainerHigh)
                                    .clickable { updateSet { it.copy(completed = !s.completed, completedAtMs = if (!s.completed) draft.startedAtMs else null) } },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(GymIcons.Check, "Done", tint = if (s.completed) GymColors.OnSuccess else GymColors.OnSurfaceVariant, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    if (s.prBadges.isNotEmpty()) {
                        Text(
                            text = "PR: ${s.prBadges.joinToString(", ") { it.label }}",
                            style = GymMono.XSmall,
                            color = GymColors.Warning,
                            modifier = Modifier.padding(start = 38.dp)
                        )
                    }
                }

                GymSecondaryButton(
                    text = "+ Add Set",
                    onClick = {
                        val last = ex.sets.lastOrNull()
                        val newSet = WorkoutSet(
                            id = "ws_${System.currentTimeMillis()}_${ex.sets.size}",
                            setIndex = ex.sets.size,
                            weightKg = last?.weightKg ?: 0.0,
                            reps = last?.reps ?: 8,
                            rir = last?.rir,
                            completed = true,
                            completedAtMs = draft.startedAtMs
                        )
                        val updatedExs = draft.exercises.toMutableList().apply { set(exIdx, ex.copy(sets = ex.sets + newSet)) }
                        draft = draft.copy(exercises = updatedExs)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        GymSecondaryButton(text = "+ Add Exercise", icon = GymIcons.Add, onClick = { showAddEx = true }, modifier = Modifier.fillMaxWidth())

        GymPrimaryButton(
            text = "Save & Recompute PRs",
            onClick = {
                onSave(draft)
                onBack()
            },
            modifier = Modifier.fillMaxWidth()
        )
    }

    if (showAddEx) {
        Dialog(onDismissRequest = { showAddEx = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            GymCard(containerColor = GymColors.SurfaceContainer, modifier = Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.75f)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Add Exercise", style = MaterialTheme.typography.titleLarge, color = GymColors.OnSurface)
                    GymIconCircleButton(GymIcons.Close, "Close", { showAddEx = false }, size = 32.dp)
                }
                Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    catalog.forEach { def ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(GymColors.SurfaceContainerLow)
                                .clickable {
                                    val now = System.currentTimeMillis()
                                    val newEx = WorkoutExercise(
                                        id = "we_${now}_${draft.exercises.size}",
                                        exerciseId = def.id,
                                        orderIndex = draft.exercises.size,
                                        isUnilateral = def.isUnilateral,
                                        isPairedDumbbell = def.isPairedDumbbell,
                                        sets = listOf(WorkoutSet("ws_${now}_0", 0, weightKg = 0.0, reps = 8, completed = true, completedAtMs = draft.startedAtMs))
                                    )
                                    draft = draft.copy(exercises = draft.exercises + newEx)
                                    showAddEx = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Text("${def.name} • ${def.primaryMuscle.label}", style = MaterialTheme.typography.bodyMedium, color = GymColors.OnSurface)
                        }
                    }
                }
            }
        }
    }

    if (showMergePicker) {
        val candidates = allHistory.filter { it.id != draft.id }.sortedByDescending { it.startedAtMs }
        Dialog(onDismissRequest = { showMergePicker = false }) {
            GymCard(containerColor = GymColors.SurfaceContainer) {
                Text("Merge Another Workout Into This One", style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
                if (candidates.isEmpty()) {
                    Text("No other workouts available to merge.", style = MaterialTheme.typography.bodySmall, color = GymColors.OnSurfaceVariant)
                } else {
                    candidates.take(10).forEach { other ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(GymColors.SurfaceContainerLow)
                                .clickable {
                                    onMergeWith(draft.id, other.id)
                                    showMergePicker = false
                                    onBack()
                                }
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(other.name, style = MaterialTheme.typography.bodyMedium, color = GymColors.OnSurface)
                            Text("${other.totalCompletedWorkingSets()} sets", style = GymMono.XSmall, color = GymColors.OnSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = GymColors.SurfaceContainer,
            title = { Text("Delete Workout?", color = GymColors.OnSurface) },
            text = { Text("This removes the session and recomputes PR badges across history.", color = GymColors.OnSurfaceVariant) },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete(draft.id)
                        onBack()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = GymColors.Error, contentColor = GymColors.OnPrimary)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel", color = GymColors.OnSurfaceVariant) }
            }
        )
    }
}
