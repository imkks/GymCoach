package com.evertrail.gymcoach.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.domain.Calculators
import com.evertrail.gymcoach.ui.components.GymCard
import com.evertrail.gymcoach.ui.components.GymPillChip
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import java.util.Locale

/**
 * Calculators (Batch 3): 1RM estimator, plate loader, warm-up generator,
 * BMI/BMR/TDEE + calorie/protein targets, and volume landmarks.
 * Self-contained state; all math lives in [Calculators] (domain).
 * Inputs are validated locally — invalid/empty values show a hint and
 * never reach the domain functions.
 */
@Composable
fun CalculatorsScreen(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Calculators",
                style = MaterialTheme.typography.headlineLarge,
                color = GymColors.OnSurface
            )
            Text(
                text = "Estimates to plan training — not medical advice",
                style = GymMono.Small,
                color = GymColors.OnSurfaceVariant
            )
        }

        OneRepMaxSection()
        PlateLoaderSection()
        WarmupSection()
        BodySection()
        VolumeSection()
    }
}

// ---------------------------------------------------------------------------
// 1. One-rep max
// ---------------------------------------------------------------------------

@Composable
private fun OneRepMaxSection() {
    var weightText by rememberSaveable { mutableStateOf("100") }
    var repsText by rememberSaveable { mutableStateOf("5") }
    var useLb by rememberSaveable { mutableStateOf(false) }
    val unit = if (useLb) "lb" else "kg"

    val weightInput = weightText.positiveDoubleOrNull()
    val reps = repsText.toIntOrNull()?.takeIf { it in 1..30 }
    val weightKg = weightInput?.let { if (useLb) Calculators.lbToKg(it) else it }
    val estimate = if (weightKg != null && reps != null) {
        runCatching { Calculators.estimateOneRepMax(weightKg, reps) }.getOrNull()
    } else null

    fun display(kg: Double): String =
        fmt1(if (useLb) Calculators.kgToLb(kg) else kg) + " " + unit

    CalcSection(title = "1RM Estimator", subtitle = "From a recent hard set") {
        ChipRow(
            label = "Unit",
            options = listOf("kg", "lb"),
            selectedIndex = if (useLb) 1 else 0,
            onSelect = { useLb = it == 1 }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumberField(
                label = "Weight ($unit)",
                value = weightText,
                onValueChange = { weightText = it },
                modifier = Modifier.weight(1f)
            )
            NumberField(
                label = "Reps",
                value = repsText,
                onValueChange = { repsText = it },
                decimal = false,
                modifier = Modifier.weight(1f)
            )
        }

        if (estimate == null) {
            HintText("Enter a weight above 0 and 1–30 reps to see your estimated 1RM.")
        } else {
            ResultRow("Estimated 1RM", display(estimate.averageKg), emphasis = true)
            ResultRow("Epley", display(estimate.epleyKg))
            ResultRow("Brzycki", display(estimate.brzyckiKg))
            val confidence = estimate.confidence.name
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Confidence",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
                Text(
                    text = prettyEnum(confidence),
                    style = MaterialTheme.typography.labelMedium,
                    color = when {
                        confidence.contains("HIGH") -> GymColors.Primary
                        confidence.contains("MED") || confidence.contains("MOD") ->
                            GymColors.Warning
                        else -> GymColors.Error
                    }
                )
            }

            val percentRows = runCatching {
                Calculators.percentTable(estimate.averageKg)
            }.getOrNull().orEmpty()
            if (percentRows.isNotEmpty()) {
                SubHeading("% of 1RM")
                CompactGrid(
                    cells = percentRows.map {
                        "${fmtPercent(it.percent.toDouble())} · ${display(it.weightKg)}"
                    }
                )
            }
            val repRows = runCatching {
                Calculators.repMaxTable(estimate.averageKg)
            }.getOrNull().orEmpty()
            if (repRows.isNotEmpty()) {
                SubHeading("Rep maxes")
                CompactGrid(
                    cells = repRows.map { "${it.reps} reps · ${display(it.weightKg)}" }
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 2. Plate loader
// ---------------------------------------------------------------------------

private val STANDARD_PLATES_KG = listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25)

@Composable
private fun PlateLoaderSection() {
    var targetText by rememberSaveable { mutableStateOf("100") }
    var barChoice by rememberSaveable { mutableIntStateOf(0) } // 0=20, 1=15, 2=custom
    var customBarText by rememberSaveable { mutableStateOf("10") }

    val targetKg = targetText.positiveDoubleOrNull()
    val barKg = when (barChoice) {
        0 -> 20.0
        1 -> 15.0
        else -> customBarText.positiveDoubleOrNull()
    }
    val loading = if (targetKg != null && barKg != null && targetKg >= barKg) {
        runCatching {
            Calculators.plateLoading(targetKg, barKg, STANDARD_PLATES_KG)
        }.getOrNull()
    } else null

    CalcSection(title = "Plate Loader", subtitle = "Plates per side, standard kg plates") {
        NumberField(
            label = "Target weight (kg)",
            value = targetText,
            onValueChange = { targetText = it },
            modifier = Modifier.fillMaxWidth()
        )
        ChipRow(
            label = "Bar",
            options = listOf("20 kg", "15 kg", "Custom"),
            selectedIndex = barChoice,
            onSelect = { barChoice = it }
        )
        if (barChoice == 2) {
            NumberField(
                label = "Custom bar weight (kg)",
                value = customBarText,
                onValueChange = { customBarText = it },
                modifier = Modifier.fillMaxWidth()
            )
        }

        when {
            targetKg == null || barKg == null ->
                HintText("Enter a target and bar weight above 0.")
            targetKg < barKg ->
                HintText("Target is below the bar weight — nothing to load.")
            loading == null ->
                HintText("Couldn't load that combination with standard plates.")
            else -> {
                if (loading.perSideKg.isEmpty()) {
                    ResultRow("Per side", "Bar only")
                } else {
                    SubHeading("Per side")
                    // Group identical plates: 25, 25, 10 -> "25 ×2", "10"
                    val grouped = loading.perSideKg.groupingBy { it }.eachCount()
                    CompactGrid(
                        cells = grouped.entries
                            .sortedByDescending { it.key }
                            .map { (plate, count) ->
                                if (count > 1) "${fmt1(plate)} kg ×$count"
                                else "${fmt1(plate)} kg"
                            }
                    )
                }
                ResultRow("Achieved", fmt1(loading.achievedKg) + " kg", emphasis = true)
                if (loading.remainderKg > 0.01) {
                    Text(
                        text = "${fmt1(loading.remainderKg)} kg short of target " +
                            "with standard plates.",
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.Warning
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 3. Warm-up generator
// ---------------------------------------------------------------------------

@Composable
private fun WarmupSection() {
    var workingText by rememberSaveable { mutableStateOf("100") }
    var barChoice by rememberSaveable { mutableIntStateOf(0) } // 0=20, 1=15

    val workingKg = workingText.positiveDoubleOrNull()
    val barKg = if (barChoice == 0) 20.0 else 15.0
    val sets = if (workingKg != null && workingKg > barKg) {
        runCatching { Calculators.warmupSets(workingKg, barKg) }.getOrNull().orEmpty()
    } else emptyList()

    CalcSection(title = "Warm-up Sets", subtitle = "Ramp up to your working weight") {
        NumberField(
            label = "Working weight (kg)",
            value = workingText,
            onValueChange = { workingText = it },
            modifier = Modifier.fillMaxWidth()
        )
        ChipRow(
            label = "Bar",
            options = listOf("20 kg", "15 kg"),
            selectedIndex = barChoice,
            onSelect = { barChoice = it }
        )

        when {
            workingKg == null -> HintText("Enter a working weight above 0.")
            workingKg <= barKg ->
                HintText("Working weight is at or below the bar — just warm up with the bar.")
            sets.isEmpty() -> HintText("No warm-up sets for that weight.")
            else -> sets.forEachIndexed { index, set ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Set ${index + 1} · ${fmtPercent(set.percent.toDouble())}",
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant
                    )
                    Text(
                        text = "${fmt1(set.weightKg)} kg × ${set.reps}",
                        style = GymMono.Medium,
                        color = GymColors.OnSurface
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 4. BMI + BMR/TDEE + calories/protein
// ---------------------------------------------------------------------------

@Composable
private fun BodySection() {
    var sexIndex by rememberSaveable { mutableIntStateOf(0) }
    var ageText by rememberSaveable { mutableStateOf("30") }
    var heightText by rememberSaveable { mutableStateOf("175") }
    var weightText by rememberSaveable { mutableStateOf("80") }
    var activityIndex by rememberSaveable { mutableIntStateOf(0) }
    var goalIndex by rememberSaveable { mutableIntStateOf(0) }

    val sexes = Calculators.Sex.entries
    val activities = Calculators.ActivityLevel.entries
    val goals = Calculators.Goal.entries
    val sex = sexes.getOrNull(sexIndex) ?: sexes.first()
    val activity = activities.getOrNull(activityIndex) ?: activities.first()
    val goal = goals.getOrNull(goalIndex) ?: goals.first()

    val age = ageText.toIntOrNull()?.takeIf { it in 5..120 }
    val heightCm = heightText.positiveDoubleOrNull()
    val weightKg = weightText.positiveDoubleOrNull()
    val valid = age != null && heightCm != null && weightKg != null

    CalcSection(
        title = "Body & Nutrition",
        subtitle = "BMI, BMR/TDEE, calorie & protein targets"
    ) {
        ChipRow(
            label = "Sex",
            options = sexes.map { prettyEnum(it.name) },
            selectedIndex = sexes.indexOf(sex),
            onSelect = { sexIndex = it }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumberField(
                label = "Age",
                value = ageText,
                onValueChange = { ageText = it },
                decimal = false,
                modifier = Modifier.weight(1f)
            )
            NumberField(
                label = "Height (cm)",
                value = heightText,
                onValueChange = { heightText = it },
                modifier = Modifier.weight(1f)
            )
            NumberField(
                label = "Weight (kg)",
                value = weightText,
                onValueChange = { weightText = it },
                modifier = Modifier.weight(1f)
            )
        }
        ChipRow(
            label = "Activity",
            options = activities.map { prettyEnum(it.name) },
            selectedIndex = activities.indexOf(activity),
            onSelect = { activityIndex = it }
        )
        ChipRow(
            label = "Goal",
            options = goals.map { prettyEnum(it.name) },
            selectedIndex = goals.indexOf(goal),
            onSelect = { goalIndex = it }
        )

        if (!valid) {
            HintText("Enter age (5–120), height and weight above 0.")
        } else {
            val bmi = runCatching { Calculators.bmi(weightKg, heightCm) }.getOrNull()
            val bmr = runCatching {
                Calculators.bmr(sex, weightKg, heightCm, age)
            }.getOrNull()
            val tdee = bmr?.let {
                runCatching { Calculators.tdee(it, activity) }.getOrNull()
            }
            val calories = tdee?.let {
                runCatching { Calculators.calorieTarget(it, goal) }.getOrNull()
            }
            val protein = runCatching {
                Calculators.proteinTarget(weightKg, goal)
            }.getOrNull()

            if (bmi != null) {
                ResultRow(
                    "BMI",
                    "${fmt1(bmi.value)} · ${bmi.category}",
                    emphasis = true
                )
                if (bmi.caveat.isNotBlank()) {
                    Text(
                        text = bmi.caveat,
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant
                    )
                }
            }
            if (bmr != null) ResultRow("BMR", "${fmt0(bmr)} kcal/day")
            if (tdee != null) ResultRow("TDEE", "${fmt0(tdee)} kcal/day")
            if (calories != null) {
                ResultRow("Calorie target", "${fmt0(calories)} kcal/day", emphasis = true)
            }
            if (protein != null) {
                ResultRow(
                    "Protein",
                    "${fmt0(protein.minGrams.toDouble())}–" +
                        "${fmt0(protein.maxGrams.toDouble())} g/day"
                )
            }
            if (bmi == null && bmr == null && protein == null) {
                HintText("Couldn't calculate from those values — check your inputs.")
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 5. Volume landmarks
// ---------------------------------------------------------------------------

@Composable
private fun VolumeSection() {
    var experienceIndex by rememberSaveable { mutableIntStateOf(0) }
    val levels = Calculators.Experience.entries
    val experience = levels.getOrNull(experienceIndex) ?: levels.first()
    val landmark = runCatching { Calculators.volumeLandmark(experience) }.getOrNull()

    CalcSection(
        title = "Volume Landmarks",
        subtitle = "Weekly sets per muscle group"
    ) {
        ChipRow(
            label = "Experience",
            options = levels.map { prettyEnum(it.name) },
            selectedIndex = levels.indexOf(experience),
            onSelect = { experienceIndex = it }
        )
        if (landmark == null) {
            HintText("No guidance available for that level.")
        } else {
            ResultRow(
                "Sets / muscle / week",
                "${landmark.minSetsPerWeek}–${landmark.maxSetsPerWeek}",
                emphasis = true
            )
            if (landmark.note.isNotBlank()) {
                Text(
                    text = landmark.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Shared building blocks
// ---------------------------------------------------------------------------

@Composable
private fun CalcSection(
    title: String,
    subtitle: String,
    content: @Composable ColumnScope.() -> Unit
) {
    GymCard {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = GymColors.OnSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
        }
        content()
    }
}

@Composable
private fun NumberField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    decimal: Boolean = true
) {
    OutlinedTextField(
        value = value,
        onValueChange = { raw ->
            // Keep only digits and at most one decimal point.
            val filtered = raw.filter { it.isDigit() || (decimal && it == '.') }
            val cleaned = if (decimal && filtered.count { it == '.' } > 1) {
                val firstDot = filtered.indexOf('.')
                filtered.filterIndexed { i, c -> c != '.' || i == firstDot }
            } else filtered
            if (cleaned.length <= 7) onValueChange(cleaned)
        },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number
        ),
        textStyle = GymMono.Medium.copy(color = GymColors.OnSurface),
        shape = RoundedCornerShape(12.dp),
        colors = libraryTextFieldColors(),
        modifier = modifier
    )
}

@Composable
private fun ChipRow(
    label: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = GymColors.OnSurfaceVariant
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEachIndexed { index, option ->
                GymPillChip(
                    label = option,
                    selected = index == selectedIndex,
                    onClick = { onSelect(index) },
                    modifier = Modifier.heightIn(min = 40.dp)
                )
            }
        }
    }
}

@Composable
private fun ResultRow(label: String, value: String, emphasis: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = GymColors.OnSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = if (emphasis) {
                MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            } else {
                GymMono.Medium
            },
            color = if (emphasis) GymColors.Primary else GymColors.OnSurface
        )
    }
}

@Composable
private fun SubHeading(text: String) {
    Spacer(Modifier.height(2.dp))
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.Bold
        ),
        color = GymColors.OnSurfaceVariant
    )
}

/** Compact two-column grid of mono cells (tables, plate chips). */
@Composable
private fun CompactGrid(cells: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        cells.chunked(2).forEach { rowCells ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                rowCells.forEach { cell ->
                    Text(
                        text = cell,
                        style = GymMono.Small,
                        color = GymColors.OnSurface,
                        modifier = Modifier
                            .weight(1f)
                            .background(
                                GymColors.SurfaceContainerHigh,
                                RoundedCornerShape(8.dp)
                            )
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
                if (rowCells.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun HintText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = GymColors.OnSurfaceVariant
    )
}

// ---------------------------------------------------------------------------
// Formatting / parsing helpers
// ---------------------------------------------------------------------------

private fun String.positiveDoubleOrNull(): Double? =
    toDoubleOrNull()?.takeIf { it > 0.0 && it.isFinite() }

private fun fmt1(value: Double): String = String.format(Locale.US, "%.1f", value)

private fun fmt0(value: Double): String = String.format(Locale.US, "%.0f", value)

/** Accepts either a fraction (0.85) or a whole percent (85). */
private fun fmtPercent(value: Double): String {
    val pct = if (value in 0.0..1.0) value * 100.0 else value
    return if (pct % 1.0 == 0.0) "${pct.toInt()}%" else fmt1(pct) + "%"
}

/** "VERY_ACTIVE" -> "Very Active"; already-pretty values pass through. */
private fun prettyEnum(raw: String): String =
    raw.trim().replace('_', ' ').split(' ')
        .filter { it.isNotEmpty() }
        .joinToString(" ") { word ->
            word.lowercase().replaceFirstChar { it.uppercaseChar() }
        }
