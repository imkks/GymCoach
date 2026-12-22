package com.evertrail.gymcoach.ui.screens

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
import com.evertrail.gymcoach.tracker.GymPlace
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono

private val STANDARD_PLATES = listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25, 0.5)
private val STANDARD_DUMBBELLS = listOf(
    2.5, 5.0, 7.5, 10.0, 12.5, 15.0, 17.5, 20.0, 22.5, 25.0, 27.5, 30.0, 35.0, 40.0, 45.0, 50.0
)
private val BAR_LABELS = listOf(
    "barbell" to "Olympic Barbell (kg)",
    "womens" to "Women's Barbell (kg)",
    "ez_bar" to "EZ-Curl Bar (kg)",
    "trap_bar" to "Trap / Hex Bar (kg)",
    "smith" to "Smith Machine Bar (kg)"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GymPlacesScreen(
    places: List<GymPlace>,
    activePlaceId: String,
    catalog: List<ExerciseDef>,
    onSelectPlace: (String) -> Unit,
    onSavePlace: (GymPlace) -> Unit,
    onDeletePlace: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var editingPlace by remember { mutableStateOf<GymPlace?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(top = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GymIconCircleButton(
                    icon = GymIcons.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack,
                    size = 38.dp
                )
                Column {
                    Text("Gyms & Equipment", style = MaterialTheme.typography.headlineMedium, color = GymColors.OnSurface)
                    Text("Per-gym bars, plates, dumbbells & machine stacks", style = GymMono.XSmall, color = GymColors.OnSurfaceVariant)
                }
            }
        }

        GymPrimaryButton(
            text = "Add Gym Location",
            icon = GymIcons.Add,
            onClick = {
                editingPlace = null
                showEditor = true
            },
            modifier = Modifier.fillMaxWidth()
        )

        places.forEach { place ->
            val isActive = place.id == activePlaceId
            GymCard(
                onClick = { onSelectPlace(place.id) },
                borderColor = if (isActive) GymColors.Primary else GymColors.OutlineVariant
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(place.name, style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
                            if (isActive) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(GymColors.PrimaryContainer)
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text("ACTIVE", style = GymMono.XSmall, color = GymColors.Primary)
                                }
                            }
                        }
                        val barKg = place.barDefaults["barbell"] ?: place.barWeightKg
                        val totalPlates = place.plateInventory.values.sum()
                        Text(
                            "${fmtWeight(barKg)} kg bar • $totalPlates plates • ${place.ownedDumbbells.size} DB pairs • ${place.stackWeights.size} custom stacks",
                            style = GymMono.XSmall,
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                    Text(
                        text = "Edit",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = GymColors.Primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                editingPlace = place
                                showEditor = true
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    place.equipment.forEach { eq ->
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(GymColors.SurfaceContainerHigh)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(eq.label, style = GymMono.XSmall, color = GymColors.OnSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        FullGymPlaceEditorDialog(
            existing = editingPlace,
            catalog = catalog,
            canDelete = editingPlace != null && places.size > 1,
            onDismiss = { showEditor = false },
            onSave = { updated ->
                onSavePlace(updated)
                showEditor = false
            },
            onDelete = {
                editingPlace?.let { onDeletePlace(it.id) }
                showEditor = false
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FullGymPlaceEditorDialog(
    existing: GymPlace?,
    catalog: List<ExerciseDef>,
    canDelete: Boolean,
    onDismiss: () -> Unit,
    onSave: (GymPlace) -> Unit,
    onDelete: () -> Unit
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var selectedEq by remember { mutableStateOf(existing?.equipment ?: EquipmentKind.entries.toSet()) }
    val bars = remember {
        mutableStateMapOf<String, String>().apply {
            BAR_LABELS.forEach { (k, _) ->
                val v = existing?.barDefaults?.get(k) ?: GymPlace.DEFAULT_BARS[k] ?: 20.0
                put(k, fmtWeight(v))
            }
        }
    }
    val plates = remember {
        mutableStateMapOf<Double, Int>().apply {
            STANDARD_PLATES.forEach { p ->
                val totalCount = existing?.plateInventory?.get(p) ?: 0
                put(p, totalCount / 2) // store pair count for clean UX
            }
        }
    }
    val dumbbells = remember {
        mutableStateListOf<Double>().apply {
            addAll((existing?.ownedDumbbells ?: STANDARD_DUMBBELLS).sorted())
        }
    }
    var customDbText by remember { mutableStateOf("") }
    val stacks = remember {
        mutableStateMapOf<String, String>().apply {
            existing?.stackWeights?.forEach { (exId, vals) ->
                put(exId, vals.joinToString(", ") { fmtWeight(it) })
            }
        }
    }
    val machineExercises = remember(catalog) {
        catalog.filter { it.equipment == EquipmentKind.MACHINE || it.equipment == EquipmentKind.CABLE }
    }
    var selectedStackExId by remember {
        mutableStateOf(machineExercises.firstOrNull()?.id ?: "")
    }
    var stackDraft by remember(selectedStackExId) {
        mutableStateOf(stacks[selectedStackExId].orEmpty())
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        GymCard(
            containerColor = GymColors.SurfaceContainer,
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.90f)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (existing == null) "New Gym Location" else "Edit Gym Location",
                        style = MaterialTheme.typography.titleLarge,
                        color = GymColors.OnSurface
                    )
                    GymIconCircleButton(GymIcons.Close, "Close", onDismiss, size = 32.dp)
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Gym Name (e.g. Home Rack, Iron Works)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Equipment toggles
                Text("Available Equipment", style = MaterialTheme.typography.labelLarge, color = GymColors.OnSurface)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    EquipmentKind.entries.forEach { eq ->
                        val on = eq in selectedEq
                        GymPillChip(eq.label, selected = on, onClick = {
                            selectedEq = if (on && selectedEq.size > 1) selectedEq - eq else selectedEq + eq
                        })
                    }
                }

                HorizontalDivider(color = GymColors.OutlineVariant)

                // Multi-Bar Defaults
                Text("Bar Weights (kg)", style = MaterialTheme.typography.labelLarge, color = GymColors.OnSurface)
                BAR_LABELS.forEach { (key, label) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(label, style = MaterialTheme.typography.bodySmall, color = GymColors.OnSurfaceVariant, modifier = Modifier.weight(1f))
                        OutlinedTextField(
                            value = bars[key].orEmpty(),
                            onValueChange = { raw -> bars[key] = raw.filter { it.isDigit() || it == '.' } },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.width(92.dp)
                        )
                    }
                }

                HorizontalDivider(color = GymColors.OutlineVariant)

                // Plate Pair Counts
                Text("Barbell Plates (pairs owned)", style = MaterialTheme.typography.labelLarge, color = GymColors.OnSurface)
                Text("1 pair = 1 plate per side of the barbell.", style = GymMono.XSmall, color = GymColors.OnSurfaceVariant)
                STANDARD_PLATES.forEach { w ->
                    val pairs = plates[w] ?: 0
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(GymColors.SurfaceContainerLow)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${fmtWeight(w)} kg plate", style = GymMono.Small.copy(fontWeight = FontWeight.Bold), color = GymColors.OnSurface)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(GymColors.SurfaceContainerHigh)
                                    .clickable { if (pairs > 0) plates[w] = pairs - 1 },
                                contentAlignment = Alignment.Center
                            ) { Text("−", color = GymColors.OnSurface, fontWeight = FontWeight.Bold) }
                            Text("$pairs pr", style = GymMono.Small, color = GymColors.Primary, modifier = Modifier.width(42.dp))
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(GymColors.SurfaceContainerHigh)
                                    .clickable { if (pairs < 20) plates[w] = pairs + 1 },
                                contentAlignment = Alignment.Center
                            ) { Text("+", color = GymColors.OnSurface, fontWeight = FontWeight.Bold) }
                        }
                    }
                }

                HorizontalDivider(color = GymColors.OutlineVariant)

                // Owned Dumbbells
                Text("Owned Dumbbell Weights (kg)", style = MaterialTheme.typography.labelLarge, color = GymColors.OnSurface)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    (STANDARD_DUMBBELLS + dumbbells).distinct().sorted().forEach { w ->
                        val owned = dumbbells.contains(w)
                        GymPillChip(fmtWeight(w), selected = owned, onClick = {
                            if (owned && dumbbells.size > 1) dumbbells.remove(w)
                            else if (!owned) {
                                dumbbells.add(w)
                                dumbbells.sort()
                            }
                        })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = customDbText,
                        onValueChange = { raw -> customDbText = raw.filter { it.isDigit() || it == '.' } },
                        label = { Text("Add custom DB (kg)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    GymSecondaryButton(text = "Add", onClick = {
                        customDbText.toDoubleOrNull()?.takeIf { it > 0.0 && it <= 120.0 }?.let { w ->
                            if (!dumbbells.contains(w)) {
                                dumbbells.add(w)
                                dumbbells.sort()
                            }
                            customDbText = ""
                        }
                    })
                }

                HorizontalDivider(color = GymColors.OutlineVariant)

                // Custom Machine Weight Stacks
                Text("Custom Machine Weight Stacks", style = MaterialTheme.typography.labelLarge, color = GymColors.OnSurface)
                Text(
                    "Enter comma-separated pin weights (kg) for odd stacks so steppers & progression snap cleanly.",
                    style = GymMono.XSmall,
                    color = GymColors.OnSurfaceVariant
                )
                if (machineExercises.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        machineExercises.take(8).forEach { def ->
                            val hasCustom = !stacks[def.id].isNullOrBlank()
                            GymPillChip(
                                label = if (hasCustom) "${def.name} ✓" else def.name,
                                selected = selectedStackExId == def.id,
                                onClick = { selectedStackExId = def.id }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = stackDraft,
                        onValueChange = {
                            stackDraft = it
                            if (it.isBlank()) stacks.remove(selectedStackExId)
                            else stacks[selectedStackExId] = it
                        },
                        label = { Text("Pin weights (e.g. 5, 12.5, 20, 27.5, 35)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canDelete) {
                    TextButton(onClick = onDelete) { Text("Delete", color = GymColors.Error) }
                }
                GymPrimaryButton(
                    text = "Save Gym",
                    enabled = name.isNotBlank(),
                    onClick = {
                        val barMap = linkedMapOf<String, Double>()
                        BAR_LABELS.forEach { (k, _) ->
                            val v = bars[k]?.toDoubleOrNull()?.coerceIn(0.0, 50.0)
                                ?: GymPlace.DEFAULT_BARS[k] ?: 20.0
                            barMap[k] = v
                        }
                        val plateMap = linkedMapOf<Double, Int>()
                        plates.forEach { (w, pr) -> if (pr > 0) plateMap[w] = pr * 2 }
                        val stackMap = linkedMapOf<String, List<Double>>()
                        stacks.forEach { (exId, raw) ->
                            val parsed = raw.split(",")
                                .mapNotNull { it.trim().toDoubleOrNull() }
                                .filter { it > 0.0 && it.isFinite() }
                                .sorted()
                                .distinct()
                            if (parsed.isNotEmpty()) stackMap[exId] = parsed
                        }
                        val safeId = existing?.id
                            ?: "gym_${name.lowercase().replace(Regex("[^a-z0-9]"), "_")}_${System.currentTimeMillis() % 10000}"
                        onSave(
                            GymPlace(
                                id = safeId,
                                name = name.trim(),
                                barWeightKg = barMap["barbell"] ?: 20.0,
                                equipment = selectedEq,
                                plateInventory = plateMap.ifEmpty { GymPlace.COMMERCIAL_DEFAULT.plateInventory },
                                ownedDumbbells = dumbbells.distinct().sorted().ifEmpty { STANDARD_DUMBBELLS },
                                isDefault = existing?.isDefault ?: false,
                                barDefaults = barMap,
                                stackWeights = stackMap
                            )
                        )
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
