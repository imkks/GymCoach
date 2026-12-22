package com.evertrail.gymcoach.ui.screens.train.library

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import com.evertrail.gymcoach.tracker.EquipmentKind
import com.evertrail.gymcoach.tracker.ExerciseDef
import com.evertrail.gymcoach.tracker.ExerciseFuzzyMatcher
import com.evertrail.gymcoach.tracker.LogMode
import com.evertrail.gymcoach.tracker.MuscleGroup
import com.evertrail.gymcoach.tracker.WorkoutSession
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono

private val LEVELS = listOf("Beginner", "Intermediate", "Advanced")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExerciseLibraryTab(
    catalog: List<ExerciseDef>,
    history: List<WorkoutSession>,
    onOpenDetail: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onSaveCustomExercise: (def: ExerciseDef, imageUri: Uri?, videoUri: Uri?) -> Unit,
    onMergeExercises: (sourceId: String, targetId: String, sourceName: String) -> Unit,
    onOpenDtwStudio: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var onlyFavs by remember { mutableStateOf(false) }
    var onlyAiReady by remember { mutableStateOf(false) }
    var muscleFilter by remember { mutableStateOf<MuscleGroup?>(null) }
    var equipmentFilter by remember { mutableStateOf<EquipmentKind?>(null) }
    var compoundFilter by remember { mutableStateOf<Boolean?>(null) }
    var levelFilter by remember { mutableStateOf<String?>(null) }

    var showCustomDialog by remember { mutableStateOf(false) }
    var editingCustom by remember { mutableStateOf<ExerciseDef?>(null) }
    var showMergeDialog by remember { mutableStateOf(false) }

    val filtered = remember(catalog, query, onlyFavs, onlyAiReady, muscleFilter, equipmentFilter, compoundFilter, levelFilter) {
        catalog.filter { def ->
            if (onlyFavs && !def.isFavorite) return@filter false
            if (onlyAiReady && def.posePresetKey == null) return@filter false
            if (muscleFilter != null && def.primaryMuscle != muscleFilter && muscleFilter !in def.secondaryMuscles) return@filter false
            if (equipmentFilter != null && def.equipment != equipmentFilter) return@filter false
            if (compoundFilter != null && def.isCompound != compoundFilter) return@filter false
            if (levelFilter != null && !def.level.equals(levelFilter, ignoreCase = true)) return@filter false
            if (query.isBlank()) true
            else {
                val qToks = ExerciseFuzzyMatcher.normalizeTokens(query)
                def.name.contains(query, ignoreCase = true) ||
                    def.primaryMuscle.label.contains(query, ignoreCase = true) ||
                    def.aliases.any { it.contains(query, ignoreCase = true) } ||
                    (qToks.isNotEmpty() && qToks.all { qt ->
                        ExerciseFuzzyMatcher.normalizeTokens(def.name + " " + def.aliases.joinToString(" ")).contains(qt)
                    })
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Search + Actions
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Fuzzy search (e.g. ohp, rdl, bss, curl)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GymPrimaryButton(
                text = "+ Custom Exercise",
                icon = GymIcons.Add,
                onClick = {
                    editingCustom = null
                    showCustomDialog = true
                },
                modifier = Modifier.weight(1f)
            )
            GymSecondaryButton(
                text = "Merge",
                icon = GymIcons.Swap,
                onClick = { showMergeDialog = true }
            )
        }

        // Primary Filter Pills
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            GymPillChip("★ Favorites", selected = onlyFavs, onClick = { onlyFavs = !onlyFavs })
            GymPillChip("AI Form Ready", selected = onlyAiReady, onClick = { onlyAiReady = !onlyAiReady })
            GymPillChip("Compound", selected = compoundFilter == true, onClick = {
                compoundFilter = if (compoundFilter == true) null else true
            })
            GymPillChip("Isolation", selected = compoundFilter == false, onClick = {
                compoundFilter = if (compoundFilter == false) null else false
            })
            LEVELS.forEach { lvl ->
                GymPillChip(lvl, selected = levelFilter == lvl, onClick = {
                    levelFilter = if (levelFilter == lvl) null else lvl
                })
            }
        }

        // Muscle & Equipment cycle chips
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            GymPillChip(
                label = muscleFilter?.let { "Muscle: ${it.label}" } ?: "Muscle: All",
                selected = muscleFilter != null,
                onClick = {
                    val all = MuscleGroup.entries
                    muscleFilter = when (muscleFilter) {
                        null -> all.first()
                        all.last() -> null
                        else -> all[all.indexOf(muscleFilter) + 1]
                    }
                }
            )
            GymPillChip(
                label = equipmentFilter?.let { "Gear: ${it.label}" } ?: "Gear: All",
                selected = equipmentFilter != null,
                onClick = {
                    val all = EquipmentKind.entries
                    equipmentFilter = when (equipmentFilter) {
                        null -> all.first()
                        all.last() -> null
                        else -> all[all.indexOf(equipmentFilter) + 1]
                    }
                }
            )
            if (onlyFavs || onlyAiReady || muscleFilter != null || equipmentFilter != null || compoundFilter != null || levelFilter != null || query.isNotBlank()) {
                GymPillChip("Reset", selected = false, onClick = {
                    query = ""
                    onlyFavs = false
                    onlyAiReady = false
                    muscleFilter = null
                    equipmentFilter = null
                    compoundFilter = null
                    levelFilter = null
                })
            }
        }

        Text("${filtered.size} exercises", style = GymMono.XSmall, color = GymColors.OnSurfaceVariant)

        filtered.forEach { def ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(GymColors.SurfaceContainerLow)
                    .border(1.dp, GymColors.OutlineVariant, RoundedCornerShape(12.dp))
                    .clickable { onOpenDetail(def.id) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(def.name, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = GymColors.OnSurface)
                        if (def.isCustom) {
                            Box(
                                modifier = Modifier.clip(CircleShape).background(GymColors.Secondary.copy(alpha = 0.2f)).padding(horizontal = 6.dp, vertical = 1.dp)
                            ) { Text("CUSTOM", style = GymMono.XSmall, color = GymColors.Secondary) }
                        }
                        if (def.posePresetKey != null) {
                            Box(
                                modifier = Modifier.clip(CircleShape).background(GymColors.PrimaryContainer).padding(horizontal = 6.dp, vertical = 1.dp)
                            ) { Text("AI", style = GymMono.XSmall, color = GymColors.Primary) }
                        }
                    }
                    Text(
                        "${def.primaryMuscle.label} • ${def.equipment.label} • ${if (def.isCompound) "Compound" else "Isolation"} • ${def.level}",
                        style = GymMono.XSmall,
                        color = GymColors.OnSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (def.isCustom) {
                        Text(
                            text = "Edit",
                            style = GymMono.XSmall,
                            color = GymColors.OnSurfaceVariant,
                            modifier = Modifier.clickable {
                                editingCustom = def
                                showCustomDialog = true
                            }.padding(4.dp)
                        )
                    }
                    Text(
                        text = if (def.isFavorite) "★" else "☆",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (def.isFavorite) GymColors.Warning else GymColors.OnSurfaceVariant,
                        modifier = Modifier.clickable { onToggleFavorite(def.id) }.padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }

    if (showCustomDialog) {
        CustomExerciseDialog(
            existing = editingCustom,
            onDismiss = { showCustomDialog = false },
            onOpenDtwStudio = {
                showCustomDialog = false
                onOpenDtwStudio()
            },
            onSave = { def, imgUri, vidUri ->
                onSaveCustomExercise(def, imgUri, vidUri)
                showCustomDialog = false
            }
        )
    }

    if (showMergeDialog) {
        MergeExerciseDialog(
            catalog = catalog,
            history = history,
            onDismiss = { showMergeDialog = false },
            onMerge = { srcId, tgtId, srcName ->
                onMergeExercises(srcId, tgtId, srcName)
                showMergeDialog = false
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomExerciseDialog(
    existing: ExerciseDef?,
    onDismiss: () -> Unit,
    onOpenDtwStudio: () -> Unit,
    onSave: (ExerciseDef, Uri?, Uri?) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var primaryMuscle by remember { mutableStateOf(existing?.primaryMuscle ?: MuscleGroup.CHEST) }
    var equipment by remember { mutableStateOf(existing?.equipment ?: EquipmentKind.DUMBBELL) }
    var level by remember { mutableStateOf(existing?.level ?: "Intermediate") }
    var isCompound by remember { mutableStateOf(existing?.isCompound ?: false) }
    var isBodyweight by remember { mutableStateOf(existing?.isBodyweight ?: false) }
    var isAssisted by remember { mutableStateOf(existing?.isAssisted ?: false) }
    var isUnilateral by remember { mutableStateOf(existing?.isUnilateral ?: false) }
    var logMode by remember { mutableStateOf(existing?.logMode ?: LogMode.REPS) }
    var incText by remember { mutableStateOf((existing?.defaultIncrementKg ?: 2.5).toString()) }
    var instructionsText by remember { mutableStateOf(existing?.instructions?.joinToString("\n").orEmpty()) }
    var pickedImage by remember { mutableStateOf<Uri?>(null) }
    var pickedVideo by remember { mutableStateOf<Uri?>(null) }

    val imgPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) pickedImage = uri
    }
    val vidPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) pickedVideo = uri
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        GymCard(
            containerColor = GymColors.SurfaceContainer,
            modifier = Modifier.fillMaxWidth(0.95f).fillMaxHeight(0.90f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(if (existing == null) "New Custom Exercise" else "Edit Custom Exercise", style = MaterialTheme.typography.titleLarge, color = GymColors.OnSurface)
                GymIconCircleButton(GymIcons.Close, "Close", onDismiss, size = 32.dp)
            }

            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Exercise Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                Text("Primary Muscle", style = MaterialTheme.typography.labelMedium, color = GymColors.OnSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MuscleGroup.entries.forEach { m ->
                        GymPillChip(m.label, selected = primaryMuscle == m, onClick = { primaryMuscle = m })
                    }
                }

                Text("Equipment", style = MaterialTheme.typography.labelMedium, color = GymColors.OnSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    EquipmentKind.entries.forEach { eq ->
                        GymPillChip(eq.label, selected = equipment == eq, onClick = { equipment = eq })
                    }
                }

                Text("Level & Mode", style = MaterialTheme.typography.labelMedium, color = GymColors.OnSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LEVELS.forEach { l -> GymPillChip(l, selected = level == l, onClick = { level = l }) }
                    LogMode.entries.forEach { m -> GymPillChip(m.label, selected = logMode == m, onClick = { logMode = m }) }
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    GymPillChip("Compound", selected = isCompound, onClick = { isCompound = !isCompound })
                    GymPillChip("Bodyweight", selected = isBodyweight, onClick = { isBodyweight = !isBodyweight })
                    GymPillChip("Assisted", selected = isAssisted, onClick = { isAssisted = !isAssisted })
                    GymPillChip("Unilateral", selected = isUnilateral, onClick = { isUnilateral = !isUnilateral })
                }

                OutlinedTextField(
                    value = incText,
                    onValueChange = { raw -> incText = raw.filter { it.isDigit() || it == '.' } },
                    label = { Text("Default Increment (kg)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = instructionsText,
                    onValueChange = { instructionsText = it },
                    label = { Text("Instructions (1 cue per line)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GymSecondaryButton(
                        text = if (pickedImage != null) "Photo Attached ✓" else "Add Photo",
                        onClick = { imgPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        modifier = Modifier.weight(1f)
                    )
                    GymSecondaryButton(
                        text = if (pickedVideo != null) "Video Attached ✓" else "Add Video",
                        onClick = { vidPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Text("Photos are re-encoded locally to strip EXIF/GPS metadata.", style = GymMono.XSmall, color = GymColors.OnSurfaceVariant)

                GymSecondaryButton(
                    text = "Record DTW Reference (AI Tracking)",
                    icon = GymIcons.CustomTune,
                    onClick = onOpenDtwStudio,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            GymPrimaryButton(
                text = "Save Exercise",
                enabled = name.isNotBlank(),
                onClick = {
                    val safeId = existing?.id
                        ?: "custom_${name.lowercase().replace(Regex("[^a-z0-9]"), "_")}_${System.currentTimeMillis() % 10000}"
                    val def = ExerciseDef(
                        id = safeId,
                        name = name.trim(),
                        primaryMuscle = primaryMuscle,
                        equipment = equipment,
                        isCompound = isCompound,
                        isBodyweight = isBodyweight,
                        isAssisted = isAssisted,
                        isUnilateral = isUnilateral,
                        isPairedDumbbell = equipment == EquipmentKind.DUMBBELL,
                        defaultIncrementKg = incText.toDoubleOrNull()?.coerceIn(0.5, 25.0) ?: 2.5,
                        isCustom = true,
                        instructions = instructionsText.lines().map { it.trim() }.filter { it.isNotBlank() },
                        mediaPath = existing?.mediaPath,
                        videoPath = existing?.videoPath,
                        logMode = logMode,
                        level = level,
                        isFavorite = existing?.isFavorite ?: false
                    )
                    onSave(def, pickedImage, pickedVideo)
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun MergeExerciseDialog(
    catalog: List<ExerciseDef>,
    history: List<WorkoutSession>,
    onDismiss: () -> Unit,
    onMerge: (sourceId: String, targetId: String, sourceName: String) -> Unit
) {
    var sourceId by remember { mutableStateOf(catalog.firstOrNull { it.isCustom }?.id ?: catalog.firstOrNull()?.id.orEmpty()) }
    var targetId by remember { mutableStateOf(catalog.firstOrNull { it.id != sourceId }?.id.orEmpty()) }
    val sessionCount = remember(sourceId, history) {
        history.count { s -> s.exercises.any { it.exerciseId == sourceId } }
    }
    val srcDef = catalog.firstOrNull { it.id == sourceId }
    val tgtDef = catalog.firstOrNull { it.id == targetId }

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
                Text("Merge Duplicate Exercises", style = MaterialTheme.typography.titleLarge, color = GymColors.OnSurface)
                GymIconCircleButton(GymIcons.Close, "Close", onDismiss, size = 32.dp)
            }
            Text(
                "Reassigns all logged sets and routines from Source into Target, saves Source as an alias, and recomputes PRs.",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Source (will merge FROM • $sessionCount sessions):", style = MaterialTheme.typography.labelLarge, color = GymColors.Warning)
                catalog.take(24).forEach { def ->
                    GymPillChip(def.name, selected = def.id == sourceId, onClick = {
                        sourceId = def.id
                        if (targetId == def.id) targetId = catalog.firstOrNull { it.id != def.id }?.id.orEmpty()
                    })
                }
                HorizontalDivider(color = GymColors.OutlineVariant)
                Text("Target (will keep & merge INTO):", style = MaterialTheme.typography.labelLarge, color = GymColors.Success)
                catalog.filter { it.id != sourceId }.take(24).forEach { def ->
                    GymPillChip(def.name, selected = def.id == targetId, onClick = { targetId = def.id })
                }
            }
            GymPrimaryButton(
                text = "Merge ${srcDef?.name ?: ""} -> ${tgtDef?.name ?: ""}",
                enabled = sourceId.isNotBlank() && targetId.isNotBlank() && sourceId != targetId,
                onClick = { onMerge(sourceId, targetId, srcDef?.name ?: sourceId) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
